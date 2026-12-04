# GNmail full project guide + presentation points

GNmail (Gazneftgroup Mail) is a private mail platform. Today it unifies a
user's existing mailboxes (Gmail, Outlook, custom IMAP) behind one
encrypted, AI-assisted client on web and Android, with a staff admin
console. The goal is for GNmail to become a first-party mail service:
users get a private `@gnmail` address on infrastructure the company
controls, with end-to-end encryption so that Gazneftgroup servers cannot
read user content.

How to use this document: sections 1–9 teach the system to a teammate.
Section 10 is the runnable setup + demo. Section 11 covers testing and CI.
Section 12 is your slide plan with talking points and timing. Section 13
is the examiner Q&A bank, and 14 the study checklist + glossary.

Companion docs: [backend README](../backend/README.md) (setup, endpoints,
deploy), [Kotlin backend guide](KOTLIN_BACKEND_GUIDE.md) (backend deep
dive), [ARCHITECTURE.md](../ARCHITECTURE.md) (scaling rationale).

## 1. Project overview

**Problem.** People juggle several mailboxes across providers, each with
its own app, search and drafts — and free providers monetize mailbox
content. Teams also lack a private, company-controlled mail identity.

**Solution.** One client (web + Android) over all your mailboxes: unified
inbox, compose with templates and scheduled sends, AI triage and writing
help, PIN-protected draft sharing between GNmail users, and native
`@gnmail` mailboxes provisioned by staff. A separate admin console manages
users under a signed admin claim with a full audit trail.

**Objectives.**

1. Unify Gmail, Outlook and custom IMAP/SMTP behind one UX on web and
   Android, keeping both clients in sync through one Firebase project.
2. Keep the server blind wherever possible: envelope-only sync, lazy
   bodies, client-side encrypted draft sharing, credentials never shown
   to staff.
3. Ship staff tooling (user management, provisioning, metrics, audit)
   that is safe by construction (claim gate + audit log + GDPR erasure).
4. Stay backend-agnostic on the client: all clients speak one versioned
   REST contract — which is what made the Node→Kotlin port a pure
   server-side change.

**Scope (what this project is and is not).** In scope: the three clients,
the Kotlin backend, Firebase wiring, the `@gnmail` provisioning flow
against a Stalwart-compatible mail server, CI (JUnit + APK). Out of
scope: running the production mail server itself (documented path, not
deployed here), iOS, and a custom push-notification service (FCM is used).

**Users.** End users (web + Android), Gazneftgroup staff (admin console),
and the faculty/examiner (this guide).

## 2. System architecture

```
End users                                   Staff
┌───────────┐  ┌─────────────┐              ┌─────────────┐
│  Web app  │  │ Android app │              │ Admin web   │
│  React    │  │  Kotlin /   │              │  React +    │
│  + Vite   │  │  Compose    │              │  Router     │
└─────┬─────┘  └──────┬──────┘              └──────┬──────┘
      │ Firebase Auth + named Firestore database  │ admin claim
      │ (identity, accounts, drafts, FCM tokens)  │
      ▼               ▼                            ▼
┌─────────────────────────────────────────────────────────┐
│  backend/ — ONE Spring Boot jar (Kotlin), port 8080      │
│  mail proxy (/api/auth, send/fetch, AI) + admin API      │
│  (/api/users, metrics, provision) + 15-min scheduler     │
└───────────┬─────────────────────┬──────────────────────┘
            ▼                     ▼
   Gmail / Outlook /        Firebase Admin SDK
   custom IMAP+SMTP         (Auth + Firestore,
   (+ future self-hosted     audit log writes)
   GNmail server)
```

| Surface | Audience | Code | Talks to |
|---|---|---|---|
| Web app | End users | `src/` (React + Vite + Tailwind) | Firebase client SDK + backend `/api/*` |
| Android app | End users | `mobile/` (Kotlin, Compose, Room, Retrofit) | Same Firebase project + same `/api/*` |
| Backend | All clients | `backend/` (Kotlin + Spring Boot) | Mail providers; Firebase Admin SDK |
| Admin web | Staff only | `admin/web/` (React) | Firebase Auth + backend staff routes |

