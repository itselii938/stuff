# Stuff

An Android launcher that behaves like the OS shell, with the apps living inside it. One install gives you a home screen, a quick panel, a settings surface, an app drawer, a dynamic island and about thirty mini-apps, each of which is a real Android module rather than a shortcut to something else.

`minSdk 33`, `compileSdk 37`, `targetSdk 37`, JDK 17, AGP 9.5.3, Kotlin 2.4.0.

## Licence

Current development, and every build from this commit onward, is [MITNC-1.1](LICENSE): MIT terms for everyone except AI labs that train on public work and then lock the public out. It is source-available, not OSI open source, so it does not go to F-Droid or into GPL/AGPL projects. Independent developers can still use their own AI tools on it.

Releases up to and including tag `v1.6.1` were published under the Unlicense, and the F-Droid recipe stays pinned to that tag so the public-domain release keeps building from its own tag.

## The two builds

Stuff ships as two separate apps. They share a source tree but not the same behaviour, and the difference is decided by a Gradle flavour so the stable build never contains update or reporting code at all.

| | `com.yilai.stuff` | `com.yilai.stuff.beta` |
|---|---|---|
| Label | Stuff | Stuff Beta |
| Updates | F-Droid only | Self-updating over the OTA server |
| Usage reports | None | Optional, off by default |
| Update settings | Not present | Present |
| Cleartext traffic | Blocked | Allowed for the OTA host |

The stable dex has no updater class and no telemetry client. `scripts/check_stable_clean.sh` unzips the F-Droid APK and fails on any beta-only symbol, and `publish_ota.py --channel fdroid` runs it, so a stray import cannot ship.

## Build

```sh
./gradlew :app:assembleFdroidRelease               # stable, unsigned, for F-Droid
./gradlew :app:assembleBetaRelease -PbetaBuild=12  # beta, signed with keystore.properties
```

Stable bumps `versionCode` by one per F-Droid release. The beta channel keeps its own counter and ignores the stable number entirely: `publish_ota.py` takes the highest code it has ever published, adds one and passes it as `-PchannelVersionCode`. A stable release therefore never rewinds the beta sequence. The beta label (`-betaN`, `-smpN`) is only a name, and it restarts at 1 for each minor version, so 1.7 opens at `1.7.0-beta1` instead of continuing 1.6's sequence. `keystore.properties` is not in the repo; the beta signing config reads it and fails loudly if it is missing.

ShallowFind builds native code with CMake, so a full build needs the NDK. `arm64-v8a` and `x86_64` only.

## Publishing a beta

`scripts/publish_ota.py` builds the APK, zips it, writes a manifest and stages it in `~/Documents/ota-server/apps/com.yilai.stuff.beta/<version>/`:

```sh
python3 scripts/publish_ota.py --changelog "What changed"
```

That stage is local only. The upload to object storage, the delta patch and the rewritten `catalog/<package>/latest.json` come from `publish_to_r2.py` in the OTA server folder. Skip it and every client stays on the previous version however many builds you stage.

## Layout

| Path | What it is |
|---|---|
| `app/` | The host: `StuffApplication`, the mini-app registry, one isolated activity per mini-app, the merged manifest, ProGuard rules. |
| `minios/` | Home screen, app drawer, quick panel, SuperHub search and the settings UI. |
| `core-hub/` | Shared state and plumbing: prefs, the content provider that serves state across processes, permission broker, theme, handoffs, safe boot. |
| `miniapp-kit/` | The layout contract every mini-app builds against, so gutter, header, row height and corner radii cannot drift. |
| `channel-beta/` | Beta only. OTA client, auto-update scheduler, update panel and usage reporting. Nothing depends on this module except the beta flavour. |
| `core-vault/` | Crypto, TOTP and the biometric gate behind Passwords and Authenticator. |
| `apps/<id>/` | One Android library per mini-app. |
| `workers/` | Cloudflare workers the mini-apps talk to. |
| `docs/architecture.md` | Layer model, what miniOS owns, and the rules that are not allowed to drift. |

Mini-apps at 1.6: appstore, authenticator, calculator, calendar, camera, che1, clock, email, feedback, files, hotspot, keyboard, lan, lock, maps, music, notes, pao, particles, passwords, phone, photos, recorder, screentime, shallowfind, sms, towerdefense, translate, weather, whisper.

## Adding a mini-app

1. Create `apps/<id>/` as a `com.android.library` module depending on `project(":core-hub")` and `project(":miniapp-kit")`.
2. Give its manifest `android:taskAffinity="${applicationId}.task.<id>"` and no `LAUNCHER` intent filter. The host launches it, the system does not.
3. Register it in four places: `settings.gradle.kts`, `app/build.gradle.kts`, `StuffApplication.registerMiniApps()`, and a `…IsolatedActivity` in `app/src/main/java/com/yilai/stuff/IsolatedActivities.kt` with a manifest entry carrying `android:process=":iso_<id>"`.
4. Add a unique icon drawable and a unique `<id>_app_name` string, plus a namespaced DataStore file if it needs settings.
5. Run `./scripts/check_design.sh` before committing. It fails on drift away from the kit.

## Notes

- Each mini-app runs in its own process, so one crashing mini-app does not take the shell down.
- Settings is the one SYSTEM-tier mini-app allowed to change miniOS state. A USER-tier mini-app cannot switch another mini-app off, whatever it asks for.
- Screen time is local only: `UsageStatsManager` into SQLite, with no upload path in either build.
- If the app fails to start twice in a row, safe boot comes up instead of a launch loop and lets you undo the setting or copy the crash report.
