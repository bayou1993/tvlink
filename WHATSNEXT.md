# What's next

Ideas that are agreed but deliberately not built yet. Keep this list short, concrete and
in priority order. Each entry says what is wanted, what the app can realistically do, and
what is blocked.

---

## 1. Full-screen Now Playing for TV music (target: 2.3.0)

**Requested:** tap a track in **Music** and open a player screen like a phone music app, with
the artwork, position, lyrics and transport controls. Reference: the "NOW PLAYING" screen
shared in December 2026 (scalloped artwork, cream/dark palette, segmented time bar,
download and heart buttons, shuffle / previous / play / next / repeat, and
**Up next · Lyrics · Related** tabs at the bottom).

### What the screen should show
- Large artwork (the reference uses a scalloped mask; a rounded square is the fallback when
  there is no artwork).
- Title and artist, with the current track highlighted.
- Elapsed time and total duration (`1:14` / `3:47`), plus time remaining where it fits.
- Seek bar that can be dragged; tapping seeks on the TV.
- Shuffle, previous, play/pause, next, repeat (off / all / one).
- Download (pull the file to the phone) and like/favourite (local list).
- Tabs: **Up next** (the queue), **Lyrics**, **Related**.
- Collapsible to a mini-player bar above the dock, as the Music screen already has.

### What is easy
- Duration and elapsed time: the TV media session already exposes position and duration
  (`AdbClient.nowPlaying`, `MediaSession`); the Music screen already shows "Playing".
- Transport: `KEY_MEDIA_*` key codes and `seekRelative` already exist.
- Download: the existing music download path can be reused.
- Favourite: a local DataStore list keyed by track path.
- Queue: the Music screen already knows the folder listing, so "up next" can be the remaining
  files in the current folder in sort order.

### What needs work
- **Artwork.** Local files on the TV usually have no embedded art. Options, in order:
  1. Embedded art from the file (pull the file once, `MediaMetadataRetriever`).
  2. A generated gradient tile from the title/artist hash while art loads.
  3. Never block playback on artwork.
- **Lyrics.** Most files will have none. Phase it:
  1. Embedded `USLT`/`SYLT` tags if present.
  2. A `.lrc` file next to the track on the TV, if present.
  3. Optional online provider behind an explicit setting (needs a key and a privacy note);
     do not ship a scraper.
- **Related.** Without a metadata service this can only be "more from the same folder/artist",
  which is honest and offline.
- **Sync.** Position updates must not compete with key presses on the one ADB link; poll while
  the screen is visible and pause during transfers (same rule as device stats).

### Acceptance
- Tapping a track opens the player within one second, even before artwork resolves.
- Play/pause/seek/shuffle/repeat all work on a real TV.
- Lyrics show a clear "No lyrics for this track" state instead of an empty pane.
- The mini-player and the full screen stay in sync.
- Works in light, dark and Paper white, portrait and landscape.

---

## 2. Smaller polish items carried over

All three shipped in 2.2.5: the compact landscape header and dock, the installed-only
debloat list with nested groups, and the live storage / RAM / CPU / network card on Home.
Nothing is outstanding here.
