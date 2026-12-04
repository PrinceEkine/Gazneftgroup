# Kotlin backend guide (read this to understand — and defend — the project)

Our backend used to be JavaScript (Express + Netlify Functions). It is now
**Kotlin + Spring Boot**, in one service: [`backend/`](../backend/). The
three clients (React web app, React admin dashboard, Kotlin Android app)
call the exact same REST paths with the exact same JSON as before — only
the server language changed. Nothing about the product's behavior changed.

If you are defending this project: read sections 1–4 for understanding,
section 5 to rehearse the live demo, and section 8 as the examiner Q&A bank.

## 1. System map

```
End users                                   Staff
┌───────────┐  ┌─────────────┐              ┌─────────────┐
│  Web app  │  │ Android app │              │ Admin web   │
│  (React)  │  │  (Kotlin)   │              │  (React)    │
└─────┬─────┘  └──────┬──────┘              └──────┬──────┘
      │               │                            │ Firebase Auth + admin claim
      │  Firebase Auth + named Firestore database  │
      │  (identity, accounts, drafts, FCM tokens)  │
      ▼               ▼                            ▼
┌─────────────────────────────────────────────────────────┐
│  backend/ — ONE Spring Boot jar (Kotlin), port 8080      │
│  ┌──────────────────┐  ┌──────────────────┐  ┌────────┐ │
│  │ mail/ package    │  │ admin/ package   │  │schedul │ │
│  │ /api/auth/*      │  │ /api/users*      │  │ed/     │ │
│  │ /api/send-email  │  │ /api/metrics     │  │every   │ │
│  │ /api/fetch-*     │  │ /api/provision/* │  │15 min  │ │
│  │ /api/ai/assist ..│  │ + /healthz       │  │in-proc │ │
│  └────────┬─────────┘  └────────┬─────────┘  └────────┘ │
└───────────┼─────────────────────┼──────────────────────┘
            ▼                     ▼
   Gmail / Outlook /        Firebase Admin SDK
   custom IMAP+SMTP         (Auth + Firestore,
   (incl. future self-       audit log writes)
   hosted GNmail server)
```

One deployable replaced four Node artifacts (`server.js`, the `api` and
`scheduled-send` Netlify functions, `admin/api/`). The old files are deleted.

## 2. Backend tour (what each part does)

`BackendApplication.kt` — entry point. `@EnableScheduling` switches on the
15-minute worker. Nothing else lives here on purpose.

`config/AppConfig.kt` — every environment variable in one typed place. It is
a deliberate 1:1 mirror of the old `process.env` reads, so the documented
env keys did not change. Rule the code follows: only boolean "is configured"
probes (see `/api/auth/status`) may ever be exposed; values are never logged.

`config/FirebaseProvider.kt` — lazy Firebase Admin (Auth + Firestore).
Lazy matters: the old Node module crashed at boot without credentials,
while this backend boots anywhere — mail routes and `/healthz` work
without Firebase, admin routes answer `503` with a clear message until
credentials exist. It always opens the project's **named** Firestore
database (default `ai-studio-…`, override `FIRESTORE_DATABASE_ID`); opening
`(default)` would show an empty project and was a real bug we once had.

`config/AdminAuthFilter.kt` — the staff gate. For `/api/users*`,
`/api/metrics*`, `/api/provision*` it requires `Authorization: Bearer
<token>`, verifies the Firebase ID token **with revocation check**, and
requires the `admin: true` custom claim. Missing → 401, non-admin → 403.
The revocation check is why disabling an admin locks them out within
seconds instead of after their token's 1-hour life.

`config/AdminRateLimitFilter.kt` — 120 requests/minute per IP on the staff
routes only (fixed window, in-memory). The mail proxy is high-traffic and
stays unlimited, exactly like before.

`config/WebConfig.kt` — CORS for the dashboard origins (`ADMIN_WEB_ORIGINS`).
The mail proxy stays same-origin like the old one.

`config/GlobalExceptionHandler.kt` — JSON errors, no stack traces to clients.

