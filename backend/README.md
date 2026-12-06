# GNmail backend (Kotlin + Spring Boot)

One service that hosts everything the old Node backends did:

| Old (deleted) | New (here) |
|---|---|
| `server.js` — mail proxy for local dev | `mail/` package, same `/api/*` routes |
| `netlify/functions/api.js` — mail proxy in prod | same routes, served from the jar |
| `admin/api/` — staff API (Express) | `admin/` package, same routes |
| `netlify/functions/scheduled-send.js` | `scheduled/` package (`@Scheduled`) |
| `admin/api/scripts/grant-admin.js` | `--grant-admin=` app argument |

All REST paths, request/response JSON and status codes are unchanged, so the
React web app, the React admin dashboard and the Android app work without
logic changes — they only needed their base URLs repointed.

## Prerequisites

- JDK 17+ (`java -version`). Gradle is not needed: use the wrapper (`gradlew`).
- The Firebase web config for the frontends (unchanged, see root `.env.example`).
- For admin routes: a Firebase service-account key (see below).

## Quick start

```bash
cd backend
./gradlew bootRun            # serves :8080 (override with SERVER_PORT=...)
```

In a second terminal, run the web app (root of the repo):

```bash
npm install
npm run dev                  # vite on :5173, /api proxied to :8080
```

Open http://localhost:5173. Mail accounts (Gmail/Outlook/custom IMAP) work
immediately; AI assist needs `MODEL_API_KEY` or `GEMINI_API_KEY`; admin
routes need Firebase credentials (see below).

Admin dashboard:

```bash
cd admin/web
npm install
cp .env.example .env.local   # fill in the Firebase web config
npm run dev                  # :5173 of that app, /api proxied to :8080
```

Android (emulator talks to your PC through `10.0.2.2`, already the default):

```bash
cd mobile
./gradlew assembleDebug      # or open mobile/ in Android Studio
```

## Configuration (environment variables)

| Variable | Used by | Meaning |
|---|---|---|
| `APP_URL` | OAuth | Public URL of THIS backend, used to build OAuth redirect URIs. Local dev: `http://localhost:5173`. |
| `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | OAuth, IMAP/SMTP | Google Cloud OAuth app. Without them `/api/auth/status` reports `google: false` and Google connect hides. |
| `MICROSOFT_CLIENT_ID` / `MICROSOFT_CLIENT_SECRET` | OAuth, IMAP/SMTP | Entra (Azure AD) app. Same idea for `microsoft: false`. |
| `MODEL_API_KEY` | AI | Meta Model API key — primary AI provider. |
| `MUSE_MODEL` | AI | Muse model (default `muse-spark-1.3`). Standard mode only. |
| `GEMINI_API_KEY` | AI | Fallback provider when `MODEL_API_KEY` is unset. |
| `SERVER_PORT` | runtime | HTTP port (default `8080`). |
| `FIREBASE_SERVICE_ACCOUNT_JSON` | everything except `/healthz` | Whole service-account JSON on one line. Preferred on hosts without file mounts. |
| `GOOGLE_APPLICATION_CREDENTIALS` | admin, scheduler | Path to a service-account file. Alternative to the JSON above. |
| `FIRESTORE_DATABASE_ID` | admin, scheduler | Named Firestore database (default matches `firebase-applet-config.json`). |
| `CREDENTIALS_ENCRYPTION_KEY` | credential vault | **Required to add mailboxes.** Base64 of 32 random bytes (`openssl rand -base64 32`). Encrypts every stored password and OAuth token (AES-256-GCM). Back it up: losing it forces every user to reconnect. |
| `WEB_ORIGINS` | CORS, OAuth popup | Comma-separated web app origins (default `http://localhost:5173`). The OAuth popup posts only to the origin that started the flow. |
| `ALLOW_PRIVATE_MAIL_HOSTS` | SSRF guard | `true` lets accounts use mail servers on private/loopback addresses (local dev, self-hosted). Default `false`. |
| `ADMIN_WEB_ORIGINS` | CORS | Comma-separated dashboard origins (default `http://localhost:5173`). |
| `WEB_ORIGINS` | CORS | Comma-separated web-app origins for the mail API (default `http://localhost:5173`). |
| `MAILSERVER_ADMIN_URL` / `MAILSERVER_ADMIN_TOKEN` | provisioning | Our Stalwart mail server's management API. |
| `GNMAIL_DOMAIN` | provisioning | Native address domain (default `gnmail.app`). |
| `GNMAIL_IMAP_HOST/PORT`, `GNMAIL_SMTP_HOST/PORT` | provisioning | Endpoints written into provisioned account docs. |

