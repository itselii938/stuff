# Stuff remaining work

Updated 2026-11-28. Branch `beta`.

## Now

- [x] Replace the ShallowFind icon with a lens mark.
  - Dark and light glyph assets only in the adaptive foreground.
  - Background uses light and dark resources only, no fixed brand colour.
  - Themed icons use a monochrome layer, so the launcher can tint the lens.
  - In-app `BrandMark` uses the neutral surface tile plus `colorScheme.primary`
    on the lens.
- [x] Apply the icon rule to the mini-app tile system: neutral light/dark tile,
  theme accent on the glyph.
- [x] Build and publish `1.6.0-beta9`.
- [x] Install beta9 on A06. Check the launcher, AI folder, and chat header on
  the emulator in light and dark mode.
- [x] Build and publish `1.6.0-beta10`. Remove the extra update checkbox and
  show percent plus MB during download.
- [ ] Confirm the beta SMS role prompt still appears on a clean install.

## Beta soak

Target: about three months on `com.yilai.stuff.beta`.

- [ ] Run weekly OTA checks from beta to beta.
- [ ] Retest the beta OTA update path. The emulator now boots and reaches the public
  OTA host (DNS and ICMP verified 2026-12-12), so the beta10 download progress can be
  end-to-end tested on it instead of skipped.
- [ ] Watch crash reports and update failures.
- [ ] Test SMS role handoff against stable `com.yilai.stuff`.
- [ ] Test camera, microphone, notification, and nearby permissions.
- [x] Keep the OTA folder to two builds. beta8 is retained as rollback.
- [x] Back up the beta keystore outside the Mac.
- [ ] Test the keystore restore by signing a dummy APK and matching the cert.

## F-Droid

Target package: `com.yilai.stuff`. Target version: `1.6.0`, versionCode 16.

- [x] Add the `fdroid` flavour.
- [x] Build `app-fdroid-release-unsigned.apk`.
- [x] Add Fastlane text, icon, screenshots, and changelog.
- [x] Refresh Fastlane screenshots with the new lens icon.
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

- [x] Cleartext decision: beta keeps global cleartext for LAN testing. The
  F-Droid flavor sets `usesCleartextTraffic=false`, blocks cleartext in the
  network config, and trusts system certificates only.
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
- [x] Remove ShallowFind update UI and update tools.
- [x] Opt-in, user-initiated beta update checks with consent card.
- [x] Plain-language privacy page.
- [x] Beta SMS role prompt for stable installs.
- [x] 90-day retention for `stuff_weekly`.
- [x] Beta branch and stable `v1.5.15` tag pushed.
- [x] Visible ShallowFind to ShallowFind rename.
- [x] Beta8 published with the rename.
- [x] Beta9 published with the new lens icon.
- [x] Beta10 published with the simplified update consent and byte progress.
- [x] Beta11 published with collapsed error details and a telemetry main-thread fix.
- [x] Weather shows suburb plus city when the geocoder supplies a suburb.
- [x] Beta12 published from Cloudflare R2, so downloads no longer relay through
  the home Mac.
- [x] Beta13: update checks try the R2 catalogue first and fall back to the Cloud
  Run host, which answers from its mirrored catalogue when the Mac is asleep.
- [x] Proxy can stream an object (`?relay=1`) for networks that block
  `files.wogongzuo.dev`; the relay runs inside Cloud Run, never through the Mac.
- [x] Updater hardening: free-space check, byte-count and checksum verification,
  APK magic-byte check so a captive portal page cannot reach the installer,
  verified-download cache so a retry after granting install permission does not
  download again, and an install-permission check before the transfer starts.
- [x] `otaBaseUrl` rejects values that are not http(s), instead of bricking later
  update checks.
- [x] `/api/reports` now needs the telemetry key; read endpoints reject POST.
- [x] Beta download listed on the OTA page at
  `https://ota-wogongzuo.cloud.run/`, with a live SHA-256 and direct link.
- [x] Beta14: a terminal section inside Commands with scrollback, history chips
  and presets; runs as the app's own user, or as shell when Shizuku is granted.
- [x] Shell reads stdout and stderr on separate threads and gives up after 20s,
  so a full pipe can no longer hang the screen.
- [x] Commands tabs are now All, 伊莱, Other Apps and Frozen, with 伊莱 before
  Other Apps.
- [x] Messages explains Android's restricted-settings block before the first
  request, remembers that a request happened after a restart, and shows the
  four taps plus an Open App Info button when the OS silently refuses.
- [x] Beta15: the terminal opens as its own full screen window with an inline
  prompt at the bottom, empty input, and presets that only fill the line.
- [x] Terminal button moved out of the Shizuku card and reduced to "Terminal";
  the card copy is down to one line.
- [x] Commands search is glass and blurs the list as it scrolls underneath. The
  shared glass pane is a little more opaque in dark mode so it reads as a pane.
- [x] Copy pass: privacy page, accessibility service descriptions, permission
  screens and the SMS rationale are shorter, plain and free of em dashes.
- [x] Other Apps now includes launchable system apps such as Calendar, Camera,
  Clock and Contacts.
- [x] OTA downloads carry the object hash in the URL and objects upload with
  no-store, so republishing a version can no longer leave the CDN handing out
  the previous bytes next to a new SHA.
