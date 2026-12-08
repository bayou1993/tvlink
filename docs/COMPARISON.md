# TV Tools, atvTools and Tellyscope compared

A checked comparison of three Android TV toolboxes that talk to a TV over ADB. Every row is backed by the project's own documentation, store listing or source tree. The dataset behind this page is [docs/comparison/data.json](comparison/data.json); the page itself is generated, so edits belong in the dataset or in `scripts/comparison/comparison.md.tmpl`.

This is a documentation project, not a scoreboard. The apps overlap, but they are built around different ideas: TV Tools around the whole phone-to-TV workflow, atvTools around a polished cross-platform client, and Tellyscope around a cautious debloat-first workflow. A higher number of `Yes` cells does not make an app better.

## How to read this comparison

| Indicator | Meaning |
| --- | --- |
| ● Yes | The project documents the feature for the editions listed. |
| ◐ Partial | The feature exists with a real limitation: another platform, a narrower scope, or a step the user must take. |
| $ Paid | The feature needs a paid unlock or purchase. |
| ○ No | The project's documentation or listing establishes that it does not offer this. |
| ? Unknown | Public documentation did not cover it. This is not evidence that the feature is missing. |
| – n/a | The row does not apply to that app. |

Rules used throughout:

- Documentation silence is recorded as `Unknown`, never as `No`.
- A feature available on only one of an app's platforms is `Partial`, with the restriction named in the note.
- Pricing claims include the restrictions that come with them.
- No app was installed on a TV for this comparison, so no claim is made about speed, stability or device compatibility beyond what each project documents.

## The three apps

| App | Reviewed version | Platforms | Price | Licence |
| --- | --- | --- | --- | --- |
| **TV Tools** | 2.2.6<br><sub>released 2026-12-06</sub> | Android 8.0+ | Free, open source<br><sub>MIT licence. No ads and no paid tier.</sub> | MIT |
| **atvTools** | 1.3.2 Android / 1.7.1 iOS<br><sub>Android 14 Sep 2026 · iOS 1.7.1 live December 2026</sub> | Android, iOS 15+ | Free with ads on Android; $0.99 on iOS<br><sub>Android is ad-supported with an optional premium unlock. The iOS app is a one-time $0.99 purchase.</sub> | Closed source |
| **Tellyscope** | 0.17.0<br><sub>released 2026-11-25</sub> | Android 8.0+ | Free, open source<br><sub>GPL-3.0. Free on GitHub and Google Play, with no ads.</sub> | GPL-3.0 |

## What each one is good at

**TV Tools.** The widest workflow coverage of the three. Rooms and TV groups, scheduled Wake-on-LAN, connection diagnostics, a remote layout editor with per-TV looks, interactive H.264 mirroring, detailed install progress, app and data backups, debloat with history and restore, and maintenance tools such as Private DNS, faster animations and cache clearing. Android only, no ads, MIT licensed, and distributed as a signed APK on GitHub. Version 2.2.6 is a translation and documentation release; the feature work landed in 2.2.5.

**atvTools.** The only one with a native iOS app, which matters if the phone is an iPhone. Same core feature set on both platforms, with Android ahead on gamepad remapping, floating remote, widgets and HDMI input. Its debloat path is the shell plus app management rather than curated lists, and it offers uninstall as well as disable, including for pre-installed apps. Android is free with ads and an optional premium unlock; iOS is a one-time $0.99 purchase. Closed source.

**Tellyscope.** The most safety-focused debloat workflow: 330+ per-model lists adapted from CleanYourTV, disable-only for built-in apps, a protected list that cannot be overridden, dependency warnings taken from the list data, per-TV history with undo, and a one-tap reset. It also covers installs from APK and bundles, file transfer, a remote with touchpad, pointer and gamepad modes, per-app monitoring and ADB access management. Free, GPL-3.0, Android only, under 5 MB.

## Features by area

<details open>
<summary><strong>Availability, price and platform</strong> — 5 features</summary>

