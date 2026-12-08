# Diagnostics and incident reports

TV Tools records what happened before a failure, not only crashes. This is the
module behind **Settings → Advanced → Screenshots & diagnostics**, and it is
small enough to copy into another Android project.

## What is recorded

A rolling journal in app-private storage (`files/diagnostics/events-v1.txt`):

| Category | Examples |
|---|---|
| `startup` | app version and versionCode |
| `adb` | connected/disconnected, recovery status changes |
| `install` | picked APK, missing session, `INSTALL_FAILED_*` text, exception |
| `upload` | start and destination |
| crash | last uncaught exception summary (the existing crash file) |

Limits: 400 events, 240 characters per event, 120 events in the report, 64 KB
crash summary. Writing is synchronised and atomic (temp file + rename).

The optional **system log** toggle adds the last 200 `logcat` lines from this
process only (`--pid`). It is **off by default** and the user must turn it on.

## Privacy

- No report is uploaded automatically.
- LAN addresses are masked to their first three octets (`192.168.29.x`), and
  MAC addresses become `xx:xx:xx:xx:xx:xx`.
- Only this app's logs are read, never another app's.
- The report leaves the phone only through the Android share sheet, after the
  user picks a destination.

## Report flow

1. Settings → Advanced → Screenshots & diagnostics.
2. The report shows version, device, last crash and recent events.
3. Optionally enable **Include system log**.
4. **Share report** sends the text through any app (Telegram, email, GitHub).
   Existing actions still copy the report or save a ZIP with attachments.

Error snackbars in the Tools and Apps tabs carry a **Report** action that opens
this screen directly.

## Reusing it in another project

1. Copy `app/src/main/java/.../data/Diagnostics.kt`.
2. Call `Diagnostics.install(applicationContext)` in `Application.onCreate`.
3. Record the handful of events that matter, for example:
   ```kotlin
   Diagnostics.record("install", "picked ${name}")
   Diagnostics.record("adb", "no session: $reason")
   ```
4. Build the report with `Diagnostics.publicReport(context, includeSystemLog)`.
5. Add a "Share report" button that sends `ACTION_SEND` with the text.

Keep the same rules: no secrets, no other apps' logs, masked network addresses,
and no automatic upload.

## Testing

`DiagnosticsRedactionTest` covers IP/MAC masking and checks that package names
and ports survive. The journal and log capture need a device because they touch
the Android filesystem and `logcat`.