Without Firebase credentials the backend still boots: the mail proxy and
`/healthz` work, admin routes answer `503` with a clear message, and the
scheduler logs a warning and skips.

## Endpoints

Access is enforced by `config/AuthInterceptor.kt` on the resolved controller
method (not the URL), default-deny. Every route below says what it needs.

**Public** (no token):
- `GET /healthz` → `{ok}`
- `GET /api/auth/status` → `{google, microsoft}` capability booleans
- `GET /api/auth/{google|microsoft}/callback?code&state` → HTML. Requires a valid
  server-issued `state`; parks the tokens encrypted and reports only a
  single-use claim code (web popup `postMessage` to the exact web origin, or
  the `gnmail://oauth/callback?status=ok&code=…` deep link).

**Signed-in user** (`Authorization: Bearer <Firebase ID token>`):
- `GET /api/auth/{google|microsoft}/url?platform=web|android` → `{url}` (mints a state bound to the caller)
- `POST /api/auth/complete {code}` → `{success, accountId, email}` (only the user who started the flow can redeem)
- `POST /api/accounts {email, label, provider, imapHost, imapPort, smtpHost, smtpPort, password, color}` → `{success, accountId}` (tests IMAP + SMTP first; stores the password encrypted)
- `DELETE /api/accounts/{accountId}` → `{success}` (destroys stored credentials too)
- `POST /api/test-connection {config, type}` → `{success}` (10/min per user)
- `POST /api/send-email {accountId, idempotencyKey?, mailOptions}` → `{success, messageId}` or `{success, duplicate:true}`; `409` if a previous attempt with that key may have sent
- `POST /api/fetch-emails {accountId, folder, limit}` → `{success, messages[]}` (envelope-only, newest first)
- `POST /api/list-folders {accountId}` → `{success, folders[]}`
- `POST /api/fetch-message-body {accountId, uid, folder}` → `{success, snippet, body, unsubscribe, attachments[]}`
- `POST /api/update-flags {accountId, uid, folder, flags, action}` → `{success}`
- `POST /api/ai/assist {task, subject, body, instruction}` → `{success, text}` (30/min per user)

Clients never send hosts, passwords or tokens: the server loads them from the
credential vault after checking the account belongs to the caller. Unknown or
foreign `accountId` → `404`. Mail hosts must resolve to public addresses and
use mail ports (`MailHostGuard`).

**Staff** (token with the `admin: true` claim):
- `GET /api/users?limit&pageToken`, `GET /api/users/lookup?email=`, `GET /api/users/:uid`
- `POST /api/users/:uid/disable|enable`, `POST /api/users/:uid/admin`, `DELETE /api/users/:uid`
- `GET /api/metrics`
- `POST /api/provision/gnmail`, `DELETE /api/provision/gnmail/:handle`

## Project layout

