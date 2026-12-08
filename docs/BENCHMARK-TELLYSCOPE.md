# Tellyscope benchmark — what TV Tools can adopt

Inspected clone: `man15h/tellyscope` (v0.17.0). Tellyscope is **GPL-3.0-only**; TV Tools is **MIT**. Treat this as a design/architecture reference and re-implement cleanly. Do not paste GPL source into TV Tools.

## Bottom dock (implemented)

- Minimal flat bar using `surfaceContainerHigh`, transparent `NavigationBar`, no divider.
- A 60 dp circular Remote button rises 30 dp into a notched top edge; notch radius 36 dp, 6 dp fillets.
- The Remote is an action, not a selected tab; its centre slot keeps the labels evenly spaced.
- Disabled state stays in place (no layout shift) when offline.
- TV Tools version: `ui/common/TvDock.kt`, clean-room implementation using `NavigationBar` (M3 1.3 has no `ShortNavigationBar`), with Tools/Apps(guest), Remote, Info.

## Adoption status (v2.2 pass)

| Idea | Status | Where |
|---|---|---|
| Minimal notched dock + raised Remote | Done | `ui/common/TvDock.kt` |
| Phone-off-Wi-Fi vs TV-offline states | Already present | `LanNetworkMonitor`, `ConnectionStatus.NO_NETWORK`, disconnect banner |
| Install-kind preview (new/update/reinstall/downgrade) | Done | `InstallKind.kt`, `ToolsViewModel`, `InstallProgressCard` |
| Tabular numerals | Done | `StatNumber` / `StatValue` / `StatUnit` in `Theme.kt` |
| Sticky destructive dialogs | Already enforced by busy guards | `AppsViewModel`, `ToolsViewModel` |
| Redacted bug report | Already present | `DiagnosticReportScreen` |
| ADB fingerprint / access | Done (fingerprint + revoke guide) | `ui/access/DeviceAccessScreen.kt` |
| Stats gate during changes | Done | `DeviceViewModel` skips polling while `isTransferActive` |
| Fresh session after SAF picker | Done | `ToolsViewModel.ensureInstallSession()` |
| Throttled progress + cancel-at-chunk + cleanup | Done | `ProgressThrottle`, `AdbFileTransfer`, `AdbClient.uploadFile` |
| Read-before-change undo | Done for app enable/disable | `AppsViewModel.AppUndo`, `AppsTab` |
| Debloat preview, groups, protected packages, history/undo | Done (per-model lists) | `ui/debloat/*`, `data/Debloat.kt`, assets from CleanYourTV (MIT) |
| Per-model debloat lists | Done (529 profiles) | `app/src/main/assets/debloat/` |
| On-TV app-label helper | Deferred | Labels are package names for now |
| Batched `pm`/`stat` reads | Already present | `AppsViewModel`, `DeviceInfoProvider` |
| Signed remote lists | Deferred | Needs a distribution server and key rotation; no list to consume yet |
| 5 s reconnect + logout hold | Done | `ConnectionRecovery`, `ConnectionRetryPolicy` |
| On-TV helper / UHID pointer | Deferred | Needs a second DEX, `/dev/uhid`, and scrcpy-derived Apache-2.0 review |
| Kadb migration | Not recommended | Full ADB-layer rewrite with no user-visible gain |
| Two-flavor GitHub/Play build | Deferred | Product decision, not a reliability fix |

## Remaining ideas (not yet scheduled)

- Running / Installed / Built-in app split with swipe tabs.
- Reset TV / restore everything with partial-failure reporting.
- Private DNS validation with rollback; animation-speed tweak.
- Open a file on the TV with player fallback.

## Reliability lessons that map to TV Tools

- Connection lifecycle owns retries and port re-resolution, not the UI.
- Pause polling while a change runs; resume and reread afterwards.
- Every long action has progress, cancel and a deterministic cleanup path.
- Read state before changing it; record history before the first change.
- Distinguish “unknown” from “zero” in stats and free space.

## CleanYourTV

The official `Gathin23/cleanyourtv` project is **MIT** and public (`github.com/Gathin23/cleanyourtv`, site `cleanyour.tv`). It ships no store app; it is a repo + scripts + prompt. The `tv.cleanyour.app` phone app is a separate MIT community project by `udhaykumarbala`.
