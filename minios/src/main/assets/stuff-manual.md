# Stuff manual

## First run {#first-run}

Stuff asks for optional permissions on the way in. Skip all of them if you like: tap Enter Stuff and nothing gets sent anywhere.

On builds with usage insights, reporting starts off. Turn it on during setup or later in [Settings](stuff://settings/PRIVACY) if you want anonymous weekly crash and open summaries to go out.

## Getting around {#navigation}

Home has several pages. Swipe sideways to move between them.

Drag an icon to move it. Drop it on the dock to keep it on every page. Drop one icon on top of another to make a folder. Hold a folder to rename it.

Pull down from the top for the shade, or pull up from the bottom for all apps. Drag up anywhere on the shade past halfway (or flick up) to close it 1:1 with your finger. The shade has two pages: Notifications first, Controls second. [Appearance & shell](stuff://settings/APPEARANCE)

The full search lives in all apps. It searches miniapps, SuperHub items, notes, files, settings, math, and web/AI fallbacks. SuperHub's edge drawer has its own quick miniapp launcher search. [Search settings](stuff://settings/SEARCH_SETTINGS)

## Coming back {#resume}

When Resume where you left off is enabled, your first Back press pops immediately with zero delay. Two quick Back presses inside 350ms from a sub-screen park the task in the background so reopening lands on the same screen. A single Back on the root screen exits cleanly. [Home & search](stuff://settings/HOME_DOCK)

## Dynamic Island and live activities {#island}

Music, timers, voice recordings, messages, and hotspot status show in the Dynamic Island around the top camera cutout. Tap the pill to expand interactive controls (scrubber, timer ring, inline reply, live hotspot count). Long-press to jump straight into the owning app; swipe up, tap outside, or press Back to collapse. [Appearance & shell](stuff://settings/APPEARANCE)

## Profiles, lock, and recovery {#profiles}

Stuff supports Admin, Standard, and Guest profiles inside one install. Each profile keeps its own files, databases, preferences, and Keystore/DEK vault keys. Guest data is wiped on log out.

If a profile breaks during startup, Stuff opens the recovery screen scoped to that profile so you can undo the last change or switch to another healthy profile. [Profiles](stuff://settings/PROFILES)

## Connections and hotspot {#hotspot}

Local hotspot hosting, QR sharing, nearby host discovery, and proxy details live inside [Connections](stuff://settings/CONNECTIONS). Start the hotspot there or from the quick panel tile.

## Widgets {#widgets}

Add third-party Android widgets from Home (long-press empty space) or [Home & search](stuff://settings/HOME_DOCK). Long-press any placed widget on Home to resize its grid span, move it, reconfigure it, or remove it.

## Learn and word immersion {#learn}

Open Learn to practice Mandarin (HSK) and Korean (Hangul) with Flashcards, Quiz, and Listening modes. Turn on UI word immersion inside Learn to replace words you have learned across Stuff's menus and supported miniapps, while keeping PIN pads and vaults untouched.

## Sideloading {#sideloading}

Install sandboxed `.stuffapp` web bundles or wrap installed Android apps as `SIDELOADED` miniapps from [Storage & apps](stuff://settings/CLEANUP). Sandboxed bundles run in isolated `:iso_sideload_*` processes with capability-gated APIs; unsigned bundles show a SHA-256 fingerprint warning before install.

## What stays on your phone {#privacy}

Your apps, files, notes, passwords, authenticator seeds, and profile data stay on the device. Nothing leaves unless you opt in to usage reports, send an AI prompt to ShallowFind cloud, or approve a sideloaded app's network/AI capability. [Privacy policy](stuff://settings/PRIVACY)
