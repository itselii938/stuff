# HANDOFF

Only the things that cost real debugging time. This file is the source of truth for
state and traps; `REMAINING.md`, `BACKLOG.md` and `docs/punch-list.md` are stale
(beta9/beta10 era) and should not be trusted. The mini-app design contract has its own file,
`HANDOFF-MINIAPP-UX.md`.

Branch `beta`. Package `com.yilai.stuff.beta`, stable is `com.yilai.stuff`. One Kotlin
Compose app: `core-hub` (shell, status bar, prefs, OTA, resume) plus 29 miniapps under
`apps/*`, each with its own `MainActivity`.

## Build, publish, delta

- Build: `./gradlew :app:assembleBetaRelease -PbetaBuild=83 -q`
  versionCode = betaBuild + 15, so 83 becomes 98. Output
  `app/build/outputs/apk/beta/release/app-beta-release.apk`.
- Fast sanity check while iterating: `./gradlew :core-hub:compileReleaseKotlin`.
- Publish: `python3 ~/Documents/ota-server/publish_to_r2.py --package com.yilai.stuff.beta
  --version 1.6.0-beta83 --version-code 98 --apk <apk> --changelog "..."`.
  It writes `~/Documents/ota-server/apps/<pkg>/<version>/` and pushes to R2 plus the
  catalogue at `https://files.wogongzuo.dev/catalog/com.yilai.stuff.beta/latest.json`.
- The CDN 403s Python's default user agent. `publish_to_r2.py` sets a browser UA;
  any new fetch script needs the same or it looks like an auth failure.
- Delta is STDF1 (`core-hub/.../StuffDelta.kt` and `~/Documents/ota-server/stuff_delta.py`).
  The server builds exactly one pair per release, previous manifest to new, and stores
  the patch in the new version's folder. Client uses it only when
  `currentVersionCode == deltaFromVersionCode` strictly, otherwise it downloads the full
  zip. Any mismatch, bad patch sha, bad output sha, or non-APK output falls back to full.
- Verify a published patch locally before blaming the client:
  `stuff_delta.apply_delta(old_apk, patch, out)` then compare sha256 with the manifest's
  `apkSha256`. beta83: patch 97 to 98 is 7.8 MB against a 30 MB zip.
- `key.txt` in the repo is not the publish key anymore. Leave it alone.
  `apps/shallowfind/third_party/llama.cpp` always shows as dirty with an empty diff.
  Exclude both from commits.

## Device testing

- Physical A16, serial `R94Y30HFY0P`, over USB. `adb` at
  `~/Library/Android/sdk/platform-tools/adb`.
- The local emulator works (rechecked 2026-12-12, the old `HVF error: HV_DENIED` note is
  stale). AVD `Pixel_10_Pro_XL`, Android 17, arm64-v8a, 1344x2992. Headless boot is
  about 30 s:
  `cd ~/Library/Android/sdk/emulator && ./emulator -avd Pixel_10_Pro_XL -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect`
  It shows up as `emulator-5554`. Wait for `getprop sys.boot_completed` to be `1` before
  touching it. No window is needed for install, launch, `uiautomator dump`, logcat or
  `exec-out screencap`.
- Rendering is software (lavapipe/swangle), so it is slow but correct. Use it for
  functional and layout checks, not for judging animation smoothness or frame pacing.
- Screenshots cannot be viewed through the agent Read tool in this setup
  (`RESOURCE_UPLOAD_UNKNOWN_ERROR`). Verify with `uiautomator dump` text bounds, PIL pixel
  sampling, or logcat instead of eyeballing.
- Activities: launcher `com.yilai.stuff.beta/com.yilai.stuff.StuffLauncherActivity`,
  settings `com.eli.launcher.StuffSettingsActivity`,
  SMS `com.eli.sms.MainActivity`.
- Screen is 1080x2340. Screenshots: `sips -Z <width>` to shrink, scale factor is
  1080 / width.
- Tapping list rows by hardcoded coordinates breaks because order shifts. Dump the UI,
  find the text, click the bounds midpoint. `/tmp/openthread.sh` does this for SMS.

