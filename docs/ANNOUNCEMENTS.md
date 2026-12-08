# Publishing announcements

App versions with the Announcements button read [announcements.json](../announcements.json) from the TV Tools GitHub `main` branch whenever someone opens or refreshes **Announcements**. The button appears in the Home menu and in **Settings ΓåÆ Support & other projects**.

To publish a notice, edit `announcements.json` and add an entry to the `announcements` array. Save the change to `main` using the usual GitHub review flow. Users can read it after GitHub refreshes its public copy and they open or refresh the screen. No APK update is needed for subsequent notice changes.

```json
{
  "schema": 1,
  "announcements": [
    {
      "title": "Support update",
      "message": "A new troubleshooting guide is available in the TV Tools repository.",
      "publishedOn": "2026-11-29"
    }
  ]
}
```

- Keep `schema` at `1`. Use `YYYY-MM-DD` dates. The app lists the newest dates first.
- Use plain text. Titles can be up to 120 characters and messages up to 2,000 characters. For multiple lines, write `\n` in the JSON message. Links are shown as text.
- Keep the file in UTF-8 at 64 KiB or smaller with at most 20 notices. Use an empty array when there are no current notices.
- The feed is public. Include information intended for everyone using the app.

The feature is a read-only feed. It does not send push notifications, run in the background, or collect reader data. TV control continues to work on the local network when GitHub is unreachable.