**Tech stack.**

| Layer | Choice | Why |
|---|---|---|
| Web UI | React 19 + Vite + Tailwind | Fast builds, component reuse, utility styling |
| Android | Kotlin, Compose, Room, Paging 3, Retrofit, Hilt | Modern, offline-first, one language with backend |
| Backend | Kotlin + Spring Boot 3, Jakarta Mail, firebase-admin | Faculty stack; one deployable; JVM mail + Firebase SDKs |
| Identity + data | Firebase Auth + named Firestore database | Managed scale, offline caches, security rules |
| AI | Meta Muse (Standard) first, Gemini fallback | Keys server-side; Standard mode never trains on data |
| CI | GitHub Actions (`backend.yml`, `android.yml`) | JUnit + jar on backend PRs; APK artifacts for team testing |

**Why one Firebase project for everything.** A named Firestore database
(`firestoreDatabaseId`, not `(default)`) is shared by web, Android, admin
and backend — accounts created on web appear on Android with zero sync
code. If sign-in works on web but the app shows no accounts, the Firebase
wiring has drifted (usually `google-services.json` from the wrong
project) — start there.

## 3. Web app guide (`src/`)

React 19 + Vite + Tailwind, same-origin with the backend in dev (vite
proxies `/api` to `:8080`) and pointed at it via `VITE_API_BASE_URL` in
production. All backend calls go through `src/lib/apiBase.js`.

**What it does.** Google/email sign-in; connect Gmail (OAuth popup),
Outlook (OAuth) or any IMAP/SMTP account (password + test-connection);
Gmail-style sidebar (Inbox, Outbox, Sent, Drafts, Snoozed + Trash/Spam
and real IMAP folders under "More"); envelope list with unread styling;
message reading with attachments and one-click unsubscribe; compose with
attachments, templates, scheduled sends and AI writing help; AI triage
(summary, smart replies, priority, deliverability); PIN-protected draft
sharing between GNmail users; command palette; age gate; landing +
privacy pages.

**Key files.**

- `App.jsx` — shell, auth state, routing between landing/app/privacy.
- `components/AccountManager.jsx` — connect/remove accounts, OAuth
  popups, capability probe (`/api/auth/status`).
- `components/InboxView.jsx` — folder list, message reading, flags,
  Outbox retry. Failed sends queue visibly as `queued` drafts, never lost
  or blind-retried.
- `components/ComposeModal.jsx` — compose, attachments (base64), replyTo,
  scheduling fields.
- `components/DraftShareDialog.jsx` + `lib/secureDraftShare.js` —
  AES-256-GCM draft sharing (WebCrypto; byte-compatible with Android).
- `services/aiService.js` — server-first AI (`/api/ai/assist`) with a
  direct-Gemini fallback for unconfigured local backends.
- `lib/mailFolders.js` — the single folder-id ↔ IMAP-path resolver and
  LIST classifier shared by sidebar and list.
- `lib/firebase.js` — Firebase web init against the named database.

**Design language (the reference for Android).** Blue `#2563EB` → cyan
`#0891B2` brand gradient on Tailwind slate; dark mode slate-950/900;
Anton (uppercase) for display, system sans for body; auth card, glowing
unread dot, bold blue dates on unread rows, tonal action buttons, hairline
dividers. Change the web first, then mirror on Android.

## 4. Android app guide (`mobile/`)

Kotlin + Jetpack Compose, Clean Architecture, offline-first:

```
ui/        Compose screens + ViewModels (no business logic)
domain/    Pure Kotlin models (folders, age gate, presets, snooze)
data/      Repositories: Firestore (accounts/auth) + Retrofit (mail ops)
core/      Room cache, Retrofit/OkHttp, FCM push, crypto
di/        Hilt modules
```