`mail/MailController.kt` — all public routes (see `backend/README.md` for
the list). Each handler validates its input (400s), delegates to a service,
and maps failures to the same `{error}` JSON and status codes the old
proxy returned, so clients parse responses exactly as before.

`mail/MailService.kt` — the IMAP/SMTP bridge (Jakarta Mail / Angus). Opens
one connection per request and closes it before returning: no state between
requests, so it scales by adding replicas. Covers sending (SMTP, plain or
XOAUTH2), envelope-only listing (fast list view), folder LIST with RFC 6154
special-use detection (with plain-LIST fallback), full MIME parsing
(bodies, attachments as data URLs, List-Unsubscribe), flag updates, and
connection tests. Folder opening fuzzy-matches provider names (Outlook
renames folders) and falls back to INBOX.

`mail/OAuthService.kt` — Google + Microsoft authorize-URL building, code
exchange, user-info lookup, and access-token refresh via plain HTTPS calls
(no heavy SDKs). Keeps the Android return path: `?platform=android` flows
finish at the `gnmail://oauth/callback` deep link; web flows `postMessage`
the tokens back to the popup opener.

`mail/AiService.kt` — the writing/triage assistant. Muse (Standard mode)
first, Gemini REST fallback, keys stay server-side. Same eight tasks and
prompts as before (`summarize`, `replies`, `priority`, `deliverability`,
`write`, `rephrase`, `shorten`, `expand`). No keys → 501; provider down →
502 after retries with backoff.

`admin/*Controller.kt` — staff operations with identical shapes to the old
Express routes: cursor-paginated user listing (O(page), never offset
scans), email lookup, profile + COUNT-aggregation usage (cheap at any
mailbox size), disable/enable (disable also revokes refresh tokens),
grant/revoke admin (self-revoke blocked), full GDPR erasure (auth record +
`recursiveDelete` of `/users/{uid}`, self-delete blocked), metrics, and
native `@gnmail` provisioning with an atomic handle claim (`create()` on
`/gnmailHandles/{handle}` — concurrent claims race and exactly one wins)
plus rollback of the claim if mailbox creation fails.

`admin/AuditService.kt` + `admin/MailServerClient.kt` — the append-only
`adminAuditLog` writer and the Stalwart-compatible mail-server REST client.

`admin/GrantAdminRunner.kt` — `--grant-admin=<email>` bootstrap. Inert on
normal boots; grants the claim and exits when the flag is passed.

`scheduled/ScheduledSendService.kt` — every 15 minutes (UTC): scans at most
50 `scheduled` drafts, sends the due ones (max 20/run) **in-process**
through `MailService` (the old function re-entered over HTTP — same
outcome, one less hop), deletes successes, parks failures as `queued` with
the reason. Never blind-retries.

## 3. Design decisions (and why each one)

**One service, not two.** The mail routes and the admin routes never
collide (`/api/auth|send-email|fetch-*|list-folders|update-flags|ai/*` vs
`/api/users|metrics|provision`), so a single jar serves both. One build,
one deploy, one health check — and the scheduler calls the mail sender
in-process instead of over HTTP.

**Contract parity first.** Every path, field name and status code matches
the old backend byte-for-byte. That is why the React and Android clients
needed only base-URL changes, and why the migration is verifiable: any
behavioral difference is a bug, not a redesign.

**Plain filters instead of Spring Security.** The old backend was one
`requireAdmin` middleware; `AdminAuthFilter` is its direct translation
(plus revocation checking, which the old code also had). Pulling in Spring
Security would add a second auth model for zero benefit.

**Lazy Firebase.** Booting without credentials (mail-only machines, CI
unit tests) must work; admin routes degrade to `503` with a clear message.

**Raw HTTPS for OAuth/AI instead of SDKs.** Token exchange and refresh are
single POSTs; the Google/Microsoft/Gemini SDKs would add large dependency
trees for calls we fully control. Fewer dependencies, same wire behavior.

**Jakarta Mail (Angus) for IMAP/SMTP.** The JVM standard, with native
XOAUTH2 SASL for Gmail/Outlook OAuth accounts and STARTTLS handling that
mirrors the old clients (implicit TLS on 465/993, opportunistic STARTTLS
otherwise).

