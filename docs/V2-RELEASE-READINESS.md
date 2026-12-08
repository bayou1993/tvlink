# TV Tools v2.00 release readiness

Use the build, signing, and publication steps in [Releasing TV Tools](RELEASING.md) after the checks below pass.
Keep the beta and stable installs side by side on the test phone so each update can be verified in place.
Record the source commit, APK SHA-256 and signing certificate, handset and TV models, and one result per check.
Build candidates from a clean checkout of the reviewed commit so the artifact can be traced to that source.

## Device checks

| Setup | Check | Pass condition |
| --- | --- | --- |
| Samsung and already-paired Jio box | Install the next same-signed beta over the existing beta. Reopen TV Tools, reconnect, use Back, Home, and Menu, then upload and play a short track. Repeat after Wi-Fi returns. | Preferences and the old ADB authorization carry forward. The uploaded track appears and plays. |
| Samsung and Jio box | Open **Apps → Clear data** for a disposable test app and cancel. Repeat for **Uninstall**. Change the active connection before confirming a pending operation. | The dialog names the TV and target. Cancel leaves the app untouched. The old confirmation expires when the ADB session changes. |
| Samsung | Save a diagnostic ZIP with a harmless sample attachment and a remote layout. Repeat with the layout unchecked. Try rotation, a canceled picker, and a cloud document whose access was revoked. Share a Gallery screenshot and export an encrypted backup. | ZIP and JSON contents match the chosen options. The flow offers a recovery path after picker or storage failure. Other sharing still opens its intended files. |
| Samsung | Use large system text, TalkBack, and reduced motion. Repeat the diagnostics, layout editor, and confirm/cancel flows. | All controls remain reachable and announce their purpose. |
| Android/Google TV with code pairing | Upgrade an already-paired install and reconnect to the same TV. Check cold connect, reconnect, and a new code pairing. | The existing authorization and fresh pairing both work. The code pairing port remains separate from the connection port. |
| Supported Fire TV | Verify the TV-side debugging authorization prompt, connect by address, issue a remote command, and reconnect after standby. | The correct TV responds. Reconnect and recovery are clear. |
| Trusted SFTP server | Enter the server host key’s OpenSSH SHA-256 fingerprint from an independent trusted source. Reconnect with the saved fingerprint. On a test server, change the host key and repeat, then confirm the verified replacement. | First and subsequent trusted connections work. The changed key blocks sign-in until the replacement fingerprint is explicitly confirmed. |

For the signing update cases, use a tester-controlled installation. The verified published starting points
are beta `v1.95-beta.15` (code 15) and stable `v1.8.1` (code 11). If the Samsung is already on the local
code 16 beta, give the next beta a code above 16. Keep the previous install and its data in place and check
both the beta-to-beta upgrade and the stable-to-v2.00 upgrade.
Cancel installation once, interrupt one download by leaving Wi-Fi, then retry. Confirm package ID, version
code, signer, saved settings, per-TV profiles, and ADB authorization after a successful update.
A forward hotfix uses a higher version code and the same signer and continues to support the encrypted
ADB identity format. See [Android app signing](https://developer.android.com/studio/publish/app-signing).

## Owner steps

1. **Require the release checks on GitHub.** Once the workflow changes are merged and a PR has completed
   the checks, open the [branch protection settings](https://github.com/Avithegod2010/TV-Tools/settings/branches).
   Edit the main branch rule and select the exact status names shown in the successful PR. Use
   [CI](CI.md) for the workflow names and lint handling.
2. **Back up the release signing key offline.** Copy the existing password-protected keystore to
   encrypted removable storage you control. Store the recovery passwords separately. Compare the
   original and copy hashes locally and use the backup with `keytool -list -v -keystore <backup-path>`.
   Enter the password at the prompt. Compare the public certificate SHA-256 with the fingerprint in
   [Releasing TV Tools](RELEASING.md). Keep the backup disconnected after verification.
3. **Verify immutable release artifacts after publication.** Release immutability is already enabled
   on GitHub. Prepare all release assets on the draft before publishing. After publication, run
   `gh release verify <tag>` and `gh release verify-asset <tag> <APK-path>`.
   [GitHub immutability settings](https://docs.github.com/en/code-security/how-tos/secure-your-supply-chain/establish-provenance-and-integrity/prevent-release-changes)

The [private vulnerability report form](https://github.com/Avithegod2010/TV-Tools/security/advisories/new)
is enabled on GitHub. After merging, confirm the public issue chooser links to it and leave the form unsubmitted.

## Distribution

| Channel | Checks before submission |
| --- | --- |
| GitHub beta and stable | Verify package and signer against the last release on that channel. Include the APK and its matching updater metadata. Confirm the stable release remains **Latest** while betas show **Pre-release**. |
| F-Droid | Build with `-PdisableGithubUpdater` and inspect the final manifest for the absence of `REQUEST_INSTALL_PACKAGES` and the updater provider. F-Droid manages updates. See [F-Droid metadata](FDROID.md). |
| Orion Store | Confirm update ownership, package and signer in the store dashboard before selecting a build variant. Use the [official launcher icon](https://raw.githubusercontent.com/Avithegod2010/TV-Tools/main/fastlane/metadata/android/en-US/images/icon.png). Check the icon preview, current screenshots, listing links, release notes, and privacy text before submission. |

For each listing, describe that TV control uses the local network and GitHub builds with the updater contact
GitHub. The app has no analytics. Diagnostic files are user-selected and exported on request. Recheck the
permissions of the exact build that the store receives.