**What it does.** Same mailbox model as web: sign-in (Google + password),
account management, drawer navigation with badges, offline inbox (Room is
the single source of truth; Paging 3 + RemoteMediator), message detail
with cached bodies, compose, Outbox queue in Room (explicit "Send now" +
automatic retry in the sync worker), settings/help/deliverability screens,
age gate, draft sharing crypto compatible with web, FCM push with a
30-minute WorkManager fallback sync.

**Scaling decisions (say these in defense).** Room-first reads (backend is
a sync target, not a hot path); envelope-only sync with lazy bodies;
60s-minimum folder refresh, exponential backoff with full jitter, no HTTP
retries on sends (the visible Outbox owns retries); push-not-poll; ID
token attached to every call.

**Builds.** Debug uses the committed `debug.keystore` (shared SHA-1 so CI
and teammates match); `google-services.json` must come from the same
Firebase project as web. Release: R8 + shrinking, Play-ready signing when
a keystore is configured, versions from git tags in CI.

## 5. Backend guide (`backend/`) — summary

One Spring Boot jar (Kotlin) serving the public mail proxy, the staff
admin API and the 15-minute scheduler — a contract-identical port of the
old Node backends (see the [Kotlin backend guide](KOTLIN_BACKEND_GUIDE.md)
for the full tour). Routes:

- Mail (public): `/api/auth/*` (Google/Microsoft OAuth + Android deep
  links), `/api/send-email`, `/api/fetch-emails`, `/api/list-folders`,
  `/api/fetch-message-body`, `/api/update-flags`, `/api/ai/assist`
  (8 tasks), `/api/test-connection`.
- Staff (ID token + `admin: true` claim, 120/min/IP): `/api/users*`
  (list/lookup/detail/disable/enable/role/delete), `/api/metrics`,
  `/api/provision/gnmail*`, plus open `/healthz`.
- Scheduler: sweeps due `scheduled` drafts every 15 min, sends
  in-process, deletes successes, parks failures as `queued`.

Stateless per request (one mail connection opened and closed per call),
lazy Firebase (boots without credentials; admin degrades to 503), JUnit 5
suite (`./gradlew test`), Dockerfile + `backend.yml` CI.

## 6. Admin dashboard guide (`admin/web/`)

React + React Router + Tailwind. Pages: login, dashboard (total users,
recent admin actions), users (cursor-paginated + email lookup), user
detail (profile, linked-account metadata, message/template/draft counts,
disable/enable, grant/revoke admin, full delete, `@gnmail`
provision/deprovision).

**Security model (two layers).** The App shell checks the `admin` claim
for UX (non-admins see "Not on the list"), but the real gate is the
backend filter: every staff route verifies the token with revocation
check and requires `admin: true`. Every mutation lands in the append-only
`adminAuditLog`. The dashboard never receives credentials. In production
keep it on a non-guessable URL; the main site links it only inside the
signed-in app for admins (`VITE_ADMIN_URL`).

## 7. Data model (Firestore, named database)

```
/users/{uid}                      profile (uid, email, …)
  /accounts/{id}                  linked mailbox: email, provider
                                  (gmail|outlook|gnmail|custom…),
                                  authType, imap/smtp host+port,
                                  password or OAuth tokens
  /messages/{id}                  cached mail (accountId, ownerUid,
                                  subject, from, date, …)
  /templates/{id}                 compose templates (name, subject, body)
  /drafts/{id}                    drafts + Outbox (status: draft|
                                  scheduled|queued, to/subject/body,
                                  scheduledAt, sendError)
/sharedDrafts/{code}              PIN-encrypted shares (ownerUid, salt,
                                  iv, ciphertext, 7-day TTL)
gnmailHandles/{handle}            claimed @gnmail handles (uid, claimedAt)
adminAuditLog/{id}                append-only staff actions
/stats/global                     dashboard counters
```

