# GNmail Admin

Two services:

- `api/` — privileged backend (Express + firebase-admin). The ONLY component
  with service-account access. Every route requires a Firebase ID token
  carrying the `admin: true` custom claim; every mutation is written to an
  append-only `adminAuditLog` collection.
- `web/` — the dashboard (React + Vite + Tailwind). Signs in with Firebase
  Auth against the same project as GNmail, then calls the API with the
  admin's ID token.

## First-time setup

1. Create a service-account key in the Firebase console
   (Project settings → Service accounts) and save it OUTSIDE the repo.
2. Bootstrap the first admin:

   ```bash
   cd admin/api
   npm install
   GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
     npm run grant-admin -- you@gazneftgroup.com
   ```

3. Run the API: `npm run dev` (port 4000; same credentials env var).
   The API opens the web app's named Firestore database automatically
   (default matches `firestoreDatabaseId` in `firebase-applet-config.json`);
   override with `FIRESTORE_DATABASE_ID` only if the project moves.
4. Run the web app:

   ```bash
   cd admin/web
   npm install
   cp .env.example .env.local   # fill in the Firebase web config
   npm run dev                  # port 5173, /api proxied to :4000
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

The dashboard and API talk to the SAME Firebase project and named
Firestore database as the main site and the Android app, so everything
shows live data. Custom claims are project-wide: granting admin once
(step 2 of the setup above, run from your own machine) covers production
too — the admin just signs out/in once afterwards.

1. **API → Netlify Functions, same site as the main app.** Nothing to
   deploy separately: `netlify/functions/admin.js` ships with the main
   site and serves the API at `https://<site>/admin-api/…`. Set two site
   env vars on the main Netlify site, then redeploy:
   - `FIREBASE_SERVICE_ACCOUNT_JSON` = the whole service-account JSON
     on one line;
   - `ADMIN_WEB_ORIGINS` = the dashboard origin from step 2 (update
     this after the dashboard URL is known).
   - `FIRESTORE_DATABASE_ID` only if the project moved (the default
     already matches the web app's named database).
   Notes: the first request after idle takes a few seconds (cold start);
   the default 10s function timeout is fine for admin-scale data. (Any
   Node host also works — Render/Railway/Cloud Run with root
   `admin/api`, `npm start` — but needs no code changes.)
2. **Dashboard → Netlify** (same repo, separate site from the main site).
   New site, base directory `admin/web` (build `npm run build`, publish
   `dist` per `admin/web/netlify.toml`). Env vars: the four
   `VITE_FIREBASE_*` values (same project as GNmail),
   `VITE_ADMIN_API_URL` = `https://<main-site>/admin-api` (no trailing
   slash), `VITE_GNMAIL_URL` = the main site (defaults to
   `https://gazneftgroup.netlify.app`).
3. **Link the main site back**: set `VITE_ADMIN_URL` on the main site to
   the dashboard URL. Signed-in users whose token carries the admin
   claim then get an "Admin Console" link in the sidebar.

Keep the dashboard on a non-guessable URL and behind your team's SSO/VPN
if available — the claim check is the security boundary, but reducing
exposure is free. The admin URL is deliberately NOT linked from the
public landing page, only inside the signed-in app for admins.
