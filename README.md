# Stuff

Stufd is an Android launcher that behaves like the OS shell, with the apps living inside it. One install gives you a home screen, a quick panel, a settings surface, an app drawer, a dynamic island and about thirty mini-apps, each of which is a real Android module rather than a shortcut to something else.

`minSdk 33`, `compileSdk 37`, `targetSdk 37`, JDK 17, AGP 9.5.3, Kotlin 2.4.0. Public domain.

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

## Layout

| Path | What it is |
|---|---|
| `app/` | The host: `StuffApplication`, the mini-app registry, one isolated activity per mini-app, the merged manifest, ProGuard rules. |
| `feature-launcher/` | Home screen, app drawer, quick panel, SuperHub search and the settings UI. |
| `core-hub/` | Shared state and plumbing: prefs, the content provider that serves state across processes, permission broker, theme, handoffs, safe boot. |
| `miniapp-kit/` | The layout contract every mini-app builds against, so gutter, header, row height and corner radii cannot drift. |
| `channel-beta/` | Beta only. OTA client, auto-update scheduler, update panel and usage reporting. Nothing depends on this module except the beta flavour. |
| `core-vault/` | Crypto, TOTP and the biometric gate behind Passwords and Authenticator. |
| `apps/<id>/` | One Android library per mini-app. |
| `workers/` | Cloudflare workers the mini-apps talk to. |
| `docs/architecture.md` | Layer model, what miniOS owns, and the rules that are not allowed to drift. |