# HANDOFF: mini-app UX redesign

Read `HANDOFF.md` first for build, publish, device and Compose traps. This file is only about
the redesign work: why it exists, what the contract is, what the kit does, what has migrated,
and what is still raw. It is long on purpose. A new agent has no idea what "fixing the miniapp
UX" means here, and guessing wrong wastes a whole session.

## Why this exists

Stuff ships about thirty mini-apps (`apps/*`), written at different times by different passes
over months. Some are one 700 line file, some are a thin activity wrapped around six thousand
lines. The result felt like thirty apps from thirty developers sharing one launcher. That was
the complaint.

The goal is not "all apps look identical". The goal is: a person moving from Notes to Weather
can feel the same hand. Same chrome, same row rhythm, same empty state, same spring. Content
stays different. Chrome does not. Words the user used: "visible and feelable it's all from one
developer".

It also means depth, not a skin. His line: each app should be "genuinely good to use, not just
a tick the box thing". So this is two things at once, which is why the plan calls them 2A and
2B:

- **2A** the contract every app obeys, plus the shared kit and the checker.
- **2B** the per-app depth pass, one app at a time, only after 2A is frozen.

Games are deliberately carved out. They inherit the bars, the back gesture, pause and game
over sheets, and the type. They own their canvas.

## Where the rules live (and the risk)

- `~/Desktop/plan-section2.md` is the written contract. Section 2A holds the sixteen numbered
  rules, 2B the per-app list, 2C the AI fabric, 2D the audit of the user's own list.
- `~/Desktop/stuff-design/2a-language.png` is the same contract as a sheet: surfaces, shape and
  type, motion, accent, screen anatomy with numbers, the five states, the games carve-out.
- `~/Desktop/stuff-design/2a-screens.png` shows the language on six different jobs (Notes,
  Calendar, Weather, Translate, Camera, TD) so "one hand" is visible instead of asserted.
- `gen.py` in that folder renders both sheets. When a decision changes, edit and re-render
  instead of redrawing. The numbers in the sheet are the real ones from `StuffRadii` and
  `StuffSprings`, so nothing there is aspirational.

**Risk worth fixing early: none of this is in the repo.** Both Desktop files are the only copy
of the contract and they are outside version control. Committing the two SVGs, the PNGs, `gen.py`
and `plan-section2.md` into `docs/design/` is a small job and should happen before more work
rides on them. `scripts/check_design.sh` already cites `plan-section2.md` in its header and that
path does not exist in the repo, which is how you know the contract is only on his Desktop.

## The sixteen rules (2A)

Defaults, not laws. He can change any of them, but the default is what gets built. If a change
happens, change the sheet too, or the next agent regresses it.

1. Gutter 20dp left and right on every screen.
2. Header 56dp, glass band, title left, exactly one action right. Nothing else, ever.
3. Row 72dp. Anatomy: 22dp leading slot, 12dp gap, title 16, secondary 13 on one line,
   trailing slot. Same height everywhere.
4. Radii 22 card, 16 inside a card, 10 chip or input, 50 pill. These are `StuffRadii`.
   Every ad hoc `20.dp` is a bug.
5. Type: title 22/28 semibold, body 16/22, secondary 13/18, label 11/14 tracked. Numbers are
   tabular, always.
6. Surfaces: canvas behind everything, `surface` as app base, `surfaceContainerLow` for cards,
   `surfaceContainerHigh` for inputs and pressed. Hairline borders at 13% of the ink, one weight.
7. Glass is chrome only: bars, sheets, capsules, floating clusters, anything that floats over
   content. Content cards are solid. "Text needs a floor, not a blur."
8. One accent per screen, user chosen, marking state and action. Two accents on a screen means
   you are decorating.
9. The five states are shared components with fixed tone: empty (glyph, one line, one action),
   loading (skeletons shaped like the real rows, never a spinner), error (what happened, then
   retry), offline (cached content plus a thin banner), denied (why it is needed, grant, not
   now). An app missing any of them is unfinished.
10. Motion comes from `StuffSprings` only. One screen transition, one sheet transition, one list
    item appear.
11. Insets: every app declares in one line whether it draws under the status bar or below it,
    not per screen.
12. Back is the system gesture, always. No app invents a close button for a full screen, except
    camera style capture surfaces.
13. Games: bars, back, pause, menus, type, shared pause and game over sheets. Playfield is
    theirs. No rows, no card radii, no five states inside the canvas.
