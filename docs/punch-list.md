# Punch list, 1.6.0

Working queue after beta18. Grouped so each group can ship as one build.

## Search and glass

- [x] App drawer search
- [x] Weather search
- [x] Lock search is not floating
- [ ] Contacts search has no Liquid Glass
- [x] Settings search has no Liquid Glass
- [ ] Buttons inside each photo need Liquid Glass

## Phone

- [ ] Expand and shrink title like Messages has
- [ ] All / Missed chips and the overflow dots should float, not sit in a bar
- [ ] Incoming call stays on top until declined or missed
- [ ] Accepting keeps the same screen, but it can then be closed
- [ ] Live notification to return to the call or end it
- [ ] Wrong contact name and avatar for an incoming number
- [ ] Call icons are too vibrant, too AI

## Home

- [ ] Long press and drag widgets around the home screen
- [x] Remove the swipe and drag hint text in folders

## Fades

- [x] Fade to black is not strong enough, Screen Time still shows a cut off bar
      (app drawer bottom is correct)
- [ ] Photos has no fade at the top

## Messages

- [x] Remove the box around the folder buttons under search
- [ ] Composer: drop the "(or /)" label
- [ ] Move the SIM 1/2 button inside the plus button, label it with the SIM name
- [ ] Send becomes a voice note button, and morphs to send once there is text
- [ ] Text field, plus and send float as separate Liquid Glass elements, evenly
      sized, plus a little bigger than today
- [ ] Top bar floats: back, contact, search, call and overflow as individual
      pieces, tapping the contact opens their card

## Music

- [ ] The current song banner across the bottom is ugly, replace it
- [ ] Back out of Music stops playback once and then stops doing it
- [ ] Now bar and live notification sometimes disagree with actual playback
- [x] Playlists loop by default instead of stopping at the end

## Particles

- [ ] Particles go around the camera cutout instead of ignoring it

## Terminal

- [ ] Python, termux style. proot Alpine pack, proot shipped in nativeLibraryDir

## Lan

- [x] No way into Settings from the Lan home page

## Settings

- [x] Usage insights toggle scrolls with the rest of the page, not pinned
- [x] Drop "anonymous weekly summary" from the toggle
- [x] Drop the "one report a week... data saver" sentence from the optional report
- [ ] Permissions and services: denied and not yet allowed on top, allowed
      collapsed underneath

## 车

- [ ] Add trip button formatting is broken

## Platform

- [ ] Merge Worker into ShallowFind. Keep accessibility, notification listener,
      device admin and boot receiver in a separate :worker process, never the
      main one. One owner in the registry so disable covers all of it.
- [ ] ShallowFind backend moves to a Cloudflare Worker, chats local, sync only
      with an account.

## Notifications

- [ ] Mini app notifications while Stuff is in the foreground use our own overlay,
      system notifications only when Stuff is not open

## Notes

- [ ] Find and find plus replace
