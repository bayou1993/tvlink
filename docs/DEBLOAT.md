# Debloat & clean

TV Tools can disable a curated set of unwanted packages on a connected TV. The
screen is under **Tools → Debloat & clean** (`debloat` route) and works over the
same ADB connection as the rest of the app.

## Where the lists come from

All bundled data lives in `app/src/main/assets/debloat/`:

- `index.json` — 529 TV models, each with an `id`, `tv`, `brand`, `os`, `notes`
  and the name of its list file.
- `lists/<id>.txt` — one `debloat.txt` per model. Package names are plain lines;
  `#` comments are either short group headings or documentation; a trailing
  `# note` is shown next to the package in the app.
- `ATTRIBUTION.txt` — the MIT notice.

The lists are vendored from [CleanYourTV](https://github.com/Gathin23/cleanyourtv)
(MIT). Attribution is kept in the assets folder and in the app's links card.
Tellyscope (GPL-3.0-only) inspired the workflow but no Tellyscope code was copied;
this feature is clean-room Kotlin.

## What it actually does

1. Reads `ro.product.model`, `ro.product.manufacturer`, `ro.product.device` and
   `ro.build.version.release` in one shell call and scores every bundled profile.
   If nothing scores high enough, the first profile is shown as a placeholder and
   **Change list / Choose your TV** opens the searchable picker.
2. Reads `pm list packages` and `pm list packages -d` so the screen shows which
   packages are installed and which are already disabled.
3. After confirmation, runs `pm disable-user --user 0 <package>` once per selected
   package, on `Dispatchers.IO`, with progress and a Cancel button.
4. Records every attempt in `filesDir/debloat_history.json` (`AtomicFile`, capped
   at 500 records, scoped to the connected TV by its preference host) and offers
   **Undo last** and **Restore all** for that TV.
5. Restores with `pm enable <package>` only.

**Nothing is ever uninstalled.** Failed and partial operations are counted in the
result message. The history stores the last action per package, so a later
successful re-enable removes that package from the restore set.

## Safety policy

`data/Debloat.kt` enforces a local blocklist that no bundled list can override:

- Core Android packages (`android`, `com.android.systemui`, `com.android.settings`,
  installers, permission controllers, `com.android.shell`, Bluetooth/phone/radio
  providers, `com.google.android.gms`, `com.google.android.gsf`) are `CORE`.
- The known home launchers (Google TV, Leanback, MiTV, MBox, the Jio/Iwedia
  launcher) are `HOME`.
- Both groups are **protected**: their checkboxes are disabled and disable/restore
  skip them. Use the Apps tab if you deliberately want to touch one.
- Packages whose names contain `launcher`, `setup`, `inputmethod`, `keyboard`,
  `remote`, `bluetooth`, `audio`, `tvinput`, `tuner`, `settings` or `vending` are
  marked `CAUTION`; everything else is `SAFE`. The badge has an accessible
  explanation.

Package names are shown as labels for now; there is no on-TV label lookup helper.
The note from the list file is the best description available in the UI.

## Adding a list

1. Add `lists/<id>.txt` in the CleanYourTV `debloat.txt` format: one package per
   active line, optional trailing `# note`, short `# group` headings.
2. Add a matching entry to `index.json` with the same `file` name and the model,
   brand, OS and notes from CleanYourTV. Keep `source`, `sourceUrl` and
   `license` as they are.
3. Keep `ATTRIBUTION.txt` in sync with any new upstream files.

`DebloatParserTest`, `DebloatMatcherTest` and `DebloatSafetyTest` cover the parser,
profile matching and the safety/restore-set rules; they run as plain JVM tests with
`./gradlew testDebugUnitTest`.
