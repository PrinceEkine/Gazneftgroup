# Security audit — GNmail

## Second remediation (2026-12-07)

An independent review on 2026-12-06 found that the 2026-12-04 audit below
missed the two root problems — the mail proxy accepted anyone, and mailbox
passwords and tokens sat in plaintext in Firestore — and that its L-2 fix
broke web OAuth in production. All of the following are fixed in the working
tree; none has been verified by running the backend or Android builds yet
(no JVM dependencies here). **Merge only when `backend.yml` and `android.yml`
are green.**

| ID | Severity | Finding | Status |
|---|---|---|---|
| R-1 | Critical | Mail/AI API unauthenticated: open relay, SSRF, AI bill abuse | Fixed: `AuthInterceptor` + `@UserEndpoint` on every mail/AI/account route |
| R-2 | Critical | Plaintext mailbox passwords/tokens in Firestore, readable by any client | Fixed: AES-256-GCM vault, client-closed `private/` subcollection, server-side resolution by `accountId`, migration |
| R-3 | Critical | OAuth tokens posted to any window (`'*'`) | Fixed: tokens never leave the server; popup posts a claim code to the exact origin |
| R-4 | High | Web OAuth broken by L-2 origin check (callback is cross-origin) | Fixed: client accepts the backend origin (`API_ORIGIN`) |
| R-5 | High | OAuth "finish my flow" attack (found in this re-audit) | Fixed: claim code redeemable only by the user who started the flow |
| R-6 | High | Admin gate decided on raw URI; `%75`-style encoding likely bypassed it | Fixed: decided on the mapped handler; regression test added |
| R-7 | High | Gemini key in the browser bundle; mail sent to AI without asking | Fixed: `define` removed, no browser fallback, AI on tap only |
| R-8 | High | Scheduler could double-send or starve due drafts | Fixed: transactional claim, time-ordered query, interrupted sends parked |
| R-9 | High | Android outbox could send twice (worker + retry, lost responses) | Fixed: mutex + server idempotency keys |
| R-10 | Medium | SSRF / port scanning via user-supplied mail hosts | Fixed: `MailHostGuard` (public IPs, mail ports) |
| R-11 | Medium | STARTTLS downgrade, no certificate host check | Fixed: `starttls.required`, `ssl.checkserveridentity` |
| R-12 | Medium | Silent INBOX fallback (wrong folder shown/flagged) | Fixed: error instead of fallback |
| R-13 | Medium | Password guessing via `test-connection` | Fixed: 10/min per user |
| R-14 | Medium | Disabled users kept API access up to 1 h | Fixed: revocation checked on every call |
| R-15 | Medium | Erasure left shared drafts, mailboxes, OAuth data; deprovision orphaned secrets | Fixed |
| R-16 | Medium | Push token never registered (default DB, no rule, no permission) | Fixed |
| R-17 | Medium | Android data copied by device-to-device transfer | Fixed: `dataExtractionRules` |
| R-18 | Low | Web draft sharing used the `(default)` database | Fixed |
| R-19 | Low | `render.yaml` forced `(default)` DB, omitted required secrets | Fixed |
| R-20 | Low | Audit/rate-limit IP was the load balancer | Fixed: `forward-headers-strategy: native` |

Still open, by decision:
- **Age gate is self-declared.** Users write their own `ageBand`; rules can't verify age.
- **DNS rebinding** can, in theory, steer a mail connection after `MailHostGuard` checked it; mail ports only.
- **Microsoft refresh-token rotation** isn't persisted; a rotated token is used once and dropped (pre-existing).
- **Rate limits are per instance**, not shared across replicas.
- **Tracking pixels** still auto-load (L-3).
- **Firestore offline cache on Android** may still hold legacy plaintext fields until `--migrate-credentials` runs.

---

## First remediation (2026-12-04)

Static audit of the whole project: web app (`src/`), Android app
(`mobile/`), Kotlin backend (`backend/`), admin dashboard (`admin/web/`),
Firestore rules, git history, and CI. Method: secret/history scans,
targeted review of auth, rendering, storage, transport and workflow
files. Every High and Medium finding below was fixed in the working tree
on the audit day; each entry records its remediation. Low/Info items are
fixed where cheap, otherwise documented with a recommendation.