14. Data: local first, exportable, undo for destructive actions, never a silent overwrite.
15. Performance is judged on the phone, not the emulator. Provisional budget: cold open under
    800 ms, no dropped frames while scrolling a list, nothing touching disk or network on the
    main thread.
16. Search is one control with two states and an app never draws a second one. Expanded it is a
    44dp band under the header, gutter to gutter, radius 50, glass, 20dp icon, 16dp query text.
    Collapsed it is a 44dp circle at radius 22 on the right, inside the header row, and the
    actions slide left to make room. Tapping it expands and focuses in one motion. There is no
    third state, no sheet, no separate search screen.

The search rule earned its length, so keep the load bearing parts:

- Pinned open whenever it has focus **or** a non empty query. It can never collapse out from
  under the cursor and never hide an active filter.
- Closing the keyboard is a dismissal, not a scroll. That clears focus, and collapse only
  happens after focus is gone.
- Expanding uses `StuffSprings.spatial()`, contracting `spatialFast()`. Clamp the animation
  fraction to `0f..1f`, because springs overshoot and a negative fraction becomes negative
  padding, which crashes Compose.
- Collapse is driven by the list and only the list: first visible index plus scroll offset past
  96dp. No timers, no fling direction, no per screen flags, so every app folds at the same
  point.
- The right 44dp is reserved for the whole animation and the actions shift 0 to 52dp across the
  same fraction, so nothing overlaps in between.
- Query text fades over the first 60 percent of the contraction, so glyphs never reflow while
  the field is still wide.
- Screens with no list (editor, viewer, form) have no search control. A disabled or decorative
  search bar counts as a second control.
- The field is never the only way back to the unfiltered list.

## The kit

Module `:miniapp-kit`, namespace `com.yilai.stuff.kit`, depends on `core-hub` with `api` so apps
see the tokens through it. An app adopts it by adding `implementation(project(":miniapp-kit"))`.

- `StuffTokens.kt` `StuffSpace` (gutter 20, gutterTight 16, header 56, row 72, gap 12, gapTight
  8, leading 22, control 44, searchBand 44) and `StuffType` (the four styles above), plus
  `stuffHairline()` at 13%. Comment on the object says it plainly: if a screen needs a number
  that is not here, the number is wrong, not the token set.
- `StuffMiniAppScreen.kt` the skeleton. A screen passes title, optional subtitle, optional back,
  optional search spec, one header action, optional FAB, optional bottom bar, a state, optional
  offline message, optional `aboveContent` strip, and list content. It owns the glass host, the
  insets, the content padding and the collapse. A screen never builds its own top bar.
- `StuffMiniAppHeader.kt` the only header in the product, with the collapsing search described
  above, plus `StuffSearchSpec`.
- `StuffListRow.kt` the one row: 72dp min height, 22dp leading, title 16, secondary 13 single
  line, trailing slot, concentric radius via `StuffConcentricScope`.
- `StuffCard.kt` the one card.
- `StuffStates.kt` the `StuffScreenState` sealed interface and `StuffStateView`, plus
  `StuffSkeletonRows` and `StuffOfflineBanner`.

The architecture half of 2A, from `plan-section2.md` A4:

```
MainActivity.kt   host only: scaffold, nav, insets. Target under 200 lines.
ui/               composables. No repository calls, no business rules.
domain/           pure Kotlin. Zero Android imports. Unit tested.
data/             repository, storage, network, permissions.
```

Also: a repository is the only thing that touches storage, no ViewModel over 300 lines. The
evidence behind this is in that plan file (`notes` runs a 127 line activity around 6k lines,
`weather` is 703 of 853 in one file), so the thin fused apps get rebuilt rather than refactored
twice.

## Enforcement

`scripts/check_design.sh`. Rules, and the split matters:

- Only for apps that already import the kit: no self drawn header, search or top bar (it greps
  for `TopAppBar(`, `StuffFloatingTopBar(`, `StuffGlassSearchBar(` and friends), no fork whose
  name ends in `*SearchBar`, `*TopBar`, `*AppHeader`, no radius literals (warning, not error),
  `MainActivity.kt` under 200 lines, and some declaration of the five states.
- For every app: nothing under `domain/` imports android or androidx.
- Exit code is the error count, so it can gate.

Status today: 5 apps on the kit, 25 pending, **0 errors and 22 warnings**. Fifteen of them are
radius literals in `sms`, five are radius literals in `notes`, and one says `notes` uses the kit
but declares no screen state, which is true because it only took the header so far. The error
list is clean, so nothing is currently violating chrome ownership.

