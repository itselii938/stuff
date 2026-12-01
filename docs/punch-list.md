# Punch list, 1.6.0

Working queue after beta18. Grouped so each group can ship as one build.

## Search and glass

- [x] App drawer search
- [x] Weather search
- [x] Lock search is not floating
- [x] Contacts search has no Liquid Glass
- [x] Settings search has no Liquid Glass
- [x] Buttons inside each photo need Liquid Glass

## Phone

- [x] Expand and shrink title like Messages has
- [x] All / Missed chips and the overflow dots should float, not sit in a bar
- [x] Incoming call stays on top until declined or missed
- [x] Accepting keeps the same screen, but it can then be closed
- [x] Live notification to return to the call or end it
- [x] Wrong contact name and avatar for an incoming number
- [x] Call icons are too vibrant, too AI

## Home

- [x] Long press and drag widgets around the home screen
- [x] Remove the swipe and drag hint text in folders

## Fades

- [x] Fade to black is not strong enough, Screen Time still shows a cut off bar
      (app drawer bottom is correct)
- [x] Photos has no fade at the top

## Messages

- [x] Remove the box around the folder buttons under search
- [x] Composer: drop the "(or /)" label
- [x] Move the SIM 1/2 button inside the plus button, label it with the SIM name
- [x] Send becomes a voice note button, and morphs to send once there is text
- [x] Text field, plus and send float as separate Liquid Glass elements, evenly
      sized, plus a little bigger than today
- [x] Top bar floats: back, contact, search, call and overflow as individual
      pieces, tapping the contact opens their card

## Music

- [x] The current song banner across the bottom is ugly, replace it
- [x] Back out of Music stops playback once and then stops doing it
- [x] Now bar and live notification sometimes disagree with actual playback
- [x] Playlists loop by default instead of stopping at the end

## Particles

- [x] Particles go around the camera cutout instead of ignoring it

## Terminal

- [ ] Python, termux style. proot Alpine pack, proot shipped in nativeLibraryDir

## Lan

- [x] No way into Settings from the Lan home page

## Settings

- [x] Usage insights toggle scrolls with the rest of the page, not pinned
- [x] Drop "anonymous weekly summary" from the toggle
- [x] Drop the "one report a week... data saver" sentence from the optional report
- [x] Permissions and services: denied and not yet allowed on top, allowed
      collapsed underneath

## 车

- [x] Add trip button formatting is broken

## Platform

- [ ] Merge Worker into ShallowFind. Keep accessibility, notification listener,
      device admin and boot receiver in a separate :worker process, never the
      main one. One owner in the registry so disable covers all of it.
- [ ] ShallowFind backend moves to a Cloudflare Worker, chats local, sync only
      with an account.

## Notifications

- [x] Mini app notifications while Stuff is in the foreground use our own overlay,
      system notifications only when Stuff is not open

## Notes

- [x] Find and find plus replace

## Shell (beta20)

- [x] Widgets sit in the bottom band by default and can still be dragged anywhere
- [x] A folder can never sit on a widget, and a widget can never sit on a folder
- [x] App drawer search uses the liquid glass surface
- [x] Developer options stay unlocked across updates and reboots
- [x] Music header floats over the list instead of a solid top bar
- [x] Edge fade is shorter so floating controls near the top stay readable;
      Phone search sits in the header, Weather search floats over the hero card