**In-memory fixed-window rate limit.** The admin surface is low-traffic;
a 30-line filter reproduces the old 120/min/IP rule with no Redis to run.

## 4. Request lifecycles (trace these when asked "how does X work")

**Send an email:** Android/Compose → `POST /api/send-email`
`{smtpConfig, mailOptions, authType, accessToken, refreshToken}` →
`MailController` logs size, validates → `MailService` refreshes the OAuth
token if needed (Microsoft vs Google picked by SMTP host), builds the MIME
message (HTML + base64 attachments), connects SMTP (XOAUTH2 or password),
sends, returns `{success, messageId}`. Provider security blocks
(`552-5.7.0`) and dead grants map to the same friendly errors as before.

**Connect a Gmail account:** web app reads `GET /api/auth/status` to show
the Google button → opens `GET /api/auth/google/url` link in a popup →
user consents at Google → Google calls
`GET /api/auth/google/callback?code=` → backend exchanges the code, loads
the profile, and the callback page `postMessage`s `{tokens, userInfo}` to
the opener, which stores the account doc in Firestore. Android instead
passes `?platform=android` and finishes at the `gnmail://` deep link.

**Staff disables a user:** dashboard → `POST /api/users/:uid/disable` with
the admin's ID token → `AdminRateLimitFilter` (budget check) →
`AdminAuthFilter` (token + claim check) → `UsersController` sets
`disabled`, revokes refresh tokens (live sessions die), `AuditService`
appends `{action: "user.disable", targetUid, actor…}` to `adminAuditLog`.

**Scheduled send:** every 15 min the worker queries the `drafts`
collection group for `status == "scheduled"` (limit 50), keeps rows with
`scheduledAt <= now` (max 20), loads each linked mailbox account, sends
via `MailService`, deletes the draft on success or flips it to `queued`
with `sendError` on failure.

## 5. Demo script (defense day, ~10 minutes)

1. `cd backend && ./gradlew bootRun` — point out the startup log; open
   `http://localhost:8080/healthz` (`{"ok":true}`).
2. `npm run dev` in the repo root, open :5173. Show `GET /api/auth/status`
   in the browser devtools: the connect buttons render from it.
3. List folders + fetch envelopes for a test mailbox (IMAP host from any
   free provider); open one message to show body/attachment parsing.
4. `POST /api/ai/assist` with `{"task":"summarize",…}` (curl or the app's
   summarize button) — show Muse-first behavior in the code if asked.
5. Admin: call `GET /api/users` without a token (401), with a non-admin
   token (403), with an admin token (200) — then disable/enable a test
   user and show the new row in `adminAuditLog` in the Firebase console.
6. `./gradlew test` — green JUnit suite; open `build/reports/tests/`.
7. Show the GitHub Actions runs: `Backend` (jar + tests) and `Android`
   (debug APK artifact the team installs to test).

## 6. Testing (JUnit 5)

`./gradlew test` in `backend/` runs the suite — no credentials or network
needed, so it runs identically on your machine and in CI:

- `BackendApplicationTests` — the whole Spring context (controllers,
  filters, scheduler) starts without errors.
- `MailControllerTest` (MockMvc) — pins the client contract: status
  booleans, unknown-AI-task 400, AI 501 without keys, send/fetch 400s on
  missing input.
- `AdminSecurityTest` — `/healthz` is open; all three protected trees
  answer 401 without a token.

Positive-path admin tests need a service account, so they live outside the
unit suite by design — verify them against the Firebase console during the
demo (section 5, step 5) instead.

## 7. Builds, CI and the team APK

Two GitHub Actions workflows (`.github/workflows/`):

- `backend.yml` — on every push/PR touching `backend/`: JDK 17, JUnit
  suite, `bootJar`, uploads the jar artifact.
- `android.yml` — on every push/PR touching `mobile/`: unit tests, debug
  APK, uploads `gnmail-debug-apk`. Tags `v*` additionally build a signed
  release (needs the keystore secrets) and attach it to the GitHub release.

