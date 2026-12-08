# Reddit publishing guide

> Internal guide for Avi. Nothing in this folder has been posted, scheduled or automated. Rules change; re-read the subreddit before posting.

## Where to post, in order of safety

| Place | What is allowed | Notes |
| --- | --- | --- |
| **r/GoogleTV self-promotion megathread** | One promotional comment per user, with later updates as replies to that comment. | The safest venue: promotion is explicitly permitted there. Open the subreddit, find the current pinned self-promotion megathread, and read its first post again before posting. |
| **r/AndroidTV** | Standalone self-promotion is not allowed; developers are directed to the megathread. | Do not create a standalone launch post here. If you comment, keep it useful and disclose that you are the developer. |
| **r/androidapps** | Standalone developer promotion is not allowed; launches are redirected to r/droidappshowcase. | Use r/droidappshowcase for a launch post, following its own rules. |
| **r/FireTV, r/GoogleTV apps, device-specific subs** | Varies. Some allow app posts on certain days. | Read the sidebar and the last month of mod posts first. If unsure, do not post. |
| **r/droidappshowcase** | Built for app showcases. | Good fit for a release post with screenshots. |

Do not post to several subreddits on the same day with the same text. Space posts at least a few days apart, and only where the rules clearly allow it.

## Before you post

- [ ] The account has some history in the subreddit, not a brand-new account.
- [ ] You have read the current rules and the pinned megathread.
- [ ] The version in the draft matches the release being announced (`2.2.6`).
- [ ] The release link resolves: https://github.com/Avithegod2010/TV-Tools/releases/tag/v2.2.6
- [ ] The comparison link resolves after the docs branch is merged.
- [ ] Images are exported and legible at phone size.
- [ ] The first line of the post says you are the developer.
- [ ] No claims about speed, stability or device support beyond the README.
- [ ] No competitor icon or logo is used in any image.

## Post types and formats

**Text post with images (recommended for the announcement).** Reddit lets you add images to a text post. Put the release card first and three or four carousel slides after it. Keep the body under about 400 words; long posts get collapsed.

**Image post.** One image only, with the text in the body. Use `reddit-comparison.png` if the post is the comparison, `reddit-release-announcement.png` if it is the release.

**Megathread comment.** Use `REDDIT-SHORT-ANNOUNCEMENT.md`. No images. Keep it to a few lines and one link. When a new version ships, reply to your own comment instead of posting a second one, if the megathread rules ask for that.

## Image specifications

| Asset | Size | Use |
| --- | --- | --- |
| `reddit-release-announcement.png` | 1080×1350 | First image on a release post. |
| `reddit-comparison.png` | 1080×1350 | Comparison post, or second image. |
| `reddit-carousel/01…06.png` | 1080×1350 each | Carousel for a feature release. |
| `comparison.png` | 1600×1055 | Link preview or GitHub, not ideal for Reddit. |

- 4:5 portrait fills more of a phone screen than 16:9.
- Keep the smallest text at 20 px or larger at 1080 px wide.
- Reddit compresses images; avoid one-pixel lines and very light text on white.
- Add alt text on every image. Describe what the screen shows, not "TV Tools screenshot 2".

## Writing rules that keep the post up

- Disclose affiliation in the first sentence, every time.
- Do not say "best", "winner", "beats", or imply a competitor is unsafe.
- Do not ask for upvotes, follows, stars or donations.
- Do not offer anything in exchange for a vote or a review.
- Do not use a second account to support the post.
- Do not delete critical comments; answer them.
- If a moderator removes the post, do not repost it in the same subreddit. Ask what would make it acceptable.

## After posting

1. Stay in the thread for the first two hours. Reply to questions with specifics, not links.
2. Link the comparison only when someone asks how it differs from another app.
3. Collect bugs and feature requests into `DEVELOPER-FEEDBACK-NOTES.md`; do not promise dates.
4. If a claim is challenged and the challenger is right, correct the dataset and say so publicly.
5. Wait at least a week before the next venue.

## What not to do

- Do not run this as a campaign across many subreddits at once.
- Do not spam Telegram or DM people who did not ask.
- Do not contact the atvTools or Tellyscope developers about this comparison.
- Do not present the comparison as independent research; it is developer-authored and labelled as such.
- Do not add analytics, UTM-tagged links or tracking redirects to Reddit posts.

## Measuring without vanity

Watch for: installs that lead to a question, issues with logs, and corrections to the comparison. Ignore upvote counts; they depend on timing more than on the app.
