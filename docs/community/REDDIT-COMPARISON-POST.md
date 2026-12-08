# Reddit comparison post — draft

> Draft only. This is a developer-authored comparison, so the disclosure stays at the top. Not posted.

---

**I compared TV Tools with atvTools and Tellyscope, row by row, and published the sources**

I maintain TV Tools, one of the three apps below, so treat this as a developer's comparison rather than a neutral review. I wrote it because the usual "best Android TV app" lists compare screenshots, not behaviour. Every row here is backed by each project's own README, changelog, store listing or source code, and anything a project did not document is marked Unknown instead of being scored as missing.

Full version with methodology, 80 rows and 14 sources: https://github.com/Avithegod2010/TV-Tools/blob/main/docs/COMPARISON.md

| | TV Tools | atvTools | Tellyscope |
| --- | :--: | :--: | :--: |
| **iPhone / iPad app** | ○ No | ● Yes | ○ No |
| **Price** | ● Free, MIT | ◐ Free with ads on Android, $0.99 on iOS | ● Free, GPL-3.0 |
| **Open source** | ● Yes | ○ No | ● Yes |
| **Rooms / TV groups** | ● Yes | ? Unknown | ? Unknown |
| **Macro recorder** | ● Yes | ? Unknown | ? Unknown |
| **Screen mirroring** | ● Yes | ● Yes | ? Unknown |
| **Split APKs / bundles** | ● Yes | ● Yes | ● Yes |
| **Debloat only disables, never uninstalls** | ● Yes | ○ No | ● Yes |
| **Protected packages cannot be overridden** | ● Yes | ? Unknown | ● Yes |

● yes · ◐ partial · ○ no · ? not documented (not "missing")

**What I took away from writing it**

- **atvTools** is the only one with a real iOS app, and its install-format support is the broadest. If your phone is an iPhone, the comparison is basically over. It is closed source, Android is ad-supported with a premium unlock, and the iOS app is a one-time $0.99.
- **Tellyscope** has the most careful debloat workflow of the three: disable-only, a protected list that no list file can override, dependency warnings, per-TV history, undo and a one-tap reset. It is also the smallest download and GPL-3.0. It is a young project, so expect frequent releases.
- **TV Tools** is the widest workflow: rooms and scheduled Wake-on-LAN, a remote layout editor with per-TV looks, install progress, backups, mirroring and maintenance tools in one app. Android only, no ads, MIT.

None of the three is "best". They are built around different ideas, and a higher count of yes cells does not make an app better.

**Corrections welcome.** If a row is wrong, link the source and I will fix the dataset and regenerate the page. The dataset is in the repo, so the README table, the full page and the graphics cannot drift apart.

GitHub: https://github.com/Avithegod2010/TV-Tools

---

## Graphic option

If you prefer an image post, attach `docs/branding/reddit-comparison.png` as the only image and put the text above in the body. Reddit's image post and text post are separate types; pick one, not both.

## Title options

- I compared TV Tools with atvTools and Tellyscope, row by row
- Three Android TV toolboxes compared, with sources for every row
- TV Tools vs atvTools vs Tellyscope: what each one actually documents

## Notes before posting

- Keep the affiliation sentence in the first line. Removing it makes the post look neutral when it is not.
- Do not add "best" or "winner" language.
- Do not ask for upvotes, and do not post the same text in several subreddits on the same day.
- If a maintainer of atvTools or Tellyscope replies, answer with the source, not with an argument.
