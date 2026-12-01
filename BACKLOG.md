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

## Terminal, the big version

- Its own mini app window with a real prompt and real history.
- Maybe an opt in proot Alpine userland for actual package installs. Big
  download, separate from the app, and only if the small terminal earns it.

## Later

- Raw APK downloads from the OTA page, so nobody has to unzip app.apk.zip by
  hand.
