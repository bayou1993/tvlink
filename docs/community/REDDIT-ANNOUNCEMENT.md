# TV Tools 2.2.6 — announcement draft

> Draft only. Nothing here has been posted. Check every link and the subreddit rules before publishing.

---

**TV Tools 2.2.6 is out — and it is a translation release, not a feature release**

Hi, I'm Avi. I build TV Tools, a free Android app that controls an Android TV, Google TV, Xiaomi TV or Fire TV from your phone over Wi-Fi. No root, no PC, no account.

This update is small on purpose. 2.2.5, four days earlier, was the big one: debloat with per-model lists, detailed APK install progress, TV tweaks, and more themes. 2.2.6 goes back over that work and translates it properly. **No features were removed.**

**What changed in 2.2.6**

- Every string added in 2.2.5 is now translated into German, Hindi, Russian, Marathi, French and Spanish.
- The older 2.2.0 screens that had stayed in English are translated into German, Spanish, French and Hindi.
- Stable builds no longer tell you to open "TV Tools Beta" in Android settings when the local-network permission is blocked.
- The Telegram link is now shared by every language.

**If you are new to TV Tools**

It does the jobs you would otherwise need `adb` on a laptop for:

- A real remote, with a D-pad, touchpad, pointer, gamepad, keyboard, voice typing, macros and quick keys you can arrange yourself.
- Install APKs, split APKs and `.apks`/`.xapk` bundles, with the stage, speed and failure point shown while it runs.
- Browse the TV's files, upload to any folder, back up apps, and restore them later.
- Debloat with 529 per-model lists. It only disables built-in apps, never uninstalls them, and you can undo or restore everything.
- Screen mirroring with tap and swipe control, screenshots and recordings.
- Rooms and groups, scheduled Wake-on-LAN, and a connection doctor when a TV will not pair.
- Twelve themes, per-TV accent colours and a portable "look" you can share as text.

**The honest notes**

- Android phone only. There is no iPhone app.
- It is an ADB client. You have to enable debugging on the TV once, and you should only do that on a TV you trust.
- Mirroring and recording cannot capture DRM video such as Netflix. The TV blocks it, not the app.
- It is not on Google Play. The signed APK comes from GitHub, and Obtainium can keep it updated.

**Download**

GitHub: https://github.com/Avithegod2010/TV-Tools
Latest release: https://github.com/Avithegod2010/TV-Tools/releases/latest
This release: https://github.com/Avithegod2010/TV-Tools/releases/tag/v2.2.6
Telegram: https://t.me/avithegod_github

Free, MIT licensed, no ads, no tracking. If something is wrong or missing, tell me here or open an issue — I read both.

I also compared TV Tools with two other ADB toolboxes, atvTools and Tellyscope, row by row, and published the sources with it: https://github.com/Avithegod2010/TV-Tools/blob/main/docs/COMPARISON.md

---

## Image order

1. `docs/branding/reddit-release-announcement.png` — the release card.
2. `docs/branding/reddit-carousel/01-intro.png`
3. `docs/branding/reddit-carousel/02-remote.png`
4. `docs/branding/reddit-carousel/04-apps-debloat.png`

Four images is enough for a point release. Use the full six-slide carousel for the next feature release instead.
