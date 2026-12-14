# Changelog

Stable releases only. Beta builds are not listed here; they exist to get a stable ready.

## 1.6.1

- Fixed a crash after every reboot, automatic time sync and timezone change. The shared manifest still named the update receiver by its old package, so Android tried to start a class that was not there, and the app came back from the dead looking like it had crashed in the background. The declaration now lives in the beta build only, where the updater exists.
- The app now takes its own name from the build channel instead of comparing its package name against `.beta`. Nothing visible changes: the stable app still says Stuff everywhere, the beta still says Stuff Beta, but the beta wording no longer ships inside the stable APK.

## 1.6.0

First F-Droid release. Everything below is what a user of the stable app gets compared to 1.5.15.

### miniOS

- miniOS now owns the things an OS owns: the permission policy, every setting value, and the whole ShallowFind backend. The home screen, the quick panel and Settings are its surfaces, not separate apps with their own ideas about state.
- Mini-apps have a role: OS, SYSTEM, USER or SIDELOADED. Settings is the one SYSTEM app that can change miniOS state, so a normal mini-app can no longer switch another mini-app off.
- The dynamic island has a single source of geometry and every value in it is clamped, so dragging it into the top bezel just gives you the smallest island instead of a crash.
- Safe boot. If the app fails to start twice in a row, it comes up in a stripped-down mode instead of a loop: the island is reset, the heavier surfaces are off, and a recovery screen lets you undo the setting or copy the crash report out.
- The app drawer is a liquid glass sheet over the home screen, folder merging needs a deliberate dwell, and third-party widgets survive a rebind and land on a free band.

### mini-apps

- Camera: respects the sensor rotation, tap to focus and expose, one scanner for codes, and lens switching reuses the running pipeline instead of tearing everything down.
- Photos: 30 day bin, and the crash on delete is gone.
- Messages: send later, a floating glass composer with a mic that morphs into send, save to Download/Stuff, double tap to heart a message, and live capsules in the island.
- Music: progress in the notification, a previous control, and four floating pieces with the list flowing underneath.
- Maps: opens where the phone is after asking once, offline tiles, and the pin icon.
- Hotspot: joinable from control centre, with the credential exchange gated behind a password over BLE.
- ShallowFind: knows which tools it actually has, images reach the vision model, and it can hand work to Notes, Translate and Messages.
- Settings: one Stuff row instead of a list of synthetic packages, working island sliders, and a lock search that folds away.
- Notes, Weather, Translate, Calendar, Calculator, Clock, Files, Email, Authenticator, Passwords, Recorder, Browser and Screen time all moved to the shared layout, so the gutter, header height, row height and corner radii stay identical between them.
- Commands got a terminal window and its placeholder text now says Stuff rather than a name.
- Feedback actually reaches the worker.

### Everywhere

- New line icon set, redrawn from source vectors, one per app.
- Status bar: Wi-Fi, airplane and each SIM bar state independently, battery goes amber in power saver, no black band behind it, and the scrim only appears under something readable.
- SuperHub search finds apps first and settings second, and collapses without stealing the space back from the page.
- Account: a device list with per-device revoke, recovery codes for a password reset, and the profile blob syncs theme, accent, palette and glass across devices.
- Update checks no longer read from an edge cache, so a published build shows up when it is published.

### This build has no updater and no usage reporting

Stable is a different app from beta, not the same app with switches. It has no self-update, no OTA client, no usage upload and no cleartext traffic. Updates come from F-Droid. Nothing in this build can reach the update server, and nothing in it reports anything.