What each app is, what it costs, and which phones it runs on.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Android phone app**<br><sub>Ships as an Android app for the phone or tablet that talks to the TV.<br>Evidence: [s1](#s1), [s9](#s9), [s11](#s11)</sub> | **Yes** — Android 8.0 and newer. | **Yes** — Phone and tablet app on Google Play. | **Yes** — Android 8.0 and newer. |
| **iPhone and iPad app**<br><sub>A native client for Apple phones and tablets.<br>Evidence: [s1](#s1), [s7](#s7), [s10](#s10), [s11](#s11)</sub> | **No** — Android only; no iOS client is published. | **Yes** — iPhone and iPad, iOS 15+. The official site also claims Mac and Vision support, which the App Store listing does not show. | **No** — Requires an Android phone. |
| **Free to use**<br><sub>Whether the documented experience is free, and where payment starts.<br>Evidence: [s1](#s1), [s8](#s8), [s9](#s9), [s10](#s10), [s11](#s11)</sub> | **Yes** — Free under the MIT licence; no paid tier. | **Partial** — Android is ad-supported with an optional premium unlock; iOS costs $0.99. | **Yes** — Free on GitHub and Play; no paid tier found. |
| **No advertising**<br><sub>The app does not show ads anywhere in its own interface.<br>Evidence: [s1](#s1), [s8](#s8), [s9](#s9), [s11](#s11)</sub> | **Yes** — No ads stated in the README and no ad SDK in the build. | **No** — Google Play lists the app as containing ads. | **Yes** — README states no ads, tracking or accounts. |
| **Open-source code**<br><sub>The full app source is published under an open licence.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Yes** — MIT; Kotlin source on GitHub. | **No** — Closed source; no public repository found. | **Yes** — GPL-3.0; Kotlin source on GitHub. |

</details>

<details>
<summary><strong>Connection and discovery</strong> — 11 features</summary>

Finding a TV, pairing with it, and keeping several TVs connected.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Automatic TV discovery**<br><sub>Finds TVs on the local network without typing an address.<br>Evidence: [s1](#s1), [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — mDNS plus a subnet scan for port 5555. | **Yes** — Certified Android TV and Fire TV devices appear automatically. | **Yes** — Rescans every 10 seconds, with a Rescan button. |
| **Add a TV by IP address**<br><sub>A fallback for boxes that discovery does not find.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Manual address entry, including custom ports. | **Yes** — Add by IP, for example 192.168.1.20:5555. | **Yes** — Add one by its IP address. |
| **Android 11+ pairing code**<br><sub>Pairs with wireless debugging using the six-digit code on the TV.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Yes** — Pair device with pairing code, remembered per TV. | **Unknown** — The official setup guide covers debugging but does not describe the six-digit flow. | **Yes** — Android 11+ pairing; the Play build needs Android 12+ on the phone. |
| **Amazon Fire TV support**<br><sub>Connects to Fire TV devices over legacy ADB on port 5555.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Yes** — Documented Fire TV steps and port 5555. | **Yes** — Fire TV devices are listed as supported. | **Yes** — Tested on Fire TV with Fire OS 8. |
| **Keep several TVs**<br><sub>Saves more than one TV and switches between them.<br>Evidence: [s2](#s2), [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Saved devices, chips on Home and a multi-TV dashboard. | **Yes** — Device list with saved TVs. | **Yes** — Rename or forget TVs; each keeps its own page. |
| **Automatic reconnect**<br><sub>Restores the connection after a drop without starting over.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Connection watchdog with auto-reconnect. | **Unknown** — Not described in the official feature list. | **Yes** — TVs reconnect by themselves, including after port changes. |
| **QR hand-off between phones**<br><sub>Shares a connection setup by showing a QR code.<br>Evidence: [s3](#s3), [s4](#s4), [s7](#s7), [s11](#s11)</sub> | **Yes** — QR hand-off screen ships in the app. | **Unknown** — Not described in official documentation. | **Unknown** — Not described in official documentation. |
| **Connection troubleshooting**<br><sub>In-app help when a TV is found but will not connect.<br>Evidence: [s3](#s3), [s4](#s4), [s7](#s7), [s11](#s11)</sub> | **Yes** — Connection doctor and an mDNS browser screen. | **Unknown** — Setup guidance exists; no diagnostic screen documented. | **Partial** — Step-by-step pairing guide per TV brand and clear offline reasons. |
| **Rooms and TV groups**<br><sub>Groups TVs so one command reaches several at once.<br>Evidence: [s3](#s3), [s4](#s4), [s7](#s7), [s11](#s11)</sub> | **Yes** — Rooms, a group remote and broadcast keys. | **Unknown** — No grouping feature described. | **Unknown** — No grouping feature described. |
| **Scheduled Wake-on-LAN**<br><sub>Wakes a TV at a set time or when Wi-Fi returns.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Daily wake schedule, wake when Wi-Fi returns, manual WOL. | **Unknown** — Power control is documented; Wake-on-LAN is not. | **Unknown** — Power control is documented; Wake-on-LAN is not. |
| **Review ADB access on the TV**<br><sub>Shows which computers the TV allows and removes the others.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — Device access screen with this phone's fingerprint and revoke steps. | **Unknown** — Not described in official documentation. | **Yes** — Who has access lists keys and removes all but this phone. |

</details>

<details>
<summary><strong>Remote control</strong> — 12 features</summary>

Turning the phone into a remote, and how far that remote can be customised.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **D-pad and media keys**<br><sub>Directional navigation, OK, back, home and volume.<br>Evidence: [s1](#s1), [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — D-pad with quick keys and a persistent injector. | **Yes** — Full remote with D-pad and media keys. | **Yes** — Icon keys like the Google TV phone remote, with Menu. |
| **Touchpad, pointer and mouse**<br><sub>Moves a cursor on the TV by touch or drag.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Touchpad mode plus an air-mouse pointer. | **Yes** — Mouse mode and a large touch area on the remote. | **Yes** — Touchpad or pointer, using a virtual mouse on the TV. |
| **Game controller mode**<br><sub>Turns the phone into a gamepad for the TV.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Gamepad mode with layout options. | **Partial** — Gamepad and button remapping are Android only. | **Yes** — A classic-controller layout, sideways in the hand. |
| **Phone keyboard input**<br><sub>Types into the TV's text fields from the phone.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Live keyboard with modifier combos. | **Yes** — Phone keyboard and paste into the TV. | **Yes** — Keyboard key opens typing on the TV. |
| **Voice input**<br><sub>Speaks into the phone for search or dictation on the TV.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Voice typing next to the keyboard. | **Yes** — Voice search and dictation, with a newer microphone mode on Android. | **Unknown** — Not described in the README. |
| **Now playing and transport**<br><sub>Shows what is playing and offers play, pause and skip.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Now playing line with seek and a sleep timer. | **Yes** — Media control with track info on the phone. | **Unknown** — Volume and mute are documented; transport controls are not. |
| **App shortcuts on the remote**<br><sub>Opens chosen TV apps with one tap from the remote.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — Up to eight TV apps, with real icons pulled from the TV. | **Yes** — One-tap shortcuts for TV apps and shell commands. | **Yes** — Up to four docked apps plus streaming buttons. |
| **Macro recorder**<br><sub>Records a sequence of key presses and replays it.<br>Evidence: [s3](#s3), [s4](#s4), [s7](#s7), [s11](#s11)</sub> | **Yes** — Macro recorder with saved macro tiles. | **Unknown** — Button remapping exists; key-sequence macros are not documented. | **Unknown** — Not described in official documentation. |
| **Remote layout editor**<br><sub>Changes the remote's columns, pad size and visible rows.<br>Evidence: [s2](#s2), [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — One, two or three columns, pad size and hidden sections, saved per TV. | **Partial** — Mirroring buttons can be resized, faded and swapped; the remote layout itself is not documented as editable. | **Unknown** — One documented remote design; no layout editor described. |
| **Remote skins and themes**<br><sub>More than one visual style for the remote and the app.<br>Evidence: [s2](#s2), [s3](#s3), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Seven remote skins and twelve app themes. | **Unknown** — Native Material and Liquid Glass looks; no theme picker documented. | **Unknown** — Material 3 throughout; no theme picker documented. |
| **Floating remote over other apps**<br><sub>A small remote bubble that stays on screen.<br>Evidence: [s3](#s3), [s4](#s4), [s7](#s7), [s11](#s11)</sub> | **Yes** — Overlay bubble service, opt-in. | **Partial** — Floating and full-screen remote are Android only. | **Unknown** — Not described in official documentation. |
| **Home-screen widget and quick tile**<br><sub>Remote controls outside the app.<br>Evidence: [s3](#s3), [s4](#s4), [s7](#s7), [s11](#s11)</sub> | **Yes** — Remote widget, compact widget, now-playing widget and a Quick Settings tile. | **Partial** — Widgets and shortcuts are Android only. | **Unknown** — Not described in official documentation. |

</details>

<details>
<summary><strong>Screen mirroring and capture</strong> — 5 features</summary>

Seeing the TV screen on the phone, plus screenshots and recordings.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Screen mirroring**<br><sub>Shows the TV screen live on the phone.<br>Evidence: [s1](#s1), [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — H.264 stream over raw ADB with a screencap fallback. | **Yes** — Screen mirroring on Android and iOS. | **Unknown** — Not listed among documented features. |
| **Tap and swipe on the mirrored screen**<br><sub>Controls the TV by touching its mirrored picture.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Tap and swipe control, with on-screen back, home and menu. | **Yes** — Tap to interact with the mirrored screen. | **Unknown** — No mirroring feature documented. |
| **Screenshot of the TV**<br><sub>Captures a still and saves it to the phone.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — Screenshot with retention settings and a gallery. | **Yes** — Capture, share or save a screenshot. | **Yes** — Saves a screenshot to the phone. |
| **Screen recording**<br><sub>Records video of the TV screen to the phone.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — 15, 30 or 60 second recordings saved to Movies. | **Yes** — Recording with share and save. | **Unknown** — Not listed among documented features. |
| **Recording with audio**<br><sub>Captures the TV's sound alongside its picture.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Unknown** — Recording is documented; audio capture is not. | **Yes** — Audio capture when the TV runs Android 11 or newer. | **Unknown** — Recording is not documented. |

</details>

<details>
<summary><strong>App installation and management</strong> — 10 features</summary>

Sideloading, updating, backing up and managing apps on the TV.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Install an APK**<br><sub>Sends a single APK from the phone to the TV.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Yes** — Install from the app, the share sheet or a long-press on a phone app. | **Yes** — Sideload APK files from the phone. | **Yes** — Install from an APK on the phone. |
| **Split APKs and app bundles**<br><sub>Installs .apks, .xapk or .apkm packages, not only single APKs.<br>Evidence: [s2](#s2), [s3](#s3), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Splits and bundles are unpacked and installed with pm install-multiple. | **Yes** — APK, XAPK, APKM and APKS. | **Yes** — .apks, .xapk and .apkm, with a copy-and-install fallback. |
| **New, update or downgrade preview**<br><sub>Says what an install will do before it starts.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — Install-kind preview, including blocked downgrades. | **Unknown** — Not described in official documentation. | **Yes** — Says new, update or older version before installing. |
| **Detailed install progress**<br><sub>Shows stage, bytes, speed and where an install failed.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Stage, percentage, bytes, speed, ETA and retry. | **Unknown** — Not described in official documentation. | **Partial** — Install dialog stays open and reports failures; byte-level progress is not documented. |
| **App list with icons and sizes**<br><sub>Browses installed apps with search and real icons.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Real icons loaded from the TV, sizes, search and filters. | **Yes** — Apps list with a context menu per app. | **Yes** — Running, Installed and Built-in tabs with search. |
| **Batch app actions**<br><sub>Selects several apps and acts on them at once.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Multi-select for backup, uninstall, force-stop, clear data, disable and APK extraction. | **Unknown** — Actions are documented per app; batch selection is not. | **Unknown** — Debloat ticks groups; app actions are documented one at a time. |
| **Force-stop a running app**<br><sub>Stops an app that is running on the TV.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Force-stop from the app list. | **Yes** — Force-stop and clear data from the app menu. | **Yes** — Stop an app from Apps. |
| **Grant or revoke app permissions**<br><sub>Changes an app's runtime permissions from the phone.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Unknown** — Not listed among documented features. | **Yes** — Grant and revoke permissions, including for pre-installed apps. | **Unknown** — Not listed among documented features. |
| **Save an app's APK**<br><sub>Copies an installed app's APK off the TV.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Backup base and split APKs with metadata. | **Yes** — Download an app's APK from the app menu. | **Unknown** — Not listed among documented features. |
| **Restore backed-up apps**<br><sub>Reinstalls a previous backup in one step.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — One-tap restore through pm install-multiple. | **Unknown** — APK saving is documented; a backup library is not. | **Unknown** — Not listed among documented features. |

</details>

<details>
<summary><strong>Files and media</strong> — 6 features</summary>

Browsing the TV's storage and moving files both ways.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Browse TV storage**<br><sub>Shows the TV's folders and files.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Yes** — Grid or list, folder sizes and storage analyzer. | **Yes** — Built-in file manager. | **Yes** — Files for Download and Movies. |
| **Send files to the TV**<br><sub>Copies files from the phone to the TV.<br>Evidence: [s1](#s1), [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — Upload to any folder, remembered per TV. | **Yes** — Send files from the phone. | **Yes** — To Download and Movies. |
| **Save files from the TV**<br><sub>Copies files from the TV to the phone.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Download queue with multi-select. | **Unknown** — File manager copy, move and delete are documented; saving to the phone is not stated. | **Yes** — Open, save to the phone or delete from Download and Movies. |
| **Copy, move, rename and delete**<br><sub>Organises files on the TV from the phone.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Partial** — Copy, move and delete are documented; rename is not. | **Yes** — Copy, move, rename and delete. | **Partial** — Upload, save and delete; copy, move and rename are not documented. |
| **Play the TV's media**<br><sub>Opens videos, music or pictures from the TV on the TV.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Music player with queue, plus Show on TV for captures. | **Unknown** — Not listed among documented features. | **Yes** — Open on TV, falling back to VLC only when nothing can play it. |
| **SFTP browser**<br><sub>Browses and pushes files to an SFTP server.<br>Evidence: [s3](#s3), [s4](#s4), [s7](#s7), [s11](#s11)</sub> | **Yes** — SFTP screen with host-key pinning. | **Unknown** — Not listed among documented features. | **Unknown** — Not listed among documented features. |

</details>

<details>
<summary><strong>Debloating and safety</strong> — 10 features</summary>

Turning off unwanted built-in apps, and the safeguards around it.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Per-model debloat lists**<br><sub>Suggests unwanted built-in apps using a list for the TV's model.<br>Evidence: [s5](#s5), [s7](#s7), [s11](#s11), [s13](#s13)</sub> | **Yes** — 529 bundled CleanYourTV lists with model matching. | **Unknown** — Shell is offered for manual removal; curated lists are not documented. | **Yes** — 330+ tested lists in the README; the Play listing says 450+. |
| **Disable built-in apps, never uninstall**<br><sub>Built-in apps can only be turned off, so they can come back.<br>Evidence: [s5](#s5), [s7](#s7), [s9](#s9), [s11](#s11)</sub> | **Yes** — Only pm disable-user is used for built-in apps. | **No** — Offers uninstall as well as disable, including for pre-installed apps. | **Yes** — Never runs pm uninstall --user 0 for built-in apps. |
| **Protected packages**<br><sub>Critical apps cannot be disabled, with no override.<br>Evidence: [s5](#s5), [s7](#s7), [s11](#s11), [s14](#s14)</sub> | **Yes** — Core and launcher packages are protected; list entries cannot override. | **Unknown** — No protected-package policy is documented. | **Yes** — Built-in protection wins; lists can only add warnings. |
| **Per-TV change history**<br><sub>Records what was changed on each TV.<br>Evidence: [s5](#s5), [s7](#s7), [s11](#s11)</sub> | **Yes** — Debloat history scoped to the TV, capped at 500 records. | **Unknown** — Not described in official documentation. | **Yes** — Every change in that TV's History, with Undo where possible. |
| **Undo the last change**<br><sub>Reverses the most recent debloat action.<br>Evidence: [s5](#s5), [s7](#s7), [s11](#s11)</sub> | **Yes** — Undo last from the debloat screen. | **Unknown** — Not described in official documentation. | **Yes** — Undo per row in History. |
| **Restore everything**<br><sub>Turns back on only what the app turned off.<br>Evidence: [s5](#s5), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Restore all for the connected TV. | **Unknown** — Not described in official documentation. | **Yes** — Restores apps, Home, Private DNS and animation speed. |
| **What may break before you disable**<br><sub>Warns when turning an app off affects something else.<br>Evidence: [s5](#s5), [s7](#s7), [s11](#s11), [s14](#s14)</sub> | **Partial** — Caution badges by package name; no per-app dependency notes. | **Unknown** — Not described in official documentation. | **Yes** — Lists what breaks beside the package, sourced from the list data. |
| **Your own list source**<br><sub>Points the app at a self-hosted or forked list.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11), [s14](#s14)</sub> | **Yes** — Own HTTPS folder with index.json, cached offline. | **Unknown** — Not described in official documentation. | **Yes** — Own copy of tellyscope-devices, set in Settings. |
| **Signature-checked list data**<br><sub>Refuses list data that cannot be verified.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Unknown** — A custom HTTPS source is supported; signature checking is not documented. | **n/a** — No list-download feature. | **Yes** — Signed data/ list; an unsigned list never replaces it. |
| **Reset the TV to how it shipped**<br><sub>One action that puts apps, Home and tweaks back.<br>Evidence: [s5](#s5), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Unknown** — Restore covers debloat changes; a full reset is not documented. | **Unknown** — Not described in official documentation. | **Yes** — Reset TV with one Undo. |

</details>

<details>
<summary><strong>TV tweaks and customisation</strong> — 7 features</summary>

Small system changes that change how the TV behaves.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Private DNS ad blocking**<br><sub>Points the TV at an ad-blocking DNS resolver.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — One-tap AdGuard Private DNS, reversible. | **Unknown** — Not listed among documented features. | **Yes** — Private DNS with a put-back if it fails. |
| **Faster system animations**<br><sub>Shortens window and transition animation scales.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — One-tap faster animations. | **Unknown** — Not listed among documented features. | **Yes** — Faster animations, with Fire TV exceptions. |
| **Clear every app cache**<br><sub>Empties cached data for all apps in one action.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — One-tap cache clearing. | **Yes** — Clear all apps cache with one button. | **Yes** — Clear caches in Tweaks. |
| **Change the TV's home screen**<br><sub>Installs or switches to another launcher.<br>Evidence: [s1](#s1), [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — Launcher picker marking the current home screen. | **Unknown** — Not listed among documented features. | **Yes** — Projectivy, FLauncher, AT4K or Monet, and back again. |
| **ADB shell**<br><sub>Runs raw shell commands on the TV.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Yes** — Interactive shell with Ctrl+C, clear and copy. | **Yes** — Shell tab on both platforms. | **Yes** — Shell in Advanced; changes ask first. |
| **Scheduled maintenance**<br><sub>Runs routine jobs such as cache trims on a schedule.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Daily cache trim and daily screenshot jobs. | **Unknown** — Not listed among documented features. | **Unknown** — Not listed among documented features. |
| **App themes and per-TV looks**<br><sub>Changes the app's own appearance, optionally per TV.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11)</sub> | **Yes** — Twelve themes, per-TV accent and portable look sharing. | **Unknown** — Native platform styling; no theme picker documented. | **Unknown** — Material 3 styling; no theme picker documented. |

</details>

<details>
<summary><strong>Monitoring and diagnostics</strong> — 4 features</summary>

Live information about the TV and what runs on it.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Storage, RAM and CPU gauges**<br><sub>Live device vitals for the connected TV.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Yes** — Rings for storage, RAM, CPU and network, plus uptime. | **Yes** — CPU, RAM, storage and network gauges. | **Yes** — CPU, memory and storage rings with network speed. |
| **Per-app resource usage**<br><sub>Shows which apps use CPU, memory and data.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Unknown** — Device-wide gauges are documented; per-app breakdown is not. | **Unknown** — Running apps are listed; per-app usage is not documented. | **Yes** — Apps with processes, connections and data used. |
| **Network speed and signal**<br><sub>Measures or displays the TV's network.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — Throughput test plus live network usage. | **Partial** — Network usage is shown; a speed test and signal details are not documented. | **Yes** — Network speed, Wi-Fi, signal and MAC. |
| **What is plugged into the TV**<br><sub>Lists paired or connected devices and inputs.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Partial** — Live TV input sources are listed; a general connected-device list is not documented. | **Partial** — HDMI input selector (Android only); no device list documented. | **Yes** — Shows what is paired or plugged into the TV. |

</details>

<details>
<summary><strong>Privacy</strong> — 2 features</summary>

What leaves the phone, and what the apps say about it.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **No analytics or usage tracking**<br><sub>Nothing about app use is sent to the developer.<br>Evidence: [s1](#s1), [s8](#s8), [s9](#s9), [s11](#s11)</sub> | **Yes** — No analytics, telemetry or cloud; stated in README and SECURITY.md. | **Partial** — Android sends anonymous crash reports via Firebase Crashlytics; iOS sends nothing. Play's Data safety panel says no data collected. | **Yes** — No ads, tracking or accounts; only list fetches and an optional update check. |
| **Stays on the local network**<br><sub>The app talks to the TV directly, without a cloud account.<br>Evidence: [s1](#s1), [s8](#s8), [s11](#s11)</sub> | **Yes** — ADB traffic only, plus an opt-in update check. | **Yes** — ADB between phone and TV; crash reports on Android are the exception. | **Partial** — Fetches debloat lists from GitHub and checks for updates every 30 minutes in the GitHub build; the Play build does neither. |

</details>

<details>
<summary><strong>Accessibility and languages</strong> — 4 features</summary>

Reachability beyond the default look, feel and language.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Screen-reader labels**<br><sub>Controls expose usable names to TalkBack and similar tools.<br>Evidence: [s3](#s3), [s10](#s10), [s11](#s11)</sub> | **Yes** — TalkBack labels on switches and controls; 48 dp minimum keys. | **Unknown** — The App Store says accessibility features are not yet indicated; no Android statement found. | **Unknown** — No accessibility statement found. |
| **Text size and display density**<br><sub>Lets the interface grow beyond the system default.<br>Evidence: [s3](#s3), [s7](#s7), [s12](#s12)</sub> | **Yes** — Text 80-200% and three density levels. | **Unknown** — Not described in official documentation. | **Partial** — Follows system font scaling, with long-text wrapping fixed in 0.17.0. |
| **High contrast and colour-blind signals**<br><sub>Options for contrast and non-colour status cues.<br>Evidence: [s3](#s3), [s7](#s7), [s11](#s11)</sub> | **Yes** — High contrast, colour-blind-safe signals and reduced motion. | **Unknown** — Not described in official documentation. | **Unknown** — Not described in official documentation. |
| **Interface translations**<br><sub>Languages the interface is translated into.<br>Evidence: [s2](#s2), [s10](#s10), [s11](#s11), [s13](#s13)</sub> | **Yes** — Six languages, including German, Hindi, Russian, Marathi, French and Spanish. | **Yes** — English and five more per the App Store listing. | **Yes** — Eight languages in the README; the Play listing names six. |

</details>

<details>
<summary><strong>Community and distribution</strong> — 4 features</summary>

Where the app comes from, and how it updates.

| Feature | TV Tools | atvTools | Tellyscope |
| --- | --- | --- | --- |
| **Signed APK on GitHub**<br><sub>The build is published as a GitHub release.<br>Evidence: [s6](#s6), [s7](#s7), [s11](#s11)</sub> | **Yes** — Signed APK plus an update manifest on each release. | **No** — Closed source; distributed through app stores. | **Yes** — GitHub APK from the github flavour. |
| **Google Play listing**<br><sub>Available from Google Play.<br>Evidence: [s1](#s1), [s9](#s9), [s11](#s11), [s13](#s13)</sub> | **No** — Sideload only; F-Droid packaging is prepared but the app is not published there either. | **Yes** — dev.vodik7.atvtools, 100K+ downloads. | **Yes** — app.tellyscope, 1K+ downloads; the same app with store updates. |
| **Update checks**<br><sub>How the app learns about a new version.<br>Evidence: [s1](#s1), [s7](#s7), [s11](#s11)</sub> | **Yes** — Opt-in on launch, plus a manual check in Settings. | **Partial** — Store updates; no in-app update check is documented. | **Partial** — The GitHub build checks every 30 minutes; the Play build has no update check. |
| **Public beta channel**<br><sub>Test builds published separately from stable.<br>Evidence: [s2](#s2), [s7](#s7), [s11](#s11), [s12](#s12)</sub> | **Yes** — Beta releases and a beta distribution workflow. | **Unknown** — No public beta channel documented. | **Yes** — Alpha builds install next to the stable app. |

</details>

## Which one fits

- **You want one app for everything, on Android, with no ads.** TV Tools. Rooms, scheduled wake, mirroring, backups and maintenance are in the same place, and the source is MIT.
- **You use an iPhone or iPad.** atvTools. It is the only native iOS option here, and the $0.99 price is a one-time purchase rather than a subscription.
- **You mainly want to debloat, carefully, and be able to undo it.** Tellyscope. Its safety model is the most explicit of the three, and it is the smallest download.
- **You want to audit or fork the app.** TV Tools (MIT) and Tellyscope (GPL-3.0) are both open source; atvTools is not.

## Methodology and limits

The comparison was assembled on 2026-12-07 from primary sources: each project's README and changelog at the reviewed version, the official atvTools site and privacy policy, the Google Play and App Store listings, the tagged TV Tools source tree, and the Tellyscope list repository. The reviewed versions are TV Tools 2.2.6, atvTools 1.3.2 Android / 1.7.1 iOS and Tellyscope 0.17.0.

Known limits:

- No app was installed or run against a TV for this comparison. Anything about real-device behaviour, performance or compatibility is out of scope.
- Closed-source atvTools can only be assessed from its public documentation and store listing. Undocumented behaviour stays `Unknown`.
- Tellyscope is a young project with a fast release cadence, so its rows can age quickly. The reviewed version and date are recorded with every row.
- Two store-listing details changed while this comparison was assembled: the App Store now lists atvTools iOS 1.7.1 and requires iOS 15 or later, and it says the iPad app is not verified for macOS. The atvTools site still advertises Mac and Apple Vision support, so the App Store listing is used for the platform row and the difference is noted.
- Store listings change without notice. Where a listing and a developer's own documentation differ, both are described rather than one being chosen: Tellyscope's README says 330+ debloat lists and eight languages, while its Play listing says 450+ and six; atvTools' site claims Mac and Vision support that its App Store listing does not show.

## Licensing and attribution

TV Tools is MIT licensed. Tellyscope is GPL-3.0; its debloat data repository, [tellyscope-devices](https://github.com/man15h/tellyscope-devices), is MIT and documents that its lists derive from [CleanYourTV](https://github.com/Gathin23/cleanyourtv) (MIT). TV Tools also vendors CleanYourTV lists and keeps the MIT notice in `app/src/main/assets/debloat/ATTRIBUTION.txt`. atvTools is closed source, and no redistribution licence was found for its site icon, so this comparison names it in text rather than reproducing its artwork.

## Corrections

If a row is wrong, out of date, or unfair to a project, please [open an issue](https://github.com/Avithegod2010/TV-Tools/issues) with the source that shows the correct behaviour. Corrections are applied to `docs/comparison/data.json` and everything else is regenerated from it.

## Totals

80 features across 3 apps, giving 240 feature-by-app records: 152 Yes, 18 Partial, 7 No, 62 Unknown, 1 n/a. Every record carries a status, a note and at least one evidence reference.

## Sources

Evidence used by the comparison, last checked 2026-12-07. This file is generated from `data.json`.

| Ref | Source | Publisher | Type | Used for |
| --- | --- | --- | --- | --- |
| <a id="s1"></a>[s1] | [TV Tools README (v2.2.6)](https://github.com/Avithegod2010/TV-Tools/blob/v2.2.6/README.md) | TV Tools repository | Primary | Documented features, pairing steps, privacy statement and links. |
| <a id="s2"></a>[s2] | [TV Tools changelog (2.2.5 and 2.2.6)](https://github.com/Avithegod2010/TV-Tools/blob/v2.2.6/CHANGELOG.md) | TV Tools repository | Primary | Feature additions in 2.2.5 and the translation-only scope of 2.2.6. |
| <a id="s3"></a>[s3] | [TV Tools guide (feature catalogue)](https://github.com/Avithegod2010/TV-Tools/blob/v2.2.6/GUIDE.md) | TV Tools repository | Primary | Detailed feature list. Older than the README, so used only where it matches current code. |
| <a id="s4"></a>[s4] | [TV Tools source tree (v2.2.6)](https://github.com/Avithegod2010/TV-Tools/tree/v2.2.6) | TV Tools repository | Primary | Confirming that named screens and services exist in the tagged source. |
| <a id="s5"></a>[s5] | [TV Tools debloat documentation](https://github.com/Avithegod2010/TV-Tools/blob/v2.2.6/docs/DEBLOAT.md) | TV Tools repository | Primary | Debloat lists, protected packages, history and restore behaviour. |
| <a id="s6"></a>[s6] | [TV Tools 2.2.6 release](https://github.com/Avithegod2010/TV-Tools/releases/tag/v2.2.6) | GitHub | Primary | Release date and signed APK artefact. |
| <a id="s7"></a>[s7] | [atvTools official site](https://atvtools.app/) | tvDev | Primary | Feature list, Android versus iOS matrix and version numbers. |
| <a id="s8"></a>[s8] | [atvTools privacy policy](https://atvtools.app/privacy.html) | tvDev | Primary | Android crash reporting, iOS data handling and pricing model. |
| <a id="s9"></a>[s9] | [atvTools on Google Play](https://play.google.com/store/apps/details?id=dev.vodik7.atvtools) | Google | Primary | Ad-supported listing, in-app purchases, Data safety panel and update date. |
| <a id="s10"></a>[s10] | [atvTools on the App Store](https://apps.apple.com/us/app/atvtools/id1661419573) | Apple | Primary | iOS price, iOS version, minimum iOS version and privacy label. |
| <a id="s11"></a>[s11] | [Tellyscope README](https://github.com/man15h/tellyscope/blob/main/README.md) | Tellyscope repository | Primary | Features, safety rules, supported platforms, privacy and build flavours. |
| <a id="s12"></a>[s12] | [Tellyscope changelog (0.17.0)](https://github.com/man15h/tellyscope/blob/main/CHANGELOG.md) | Tellyscope repository | Primary | 0.17.0 changes, including remote modes, dependency warnings and install fallback. |
| <a id="s13"></a>[s13] | [Tellyscope on Google Play](https://play.google.com/store/apps/details?id=app.tellyscope) | Google | Primary | Store listing, Data safety panel, supported devices and list count. |
| <a id="s14"></a>[s14] | [tellyscope-devices list repository](https://github.com/man15h/tellyscope-devices) | Tellyscope project | Primary | List provenance, MIT licence of the data repository and logo licensing rules. |
| <a id="s15"></a>[s15] | [CleanYourTV](https://github.com/Gathin23/cleanyourtv) | Gathin23 | Primary | Upstream per-model debloat lists used by both TV Tools and Tellyscope (MIT). |

Community posts and store reviews were read while preparing this comparison, but they are not used to support a feature row: they describe single devices rather than documented behaviour.


## Maintaining this page

Every table and graphic is generated. To correct a row, edit `docs/comparison/data.json` and run `python scripts/comparison/generate.py`. To change the narrative, edit `scripts/comparison/comparison.md.tmpl` or `scripts/comparison/readme-section.md.tmpl`. The step-by-step guide, including how to add a source or bump a version, is in [docs/comparison/README.md](comparison/README.md).