Important reality check: **it is not wired into Gradle or CI.** Nothing references the script
outside itself. The plan claims a drift fails the build, and today it does not. Either run it by
hand before publishing (do that) or wire it as a Gradle verification task, which is the honest
way to keep the contract.

## What has shipped under this effort

- `29dfb01` Section 2 part A: `shallowseek` renamed to `shallowfind` everywhere. Package
  `com.yilai.ai` stays, the DataStore file keeps a migration flag.
- `5e91799` Section 2 part B: the kit itself, and Calendar rebuilt on it as the golden app.
  Calendar is the reference for the split: `MainActivity` is a host, `ui/`, `domain/`, `data/`,
  month navigation in content, one header action, 72dp event rows, bottom sheet form, delete
  with undo, search across all months.
- `a3743df` Section 2 part C: Notes, Weather and Translate on the kit, recorder trim overwrites
  in place. Notes only took the header so far, its editor is still its own.
- `8e0cd80` Section 2A for Messages: on the kit, plus send later and one camera scanner.
- `83c89c3` Music, Feedback and Files onto the kit. Music was the search regression he
  called out: its search bar had drifted back to a floating bar over the list. It now folds
  into `StuffMiniAppHeader` and the list drives the collapse, per the contract.
  `MainActivity` went from 1408 lines to ~24 with the UI in `ui/MusicUi.kt`. Feedback same
  split. Files took the header on both screens (remote browser and local browser), 72dp rows
  and real empty states. Two new kit helpers came out of this and are shared, not copied:
  `rememberStuffChromeFraction(collapse, pinned)` and `stuffHeaderHeight(hasSearch)` in
  `StuffChrome.kt`, plus `leadingSize` and `selected` on `StuffListRow`.


Adoption today, measured by `scripts/check_design.sh`: eight apps on the kit are `sms`,
`calendar`, `translate`, `weather`, `notes` (header only), `music`, `feedback`, `files`.
Everything else is still raw: appstore, authenticator, calculator, camera, che1, clock, email,
hotspot, keyboard, lan, lock, maps, pao, particles, passwords, phone, photos, recorder,
screentime, shallowfind, towerdefense.

The honest state as of beta94+: the kit is proven by three real migrations, but 21 apps are
untouched and each one is a small design decision, not a find and replace. Nobody has seen
music, feedback or files on a device yet. That is the first thing to do before touching
another app, because a padding constant that is 12dp wrong is invisible in a compiler and
obvious on a phone.

## The migration recipe (do it in this order, it is not obvious)

Adopting an app is a five step job and steps 3 and 4 are what the checker punishes you for
skipping:

1. `implementation(project(":miniapp-kit"))` in the app's `build.gradle.kts`. Add
   `libs.androidx.compose.material.icons.extended` too if the app draws anything past the
   handful of icons in `icons-core`.
2. Replace `StuffFloatingTopBar` / `TopAppBar` / self drawn title `Row` with
   `StuffMiniAppHeader(title, onBack, search, collapse, onFocusChange, actions)`. One action.
   Overflow menu for the rest.
3. Move any `StuffFloatingSearchBar` into the header as a `StuffSearchSpec`. The checker errors
   on a leftover floating search bar once the app imports the kit, so this is not optional, and
   functionally you must pass the screen's existing query state through, not add a second one.
4. Split `MainActivity` under 200 lines (ui/ + domain/ + data/). The checker turns the 200 line
   rule from warning to error the moment the app imports the kit. Splitting the UI out and
   changing nothing else is a valid first commit.
5. Content padding becomes `topInset + StuffSpace.header + gap` instead of the old floating bar
   constants (old bar was 68dp tall, new header is 56dp, so the constant moves by about 12dp).
   Then rows to `StuffListRow` (72dp, `leadingSize` for covers), states to `StuffStateView`,
   empty/loading/error to `StuffScreenState`.

## What is left

Order from the contract, adjusted for what has already moved:

0. **Verify the three shipped migrations on the A16 first.** Music header collapse, Files
   nested header back behaviour, Feedback pill spacing. Fixing a real screen beats guessing.