Team APK testing: push to `main` (or open a PR) → Actions → Android run →
download `gnmail-debug-apk` → install on a device. The debug build talks
to `http://10.0.2.2:8080` on emulators (your PC's backend) or to whatever
`-PAPI_BASE_URL=` the release was built with.

Deploying the backend itself: `./gradlew bootJar`, then run the jar on any
host (Railway, Render, Fly.io, Cloud Run) or `docker build backend/`.
Set `APP_URL` to its public URL, register the two OAuth callbacks, and
point the clients at it (`VITE_API_BASE_URL`, `VITE_ADMIN_API_URL`,
`-PAPI_BASE_URL`). Full steps: `backend/README.md`.

## 8. Examiner Q&A bank

**Why Kotlin / Spring Boot?**
Faculty requirement, and a good fit: the Android app is already Kotlin, so
one language now covers mobile + backend; Spring Boot is the standard JVM
web stack (dependency injection, Jackson JSON, scheduling, testing) with
long-term support. The migration kept every API contract, so clients were
untouched logically.

**Why one service instead of separate mail + admin services?**
Their route trees never overlap, so a single jar serves both with one
build, one deploy and one health check. The scheduler also benefits: it
calls the mail sender in-process instead of over HTTP. If load ever forces
a split, the `mail/` and `admin/` packages are already decoupled along
that seam.

**Why not Spring Security / OAuth SDKs / an ORM?**
Each was evaluated and rejected for cause: the auth model is one
token+claim check (a filter is the honest translation); OAuth/AI calls are
single POSTs (SDKs would add large trees for trivial calls); there is no
relational data — Firestore is accessed through the Admin SDK, whose
aggregations (`count()`, `recursiveDelete`) already scale.

**How do you know the port behaves identically?**
Three layers: (1) contract-first porting — same paths/fields/statuses, so
old clients are the compatibility suite; (2) JUnit contract tests pinning
shapes and error codes; (3) the live demo (section 5) exercising OAuth,
mail, AI, admin and audit end to end.

**Where do secrets live?**
Only in environment variables on the backend host. The OAuth/AI keys never
reach browsers (see `/api/auth/status` returning booleans), service-account
keys are git-ignored (`service-account*.json`), and the admin UI receives
account metadata only — never passwords or tokens.

**How does this scale?**
Same argument as before the migration: Firebase Auth/Firestore are
managed and scale past 1M users; the mail bridge is stateless (one
connection per request, closed before returning) so it scales by replica
count; clients are offline-first with envelope-only lists, lazy bodies,
push-not-poll and cursor pagination. Details: `ARCHITECTURE.md`.

**What breaks if Firebase is down?**
Mail proxying (IMAP/SMTP/OAuth/AI) keeps working — it touches providers
directly. Admin routes and scheduled sends degrade (503 / skipped sweep
with a warning) until Firebase returns. The old backend crashed outright
without credentials; the new one degrades.

**What would you do next?**
Server-side credential vault (read mailbox secrets from Firestore with the
verified UID instead of accepting them in request bodies), Redis-backed
token cache for hot OAuth refreshes, multipart attachment uploads instead
of base64-in-JSON, and positive-path admin tests against the Firebase
emulator suite.

## 9. Glossary (say these correctly)

- **IMAP/SMTP** — receiving/sending mail protocols; we bridge them, mailbox
  content passes through and is never stored by us.
- **XOAUTH2** — SASL mechanism that logs into IMAP/SMTP with an OAuth
  access token instead of a password.
- ** muse (Standard)** — the primary AI provider; Standard mode never
  trains on request data (Contributor mode would — hence forbidden here).
- **Custom claims** — key/value pairs embedded in the signed Firebase ID
  token (`admin: true`); verified server-side at zero extra network cost.
- **Cursor pagination** — paging with opaque `pageToken`s (O(page)) instead
  of offsets (O(skipped rows)); used for users and mail alike.
- **GDPR erasure** — `DELETE /api/users/:uid`: auth record plus the whole
  `/users/{uid}` Firestore subtree, one call.
