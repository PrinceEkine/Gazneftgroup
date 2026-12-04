# GNmail Admin

Two pieces:

- Backend (`../backend/`, Kotlin + Spring Boot) — the privileged API. The
  ONLY component with service-account access. Every staff route requires a
  Firebase ID token carrying the `admin: true` custom claim; every mutation
  is written to an append-only `adminAuditLog` collection.
- `web/` — the dashboard (React + Vite + Tailwind). Signs in with Firebase
  Auth against the same project as GNmail, then calls the API with the
  admin's ID token.

## First-time setup

1. Create a service-account key in the Firebase console
   (Project settings → Service accounts) and save it OUTSIDE the repo.
2. Bootstrap the first admin:

   ```bash
   cd backend
   GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
     ./gradlew bootRun --args='--grant-admin=you@gazneftgroup.com'
   ```

3. Run the backend: `./gradlew bootRun` (port 8080; same credentials env
   var, or `FIREBASE_SERVICE_ACCOUNT_JSON` for the inline JSON). The API
   opens the web app's named Firestore database automatically (default
   matches `firestoreDatabaseId` in `firebase-applet-config.json`);
   override with `FIRESTORE_DATABASE_ID` only if the project moves.
4. Run the dashboard:

   ```bash
   cd admin/web
   npm install
   cp .env.example .env.local   # fill in the Firebase web config
   npm run dev                  # port 5173, /api proxied to :8080
   ```

The granted admin must sign out/in once so their token picks up the claim.

## Capabilities

- Browse all users (cursor-paginated — constant cost at any user count)
- Exact-email lookup
- Per-user detail: profile, linked mail accounts (metadata only, never
  credentials), cached message / template / draft counts via Firestore
  COUNT aggregation
- Disable / enable users (disable also revokes refresh tokens — live
  sessions die within seconds)
- Grant / revoke admin role (self-revocation and self-deletion are blocked)
- Full user deletion: auth record + recursive Firestore subtree (GDPR erasure)
- Dashboard: total users, recent admin actions (from the audit log)

## Deployment (production, real data)

The dashboard and backend talk to the SAME Firebase project and named
Firestore database as the main site and the Android app, so everything
shows live data. Custom claims are project-wide: granting admin once
(step 2 of the setup above, run from your own machine) covers production
too — the admin just signs out/in once afterwards.

1. **Backend → any jar host** (Railway, Render, Fly.io, Cloud Run).
   `./gradlew bootJar`, run the jar (honors `SERVER_PORT`), set
   `FIREBASE_SERVICE_ACCOUNT_JSON`, `ADMIN_WEB_ORIGINS` (the dashboard
   origin from step 2) and `APP_URL` (the backend's own public URL, for
   OAuth callbacks). `FIRESTORE_DATABASE_ID` only if the project moved.
2. **Dashboard → Netlify** (same repo, separate site from the main site).
   New site, base directory `admin/web` (build `npm run build`, publish
   `dist` per `admin/web/netlify.toml`). Env vars: the
   `VITE_FIREBASE_*` values (same project as GNmail),
   `VITE_ADMIN_API_URL` = the backend's public URL (no trailing slash),
   `VITE_GNMAIL_URL` = the main site.
3. **Link the main site back**: set `VITE_ADMIN_URL` on the main site to
   the dashboard URL. Signed-in users whose token carries the admin
   claim then get an "Admin Console" link in the sidebar.

Keep the dashboard on a non-guessable URL and behind your team's SSO/VPN
if available — the claim check is the security boundary, but reducing
exposure is free. The admin URL is deliberately NOT linked from the
public landing page, only inside the signed-in app for admins.
