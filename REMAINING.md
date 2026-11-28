# Stuff remaining work

Updated 2026-11-28. Branch `beta`.

## Now

- [ ] Replace the ShallowFind icon.
  - Remove `deepseek_logo` from the ShallowFind foreground.
  - Background uses light and dark resources only, no fixed brand colour.
  - The design layer follows the theme accent or the Android themed-icon
    monochrome layer. Do not bake one accent colour into the bitmap.
  - In-app `BrandMark` should use the same rule: neutral background from the
    current surface, themed tint on the glyph.
- [ ] Build and publish `1.6.0-beta9` after the icon lands.
- [ ] Install beta9 on A06, then check the launcher, AI folder, chat header,
  settings, and notifications.
- [ ] Confirm the beta SMS role prompt still appears on a clean install.

## Beta soak

Target: about three months on `com.yilai.stuff.beta`.

- [ ] Run weekly OTA checks from beta to beta.
- [ ] Watch crash reports and update failures.
- [ ] Test SMS role handoff against stable `com.yilai.stuff`.
- [ ] Test camera, microphone, notification, and nearby permissions.
- [ ] Keep the OTA folder to two builds. Current test builds beta1 to beta8
  can be pruned once beta9 is live.
- [ ] Back up the beta keystore outside the Mac and confirm the restore works.

## F-Droid

Target package: `com.yilai.stuff`. Target version: `1.6.0`, versionCode 16.

- [x] Add the `fdroid` flavour.
- [x] Build `app-fdroid-release-unsigned.apk`.
- [x] Add Fastlane text, icon, screenshots, and changelog.
- [x] Add a draft F-Droid recipe in `fdroid/com.yilai.stuff.yml`.
- [x] Hide beta update consent and usage report UI from the stable build.
- [ ] Finish the beta soak, then merge `beta` into `main`.
- [ ] Tag `v1.6.0` on the commit F-Droid should build.
- [ ] Build and install the `fdroid` flavour locally after the merge. Check
  `Stuff`, `F-Droid`, and no update or telemetry rows.
- [ ] Test the recipe with the F-Droid build server. Confirm NDK
  `29.0.13113456` and the `llama.cpp` submodule are available.
- [ ] Open the fdroiddata merge request after the repo age gate in late
  February 2027.

## Cleanup and review

- [ ] Decide whether to keep `usesCleartextTraffic="true"` and the global
  cleartext network config. Scope it down if LAN testing no longer needs it.
- [ ] Decide whether DeepSeek stays as the default cloud endpoint. If it stays,
  F-Droid will list `NonFreeNet`.
- [ ] Review `QUERY_ALL_PACKAGES` and `REQUEST_DELETE_PACKAGES` for the F-Droid
  listing.
- [ ] Keep `main` as the stable `v1.5.15` snapshot until the beta soak is done.

## Done

- [x] Beta package `com.yilai.stuff.beta` with greyscale icon and `Stuff Beta`
  label.
- [x] Beta OTA publish path, SHA-256 check, direct APK and ZIP handling.
- [x] Remove Revenge, TD2, and Translate.
- [x] Remove ShallowSeek update UI and update tools.
- [x] Opt-in, user-initiated beta update checks with consent card.
- [x] Plain-language privacy page.
- [x] Beta SMS role prompt for stable installs.
- [x] 90-day retention for `stuff_weekly`.
- [x] Beta branch and stable `v1.5.15` tag pushed.
- [x] Visible ShallowSeek to ShallowFind rename.
- [x] Beta8 published with the rename.
