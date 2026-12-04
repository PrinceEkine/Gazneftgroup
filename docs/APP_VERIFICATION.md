# App verification — what we ran and what passed

Date: November 2026. Machine: Windows, JDK 17 (Microsoft build), Android SDK
present. All commands run from the repo root unless noted.

## Results

| Check | Command | Result |
|---|---|---|
| Unit tests (all) | `cd mobile && gradlew :app:testDebugUnitTest` | **51/51 pass**, incl. 4 pre-existing compose tests + new OAuth/preset/snooze/age/folder tests |
| Release build | `gradlew :app:assembleRelease` | **BUILD SUCCESSFUL** → `app-release-unsigned.apk` (3.9 MB, R8 + resource shrink on) |
| Website build | `npx vite build` | **pass** in ~16s (1 pre-existing chunk-size warning) |
| Proxy syntax | `node --check server.js`, `node --check netlify/functions/api.js` | **pass** |
| Word doc | `python docs/build_presentation_doc.py` + reopen check | **pass** — 76 paragraphs, 3 tables |

The release APK is unsigned because no release keystore exists on this
machine yet — expected (see `mobile/README.md` § Release builds and
`docs/GITHUB_SETUP.md`). Tag builds on CI sign automatically once the
keystore secrets are set.

## Issues found during verification (all resolved)

1. **Disk full (0 bytes free on C:)** killed the first build. Freed ~4 GB by
   deleting stale Gradle version caches (8.7–9.8.1, project uses 9.7.1),
   temp files, and regenerable `mobile/app/build`, `mobile/.gradle`, `dist/`.
   Nothing of value was deleted; Gradle rebuilds its caches on demand.
   The team should still free more space — builds want several GB of room.
2. **3 compile errors in new code** — a `TopAppBar` subtitle param missing
   from this Material3 version (replaced with a two-line title), a private
   state class exposed publicly (made public), a missing `ShieldCheck` icon
   (swapped for `VerifiedUser`). Fixed, recompiled clean.
3. **4 MockK test failures — environmental, pre-existing.** ByteBuddy
   self-attach is blocked on this machine's JDK (`Could not self-attach to
   current VM`), failing the one MockK-based test class, which this work
   never touched. Fixed with `-Djdk.attach.allowAttachSelf=true`, now baked
   into `app/build.gradle.kts` test config so it can't recur.

## New maintained tests

- `ProviderPresetsTest` — hosts/ports/colours/OAuth flags per provider,
  unknown→custom fallback, web-format labels.
- `OAuthResultTest` — Google + Microsoft payload parsing, `expires_in`
  normalisation, rejection of bad provider/payload/token/email.
- `SnoozeTimesTest` — all four presets on fixed dates incl. roll-forward
  edges and the future-only guarantee.
- `AgeGateTest` — 13/18 boundaries to the day, future birthdays, leap days,
  wire round-trip.
- `MailFolderTest` — updated drawer order + Snoozed wire mapping.

## Not covered (manual checks for the team)

- Tapping through OAuth on a real device (needs client IDs + a deployed
  proxy URL), push notifications, and the signed Play upload — see the
  first-time checklist in `docs/GITHUB_SETUP.md`.
