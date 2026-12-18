# Stuff architecture

Frozen as of 1.6smp1. If code and this file disagree, this file is the intent and the code is the
bug. Any change to the layer model needs a change here in the same commit.

## What Stuff is

Stuff is one Android app. It ships a launcher shell and thirty mini-apps inside a single APK, so
there is one install, one permission surface, one updater and one theme.

The thing people see is the shell. The thing that ships is the APK. Those are two different
names on purpose: **Stuff** is the product and the install, **miniOS** is the shell inside it.

## Layers

```
Stuff (product, APK, channel, version)
└── miniOS (OS layer: the shell itself, always running, cannot be removed)
    ├── SYSTEM mini-apps (shipped furniture: settings, feedback)
    ├── USER mini-apps (the other preinstalled ones: notes, files, camera, ...)
    └── SIDELOADED mini-apps (not signed by us, empty until 1.7)
```

`MiniAppRole` in `core-hub` carries this: `OS`, `SYSTEM`, `USER`, `SIDELOADED`. The role is what a mini-app
is allowed to be, not where its icon sits. Folders are a UI arrangement, not a privilege level.

| Layer | In the drawer | Disable / freeze | Removable | Counted as a user app |
|---|---|---|---|---|
| miniOS (`OS`) | never | no | no | no |
| `SYSTEM` | yes | no | no | no |
| `USER` | yes | yes | yes | yes |
| `SIDELOADED` | yes | yes | yes | yes |

`MiniAppRegistry.drawerApps()` returns everything except `OS`. `MiniAppRegistry.userFacingApps()`
returns only `USER`. Nothing in the shell may iterate `allApps` to decide what the user can turn
off; use one of those two.

## What miniOS owns

miniOS is not a window and it is not a mini-app entry in the drawer. It is the code that runs
between Android and the mini-apps, and it owns all of the following.

**Surfaces**

- home screen, dock, folders, drawer order and paging
- quick panel, brightness and the panel's own settings
- dynamic island, plus the live capsule feed it renders
- unified status bar, edge fades, notification centre
- SuperHub and Spotlight, including search ranking
- recents presentation, resume-where-you-left-off, swipe actions
- theme, glass, wallpapers, icon shapes and the design tokens everything else consumes

**Platform services**

- permission model: groups, grants, prompts, and the policy for what a mini-app may ask for
- settings values: the whole preference store, exposed as one provider (`StuffHubPrefs`)
- boot guard, crash capture and the three-tier recovery ladder
- the AI broker: routing, per-app quotas and identity for all model calls
- the ShallowFind backend: worker, model loading, llama.cpp, its queue and its service
- update checking and the beta channel plumbing (beta builds only)

**Rules that follow from that**

- Mini-apps never own a system surface. They render inside it and ask it for state.
- Only miniOS writes hub preferences. Mini-apps read them, or send an intent to change them.
- Only miniOS enforces the permission model. Everything else asks it and trusts the answer.
- `core-hub` may not import any `apps/*` module. Dependency direction is one way:
  `apps/*` → `miniapp-kit` + `core-hub` → Android.

## Where things live today

| Code | Module | Notes |
|---|---|---|
| Shell surfaces and services | `core-hub` | island, status bar, quick panel, SuperHub, glass, theme, prefs, boot guard, AI broker |
| Shell activities | `minios` | `MainActivity`, settings screens, home and drawer composables |
| Mini-app UX contract | `miniapp-kit` | gutter 20, header 56, row 72, radii 10/16/22/50, five states, two search states |
| Mini-apps | `apps/*` | 30 modules, each with its own activity, icon and data |
| Secure storage | `core-vault` | keystore-backed store used by passwords and authenticator |
| App entry | `app` | manifest, registry, channel flavours, signing |

`minios` is shell activity code, and as of item 2 of the 1.7 list it is the module that owns it. It
is part of miniOS, not a layer of its own. The module split is packaging, not architecture.

## SIDELOADED apps

Sideloaded apps live per profile under `profiles/<id>/sideloaded/` and are blocked for Guest. They
appear in `MiniAppRegistry` as `MiniAppRole.SIDELOADED`.

