# Changelog

One entry per shipped change a teammate would need to know about. Newest first.
Group by surface: **web**, **android**, **admin**, **infra**, **docs**.

## 2026-12-07 — security remediation (deploy backend, rules, web and Android together)

- **infra**: Every mail, AI and account route now requires a Firebase ID
  token. Access is decided by `AuthInterceptor` on the resolved controller
  method (default deny), replacing the URL-prefix filter that encoded paths
  (`/api/%75sers`) could slip past. Revocation is checked for all users.
- **infra**: Mailbox credentials moved server-side. Clients send only an
  `accountId`; the backend checks ownership and loads settings + secrets from
  an AES-256-GCM vault (`users/{uid}/accounts/{id}/private/credentials`,
  closed to clients). New `POST /api/accounts` (tests IMAP+SMTP, then stores
  encrypted) and `DELETE /api/accounts/{id}`. Legacy plaintext fields migrate
  on first use or via `--migrate-credentials`. Needs `CREDENTIALS_ENCRYPTION_KEY`.
- **infra**: OAuth rebuilt: server-issued single-use `state` bound to the
  user; the callback parks tokens encrypted and returns a claim code that only
  the same signed-in user can redeem (`POST /api/auth/complete`). No tokens
  reach a browser or app; the popup posts to the exact web origin, never `'*'`.
- **infra**: SSRF guard on mail hosts (public addresses, mail ports only);
  STARTTLS required and certificate host checked; no silent INBOX fallback;
  From is always the account's own address; per-user limits on AI (30/min)
  and connection tests (10/min); `send-email` idempotency keys.
- **infra**: Scheduler claims each draft in a transaction before sending
  (no double sends across replicas), queries due drafts by time (no
  starvation), and parks interrupted sends instead of resending. Needs the
  composite index in `firestore.indexes.json`.
- **infra**: Firestore rules: clients can no longer create accounts or write
  secrets; `private/` and backend collections closed; `fcmTokens` allowed;
  drafts can't be set to `sending`; `sharedDrafts` can't be listed.
- **infra**: `render.yaml` lists every required secret and no longer forces
  the `(default)` database; stale `public/_redirects` proxy removed.
- **admin**: User erasure also removes shared drafts, OAuth leftovers and
  native mailboxes; deprovision destroys stored credentials; audit IPs are
  the real client (`forward-headers-strategy`).
- **web**: All API calls go through `apiFetch` (ID token + `accountId`).
  Removed the browser Gemini fallback and the `GEMINI_API_KEY` `define` (key
  no longer in the bundle). AI runs only on tap: no background priority
  scan, no automatic smart replies (new "Suggest replies" button). Fixed
  mark-as-read sending a non-numeric UID. Draft sharing uses the named
  database. Accounts listener unsubscribes on sign-out.
- **android**: API contract moved to `accountId`; accounts added/removed via
  the backend; OAuth deep link carries a claim code redeemed by the app.
  Outbox: one sender at a time (mutex), per-message idempotency key (Room
  v3→v4 migration), auto-retry capped at 10. Push: token registered after
  sign-in in the named database and removed on sign-out; notification
  permission requested on Android 13+. Backup and device-transfer exclusions
  (`dataExtractionRules`).

## 2026-12-04

- **infra**: Backend ported from Node/Express to Kotlin + Spring Boot
  (`backend/`, one jar): mail proxy, admin API and 15-minute scheduler, with
  identical REST paths, JSON shapes and status codes. Deleted `server.js`,
  `netlify/functions/` and `admin/api/`. New CI workflow `backend.yml`
  (JUnit suite + boot jar artifact).
- **infra**: JUnit 5 suite for the backend (startup smoke, mail contract,
  admin-gate 401s); run with `cd backend && ./gradlew test`.
- **web**: API calls go through `src/lib/apiBase.js` (`VITE_API_BASE_URL`
  in production, same-origin via the vite `/api → :8080` proxy in dev).
  `npm run dev` is now frontend-only; backend-only npm deps removed.
- **android**: Default `API_BASE_URL` is now the emulator loopback to the
  local backend (`http://10.0.2.2:8080`); release builds must pass
  `-PAPI_BASE_URL=` with the real backend URL.
- **admin**: Dashboard API served by the backend (`/api/users|metrics|
  provision` on :8080); bootstrap via `--grant-admin=` (see
  `backend/README.md`). `VITE_ADMIN_API_URL` is now the backend's base URL.
- **docs**: New [Kotlin backend guide](docs/KOTLIN_BACKEND_GUIDE.md)
  (architecture tour, demo script, examiner Q&A bank) and
  [backend/README.md](backend/README.md) (setup, endpoints, deploy).

## 2026-11-17

- **infra**: New proxy endpoint `POST /api/list-folders` (dev server and
  Netlify function) returning each account's real IMAP folder list with
  special-use flags; `\Noselect` containers are filtered server-side.