```
backend/
  build.gradle.kts            Spring Boot 3 + Kotlin, deps (web, validation,
                              firebase-admin, angus-mail, JUnit)
  src/main/kotlin/.../backend/
    BackendApplication.kt     entry point, @EnableScheduling
    config/
      AppConfig.kt            env-var mapping (mirrors old process.env reads)
      FirebaseProvider.kt     lazy FirebaseApp/Auth/Firestore (named database)
      AdminAuthFilter.kt      ID-token + admin-claim gate for staff routes
      AdminRateLimitFilter.kt 120/min/IP fixed window for staff routes
      WebConfig.kt            CORS for the dashboard origins
      GlobalExceptionHandler.kt JSON errors, no stack leaks
    mail/
      MailController.kt       all /api mail + OAuth routes
      MailService.kt          IMAP/SMTP via Jakarta Mail, XOAUTH2, MIME parsing
      OAuthService.kt         Google/Microsoft authorize/exchange/refresh
      AiService.kt            Muse-first, Gemini-fallback assistant
      MailDtos.kt             request shapes (field names = client contract)
    admin/
      UsersController.kt      user CRUD, disable/enable, roles, erasure
      MetricsController.kt    dashboard headline numbers
      ProvisionController.kt  native @gnmail mailbox provisioning
      HealthController.kt     /healthz
      AuditService.kt         append-only audit writer
      MailServerClient.kt     Stalwart management API client
      GrantAdminRunner.kt     --grant-admin= bootstrap (runs, then exits)
    scheduled/
      ScheduledSendService.kt every-15-min due-draft sweeper (in-process send)
  src/test/...                JUnit 5: startup smoke, mail contract, admin gate
```

## Tests (JUnit 5)

```bash
./gradlew test               # unit suite, no credentials or network needed
```

Covered: context startup, `/api/auth/status` shape, AI-task validation and
501-without-keys, send/fetch required-field 400s, `/healthz`, and 401s on
all three protected trees without a token. HTML reports land in
`build/reports/tests/`.

## Migrating existing accounts

Accounts created before the credential vault kept plaintext `password` /
`accessToken` / `refreshToken` fields on the account document. They are moved
into the vault automatically the first time each account is used. To close
the exposure window at once, run after deploying with
`CREDENTIALS_ENCRYPTION_KEY` set:

```bash
java -jar build/libs/*.jar --migrate-credentials
```

Also deploy `firestore.rules` and `firestore.indexes.json` (`firebase deploy
--only firestore:rules,firestore:indexes`). The scheduler's due-draft query
needs the composite index. Optionally add a Firestore TTL policy on the
`expireAt` field of the `sendKeys` collection group (7-day idempotency keys).

## First admin

```bash
GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
  ./gradlew bootRun --args='--grant-admin=you@gazneftgroup.com'
# or: java -jar build/libs/*.jar --grant-admin=you@gazneftgroup.com
```

The new admin signs out/in once so their token picks up the claim.

## Scheduled sends

`ScheduledSendService` runs every 15 minutes (UTC): it sweeps the
`drafts` collection group for `status == "scheduled"` past due (max 50
scanned, 20 sent per run), sends each through `MailService` in-process,
deletes successes, and parks failures back as `status: "queued"` with the
reason. No HTTP hop, same outcome as the old function.

## Deploy

Fastest path is the Render Blueprint at the repo root (`render.yaml`):
Render Dashboard → New → Blueprint → select this repo → Apply, fill in the
two Google OAuth values when prompted, and the backend goes live at
`https://gnmail-backend.onrender.com` (visit `/healthz` before a demo to
wake it — free-tier services sleep when idle).

Any jar host works (Railway, Render, Fly.io, Cloud Run):

```bash
./gradlew bootJar              # -> build/libs/gnmail-backend-1.0.0.jar
java -jar build/libs/*.jar     # honors SERVER_PORT
```

or `docker build -t gnmail-backend backend/` (multi-stage, port 8080).
Then set on the FRONTEND hosts: `VITE_API_BASE_URL` (main site),
`VITE_ADMIN_API_URL` (dashboard) and pass `-PAPI_BASE_URL=` (Android
release) to the backend's public URL; set the backend's `APP_URL` to the
same URL and register
`<APP_URL>/api/auth/google/callback` (+ microsoft) in the OAuth consoles.

## Troubleshooting

- `503` on admin routes: set `FIREBASE_SERVICE_ACCOUNT_JSON` or
  `GOOGLE_APPLICATION_CREDENTIALS`.
- OAuth "redirect_uri_mismatch": `APP_URL` must exactly match the URI
  registered in the Google/Microsoft console (scheme + host + path).
- "Your email connection has expired…": the mailbox OAuth grant was
  revoked — remove and re-add the account in Settings (by design, the
  server never retries with a dead grant).
- Dashboard CORS errors in prod: add its origin to `ADMIN_WEB_ORIGINS`.