1. **Thin rebuilds next**, in daily use order: maps, email, authenticator, passwords, calculator.
   Translate and weather are already done. These are small apps where there is nothing worth
   refactoring twice, so rebuild straight onto the kit.

   Known chrome inventory for the ones already scoped:
   - `photos`: `BinScreen.kt` has a `Scaffold` + `TopAppBar` (Bin, one back action). The gallery
     screen has a hand rolled morphing header (34sp to 20sp over 200px of scroll) with count text
     and filter chips. That header is a design decision, not a mechanical swap: the contract has
     one header, so the count and chips either become the header subtitle plus a row above the
     grid, or move into the overflow. Ask him.
   - `lan`: five separate chrome sites (`StartPage`, `HistoryScreen`, `BookmarksScreen` have
     floating search bars, `SettingsScreen` and `DownloadsScreen` have floating top bars) plus
     `browser/FindInPageBar.kt`, which is a text find bar inside the browser and must stay a real
     bar. Whatever the checker says, in-page find is not app search; if it trips the grep, teach
     the script the exception rather than deleting a working control.
2. **Fat surgery**, careful and slow: music, camera, phone, then sms, keyboard, shallowfind.
   Messages is on the kit but its thread screen is 1,800 lines and still has 22 radius literals.
3. **Depth passes per app** only after the contract stops moving. `plan-section2.md` 2B is where
   those entries go, one app at a time, each with: the job in one line, what it does today read
   from code, what feels wrong, the acceptance checklist, and the two or three decisions that
   are his.
4. Real known gaps in the contract's own terms: no `Learn` app exists yet (it is specced in 2B
   as one deck engine with three modes, multi-language, HSK material on disk), `camera` still
   needs capture surface handling, `towerdefense` still owns everything inside its canvas which
   is allowed, and the design sheets are still not committed.

## Traps specific to this work

- Do not let a screen own its chrome. The first thing to check on any new screen is whether it
  calls `StuffMiniAppScreen`, or has quietly grown a `Column` with its own top padding.
- `StuffGlassHost` plus a `.background(surface)` painted over it kills the refraction. That is
  the bug in `AppDrawer.kt` around line 230 and it will look "flat" and nobody will know why.
- Springs overshoot. Any fraction that feeds a size, padding or width gets clamped.
- Keyboard dismissal is not a scroll. If you collapse on IME hide without clearing focus, the
  header fights itself.
- `painterResource` cannot draw miniapp icons, they are neither vectors nor raster assets, and
  it throws. Anything listing apps reads `LauncherViewModel.allApps`.
- Bubbles and other tappable content use `combinedClickable`, never `detectTapGestures`, or click
  and long press both die.
- Prefer rebuilding a fused app over refactoring it. `weather` at 703 lines in one file is
  cheaper to rewrite against the kit than to untangle.
- Material icon properties are extension properties. `androidx.compose.material.icons.Icons.Rounded.CloudOff`
  written out fully does not resolve. You need `import androidx.compose.material.icons.rounded.CloudOff`
  and then `Icons.Rounded.CloudOff`. This cost two build cycles.
- Splitting a UI file out of `MainActivity`: data classes that lived at the top of the Activity
  file go with the UI, below the import block. Putting them above the imports is a hard compile
  error ("imports are only allowed in the beginning of file").
- A composable that moves to `ui/` and is called from the Activity needs `internal`, not
  `private`. `private` in file is not file visible across the module boundary you just made.

## Copy rules (his, not mine)

These apply to every screen and every changelog line. Violating them is what gets called AI slop.

- Copy never restates what it sits on. No label explaining its own button, no subtitle repeating
  the heading, no tooltip for a control that names itself.
- An instruction that needs more than eight words is a design problem, not a sentence problem.
- Buttons name the outcome. Never OK, Submit, Continue, Learn more.
- Banned words: delve, enhance, highlight, showcase, seamless, effortless. Banned shape: "not
  just X, but Y".
- Banned visual defaults: accent gradient as decoration, three equal cards, one radius for every
  surface, one shadow everywhere, sparkle icons, card inside a card.
- Nothing in the UI or the manual claims something the code cannot do. Manual copy is written
  after the feature lands.
- Em dashes are banned in his replies, and the same instinct applies to UI copy.

## Working agreement

Planning is both of them, execution is mostly the agent. The rhythm that worked: read the code,
say what is actually there, propose the specific change with numbers, get the go, then build it
in one pass and verify on the phone. Do not open with a survey of options, and do not start
coding on a design question that was asked as a question.

He will change his mind about a rule on a real screen, and that is the point of having defaults.
When he does, update the sheet and the tokens in the same pass. A contract that exists in two
places drifts, and a drifted app does not get a review, it just looks wrong next to the others.
