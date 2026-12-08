# Developer feedback notes

> **Private working notes. Not for publishing, not for GitHub issues.** No usernames, links to individuals or raw reports are kept here. This file summarises themes so they can be triaged later.

Source material: the competitor research package supplied for this documentation task (community threads and store reviews read during that research), the repository's own changelog, and `docs/COMMUNITY-STABILITY-TESTING.md`. Nothing here has been reproduced on a device for this document.

## 1. Confirmed bugs (reproducible, in the current tree)

None newly confirmed during this documentation task. No app code was run against a TV, and no logs were collected. The existing verification plan in `docs/COMMUNITY-STABILITY-TESTING.md` is still the place to confirm network switching, reconnect, APK picking and mirroring behaviour.

## 2. Previously resolved problems

Drawn from the 2.2.5 and 2.2.6 changelogs:

- Install failures that gave no failure point — 2.2.5 added stage, byte, speed, ETA and retry reporting.
- Uploads always landing in `Download` — 2.2.5 remembers a chosen folder per TV.
- A connected TV overwriting the app's theme with a saved per-TV theme — 2.2.5 unified the look.
- Stable builds naming "TV Tools Beta" in Android settings — fixed in 2.2.6.
- Missing translations in the 2.2.5 screens — fixed in 2.2.6, with lint now failing on missing translations.

## 3. Unverified user complaints

Reported in community threads or reviews, not reproduced here:

- Connection drops on cheap boxes that allow only one ADB client at a time. A known ADB limitation, not necessarily an app bug; the connection doctor should explain it.
- Slow icon loading on large app lists over weak Wi-Fi. Historical, partly addressed by lazy loading and size limits, but unmeasured.
- Mirroring stalls on some firmware. The app falls back to screencap; the reason is shown, but quality differs.
- A competitor was reported to cause a boot loop on one TCL model during aggressive debloating. This is a single anecdote about a different app and must not be repeated as a general claim. For TV Tools, it is a reminder that debloat copy must keep emphasising disable-only and restore.

## 4. Feature requests seen in the wild

- iPhone support. Large, out of scope for now; the comparison states Android only.
- Google Play distribution. F-Droid packaging is being prepared; Play is not planned in the docs.
- Casting with Google Cast. The roadmap notes it needs a Cast receiver.
- More languages. 2.2.6 covers six; requests exist for others.
- Per-app network usage, closer to what Tellyscope shows. Currently `Unknown` for TV Tools in the comparison.

## 5. Subjective design preferences

- Some users prefer a denser remote with fewer tabs; others want a full touchpad. The layout editor exists for this, but discoverability is the complaint.
- "Too many features" appears alongside "missing feature X" — the tool catalogue and Quick tools are the intended answer.
- Theme naming is liked; per-TV looks confuse a few users who expect one global theme (unified in 2.2.5).

## 6. Potential future opportunities

Ranked only by fit with the existing product, not by effort:

1. **Dependency warnings in debloat**, comparable to Tellyscope's list-driven "what breaks" lines. TV Tools currently shows caution badges by package name, not per-app consequences. This is the clearest, most defensible gap.
2. **Per-app resource usage** in the device monitor. The data is already reachable over ADB.
3. **A visible "verified on" note per debloat list**, so users know how old a model's list is.
4. **Improve remote layout discoverability** — a first-run hint on the Tune icon.
5. **Accessibility statement** in the README, mirroring what the app already does (TalkBack labels, 48 dp keys, contrast, reduced motion).

## 7. Competitor-specific observations

- **atvTools**: strongest cross-platform story; Android is ad-supported, iOS is paid; closed source. Its public site and its App Store listing disagree about Mac/Vision support, and its Play Data safety panel ("no data collected") sits beside a privacy policy that describes Firebase Crashlytics on Android. Both facts are recorded in the comparison without choosing a side.
- **Tellyscope**: best-documented safety model (disable-only, protected packages, history, reset) and the most transparent list provenance. Its README is unusually precise, which makes it easy to compare fairly. Still young, so rows will age.
- **Both**: neither documents rooms/groups or a macro recorder, which remain TV Tools' clearest workflow differentiators.

## 8. What to do next

- Do not open public issues from these notes without deciding they are real.
- If item 1 in opportunities is pursued, treat it as a data problem first (per-package consequence notes), not a UI problem.
- Re-read this file after the next community thread; delete anything that has been fixed or contradicted.
