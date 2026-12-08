# Changelog

All notable changes to TV Tools are documented here.

The project follows [Semantic Versioning](https://semver.org/): `MAJOR.MINOR.PATCH`.
Versions before 1.2 were development milestones and were not published as signed releases.

## [2.2.6] - 2026-12-07

### Fixed

- Every string added in 2.2.5 is now translated into German, Hindi, Russian, Marathi, French and Spanish, and the older 2.2.0 screens that had stayed in English are translated into German, Spanish, French and Hindi.
- Stable builds no longer tell you to open "TV Tools Beta" in Android settings when the local-network permission is blocked.
- Android lint now reports zero missing translations, so the check stays green.

### Changed

- The Telegram channel URL is shared by every locale instead of only some.

## [2.2.5] - 2026-12-04

### Added

- Tweaks destination in the dock: live storage, RAM, CPU, network and uptime for the connected TV, with one-tap links to TV tweaks, debloat and the storage analyzer.
- "Add more" tile on the device overview, opening the full tool catalogue to pin or unpin quick tools.
- Detailed APK install progress with app/package/version, stage, percentage, bytes, speed, ETA, failure point and retry.
- TV tweaks screen: Private DNS ad blocking (`dns.adguard-dns.com`), faster system animations, one-tap cache clearing, screenshot capture, and restart/sleep.
- Custom remote app shortcuts: add up to eight TV apps to the remote and launch any of them with one tap, with real icons pulled from the TV when available.
- Custom debloat list sources: keep the bundled CleanYourTV catalog or point the app at your own HTTPS folder containing `index.json`, with offline cache fallback and attribution.
- In-app announcements fed from `announcements.json`, with a beta test notice linking the Telegram group.
- Four additional named themes: Sand, Rose, Ocean night and Graphite, each with its own palette, plus matching quick looks.
- One unified theme: the appearance picker now writes a single global look, and connecting a TV no longer overwrites it with a saved per-TV theme.
- Landscape remote: the tool icons move into the More sheet and the pad sits beside the keys so nothing is squeezed.
- Paper white theme and seven more appearance presets; twelve quick looks in total.
- Debloat & clean screen with 529 per-model package lists from CleanYourTV (MIT), package preview, group selection, protected-package guard, per-TV history, undo last, and restore all. It only disables with `pm disable-user`; nothing is uninstalled.
- Install-kind preview before upload: new install, update, reinstall, or a blocked downgrade.
- Cancel button for the upload phase of an install.
- Links to CleanYourTV (official), the community CleanYourTV app on F-Droid, and Tellyscope, plus a safety checklist.
- Device access screen showing this phone's ADB SHA-256 fingerprint, current endpoint, and how to revoke access on the TV.
- Undo for disabling or enabling an app.
- Tabular numerals for live stats so values do not jitter.
- Community & Support page with a Telegram community card, feedback links, project links and share action.
- Opt-in setting for update checks on launch (off by default).

### Changed

- Remote button in the dock now uses a larger, bolder signalling-remote icon on a clean bar, and the selection pill slides between destinations.
- The remote's portrait pad is a fixed height, so the D-pad, navigation and volume rows sit together instead of floating apart.
- The dock now gives the Remote a real middle slot: five equal destinations, a 60 dp button centred on the bar's top edge, and a round notch with rounded fillets cut into the surface around it.
- The selection pill now hugs the icon only, leaving the label clear, and the button sits flat in the notch instead of casting a grey ring into the gap.
- The launcher icon now uses the new pixel TV + remote artwork for both adaptive and legacy icons.
- Uploads can go to any folder on the TV, chosen with a folder browser and remembered per TV, instead of always landing in Download.
- Apps and Files keep their chosen sort (and Files its grid/list view) across launches.
- The phone stays awake while an APK is being copied, pushed and installed.
- Launchers marks the launcher the TV is currently using and refreshes when you come back from the TV's settings.
- The in-app update sheet lists the tighter remote, chosen upload folder and remembered sorting.
- Pull the device screen down and the TV artwork, name and connection status expand into a half-screen hero.
- New pixel TV + remote artwork across the app, README and repository preview.
- Settings keeps daily options on the surface and folds setup, device access, list source, maintenance and updates into one Advanced card; the device menu does the same for the TV look and palette actions.
- "Add more" and every pinned quick tool in a row now share the same height.
- First-run customisation step: pick a theme, accent, haptics and reduced motion before connecting; light lavender is now the default look to match the icon.
- Launchers screen: shows the TV's current home app, marks installed recommendations, links Projectivy, tvOS Launcher and Clean YourTV to their official pages, and opens the TV's Home settings without switching anything automatically.
- Quick tools default to Install, Upload files, File manager, Music and Tweaks; existing customised grids are kept.
- Debloat & clean is reduced to the essentials, and an already-disabled package can now be re-enabled from its row.
- The apps list appears as soon as packages are listed; sizes, versions and icons stream in afterwards instead of blocking the screen.
- App icons load again on TVs where the size lookup fails: the 48 MB budget accepts unknown sizes and a failed pull is retried once.
- Android 17: if the new local-network permission is denied, the home screen now explains it and offers Allow / Open settings instead of silently finding no TVs; the report also records the permission state.
- Diagnostics now keep a rolling event journal (startup, ADB changes, install and upload failures) alongside the last crash; the report can include this app's last 200 log lines on request and is shared manually, never uploaded. Failure snackbars in Tools and Apps offer a Report action.
- Landscape now uses a 48 dp header and an icon-only dock, and the remote splits into pad + keys side by side instead of squeezing the pad.
- One appearance picker: a theme chosen in Settings or setup stays the same in every screen and across reconnects.
- The device name sits at the top-left with a small TV badge, like Tellyscope, instead of a centred title block.
- Home shows a live storage / CPU / memory / network card for the connected TV.
- Debloat lists only packages actually installed on the TV by default, with a "Show not installed" filter, and package rows are nested under their group with a guide line.
- Settings is rebuilt as grouped cards with expandable details; the overlapping divider sections and duplicate "Advanced" headings are gone.
- The remote fits on one screen without scrolling: the channel row is removed, secondary cards (now playing, app shortcuts, quick keys) moved to a "More" sheet, and custom app tiles sit under the volume row.
- Home scrolls as one page, so the saved and discovered devices are always reachable.
- Device information loads in one ADB round trip instead of six.
- The Telegram link now points to @avithegod_github throughout the app.
- Remote is a bottom-navigation destination; Shell and Installed Apps moved into the Tools feature list.
- Large APKs use the acknowledged upload path with an on-TV size check and a size-aware install timeout.
- Install and transfer errors are more specific (storage, invalid APK, signature, downgrade).
- Connection recovery retries every 5 seconds while the TV is unreachable, and holds after two authorization refusals instead of prompting in a loop.
- TV discovery is more resilient: the Android 17 local-network permission is requested, mDNS holds a multicast lock, a failed network-bound NSD listener retries unbound, pairing-only adverts stay visible, and the last known endpoint is probed directly.
- Stats polling pauses during a file transfer so it never competes with the ADB stream.
- The install card shows the kind of install and only offers Cancel while the upload can still be stopped.

### Fixed

- Tapping a dock destination no longer flashes a dark ripple across the whole slot.
- Debloat checkboxes are a normal size and the whole row toggles selection.
- Installing APKs larger than ~150 MB no longer drops at around one percent.
- Install retries do not re-upload a verified APK.
- A cancelled or dropped upload removes its temporary staging file from the TV and its cached copy from the phone.
- The ADB session is re-established after the system file picker if it was torn down.
- A blocked downgrade or a failed preflight no longer leaves a picked APK in the phone cache.

## [2.1.0] - 2026-11-30

### Added

- Key sound intensity (Light / Medium / Strong) and a 0–100% volume slider in Settings → Remote → Advanced, applied to soft key clicks.

### Changed

- The D-pad dial is now a true symmetrical circle; expressive shapes now affects only the press spring.
- Channel up/down and 0–9 now share one compact horizontal row below Back, Home and Menu.

### Fixed

- Long file transfers no longer drop around the one-minute mark: the idle watchdog resets on progress and TV acknowledgements have explicit deadlines.
- Upload READY/ACK waits keep the transfer alive; cancelling a transfer no longer tears down the ADB session.
- Certificate-only ADB identity state recovers instead of refusing to connect; downloads compare the exact byte count.
- Reconnects stay on the TV the user selected across network changes.

## [2.0.0] — 2026-11-29

### Added

- Guided TV setup with help for discovery, manual connection, and wireless pairing. First launch also offers language, theme, accent, and motion preferences.
- In-app language selection for English, Russian, Spanish, Hindi, French, and German.
- Install APK remembers the last location across launches when the Android document provider can reopen it.
- Local diagnostic ZIPs with a preview, selected attachments, and an optional remote layout. The remote editor can also export a layout as JSON.
- In-app release notes and GitHub release checks on startup for GitHub builds.

### Changed

- The remote groups Back, Home, and Menu together. Key size, spacing, appearance, and Home previews can be adjusted.
- TV commands that clear data, disable apps, or uninstall apps show the destination TV and expire if the connection changes.
- SFTP verifies the server’s trusted SHA-256 fingerprint before sending credentials. Android Keystore protects the ADB identity at rest.
- VersionCode 17 / versionName 2.0.0.

### Fixed

- Refresh discovery and invalidate stale TV connections when the local network changes, while keeping saved TVs and settings.
- Recover interrupted ADB sessions while the app is in use with bounded retries and a manual reconnect option.
- Keep music uploads and playback attached to the selected TV while showing transfer progress.

Thanks to [Zidar05](https://github.com/Avithegod2010/TV-Tools/issues/11) for daily testing and reporting connection, installer, and localization improvements.

## [1.9.0] — 2026-11-15

### Added
- **Remote layout editor (per TV):** 1/2/3-column key grid, D-pad size from 200–340 dp,
  show/hide media, quick-key, navigation, app and volume sections, reorder quick keys, and a
  one-handed mode that docks the pad at the bottom of the sheet. Changes preview live and are
  saved to the TV's profile.
- **New remote skins:** Glass (translucent dial), Neon (glow + cyan keys), Media-first (giant
  now-playing card and transport) and a Classic physical remote body. Expressive mode adds a
  scalloped D-pad and springy press feedback; reduced motion turns it off.
- **Per-TV theme profiles:** accent, light/dark/AMOLED, remote skin, font size, density,
  contrast, colour-blind palette, motion, sound pack and kids theme now save together per TV and
  apply automatically when that TV opens. Save/refresh/forget from the device menu.
- **Home dashboard:** pinned TV hero card with manual live preview and now-playing, long-press
  to pin/reorder/remove saved TVs, pinned macro tiles, and room ordering.
- **Type & accessibility:** Compact/Comfortable/Spacious density, 80–200% text, high contrast,
  colour-blind-safe status colours, TalkBack-labelled switches, 48 dp minimum keys.
- **Sound packs:** Soft, Mechanical and TV beep, independent of haptic strength.
- **Kids theme:** oversized playful palette, bigger text and automatic guest-mode locking.
- **Portable looks:** share the current look as text or import one from the clipboard.
- **Widgets & notification:** now-playing widget with transport buttons, a resizable remote
  widget, and a media notification with previous / play-pause / next.
- **Tablet & foldable:** two-pane device content + always-visible remote on wide screens.
- **Hindi and Marathi resources** (widgets and playback strings) with full RTL support.
- **Brand mark** in the home header and empty states.

### Changed
- VersionCode 13 / versionName 1.9.0.

### Fixed
- **Fast mirroring actually reaches video rates.** `screenrecord` now streams over the
  raw ADB `exec:` service instead of a PTY `shell:` stream, which was inserting `\r`
  bytes into the H.264 elementary stream and forcing the 0.5 fps snapshot fallback.
  The mirror decoder also re-sends the first IDR so static TVs paint immediately.

## [1.8.2] — 2026-11-08

### Added
- **New adaptive app icon:** a bold TV + remote mark on a deep-green gradient, with matching
  Remote and monochrome launcher variants.
- **Smooth mirroring:** `screenrecord` H.264 at 640×360 (Fast), 854×480 (Balanced) or
  1280×720 (Sharp), decoded straight to a TextureView with MediaCodec. The old
  screencap/PNG loop remains as a fallback for TVs that block `screenrecord`.
- Mirror quality selector in the top bar; the fps counter now reflects decoded frames.

### Fixed
- Mirroring no longer spends ~1 s encoding a full-resolution PNG per frame (measured
  0.6–1 fps); the low-resolution video path is smooth on the same TV.

### Changed
- VersionCode 12 / versionName 1.8.2.

## [1.8.1] — 2026-11-07

### Fixed
- **Remote lag on older TVs.** TV Tools now pushes a ~2 KB injector to the TV and
  keeps it running under `app_process`; each key press is a line on an existing
  pipe instead of starting a new `input`/ART process. On the Amlogic JHSD200 this
  removes the largest remaining per-press delay. The injector only listens on the
  app's private ADB stream, exits on disconnect, and falls back to the previous
  input shell on TVs that block `app_process`.
- VersionCode 11 / versionName 1.8.1.

## [1.8.0] — 2026-11-07

### Added
- **Connection watchdog & auto-reconnect:** a heartbeat over the input shell checks the TV every
  15 seconds; two failures trigger a reconnect, and a successful reconnect shows a snackbar. A
  screenshot that hits a silent socket drop retries once instead of failing with a cryptic error.
- **Music v2:** MediaStore title/artist/album/duration, a real queue with *Play next* /
  *Add to queue*, a queue sheet, queue-aware next/previous, and a **persistent mini-player** on the
  device screen so controls stay available on Tools/Apps/Shell/Info.
- **Gallery v2:** per-TV folders, date-grouped timeline, multi-select share/delete, and
  **Show on TV** (pushes a capture to the TV and opens it there).
- **Performance card** in Settings: local cold-start time (process → first frame) and a
  frame-time jank percentage, with reset. Nothing is uploaded.
- AndroidX ProfileInstaller, so library baseline profiles are installed on first launch.
- F-Droid fastlane metadata, `docs/FDROID.md`, `docs/CI.md` and `docs/PERFORMANCE.md`.
- Instrumentation launch smoke test and a manual/weekly emulator workflow.
- CI now builds an unsigned release APK and runs lint as a separate, non-blocking job.

### Changed
- **targetSdk 35** with an edge-to-edge pass (onboarding insets, bottom-sheet navigation padding).
- Music scanning uses Android's MediaStore first; the old `find` walk is a capped fallback, so
  the list no longer waits on a huge Downloads folder.
- Per-TV screenshots live in `files/screenshots/<model>/`; legacy captures stay readable under
  *Unsorted*.
- VersionCode 10 / versionName 1.8.0.

### Fixed
- Details in the remote, Stats tab and screenshots no longer sit on a dead ADB socket without
  telling the user.
- Clearing the screenshot gallery now deletes per-TV folders too.

## [1.7.0] — 2026-11-06

### Added
- **Screenshot retention:** choose how many captures to keep (10 / 25 / 50 / 100 / unlimited).
  Older screenshots are deleted automatically; the gallery can also be cleared from Settings.
- **Customisable Tools tab:** pin the tools you actually use, search the full catalogue in
  **All features**, and pin or unpin anything with one tap.
- **Music player redesign:** Material You tonal cards, generated cover art, search, sort by name
  or size, multi-track upload, a now-playing bar with progress and play/pause/next/previous, and
  a shuffle button.

### Changed
- **Remote latency:** key presses and text now go through one persistent ADB input shell instead
  of opening a new shell for every press. Press-and-hold repeats drop extra events instead of
  building a backlog, and the input channel is pre-opened when the remote sheet appears.
- Remote status polling is slower (12 s) and pauses for 3 s after any input, so
  `dumpsys media_session` can no longer delay key presses.
- Info-tab stats polling pauses while the remote sheet is open.

### Fixed
- The app no longer captures a TV screenshot in the background every 20 seconds. Screenshots are
  taken only when you tap **Take screenshot**, and the home thumbnail updates from that capture.
- Entering the Tools tab no longer triggers an automatic screenshot.

## [1.6.1] — 2026-11-06

A quality-only release: no new screens, but a much smaller APK and a real test/CI net.

### Added
- 45 JVM unit tests covering the ADB/media parsers, endpoint parsing, WOL packets, macro and
  quick-key codecs, package listings and the crash-report formatter.
- GitHub Actions workflow that runs the unit tests and assembles a debug APK on every push and PR.
- Gradle wrapper scripts so the project builds with `./gradlew` on any machine and in CI.
- Local crash capture (`Diagnostics`) with a **Copy diagnostics** button in Settings. Reports stay
  in app-private storage and are never uploaded.
- `CHANGELOG.md`, `CONTRIBUTING.md`, `SECURITY.md`, issue/PR templates and release docs.
- Dependabot configuration for Gradle and GitHub Actions updates.

### Changed
- **APK size: 23.5 MB → 12.0 MB** (−49%) with R8 code and resource shrinking. Keep rules cover
  libadb, Conscrypt, the repackaged Bouncy Castle, JSch and ZXing.
- The 2,200-line `RemoteControlSheet.kt` is now split into `RemoteControlSheet` (orchestration),
  `RemotePads` (D-pad, touchpad, gesture, gamepad) and `RemoteDialogs` (keyboard, macros, media,
  history, power), with shared key codes in `RemoteKeys`.
- Custom remote controls expose button semantics, so TalkBack can focus and activate them.
- The Settings footer reads the installed version instead of a hard-coded string.
- Media polling in the remote now runs every 6 s (was 4 s) and pauses during broadcast.
- AGP 8.5.2 → 8.7.3, Kotlin 2.0.20 → 2.0.21, Compose BOM 2024.10.01, lifecycle/navigation/datastore
  patch updates.

### Fixed
- Settings showed a stale hard-coded version in the footer.
- CI installs the Android 35 platform and build tools explicitly instead of relying on the runner image.

## [1.6] — 2026-11-05

### Added
- **Connect:** QR handoff, opt-in auto-connect, network map, connection score, hotspot guide,
  IPv6 + custom ports, remembered pairing ports, wake scheduler, batch connect, rooms & groups,
  guest mode, connection doctor and an mDNS service browser.
- **Remote:** live keyboard, voice typing, Assistant key, macro recorder, per-app shortcut rows,
  now-playing card with seek, sleep timer with volume fade, ring-the-TV beep, custom quick keys,
  gesture pad, gyro air mouse, multi-touch trackpad, physical gamepad mapping, broadcast to a room
  or all TVs, key history with undo, and a floating overlay bubble.
- New ADB helpers for key combinations, Assistant, mouse events, foreground app, media sessions,
  relative seek and media volume.

### Changed
- Remote sheet content scrolls, so every mode fits on small phones.

## [1.5] — 2026-11-05

### Added
- Live TV thumbnail, radar discovery animation, shared-element transitions, AMOLED theme and
  automatic day/night theme.
- Per-TV accent colors and a palette sampled from the TV screen.
- Four remote skins and three launcher icon variants.
- Screenshot gallery, grid/list file manager and animated health rings.
- Haptic profiles and optional key-click sounds.

## [1.4] — 2026-11-05

### Added
- Labs: DLNA casting, SFTP browser, speed test, live TV inputs, mouse & keyboard, health monitor,
  TV users, IR blaster, kids mode, launchpad and WorkManager automations.
- External app-data backup and AES-256-GCM encrypted backup export/import.
- Wake & reconnect, ambient mode and screen-timeout controls.

## [1.3] — 2026-11-04

### Added
- Channel keys and a 0–9 pad, gamepad mode, screen recording and a music manager.
- Real app icons, batch app actions, phone-app install and multi-file/folder upload.
- Remote moved into the top app bar.

### Fixed
- APK size lookup on strict TV `adbd` builds.

## [1.2] — 2026-11-04

### Added
- App backup/restore with split-APK support, storage analyzer and a multi-TV dashboard.
- Multi-select file operations, download queue and previews.
- Quick Settings tile, home-screen widget and onboarding.
- Signed release builds.

## [1.1] — 2026-11-04

### Added
- Initial public source drop: wireless ADB connect/pair, app management, file manager, shell,
  device info, screen mirroring, share-to-TV, power/Wake-on-LAN and the first Compose remote.