- **web**: Gmail-style sidebar — Inbox, Outbox, Sent, Drafts, Snoozed on top,
  Trash/Spam plus the account's loaded folders under "More". One shared
  folder→IMAP resolver (`src/lib/mailFolders.ts`) replaces three copies.
- **web**: Outbox for failed sends — compose marks the draft `queued` with
  the error instead of stranding it; the Outbox lists queued drafts with
  Send-now retry and badge count.
- **android**: Gmail-style navigation drawer (Inbox, Outbox, Sent, Drafts,
  More → Trash, Spam, loaded folders) with unread/queued badges, replacing
  the folder tabs. `MailFolder` is now a sealed hierarchy with `Custom`
  paths; classification is unit tested.
- **android**: Outbox queue in Room (new table, real v1→v2 migration) —
  offline sends queue visibly, retry from the Outbox or automatically via
  the sync worker. Non-network failures still surface inline, never queued.
- **infra**: Fixed a duplicate `BuildConfig` import that broke Android
  compilation; root `tsc` gate now scopes to web+proxy (admin packages
  gate themselves).

## 2026-11-10

- **android**: Firestore now opens the web app's named database
  (`FIRESTORE_DATABASE_ID`, default matches `firebase-applet-config.json`) so
  the app sees the same accounts as the web login. A build still carrying the
  placeholder `google-services.json` now shows a setup message on sign-in
  instead of a cryptic auth error (`FirebaseSetup.isPlaceholderProject`, unit
  tested). `EmailAccount.provider` recognises `gnmail`.
- **admin**: Admin API opens the web app's named Firestore database
  (`FIRESTORE_DATABASE_ID`); it previously read the empty default database,
  so user detail, usage counts and the audit log never matched web data.
- **web**: `EmailAccount.provider` now includes `gnmail`, and Firestore rules
  accept `gnmail` accounts (provisioned mailboxes are first-class).
- **android**: Premium UI pass — shared motion language (`GazneftMotion`) with
  push/fade screen transitions, sender avatars with stable palette colours,
  shimmer skeletons for inbox/body loading, animated list reordering, unread
  badge moved onto the avatar (text no longer shifts on read), animated
  sign-in entrance, send-button state crossfade, and the sign-in glow redrawn
  as a GPU-cheap radial gradient instead of a 120dp blur.
- **web**: Draft-sharing UI wired to the existing E2E crypto — PIN-protected
  share popover in compose (8-char code, copy, revoke) and shared-draft
  import in the drafts folder (code + PIN, opens in compose). Text only,
  7-day TTL, GNmail users only.

## 2026-10-08

- **android**: Google sign-in / sign-up button on the auth screen (Credential
  Manager + Firebase). Shared `app/debug.keystore` committed so CI and local
  builds share one SHA-1; register it in Firebase and refresh
  `google-services.json` (steps in `mobile/README.md`).
- **android**: Sign-in now reports the real cause (wrong password, account
  exists, weak password, offline, rate limited) instead of the inbox offline
  message. A failed profile-document write no longer fails the sign-in.
- **web**: Landing page rebranded to GNmail, Android section added, dead
  "View Demo"/Pricing/Terms links removed, stock photo replaced by a brand
  gradient (no external download), duplicate `id="ai"` fixed, nav usable on
  phones.
- **web**: Dashboard responsive on phones: sidebar is an overlay under 1024px
  and closes after a tap, header and reading-pane toolbar wrap, row actions
  visible on touch screens.
- **android**: Full UI pass to match the website's design language. New theme
  (brand palette, Anton display font, shapes), vector logo drawn from the web
  `Logo.tsx` paths, website-style auth card, inbox rows with the blue unread
  marker and two-line snippets, reading pane with tonal Reply, discard
  confirmation on Compose. Added `MailFormat` helpers with unit tests.
- **android**: `DraftCrypto` now uses `java.util.Base64` (same output as the Android class, unit-testable on the JVM).
- **android**: Debug build now targets the live Netlify proxy (`https://gazneftgroup.netlify.app`) instead of a local server.
- **android**: Launcher icon and Android 12+ splash use the brand gradient tile.
- **android**: Removed the machine-specific `org.gradle.java.home` from the
  project `gradle.properties` so CI builds; set `JAVA_HOME` locally or put the
  path in `~/.gradle/gradle.properties`.
- **infra**: GitHub Actions workflow `android.yml` runs unit tests and builds a
  debug APK on every push/PR touching `mobile/`; tags `v*` produce a signed
  release APK + AAB when signing secrets are set.
- **infra**: `.gitignore` now excludes Android build output, `local.properties`,
  keystores and APK/AAB files.
- **admin**: Admin API (Express + firebase-admin) with `requireAdmin` claim
  middleware, user management, metrics and provisioning routes, and an
  append-only `adminAuditLog`. Admin dashboard (React) with login, users list
  and user detail pages.
- **web**: PIN-protected shared drafts (`secureDraftShare.ts`, AES-256-GCM with
  PBKDF2); Firestore rules for the `sharedDrafts` collection.
- **docs**: Top-level README rewritten for the team; `ARCHITECTURE.md` added.
