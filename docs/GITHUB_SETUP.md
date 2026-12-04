# GitHub setup — secrets, CI, and releases

Everything the repository needs on github.com, in checklist order. The mobile
CI workflow lives at `.github/workflows/android.yml`.

## 1. Secrets (Settings → Secrets and variables → Actions)

| Secret | What it is | Where to get it | Required? |
|---|---|---|---|
| `GOOGLE_SERVICES_JSON_B64` | Your `google-services.json`, base64-encoded | Firebase console → Project settings → download it, then `base64 -w0 app/google-services.json` (Linux) or `certutil -encode` (Windows) | Only if CI must use a *different* Firebase project than the committed file. Otherwise skip it — the committed file is used. |
| `ANDROID_KEYSTORE_B64` | Release keystore, base64-encoded | `keytool -genkeypair …` once (see `mobile/README.md`), then base64 the `.jks` file | For signed releases. Without it, tag builds still succeed but produce **unsigned** APK/AAB. |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password | Chosen at `keytool` time | With the keystore |
| `ANDROID_KEY_ALIAS` | Key alias (e.g. `gnmail`) | Chosen at `keytool` time | With the keystore |
| `ANDROID_KEY_PASSWORD` | Key password | Chosen at `keytool` time | With the keystore |

Backend env vars (`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`,
`MICROSOFT_CLIENT_ID`, `MICROSOFT_CLIENT_SECRET`, `GEMINI_API_KEY`,
`APP_URL`) live on the hosting provider (Netlify dashboard → Site settings →
Environment variables), **not** in GitHub — see `.env.example`. The Android
app needs none of these at build time.

## 2. What CI does automatically

- **Every push / PR touching `mobile/`**: runs unit tests
  (`testDebugUnitTest`) and builds a debug APK, kept as an artifact for
  14 days (`gnmail-debug-apk`).
- **Every tag `v*`** (e.g. `v1.2.3`): after the checks above, builds a
  **signed release APK + AAB** (if the keystore secrets exist), versions it
  from the tag (`v1.2.3` → version `1.2.3`), and attaches both files to the
  GitHub Release with auto-generated notes.

## 3. Cutting a release (the 60-second version)

```bash
git tag v1.2.3
git push origin v1.2.3
# → Actions → Android → release job → files appear on the GitHub Release page
```

Upload the **`.aab`** to the Play Console (new apps must use App Bundles);
the **`.apk`** is for direct installs / testers.

## 4. First-time release checklist (do once)

- [ ] Generate the release keystore and store it + its passwords somewhere
      safe (password manager). Losing it = you can never update the Play
      listing again.
- [ ] Add the four `ANDROID_KEYSTORE_*` secrets above.
- [ ] Add the release keystore's SHA-1 (and SHA-256) as fingerprints in the
      Firebase console (Project settings → Android app → Add fingerprint),
      then re-download `google-services.json` into `mobile/app/` and commit
      it — otherwise Google sign-in fails on release builds.
- [ ] Google Cloud console → OAuth consent screen: move from **Testing** to
      **Production** (stops the 7-day token expiry), add the production
      redirect URIs.
- [ ] Microsoft Entra (Azure) → app registration: confirm the production
      redirect URI `https://<host>/api/auth/microsoft/callback`.
- [ ] Netlify (or the new host): set the backend env vars from §1 and
      confirm `APP_URL` matches the deployed URL — OAuth callbacks break
      otherwise.
- [ ] Recommended: Settings → Branches → protect `main` (require the
      Android build to pass before merging).

## 5. Troubleshooting

- **Release APK installs but Google sign-in fails** → release SHA-1 missing
  in Firebase (checklist item 3). Email/password sign-in still works.
- **"Missing Google/Microsoft OAuth credentials" when linking a mailbox** →
  backend env vars (§1) not set on the host, or `APP_URL` wrong.
- **Tag build is unsigned** → keystore secrets missing; add them and re-run
  the release job (or push the tag again).