**Rules (`firestore.rules`).** Owner-only subtrees: a signed-in user
reads/writes only `/users/{theirUid}/…`, with field validation on every
write (required keys, types, size caps, provider/authType enums).
`sharedDrafts` are readable by any signed-in GNmail user but only the
owner deletes; content is AES-256-GCM ciphertext — without the PIN it is
useless, and shares are immutable (no updates). The audit log is
append-only.

## 8. End-to-end flows (learn to trace these aloud)

1. **Sign up + connect Gmail (web).** Firebase sign-up → profile doc →
   AccountManager probes `/api/auth/status` → OAuth popup → callback
   page posts tokens to opener → account doc under `/users/{uid}/
   accounts` → sidebar + Android pick it up via listeners.
2. **Read mail (Android).** Drawer → WorkManager/refresh pulls envelopes
   via `/api/fetch-emails` into Room → Paging 3 renders from SQLite →
   tap message → `/api/fetch-message-body` once → cached HTML +
   attachments; unsubscribe header becomes a button.
3. **Send with AI (web).** Compose → drafts autosave → optional AI
   (`write`/`rephrase`/deliverability via `/api/ai/assist`) → send via
   `/api/send-email` → success deletes draft; failure marks it `queued`
   with the error for Outbox retry.
4. **Share a draft.** Sharer sets a 4–8 digit PIN → PBKDF2 (150k) →
   AES-GCM encrypt → publish under an 8-char code in `/sharedDrafts` →
   recipient (signed-in GNmail user) enters code + PIN → decrypts
   locally. Servers only ever see ciphertext.
5. **Provision `@gnmail` (staff).** Dashboard → `POST /api/provision/
   gnmail {uid, handle}` → atomic registry claim → mailbox created on
   our mail server → account doc linked (`provider: "gnmail"`) →
   clients show it with zero changes. Audit row written.
6. **Offboard a user (staff).** Disable → `disabled` + refresh-token
   revocation (sessions die in seconds) → audit row. Delete → auth
   record + `recursiveDelete` of `/users/{uid}` → audit row.

## 9. Security & privacy (one paragraph per control)

- **Identity.** Firebase Auth everywhere; staff routes additionally
  require the signed `admin: true` claim, verified with revocation
  checking. Client-side gates are UX only.
- **Secrets.** OAuth/AI keys live only as backend env vars; the status
  probe exposes booleans, never values. Service-account keys are
  git-ignored; `google-services.json` is public-by-design config locked
  down by rules.
- **Data minimization.** Envelope-only sync, lazy bodies, COUNT
  aggregation instead of reads, metadata-only account listings for
  staff, unfetched fields can't leak.
- **Content privacy.** Draft shares are E2E encrypted (PIN never leaves
  devices); the mail bridge passes content through without storing it.
- **Abuse controls.** Staff rate limit (120/min/IP), Firestore field
  validation + size caps, no blind retries on sends, immutable shares.
- **Accountability.** Git history (one logical change per commit) +
  CHANGELOG + append-only `adminAuditLog` for every staff mutation.

## 10. Run it all (study-lab + demo setup)

Prerequisites: Node 20+, JDK 17+, Android Studio for mobile, one Firebase
project (web config + `google-services.json` + a service-account key kept
outside the repo).

```bash
# 1. Backend (terminal 1)
cd backend && ./gradlew bootRun            # :8080

# 2. Web app (terminal 2, repo root)
npm install && npm run dev                 # :5173, /api → :8080

# 3. Admin dashboard (terminal 3)
cd admin/web && npm install
cp .env.example .env.local                 # fill Firebase web config
npm run dev                                # :5173 of that app

# 4. First admin (one time)
cd backend
GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
  ./gradlew bootRun --args='--grant-admin=you@gazneftgroup.com'
# sign out/in once so the token picks up the claim

# 5. Android: open mobile/ in Android Studio, run on emulator
#    (debug talks to your backend via 10.0.2.2:8080)
```

