# Backlog

Parked on purpose. Nothing here starts before 1.6.0 is merged and has run for a
few days.

## Ray traced glass (joke tier, but build it)

- Appearance toggle that pushes the Liquid Glass pipeline into a heavy screen space
  ray traced look: real reflections of the bars above, caustics in the rim, light
  that bends around the pill instead of just smearing the backdrop.
- Android does not expose hardware RT to apps, so this is an expensive screen space
  approximation, not Vulkan RT. Expect 60 fps only on current S series (Xclipse),
  and a slideshow on everything else. That trade is the point.
- Off by default, with a warning that says exactly that.
- Build after 1.6.0 is out.

## Optional sign in and sync

- Off by default. Stuff keeps working with no account, forever.
- Sign in with Google or a passkey.
- Sync launcher layout, folders, widgets, notes, settings and terminal snippets
  between devices.
- Per app opt in, and local only stays the default.
- Details get worked out next week.

## ShallowFind without the Mac

- The Mac stops being infrastructure. A Cloudflare Worker holds the provider
  keys, issues short lived per device tokens and counts quota per device per day.
- Chats live in local SQLite by default, no server needed. Sync only once the
  account from the section above exists, encrypted with a key derived from that
  account.
- Offline still works on a cached signed token with a grace window, so a plane
  or a dead network is not an error screen.

## Next week

- Optional polls and surveys, off by default, only if 1.6.0 ships publicly.
  Nothing collected beyond the answer itself, and the results page says so.

## Section 2 — App-Specific Polish (After Section 1 Mini-OS Integration)

- **Tower Defense:** Full gameplay/UI overhaul ("has become absolutely horrible").
- **Camera:**
  - Auto-rearrange UI elements for landscape/sideways orientation even while locked in portrait mode so nothing bunches up or overlaps.
  - Unified auto-scan for PDFs and QR codes without switching modes.
  - Replace solid UX surfaces with Liquid Glass across viewfinder and controls.
- **System-wide Liquid Glass pass:** Replace remaining blank solid UX surfaces across mini-apps with `StuffLiquidGlass`.

## Terminal, the big version

- Its own mini app window with a real prompt and real history.
- Maybe an opt in proot Alpine userland for actual package installs. Big
  download, separate from the app, and only if the small terminal earns it.

## Later

- Raw APK downloads from the OTA page, so nobody has to unzip app.apk.zip by
  hand.
- Email mini app.
- Maps mini app.
- AR features for Maps: live camera AR walking directions (floating turn arrows, street name overlays, and nearby POI pins anchored via GPS + compass + IMU).