Severity: **High** (exploitable, fix before real data) · **Medium**
(realistic precondition or degraded impact) · **Low/Info** (hygiene,
hardening, defense-in-depth).

## Findings index

| ID | Severity | Finding | Status |
|---|---|---|---|
| H-1 | High | Stored XSS: email HTML rendered unsanitized on web | Fixed |
| H-2 | High | Admin filter bypassable via matrix parameters (`;`) | Fixed |
| H-3 | High | Mail API has no CORS cover: prod web calls fail closed | Fixed |
| M-1 | Medium | Backend REST clients have no timeouts (thread-exhaustion DoS) | Fixed |
| M-2 | Medium | OAuth tokens injectable via custom-scheme deeplink (Android) | Fixed |
| M-3 | Medium | Unbounded JSON/attachment request sizes (backend OOM risk) | Fixed |
| L-1 | Low | Rate-limit map grows unbounded | Fixed |
| L-2 | Low | OAuth popup `postMessage` without origin check (web) | Fixed |
| L-3…L-12 | Low/Info | See table below | Documented |

## High

### H-1 Stored XSS through email bodies (web) — FIXED

- **Where:** `src/components/InboxView.jsx:710` —
  `dangerouslySetInnerHTML={{ __html: selectedMessage.body }}`.
- **Evidence:** `selectedMessage.body` is arbitrary sender-controlled
  HTML from any mailbox. No sanitizer ran anywhere in `src/`: the
  `dompurify` dependency was installed but never imported.
- **Impact:** any email with `<script>`, `<img onerror=…>`,
  `<svg onload=…>` executed JavaScript in the app origin with the
  victim's session: token theft, actions as the user, mailbox
  exfiltration. One malicious email compromised whoever opened it.
- **Remediation:** render path now uses
  `DOMPurify.sanitize(body, { FORBID_TAGS: ['style'], FORBID_ATTR:
  ['style'] })`, blocking scripts, event handlers and CSS-based
  exfiltration while keeping mail formatting. Same-user template
  injection in `ComposeModal.jsx` sanitized as well. Verified with a
  green `npm run build`. The Android client was never affected (JS-off
  WebView, opaque origin — verified).

### H-2 Admin-auth filter bypass via matrix parameters — FIXED

- **Where:** `backend/.../config/AdminAuthFilter.kt` (and the
  rate-limit filter) matched the raw `requestURI`.
- **Evidence:** Spring's handler mapping strips `;` matrix content, so
  `/api/users;…` could previously route to the controller while the
  filter saw a non-matching URI and skipped authentication.
- **Impact:** potential unauthenticated admin API access (list, disable,
  delete users, provisioning, audit log).
- **Remediation:** both filters now match a normalized path (cut at
  `;` and encoded `%3b`, collapse duplicate slashes) — i.e. the path as
  Spring will map it. Permanent regression test added:
  `AdminSecurityTest."matrix parameters do not bypass the gate"`.
  Runs in CI (`backend.yml`); could not run locally (no JVM on this
  machine — see Verification).

### H-3 Production web could not call the mail API — FIXED

- **Where:** `backend/.../config/WebConfig.kt` covered only staff routes.
- **Evidence:** the jar host is cross-origin from the static frontend,
  and browsers block the mail calls without CORS headers. Fail-closed
  (nothing leaked) but production mail was dead.
- **Remediation:** mail route paths added to CORS with a dedicated
  `WEB_ORIGINS` env var (default `http://localhost:5173`), no
  credentials. Documented in `backend/README.md`.

## Medium

### M-1 No timeouts on backend outbound HTTP — FIXED

- **Where:** `OAuthService`, `AiService`, `MailServerClient` built
  default `RestClient`s with no connect/read timeouts.
- **Impact:** a stalled Google/Microsoft/Muse/mail-server response held
  a Tomcat thread indefinitely; slow upstreams could exhaust the pool
  (availability loss for everyone).
- **Remediation:** connect 10s everywhere; read 30s (OAuth, mail
  server), 90s (AI generation). `AiService` retries stay bounded.

