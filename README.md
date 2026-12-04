# GNmail (Gazneftgroup Mail)

GNmail is Gazneftgroup's private mail platform. Today it unifies a user's
existing mailboxes (Gmail, Outlook, custom IMAP) behind one encrypted, AI-assisted
client. The goal is for GNmail to become a **first-party mail service**: users get
a private `@gnmail` address on infrastructure the company controls, as an
alternative to Gmail, with end-to-end encryption so that Gazneftgroup servers
cannot read user content.

> New here? Read this file, then [ARCHITECTURE.md](ARCHITECTURE.md) and
> [the Kotlin backend guide](docs/KOTLIN_BACKEND_GUIDE.md). Each
> sub-project has its own README with run instructions.

## What we are building

| Surface | Audience | Code | Status |
| --- | --- | --- | --- |
| **Web app** | End users | [`src/`](src/) (React + Vite) | Live |
| **Backend** | All clients | [`backend/`](backend/) (Kotlin + Spring Boot: mail proxy, admin API, scheduler) | Live, CI builds + tests the jar |
| **Android app** | End users | [`mobile/`](mobile/) (Kotlin, Jetpack Compose) | In development, CI builds APKs |
| **Admin website** | Gazneftgroup staff only | [`admin/web`](admin/web/) (React dashboard, API served by the backend) | In development |

Standing product rules (do not regress these):

1. GNmail-native accounts are private and encrypted. Prefer designs where the
   server never sees plaintext.
2. Drafts can be shared between GNmail users only, protected by a PIN. The
   crypto is identical on web ([`src/lib/secureDraftShare.ts`](src/lib/secureDraftShare.ts))
   and Android (`core/crypto/DraftCrypto.kt`).
3. Provider `gnmail` accounts are first-class next to `gmail`, `outlook`, `custom`.
4. User-facing name is **GNmail**. The company name is Gazneftgroup.
5. Failed sends are never lost and never blind-retried: a send that cannot
   reach the server queues visibly in the Outbox (Room on Android, a
   `queued` Firestore draft on web) with explicit retry.

## How the pieces fit

```
End users                                   Staff
┌───────────┐  ┌─────────────┐              ┌─────────────┐
│  Web app  │  │ Android app │              │ Admin web   │
└─────┬─────┘  └──────┬──────┘              └──────┬──────┘
      │ Firebase Auth │                            │ Firebase Auth + admin claim
      ▼               ▼                            ▼
   Firestore  (users/{uid}/…  accounts, drafts, templates, FCM tokens)
      │               │                     Backend writes adminAuditLog
      ▼               ▼                     (only holder of a service account)
   Spring Boot backend (Kotlin: mail proxy + admin API + scheduler)
      ▼
   Gmail / Outlook / custom IMAP / future GNmail mail server
```

The user clients never talk to a privileged backend. Everything staff can do
goes through the Admin API, which requires the `admin: true` custom claim and
writes every mutation to an append-only audit log. Details and the scaling
rationale are in [ARCHITECTURE.md](ARCHITECTURE.md).

All three surfaces share one Firebase project and one Firestore database —
a named database, see `firestoreDatabaseId` in
[`firebase-applet-config.json`](firebase-applet-config.json), not `(default)`.
The Android `google-services.json` must be downloaded from that same project
(steps in [`mobile/README.md`](mobile/README.md)), and the admin API opens
the same database via `FIRESTORE_DATABASE_ID`. If sign-in works on web but
the app shows no accounts, the Firebase wiring has drifted — start there.

## Running things

| Task | Command |
| --- | --- |
| Web app | `npm install && npm run dev` (vite on :5173, `/api` proxied to the backend) |
| Backend | `cd backend && ./gradlew bootRun` (serves :8080; see [backend/README.md](backend/README.md)) |
| Android app | Open `mobile/` in Android Studio, or `cd mobile && ./gradlew assembleDebug` |
| Admin dashboard | See [admin/README.md](admin/README.md) (API served by the backend; bootstrap the first admin with `--grant-admin=`) |

The Android debug build points at `http://10.0.2.2:8080` (the emulator's
loopback to the backend on your machine). Release builds must pass the real
backend URL with `-PAPI_BASE_URL=`; see the `TODO(hosting)` in
[`mobile/app/build.gradle.kts`](mobile/app/build.gradle.kts).

## Design language

The website is the reference. The Android app copies its tokens rather than
inventing new ones:

- Colours: blue `#2563EB` to cyan `#0891B2` brand gradient on the slate neutral
  scale (Tailwind slate 50 to 950). Dark mode is slate-950 / slate-900.
- Type: **Anton** (uppercase) for display text and the wordmark, system sans for
  body. Android bundles Anton in `mobile/app/src/main/res/font`.
- Components: the auth card, the unread blue dot with glow, blue bold dates on
  unread rows, tonal blue action buttons, hairline `slate-200` dividers.

On Android these live in `mobile/app/src/main/java/com/gazneftgroup/mail/ui/theme`
and `ui/components`. Change the web first, then mirror.

## Audit trail

Every change to the platform must be traceable. Three places to look:

1. **Git history.** One logical change per commit, scoped prefix in the subject
   (`feat(mobile): …`, `fix(admin): …`, `feat(imap): …`). CI runs on every push
   to `main` and every pull request ([backend](.github/workflows/backend.yml)
   jar + JUnit suite, [Android](.github/workflows/android.yml) APK).
2. **[CHANGELOG.md](CHANGELOG.md).** Human-readable summary per date, grouped by
   surface. Add a line when you ship something a teammate would need to know.
3. **Admin audit log.** Every staff action taken through the Admin API is
   written to the `adminAuditLog` Firestore collection with who, what, when and
   the target user. It is append-only by security rules; the dashboard reads it.

Secrets never go in git. `google-services.json` is committed deliberately
(Firebase web/Android config is public by design and locked down by security
rules). Service-account keys, signing keystores and `.env*` files are ignored and
must be provided through environment variables or GitHub secrets.

## Hosting

Static frontends deploy to Netlify/Cloudflare Pages; the Kotlin backend runs
as a jar on Railway, Render, Fly.io or Cloud Run (see
[backend/README.md](backend/README.md)). No domain is owned yet, so do not
hard-code one. When the domain exists: set the backend's `APP_URL` plus the
OAuth redirect URIs, and point the clients at it (`VITE_API_BASE_URL`,
`VITE_ADMIN_API_URL`, release `API_BASE_URL`).
