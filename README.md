# Stuff (`com.yilai.stuff`)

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

## Updating an Existing Mini-App

Edit the mini-app directly under `apps/<id>/src/main/` just like a standalone app, then bump, build release, and publish to `~/Documents/ota-server`:

```bash
cd ~/Documents/AndroidStudioProjects/Stuff
python3 scripts/publish_ota.py --bump --changelog "Describe your change"
```

## Adding a New Mini-App

1. Create `apps/<new_id>/` as a `com.android.library` module depending on `project(":core-hub")`, with `open class MainActivity`, prefixed icon (`ic_miniapp_<new_id>`), unique string `<new_id>_app_name`, unique `preferencesDataStore(name = "<new_id>_settings")` if using DataStore, and `android:taskAffinity="com.yilai.stuff.task.<new_id>"` in its manifest (no `LAUNCHER` intent-filter).
2. Add it to:
   - `settings.gradle.kts` (`include(":app-<new_id>")`)
   - `app/build.gradle.kts` (`implementation(project(":app-<new_id>"))`)
   - `app/src/main/java/com/yilai/stuff/IsolatedActivities.kt` (`class <Name>IsolatedActivity : ...MainActivity()`)
   - `app/src/main/AndroidManifest.xml` (`<activity android:name=".<Name>IsolatedActivity" android:process=":iso_<new_id>" ... />`)
   - `app/src/main/java/com/yilai/stuff/StuffApplication.kt` (`MiniAppSpec(...)` in `registerMiniApps()`)
3. Add any needed ProGuard keep rules to `app/proguard-rules.pro` (JNI, Room, Retrofit/Gson, `@Serializable`, JS interfaces).
4. Run `python3 scripts/publish_ota.py --bump --changelog "Added <Name>"`.