**Web bundles (`.stuffapp`).** A zip of at most 24 MB with a `manifest.json` and an entry file.
Extraction is jailed to the app's own directory. At runtime the files are served only from
`https://stuff.local/` through `shouldInterceptRequest` with a canonical-path jail and a CSP
header, inside `SideloadHostActivity` in the pooled `:iso_sideload_0..3` processes. The manifest's
`capabilities` list is filtered against a fixed set, and each `window.Stuff` method checks its
capability before doing anything:

| capability | bridge methods |
|---|---|
| `theme` | `getTheme()` |
| `haptics` | `haptic()` |
| `storage` | `storageGet(key)`, `storageSet(key, value)` |
| `clipboard` | `copyText(text)` |
| `capsule` | `postCapsule(title, subtitle)` |
| `immersion` | `immerse(text)` |

Any other name in `capabilities` is dropped when the manifest is parsed. There is no `ai`
capability: the bridge has no AI method.

Trust policy as implemented today:

- **Unsigned bundles install and run.** A missing signature shows a warning in the install dialog
  and does not block install.
- **A signature covers the entry file's bytes only.** When `signature` and `publicKey` are both
  present, `StuffSideloadStore.installWebBundle` checks the Ed25519 signature against the bytes
  of the entry file. The zip and the other extracted files are not covered.
- **The check is recorded, not enforced.** The result is stored as `signatureVerified` in
  `.stuff_record.json`. The install succeeds whether the check passed or failed, and the launch
  path does not read or require the flag.

Whole-bundle signing and enforcing `signatureVerified` at launch are follow-ups, not current
behaviour.

**Wrapped Android apps.** `wrapInstalledApk` records the package name and the SHA-256 of the
app's signing certificate at wrap time. Launch re-reads the installed certificate and blocks with
a toast when it no longer matches.

## Ownership that moves after 1.6 ships

These are agreed, ordered work, not open questions. None of them are allowed to land mid-merge.

1. Done in beta8: `:minios` absorbed `feature-launcher` (package `com.yilai.minios`), and `core-hub` stays the shared runtime under it.
   Package renames happen then, not now.
2. ShallowFind's worker, model loading and queue move under miniOS ownership. They stay in a
   separate process (`:ai`), because pulling a llama.cpp allocation into the shell process means
   an out-of-memory in the assistant takes the home screen with it.
3. Permission enforcement in miniOS gets real teeth. Android permissions stay per-APK; what miniOS
   can actually enforce is its own brokered access, its own data, and what each mini-app is shown.
4. `SIDELOADED` ships a hybrid tier: sandboxed `.stuffapp` web bundles running in pooled `:iso_sideload_0..3` WebView processes (`SideloadHostActivity`) with strict `shouldInterceptRequest` file jailing, CSP headers, and a capability-gated `window.Stuff` bridge (`storage`, `theme`, `haptics`, `clipboard`, `capsule`, `immersion`), plus wrapped external Android APKs with pinned signing-certificate SHA-256 verification. Both live per-profile under `profiles/<id>/sideloaded/` (blocked for Guest) and appear in `MiniAppRegistry` as `MiniAppRole.SIDELOADED`. See SIDELOADED apps below for the trust policy as implemented.
5. Hotspot hosting, identity, QR sharing, and BLE nearby join live in `Settings -> Connections` (`HotspotConnectionsPanel`) with `HotspotForegroundService` running in the main process (no standalone drawer app or `:iso_hotspot`).

## On the SystemUI + OneUI Home + Play Services + Android system comparison

Directionally right, and it is the closest single comparison available. Three corrections worth
keeping in the doc, because each one changes how the shell is built.

1. **No platform signature.** SystemUI and Play Services run with privileges miniOS can never have.
   Android enforces permissions per APK, so miniOS can gate what it brokers and what it stores,
   but it cannot grant or revoke an Android permission beyond what Stuff itself was granted. Treat
   the permission model as policy, not as enforcement by the OS.
2. **Play Services is a separate process and a separate failure domain.** miniOS cannot be, at least
   not for the AI backend. Model work stays off the shell's process or one bad allocation kills the
   launcher, which is exactly the failure the boot guard exists to clean up.
3. **App switching is activity switching.** Mini-apps are activities inside one APK, so Android's
   own recents will show them and miniOS owns the presentation, not the lifecycle. Do not design
   around a process-per-app model.

## Boot chain, profiles and recovery

The boot sequence maps onto the Apple Silicon / macOS boot chain inside a single APK:

1. **Early Init (`Boot ROM / LLB`)**: `BetaChannelProvider` (`initOrder=100`), then `StuffBootGuardProvider` (`initOrder=50`), then `StuffHubProvider`. Providers are created before `Application.onCreate` in `initOrder` order, so the crash handler and gate exist first.
2. **Preboot and `loginwindow` (`:boot` process)**: `StuffLauncherActivity` (extending `StuffBootActivity`) runs in `android:process=":boot"` with zero `StuffHubProvider`, zero `StuffMiniOs`, zero Haze, and zero miniapps. On first boot after upgrade, `StuffLegacyMigrator` atomically moves legacy data into `profiles/default/` and cleans up any stale `profiles/guest/` directory. If only one unlocked persistent profile exists and Guest is off, `:boot` hands off immediately; otherwise it renders the profile picker or PIN lock screen using Stuff's custom `StuffPinPad`.
3. **Profiles and storage boundary (`gui/<uid>`)**: Stuff runs its own single-APK multi-profile model (`ADMIN`, `STANDARD`, `GUEST`), one active profile at a time:
   - `StuffProfileContext` (`ContextWrapper` injected at `Application.attachBaseContext`, miniapp `MainActivity.attachBaseContext`, and services) routes `filesDir`, `databases`, `cacheDir`, `noBackupFilesDir`, DataStore, and `SharedPreferences` (`p_<profileId>__*`) into `profiles/<profileId>/`, with canonical path jails on `openFileInput`, `openFileOutput`, `deleteFile` and `getDatabasePath`, plus a small per-app ACL (`StuffStoragePolicy`) on those wrapped calls for miniOS-only files and vault files owned by another app. This is a profile boundary, not per-app filesystem isolation: preinstalled miniapps share the app UID, the ACL only runs on the wrapped calls, and `File(context.filesDir, ...)` reaches shared profile files directly.
   - `VaultCrypto` uses per-profile Android Keystore aliases (`stuff_vault_master_v1` preserved for `default`, `stuff_vault_v1_<id>` for others) plus an optional PIN-wrapped session DEK held only in RAM and transferred via the same-UID `:boot` `StuffSessionKeyService`, zeroed on log out or switch.
   - **Lock** keeps session processes alive behind `:boot` lock mode; **Log out** tears down main + `:iso_*` + `:worker` + `:ai`, zeroes the DEK, clears `active_session.json`, and deletes Guest storage if outgoing was Guest.
   - Android device-shared providers (SMS, Phone, Contacts, Calendar, shared Media) are gated per profile by `allowDeviceSharedData` in `StuffPermissionBroker` (off by default for new Standard profiles, always off for Guest).
   - Admin-only Settings and Recovery actions use a macOS padlock-style Admin PIN prompt for Standard profiles.
4. **User session (`StuffShellActivity`, main process)**: `StuffBootSessionGuard` blocks any activity from opening while logged out or locked, and `StuffMiniOs.startHeadless` is a strict no-op while logged out. When a profile signs in, `StuffShellActivity` checks that profile's own boot guard (`p_<profileId>__stuff_boot_guard`), applies its overrides, calls `StuffMiniOs.start`, and marks that profile healthy after two frames + 300ms.
5. **Recovery (`1TR`, `:recovery` process)**: `StuffRecoveryActivity` and `StuffRecoveryEnvActivity` remain strictly framework-views-only with zero Compose and zero miniOS. Each profile has its own tier 0 to 5 recovery ladder: a broken profile enters `:recovery` scoped to that profile (with "Switch profile" returning to `:boot` so healthy profiles still work), while a separate System Boot Gate (`stuff_boot_system`) routes `:boot` failures to System Recovery.

A start counts as a failure only when the system says the process crashed, or when our own handler wrote a record after the previous start. A low-memory kill, an update, a force stop or a swipe away resets the streak instead of climbing. With no evidence at all, nothing is counted.

`ScreenTimeApp.onCreate` runs as part of `super.onCreate()` and cannot be guarded from outside it, so its one side effect creates its notification channel inside `runCatching`. Do not add work there.

## Non-negotiables

- One source of truth for island geometry (`StuffIslandGeometry`). No caller does island maths.
- Every mini-app takes the `miniapp-kit` contract. `scripts/check_design.sh` is the gate.
- Stable is F-Droid's to ship. Beta is ours. They never share a version code sequence.
- No planning documents in the repo. Docs describe the shipped design, not the backlog.