### M-2 OAuth token injection via `gnmail://` deeplink — FIXED

- **Where:** unverified BROWSABLE custom scheme → `OAuthResult.parse`
  (shape-checked, source-unverifiable). Any on-device app could fire the
  deeplink with the attacker's tokens and get them linked to the
  victim's profile.
- **Remediation (both sides, deploy together):** the app issues a
  single-use 128-bit nonce per attempt (`OAuthStateStore`, constant-time
  compare) and sends it as OAuth `state`; the backend validates the
  charset, round-trips it through the provider, and echoes it in the
  deeplink; the callback screen consumes it and rejects mismatches.
  Invalid/absent state falls back to an explicit error, never a link.

### M-3 Unbounded request bodies — FIXED

- **Where:** mail controllers parsed arbitrarily large JSON (base64
  attachments inline); a few concurrent huge sends could OOM the jar.
- **Remediation:** new `RequestSizeLimitFilter` (order 0): 1 MB cap for
  staff routes (old Express parity), 50 MB for mail; declared
  `Content-Length` fails fast with 413, chunked bodies are cut off
  mid-read by a bounded stream wrapper.

## Low / Info

| ID | Item | Disposition |
|---|---|---|
| L-1 | Rate-limit map never evicted (memory growth) | Fixed: sweep of idle windows past 10k entries |
| L-2 | OAuth popup `postMessage` accepted from any origin | Fixed: `event.origin === location.origin` check |
| L-3 | Tracking pixels auto-load (Android WebView + web bodies) | Open: add a "load remote images" toggle per account |
| L-4 | Provider errors returned verbatim (upstream internals) | Accepted: messages drive client UX; revisit if verbose |
| L-5 | Fixed OAuth `state` string (no CSRF randomness) | Fixed as part of M-2 (per-request nonces) |
| L-6 | STARTTLS opportunistic (theoretical downgrade) | Accepted: provider parity; consider forced TLS later |
| L-7 | Room caches mail unencrypted on-device | Accepted: `allowBackup=false` mitigates; SQLCipher if threat model needs it |
| L-8 | CI actions major-pinned, not SHA-pinned | Open hardening: pin SHAs in both workflows |
| L-9 | No dependency vulnerability scan run | Open: run `npm audit` + a Gradle audit in CI |
| L-10 | `sharedDrafts` ownerUid visible to signed-in users | By design (E2E content); no content exposure |
| L-11 | No certificate pinning (mobile) | Open hardening for hostile-network threat models |
| L-12 | Self-XSS via own templates (`ComposeModal`) | Fixed with H-1 (same sanitizer) |

## What was already done right

- No secrets in tracked files or in any git commit (verified; the old
  "removed secrets" commit only ever touched public Firebase client
  config — no `private_key` in history). `.env*` ignored; service keys
  stay out of git.
- Firestore rules fail closed with per-write validation; admin-only
  collections have no client rules at all (default deny); shares are
  E2E encrypted and immutable.
- Staff gate: signed claim + revocation check, rate limit, append-only
  audit, self-harm blocks, metadata-only listings.
- Android manifest hardened (`allowBackup=false`, no cleartext,
  minimal `exported`), WebView JS-off with opaque origin, no sensitive
  logging, R8 + shrinking on release.
- CI: secrets only via secrets context, minimal permissions
  (write only where releases attach), PR-safe caches, credentialless
  backend tests.

## Verification status

- `npm run build`: GREEN locally with the H-1/L-2 fixes (17s).
- Backend JUnit (covers the H-2 regression test) and Android
  unit tests (covers untouched suites; M-2 is new code): NOT run
  locally — this machine has no working JVM and ~0 MB disk. They run in
  CI on push (`backend.yml`, `android.yml`); merge only on green.
- No dynamic penetration testing was performed; recommended before
  handling real user mail at scale.

## Limitations

Static review only; mobile covered via targeted passes (manifest,
network, storage, crypto, deeplinks, logging) rather than every screen;
dependency CVE scanning not run (environment); backend findings verified
by code reasoning + CI, not a local run.
