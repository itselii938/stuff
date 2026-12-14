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
| Shell activities | `feature-launcher` | `MainActivity`, settings screens, home and drawer composables |
| Mini-app UX contract | `miniapp-kit` | gutter 20, header 56, row 72, radii 10/16/22/50, five states, two search states |
| Mini-apps | `apps/*` | 30 modules, each with its own activity, icon and data |
| Secure storage | `core-vault` | keystore-backed store used by passwords and authenticator |
| App entry | `app` | manifest, registry, channel flavours, signing |

`feature-launcher` is shell activity code that happens to live in its own Gradle module today. It
is part of miniOS, not a layer of its own. The module split is packaging, not architecture.

## Ownership that moves after 1.6 ships

These are agreed, ordered work, not open questions. None of them are allowed to land mid-merge.

1. `:minios` module absorbs `feature-launcher`, and `core-hub` stays the shared runtime under it.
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

Boot guard runs in `StuffBootGuardProvider`, which the framework instantiates before
`Application.onCreate`, so the attempt counter and the crash handler exist before anything else
Stuff does. A start that never draws a frame counts as a failure. Two failures in a row escalate
one tier: island defaults, then island off plus path tracer and resume off, then a plain recovery
screen with nothing from the shell composed on it. Only display preferences are touched; no user
data is ever read, moved or cleared. Exact behaviour lives in `StuffSafeBoot.kt`.

## Non-negotiables

- One source of truth for island geometry (`StuffIslandGeometry`). No caller does island maths.
- Every mini-app takes the `miniapp-kit` contract. `scripts/check_design.sh` is the gate.
- Stable is F-Droid's to ship. Beta is ours. They never share a version code sequence.
- No planning documents in the repo. Docs describe the shipped design, not the backlog.
