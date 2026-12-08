# Replies to common questions

> Drafts, not posted. Keep answers short, specific and free of marketing language. If you do not know, say so.

## "Is it free? What is the catch?"

Yes, free. MIT licensed, no ads, no tracking, no account, no paid tier. The catch is that it is a one-person project: there is no support contract and no iOS version.

## "Why does it need ADB / debugging?"

ADB is the only way to control a TV from another device without installing something on the TV. That is the same mechanism `adb` on a laptop uses. Enable debugging on the TV, pair once, and turn it off when you are done if you prefer.

## "Is this safe? Could it brick my TV?"

The app only sends ADB commands the TV already accepts. Debloat is the risky part of any of these tools, so TV Tools only disables built-in apps with `pm disable-user`, never uninstalls them, protects the packages a TV needs to boot and stay on Wi-Fi, and keeps a per-TV history with undo and restore. Nothing is installed on the TV itself.

## "How is this different from atvTools?"

atvTools has an iPhone app and a very polished cross-platform client; TV Tools is Android only. TV Tools adds rooms and groups, scheduled Wake-on-LAN, a remote layout editor with per-TV looks, install progress, backups and a wider set of maintenance tools. atvTools also offers uninstall for pre-installed apps, which TV Tools deliberately does not do in its debloat flow. There is a sourced comparison: https://github.com/Avithegod2010/TV-Tools/blob/main/docs/COMPARISON.md

## "How is this different from Tellyscope?"

Tellyscope is smaller and more narrowly focused on debloating, with an excellent safety model: disable-only, protected packages, dependency warnings, history and a one-tap reset. TV Tools covers more of the everyday workflow around the TV. Both are open source; TV Tools is MIT, Tellyscope is GPL-3.0.

## "Does it work with Fire TV?"

Yes, over the legacy ADB port 5555. Fire TV setup steps are in the README. Some features depend on the TV's Android version, and heavily customised firmware can vary.

## "Mirroring is black / recording is black"

That is DRM. Netflix, Prime Video and similar apps block capture at the OS level, so no ADB-based tool can record them. Some firmware also blocks unprotected video. Screenshots of normal screens work.

## "Why is it not on Google Play?"

It is distributed as a signed APK on GitHub, and Obtainium can keep it updated. F-Droid packaging is being prepared; it is not published there yet. I would rather ship where I can sign and verify the build myself.

## "Does it collect anything?"

No analytics, no telemetry, no ads, no account. The ADB key stays on the phone. The only network calls are to your TV, plus an update check that is off by default. [Security policy](https://github.com/Avithegod2010/TV-Tools/blob/main/SECURITY.md)

## "The translation is wrong in my language"

Tell me the screen and the correct wording, or open an issue. 2.2.6 was specifically a translation release, so corrections are welcome and will ship in the next patch.

## "Will you add iOS / Play Store / feature X?"

Possibly, but I do not promise dates. Open an issue with the use case; features that fit the "one app for the whole TV workflow" idea are more likely to land.

## "Your comparison is biased"

It is written by the developer of one of the apps, and it says so at the top. Every row links to a source, Unknown is used where a project did not document something, and corrections are applied to the dataset. If a row is wrong, send the link.
