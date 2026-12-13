# Stuff

Just a little project I make with 豆包 and Gemini. Big apologies for how AI-y everything is. I do try to fix that but AI is AI.

Monolithic multi-window Android SuperApp (`minSdk 35`, `compileSdk 37`, `targetSdk 37`, AGP `9.2.1`, Kotlin `2.4.0`).

## Project Layout

- `app/` — Host application (`com.yilai.stuff`): `StuffApplication`, `IsolatedActivities.kt`, unified `AndroidManifest.xml`, `FileProvider`, `proguard-rules.pro`.
- `core-hub/` — Shared hub engine (`com.yilai.stuff.core`): `MiniAppRegistry`, `MiniAppWindowLauncher`, `StuffHubPrefs`/`StuffHubProvider`, `StuffPermissionBroker`, `StuffThemeHelper`, `StuffHandoffs`, `StuffOtaUpdater`, and shared AIDL (`com.yilai.ai.peer.*`).
- `feature-launcher/` — Stuff's internal home screen (folders, dock, first-launch onboarding, Hub Settings).
- `apps/<id>/` — Each bundled mini-app is a normal Android library module (`com.android.library`):
  - **AI:** `shallowseek`, `worker`
  - **Utilities:** `calculator`, `clock`, `files`, `translate`, `hotspot`, `pao`
  - **Media:** `camera`, `photos`, `lan`
  - **Games:** `towerdefense` (+ `towerdefense-core`), `blooket-td2`, `particles`
  - **System:** `screentime`, `keyboard`, `appstore`, `revenge`, `che1` (+ `che1-shared`)