**10-minute demo script.** (1) Backend up → `/healthz`. (2) Web: connect
a test mailbox, show folders + envelopes. (3) Open a message (body,
attachment, unsubscribe). (4) AI summarize + compose help. (5) Share a
draft with a PIN; redeem it as a second user. (6) Admin: 401/403/200 on
`/api/users`, disable+enable a test user, show the audit row. (7) Show CI:
backend JUnit green + the APK artifact the team installs.

## 11. Testing & CI

| Suite | Command | Covers |
|---|---|---|
| Backend JUnit 5 | `cd backend && ./gradlew test` | Startup, mail contract, admin gate 401s |
| Android unit | `cd mobile && ./gradlew testDebugUnitTest` | Room, crypto, folders, OAuth parsing, models |
| Web | `npm run build` | Type/prod-build gate (Vite + esbuild) |

CI (`.github/workflows/`, every push to `main` + PRs): `backend.yml`
(JDK 17, tests, boot jar artifact) and `android.yml` (unit tests, debug
APK artifact; `v*` tags add signed release + GitHub release). Team
testing = download `gnmail-debug-apk` from the latest green Android run.

## 12. Presentation points (slide plan, ~15 minutes + demo)

One message per slide. Rehearse the bold line until you can say it
without reading; the rest is backup if they ask.

1. **Title (30s).** "GNmail: a private, AI-assisted mail platform for
   Gazneftgroup — web, Android, staff console, one Kotlin backend."
   Say the user-facing name once: GNmail; the company: Gazneftgroup.
2. **Problem (1 min).** Mailboxes scattered across providers; free mail
   monetizes content; no company-controlled identity. **Message:** users
   need one private client, the company needs its own mail domain.
3. **Solution overview (1 min).** Unify existing mailboxes behind one UX
   today; provision native `@gnmail` addresses tomorrow — with E2E
   encryption so our servers can't read content. **Message:** client
   now, first-party service next, privacy throughout.
4. **System architecture (2 min).** Show the diagram from section 2.
   Walk the three client arrows into Firebase + the backend, then out to
   providers. **Message:** managed identity/data plane, one stateless
   backend we operate, thin clients.
5. **Web app (1 min).** Unified inbox, OAuth connect, compose + AI,
   draft sharing. **Message:** full mail power in the browser, same
   contract as mobile.
6. **Android app (1.5 min).** Offline-first: Room is truth, envelopes
   sync, bodies lazy, Outbox owns retries, push-not-poll.
   **Message:** the app works on bad networks because the network is a
   sync target, not the UI's data source.
7. **Backend (1.5 min).** One Spring Boot jar: mail proxy + admin API +
   scheduler; contract-identical Kotlin port of the Node backends.
   **Message:** stateless per request, lazy Firebase, keys never leave
   the server.
8. **Admin + data (1 min).** Claim gate, audit log, GDPR erasure,
   atomic provisioning; owner-only Firestore rules.
   **Message:** staff power is safe by construction and fully traceable.
9. **AI + privacy (1 min).** Muse Standard first, Gemini fallback;
   PIN-based AES-GCM draft sharing web↔Android compatible.
   **Message:** helpful AI with a hard rule — no training on mailbox
   data; shares even admins can't read.
10. **Live demo (7–10 min).** Follow section 10's script. Narrate each
    step before clicking; keep the Firebase console open in a tab for
    the audit row.
11. **Testing & team workflow (1 min).** JUnit suites, CI on every push,
    APK artifacts for team testing. **Message:** every claim in this
    talk is reproducible from a green build.
12. **Roadmap (1 min).** Deploy the Stalwart mail server + domain DNS;
    server-side credential vault; Redis token cache; multipart uploads;
    emulator-backed admin tests. **Message:** the architecture already
    anticipates each step — no redesign needed.
13. **Close (30s).** Restate the one-liner from slide 1, thank the
    panel, invite questions.

