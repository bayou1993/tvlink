# Debloat lists

TV Tools ships a local copy of the [CleanYourTV](https://github.com/Gathin23/cleanyourtv) debloat
lists (MIT licensed) and can also load lists from any HTTPS folder you control. Nothing is
uninstalled: a debloat action runs `pm disable-user --user 0 <package>`, and every change can be
undone from the app.

## What is bundled

- `app/src/main/assets/debloat/index.json` describes the lists: schema version, source, license,
  and one entry per TV.
- `app/src/main/assets/debloat/lists/<file>.txt` is the package list for that TV.
- `app/src/main/assets/debloat/ATTRIBUTION.txt` names the source project and its license.

The app matches the connected TV by model, device codename, brand and Android version. When two
lists are equally plausible it prefers the manufacturer's lists. You can always change the selected
list by hand on the **Debloat** screen.

## Host your own lists

1. Create a folder that contains an `index.json` and one text file per TV.
2. Serve the folder over **HTTPS** only. Any static host works, for example a GitHub repository
   viewed through `raw.githubusercontent.com`.
3. In TV Tools open **Debloat → Change** and paste the folder URL, ending with `/`, for example:

   ```
   https://raw.githubusercontent.com/<you>/tv-debloat-lists/main/
   ```

   Pasting the full `.../index.json` URL also works; the file name is stripped.

The app fetches `<base>/index.json` with a 15-second timeout. If the fetch fails it keeps using the
last successfully downloaded copy, and if there is no copy it falls back to the bundled CleanYourTV
lists, with a note on screen.

## `index.json`

```json
{
  "version": 1,
  "source": "CleanYourTV",
  "sourceUrl": "https://github.com/Gathin23/cleanyourtv",
  "license": "MIT",
  "devices": [
    {
      "id": "brand-model-codename",
      "tv": "Brand Model 43\" (codename, chipset), region",
      "brand": "Brand",
      "os": "Android TV 12",
      "notes": "What was disabled and what was kept.",
      "file": "brand-model-codename.txt"
    }
  ]
}
```

Only `id`, `tv`, `brand`, `os` and `file` are needed. Malformed rows are skipped, never fatal.

## `<file>.txt` format

The CleanYourTV format is a plain text file:

```text
# Optional group heading

com.example.bloatware
com.example.telemetry   # inline note shown in the app
# com.example.kept
```

- One package name per line.
- `#` at the start of a line is a group heading when short, otherwise a comment.
- A commented-out package (`# com.example.kept`) is treated as data, not a heading.
- A trailing `# note` after a package is shown next to it in the app.

## Safety

TV Tools applies its own policy on top of every list, so a third-party list cannot break a TV:

- Core packages (`android`, System UI, Settings, permission controllers, Play services, Bluetooth,
  phone) and the live Home launcher are always refused.
- Anything that looks like a launcher, setup, keyboard, remote, tuner, input or audio package is
  marked **Caution** and needs an explicit confirmation.
- The installed Home package reported by the TV is protected even when a list does not mention it.
- Disabled packages are recorded per TV with a timestamp, and **Restore** re-enables them.

If a TV misbehaves after a debloat, use **Restore** on the same screen, or re-enable the package
from **Apps**.

## Attribution

The bundled data comes from CleanYourTV, MIT licensed. Keep `ATTRIBUTION.txt` and the MIT notice
when you redistribute the lists. TV Tools' own code is not derived from CleanYourTV.
