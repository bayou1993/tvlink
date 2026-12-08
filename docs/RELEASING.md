# Releasing TV Tools

For v2.0.0 device, upgrade, signing recovery, and store checks, use
[Release readiness](V2-RELEASE-READINESS.md).

GitHub Releases hosts both channels. The stable release stays under **Latest**. Beta APKs appear as
**Pre-release** entries. The app checks only the channel for its installed package.

| Channel | Gradle task | Android package | Git tag |
| --- | --- | --- | --- |
| Beta | `assembleBeta` | `com.tvtools.app.beta` | `v<versionName>-beta.<versionCode>` |
| Stable | `assembleRelease` | `com.tvtools.app` | `v<versionName>` |

The first published beta tag is `v1.95-beta.15`. Debug builds
use `com.tvtools.app.debug` for local development. Beta and stable can be installed side by side.

## Helping people with older installs update

GitHub builds with the updater check once per fresh app launch and show an offer only when a
newer APK exists on the installed channel. The check runs while the app opens. The offer waits
until setup is complete. Users choose when to download and install.

For a GitHub APK from before the updater, users need to install a newer signed APK of the same
package once. They can opt in to GitHub notifications with **Watch → Custom → Releases**.
GitHub's release subscription covers the repository's releases. Android app stores handle
updates for builds that they distribute. [GitHub notification settings](https://docs.github.com/en/subscriptions-and-notifications/get-started/configuring-notifications)

## Prepare and sign

1. In `app/build.gradle.kts`, set the intended `versionName` and a higher `versionCode` than every
   published APK on the same channel. An already published version or tag identifies an immutable APK.
2. Add the new version's highlights to `ReleaseHistory`, translate them in the six complete catalogs,
   and update `CHANGELOG.md`. Write concise release notes with what changed and any verification gaps.
3. Run `./gradlew testDebugUnitTest assembleDebugAndroidTest lintDebug`. The emulator instrumentation
   workflow runs separately. See [CI](CI.md).
4. With JDK 17, Android SDK 35, and the established release key, run
   `./gradlew assembleBeta` or `./gradlew assembleRelease`. The output is under
   `app/build/outputs/apk/beta/` or `app/build/outputs/apk/release/`.
5. Smoke-test the signed APK. For an existing same-channel installation, verify that the update
   preserves settings. Check the in-app updater, the Android installer confirmation, and the
   channel label. On stable, check that **What's New** is shown once and can be reopened in Support.

Local signed builds use the Git-ignored `keystore.properties` and `tvtools-release.jks`. Keep the
key on the signing machine. The expected release signing certificate SHA-256 is
`810cb903ef272f3bb4ad4dcfbe3a5d7b273484a26a16d96480480ad99d634a7b`.

Back up the key before changing machines or media. The helper verifies the certificate, bundles the
keystore and properties, encrypts the bundle with AES-256-CBC/PBKDF2, decrypts it again to compare
hashes, and deletes the plaintext staging copy:

```powershell
pwsh -NoProfile -File scripts/release/backup_signing_key.ps1 -Destination E:\backups\tv-tools
```

Type the passphrase at the prompt (it is never written or logged) and keep it separate from the
backup medium.

Use PowerShell 7 to verify and prepare a signed APK. This creates the named APK and
`tv-tools-update.json` in a new directory. Set `ANDROID_HOME` first or pass `-AndroidSdk`.

```powershell
pwsh -NoProfile -File scripts/release/prepare_android_release.ps1 `
  -ApkPath app/build/outputs/apk/beta/app-beta.apk `
  -Channel beta -Tag v1.95-beta.15 -OutDirectory dist/v1.95-beta.15
```

The helper verifies the release certificate, package identity, non-debuggable status, full version,
tag convention, and APK checksum. For stable use `-Channel stable`, the release APK, and its stable
tag. Stable APKs use `TV-Tools-<tag>-release.apk`, and beta APKs use `TV-Tools-<tag>.apk`.
Use `-release.apk` as the manual Orion Store release keyword for stable APKs. The updater
manifest describes the exact APK attached to that release.

## Publish via GitHub Actions

The **Publish beta APK** and **Publish stable APK** workflows are manually dispatched from
`main`. GitHub requires the workflow files to be present on the default branch. Publication uses
the repository Actions token and a locally signed input, so no GitHub signing secrets are needed.
The stable workflow accepts tags on `main`. A beta tag can point to a reviewed beta branch commit.

From Git Bash or another Bash shell, create and push the final Git tag at the exact commit used
to build the APK. The example assumes that `dist/beta-notes.md` contains the release notes.

```bash
REPO=Avithegod2010/TV-Tools
TAG=v1.95-beta.15
SHA="$(git rev-parse HEAD)"
APK="dist/$TAG/TV-Tools-$TAG.apk"
STAGE_TAG="staging-$TAG-$(date -u +%Y%m%d%H%M%S)"

git tag -a "$TAG" "$SHA" -m "TV Tools $TAG"
git push origin "refs/tags/$TAG"

gh release create "$STAGE_TAG" "$APK" --repo "$REPO" --target "$SHA" \
  --draft --prerelease --latest=false --title "TV Tools signing input for $TAG" \
  --notes-file dist/beta-notes.md

stage_id="$(
  gh api --paginate "repos/$REPO/releases?per_page=100" --jq '.[] | {id,tag_name}' |
  jq -er --arg stage "$STAGE_TAG" 'select(.tag_name == $stage) | .id'
)"
gh workflow run release-beta.yml --repo "$REPO" --ref main \
  -f "tag=$TAG" -f "source_sha=$SHA" -f "staging_release_id=$stage_id"
```

For stable, set `APK="dist/$TAG/TV-Tools-$TAG-release.apk"` and dispatch `release-stable.yml`.
The dedicated input draft is
read-only for the workflow. The workflow verifies both its full source SHA and the Git tag,
checks the attached APK, prepares the updater metadata, and publishes a separate destination
release. The destination tag must be unused by any release or draft. It then downloads the two
published assets and checks that they match the prepared files.

## Publish directly

When using an authenticated local GitHub CLI, the same verified pair can be published directly
against the existing Git tag. Check `gh release list --repo "$REPO"` for existing releases and
drafts before publishing.

```bash
gh release create "$TAG" "$APK" "dist/$TAG/tv-tools-update.json" \
  --repo "$REPO" --verify-tag --prerelease --latest=false \
  --title "TV Tools ${TAG#v}" --notes-file dist/beta-notes.md
```

For stable use `--latest=true` and the stable notes. After either release, confirm the tag and
channel flags with `gh release view "$TAG"`, confirm **Latest** still points to the intended stable
tag, and download and compare both attached assets with the verified local files. If publication
fails after creating a draft, inspect that specific draft's tag and assets before deciding how to
finish the release.

GitHub documentation about [manual workflows](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#workflow_dispatch),
[release visibility and channels](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases),
and [GitHub CLI release options](https://cli.github.com/manual/gh_release_create).