## Compose traps

- `painterResource` cannot draw miniapp icons. They are neither vectors nor raster
  assets, so it throws `Only VectorDrawables and rasterized asset types are supported`.
  Miniapps are already merged into `allApps` by `LauncherViewModel.refreshApps()`, so
  anything that lists apps should read from there.
- Replacing a bubble's `combinedClickable` with `detectTapGestures` kills click and long
  press both. Use
  `combinedClickable(interactionSource, indication, onClick, onDoubleClick, onLongClick)`.
- `BackHandler` always wins over callbacks registered later, because the dispatcher walks
  its queue backwards. Registering with `OnBackInvokedDispatcher` also loses the second
  fast press and races the window. Both are dead ends.
- Haze glass that sits inside a *different* `hazeSource` subtree gets no input.
  `HazeInput.Backdrop(state)` resolves its source fallback with `HazeSourceSelection.Behind`,
  i.e. sources behind the nearest ancestor `hazeSource`. The app drawer sheet lives inside the
  drawer's own `StuffGlassHost` source while its backdrop is the home screen's state, so pass
  `HazeInput.Sources(state, selection = HazeSourceSelection.All)` explicitly. Symptom when you
  forget: the surface renders as a flat slab with no backdrop and a huge specular band.
- Do not reuse `StuffGlassVariant.REGULAR` on a screen-sized sheet. Its edge refraction and
  specular lighting are sized from the material's shortest side, which on a full-bleed surface
  becomes a bright fog over the top fifth. Use `StuffGlassVariant.SHEET`.

## Back handling and "resume where you left off"

- `android:enableOnBackInvokedCallback="false"` in the manifest is load bearing. Without
  it predictive back eats the second press.
- `StuffTaskBrandingCallback` wraps `Activity.window.callback` and swallows both DOWN and
  UP of `KEYCODE_BACK`, acting only on UP. That is the only path that sees two presses
  in a row.
- Never reflect `Activity.onSaveInstanceState` outside a real save. It pushes the
  activity to CREATED, the dispatcher loses its callbacks, and the app exits on the next
  back. Only park and `onActivitySaveInstanceState` write the bundle.
- Parking is `moveTaskToBack(true)`, not finishing, so the ViewModel route and scroll
  position survive. The hold window is 400 ms.

## Status bar (`StuffUnifiedStatusBar.kt`, ~2500 lines)

- Connectivity indicators must stay independent. It used to be one `if / else if` chain,
  which meant airplane mode hid Wi-Fi. Airplane hides only the radio: the signal bars and
  the 5G/4G chip. Wi-Fi draws whenever Wi-Fi is the connected transport. Bars draw per
  active SIM when not in airplane.
- The network type chip only shows when mobile is actually carrying traffic, so it never
  sits next to a Wi-Fi icon.
- Battery saver: `PowerManager.isPowerSaveMode` plus `ACTION_POWER_SAVE_MODE_CHANGED`.
  Tint is `#FFC24B`. Never `#FFFF00`, it reads as a hazard sign and it was rejected.
- There is a second battery read in the quick panel around line 1500. Do not fix one and
  assume the other follows.

## Rules the user will reject work over

- Follow Stuff's own UX, not 信's.
- No AI-slop copy. Short, or nothing at all. If a sentence explains what the button does,
  delete it.
- Dark theme backgrounds should be true black, not near-black. OLED.
- Rounded corners everywhere. Boxy reads as unfinished.
- Liquid glass elements get shadow plus refraction. Path tracing is dev options only, and
  quality over frame rate is the point.
- No em dashes. No filler openers. Have an opinion and push back when something is wrong.
- Report progress as what changed and how it was verified. Not why.

## Current state

- `1.6.0-beta83` (code 98) published, `5158b48` on origin/beta. Delta 97 to 98 verified
  locally end to end by patching the beta82 APK and matching `apkSha256`.
- The in-app update path on the A16 has not been run on this build yet; it needs the phone
  plugged in. It is the remaining piece of the delta proof.
- Stable 1.6 is wanted on or before beta100. Beta83 to beta100 is the runway.
