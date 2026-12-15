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

## Ownership that moves after 1.6 ships

These are agreed, ordered work, not open questions. None of them are allowed to land mid-merge.

1. Done in beta8: `:minios` absorbed `feature-launcher` (package `com.yilai.minios`), and `core-hub` stays the shared runtime under it.
   Package renames happen then, not now.
2. ShallowFind's worker, model loading and queue move under miniOS ownership. They stay in a
   separate process (`:ai`), because pulling a llama.cpp allocation into the shell process means
   an out-of-memory in the assistant takes the home screen with it.
3. Permission enforcement in miniOS gets real teeth. Android permissions stay per-APK; what miniOS
   can actually enforce is its own brokered access, its own data, and what each mini-app is shown.
4. `SIDELOADED` gets its loader, signature checks and install flow.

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

## Recovery

The BIOS is `StuffBootGate`, and it runs in `StuffBootGuardProvider`, which the framework
instantiates before `Application.onCreate`, before the hub provider, and before any of the app's
own classes. It is the only part of Stuff that miniOS does not own, and it must stay that way: no
Compose, no hub state, no mini-app registry, no theme. Its whole vocabulary is one preferences
file, the crash buffer, and three files it may move aside.

A start counts as a failure only when the system says the app crashed, or when our own handler
wrote a record after the previous start. A low-memory kill, an update, a force stop or a swipe away
resets the streak instead of climbing. With no evidence at all, nothing is counted.

Each escalation tells miniOS what to live without before it composes anything: island geometry,
then the island itself plus path tracing, the unified status bar, resume and glass, then hub state
quarantined and rebuilt with preload, widgets, push and connectivity skipped. The last tier is the
recovery screen, `StuffRecoveryActivity`, built from framework views only. It is free of Compose and of
miniOS, so the one screen that has to work cannot inherit the fault that brought the user there.

A crash before the shell has drawn also relaunches the entry activity one tier higher instead of
dying, inside a budget of three restarts a minute. A crash after the shell marks itself healthy is
left alone: at that point the user was doing something, and replacing their screen would be worse
than the crash. Crashes before the gate itself exists, at process start, cannot be recovered by
anything inside the process.

Only derived state is ever thrown away. Notes, messages, photos, calendar, passwords,
authenticator seeds and screen time are never opened by the gate.

## Start-up order

1. `StuffBootGuardProvider` (initOrder 50), then `StuffHubProvider`. Providers are created before
   `Application.onCreate`, and in `initOrder` order, so the gate exists first.
2. `Application.onCreate` does the gate, the stage hook, the mini-app registry (a literal list, no
   I/O), activity lifecycle callbacks and the channel object. Nothing else.
3. `MainActivity` asks the gate for the recovery screen, then applies the overrides, then calls
   `StuffMiniOs.start`. miniOS does not exist before that call.
4. Anything else that wakes the process without a screen calls `StuffMiniOs.startHeadless`: the
   channel's side effects, push channels and scheduling, the connectivity watcher. Each slice is
   guarded on its own, so one broken subsystem costs that subsystem rather than the launch.

`ScreenTimeApp.onCreate` runs as part of `super.onCreate()` and cannot be guarded from outside it,
so its one side effect creates its notification channel inside `runCatching`. Do not add work there.

## Non-negotiables

- One source of truth for island geometry (`StuffIslandGeometry`). No caller does island maths.
- Every mini-app takes the `miniapp-kit` contract. `scripts/check_design.sh` is the gate.
- Stable is F-Droid's to ship. Beta is ours. They never share a version code sequence.
- No planning documents in the repo. Docs describe the shipped design, not the backlog.