**Rehearsal tips.** Time yourself — cut words, never rush. Each teammate
owns the slides for their surface plus slides 2–4. Agree on who drives
the demo and who narrates. Have `/healthz`, the app, the console and CI
open before you start. If the demo gods fail, you still have the CI
artifacts and this guide's screenshots-of-record: the green builds.

## 13. Defense Q&A bank (whole project — study these)

**Why build another mail client?**
Because the product is the private platform, not the client: unified UX
today, company-controlled `@gnmail` identity with E2E encryption
tomorrow. Gmail/Outlook are supported as providers, not competitors.

**Why Firebase instead of your own database?**
Managed Auth + Firestore scale past 1M users with zero ops, give offline
caches for free, and enforce owner-only access in security rules. Our
operational surface stays one stateless jar.

**Why Kotlin on both backend and Android?**
Faculty stack and engineering sense: one language across backend and
mobile, Spring Boot's DI/scheduling/testing on the server, Compose/Room
on the client. The REST contract between them stayed identical through
the Node→Kotlin port — proof the layering is right.

**How do web and Android stay in sync?**
They share one Firebase project and one named database: accounts,
drafts, templates and tokens are Firestore docs with live listeners.
The backend never stores mailbox content, so there is nothing else to
sync.

**Walk me through a send.**
Compose → `/api/send-email` (SMTP, password or XOAUTH2 with refresh) →
`messageId` or a friendly error. If the server is unreachable the draft
is parked visibly (`queued` draft on web, Room Outbox on Android) and
retried from there — never lost, never duplicated by blind retries.

**How does the AI stay private?**
Keys live only on the backend; the client sends subject/body/instruction
and gets text back. Muse runs in Standard mode (contractually no
training on data); Contributor models are banned by policy. Fallback is
Gemini, same server-side shape.

**Prove draft sharing is end-to-end encrypted.**
Key = PBKDF2-HMAC-SHA256(PIN, salt, 150k); payload = AES-256-GCM. The
server stores salt/iv/ciphertext only; the PIN never leaves the devices;
a wrong PIN fails GCM authentication. Web (WebCrypto) and Android
(`DraftCrypto`) are byte-compatible — share across them live.

**How do you stop a rogue admin?**
They can't exist silently: every mutation needs the signed claim,
writes to the append-only audit log, and self-harm (self-revoke,
self-delete) is blocked. Disable + token revocation locks out a
compromised admin in seconds.

**What breaks if Firebase / a provider / the AI is down?**
Firebase down: admin + scheduler degrade (503 / skipped sweep), mail
proxying continues. Provider down: that account errors with its message,
others work. AI down: 502 after backoff; the web falls back to direct
Gemini in dev. No single failure takes the whole product down.

**How does this scale to a million users?**
Managed core (Auth/Firestore), stateless replicas, offline-first
clients, envelope-only lists, lazy bodies, push-not-poll, cursor
pagination everywhere, throttled refresh with jittered backoff. The
full argument is in ARCHITECTURE.md — quote it.

**What did YOU personally build?**
(Each teammate answers for their surface using sections 3–6 + the git
log: name the files, the hardest bug, and one decision you'd defend.)

## 14. Study checklist + glossary

**Checklist (everyone).** Can you draw the diagram from memory? Trace a
send, a share, a provision, and an offboard aloud? State the scale
argument in 60 seconds? Run the demo solo? Answer "why Firebase / why
Kotlin / why one service"? If yes to all five, you're ready.

**Glossary.** IMAP/SMTP (receive/send mail, bridged per request);
XOAUTH2 (OAuth tokens for mail login); Muse Standard (no training on
data); custom claims (signed `admin: true` in the token); cursor
pagination (O(page), never offsets); RemoteMediator (Paging 3 network↔
Room bridge); Hilt (Android DI); Room (SQLite truth on device); GCM
(authenticated encryption — wrong PIN fails closed); PBKDF2 (PIN→key
stretching, 150k rounds); R8 (Android minifier); bootJar (the runnable
backend artifact).
