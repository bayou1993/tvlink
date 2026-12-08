# CI workflows

The Android CI and instrumentation workflows build, test, and upload artifacts without access
to release signing credentials. The separate publication workflows are documented in
[Releasing TV Tools](RELEASING.md).

## `android.yml` — pull requests and `main`

Runs on every push to `main`, every pull request and on manual dispatch.

| Check name | What it does |
| --- | --- |
| `Unit tests and debug build` | `testDebugUnitTest`, then `assembleDebug` |
| `Release build (unsigned)` | Verify the store manifest, then run `assembleRelease` with R8 and resource shrinking |
| `Android lint` | `lintDebug`. A failure is visible in the check and the report is retained when available. |

Artifacts (kept for 14 days):

- `unit-test-report` — JUnit HTML report from the `test` job.
- `app-debug` — `app/build/outputs/apk/debug/app-debug.apk`.
- `app-release-unsigned` — `app/build/outputs/apk/release/app-release-unsigned.apk`.
  CI has no `keystore.properties`, so the release build is deliberately unsigned. It exists to
  prove that minification and shrinking succeed; release signing stays local.
- `lint-report` — `lint-results-debug.html` and, when generated, `.sarif`.

Once a pull request has run on GitHub, the `main` branch ruleset requires
`Gitleaks`, `Unit tests and debug build`, `Release build (unsigned)`,
`Connected debug Android tests` and `Android lint`. All five pass on `main`.

CI overrides `org.gradle.jvmargs` to 2 GB for the test, release and lint tasks. The repository's
`gradle.properties` is tuned for a low-RAM development machine (1 GB heap), which is too tight
for R8 and lint. A hard-coded `org.gradle.java.home` is deliberately not committed; CI uses its
own JDK and local developers can set it in `~/.gradle/gradle.properties`.

The workflows run `chmod +x gradlew` before invoking Gradle because the repository is
maintained on Windows, where the executable bit is not preserved reliably.

## `instrumentation.yml` — emulator smoke tests

Runs on pull requests, pushes to `main`, manual dispatch, and Mondays at 03:00 UTC.
It boots an Android emulator through the pinned Android emulator runner:

- API 34, `google_apis`, `x86_64`, Pixel 5 profile
- animations disabled for stable Compose tests
- KVM enabled via a udev rule so the emulator runs with hardware acceleration

The test command is:

```bash
./gradlew connectedDebugAndroidTest --stacktrace --console=plain
```

Reports are uploaded to the `instrumentation-reports` artifact
(`app/build/reports/androidTests`) even when the tests fail.

## Running instrumentation tests locally

1. Start an emulator (API 26 or newer) or connect a device with USB debugging enabled.
2. Confirm it is visible:

   ```bash
   adb devices
   ```

3. Run the suite:

   ```bash
   ./gradlew connectedDebugAndroidTest
   ```

   On Windows use `gradlew.bat connectedDebugAndroidTest`.

To run only the launch smoke test:

```bash
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.tvtools.app.AppLaunchTest
```

The smoke test (`app/src/androidTest/java/com/tvtools/app/AppLaunchTest.kt`) accepts both
states of a fresh install: the onboarding screen ("Skip") and the home screen ("TV Tools").
Use a fresh emulator if you want to exercise onboarding without affecting a saved installation.

## Verify build inputs

CI actions are pinned to full commit SHAs. The Gradle wrapper uses the official
[Gradle 8.9 distribution checksum](https://gradle.org/release-checksums/#8.9).
To activate dependency verification, generate a candidate from a trusted checkout when
release artifact builds resume:

```bash
./gradlew --write-verification-metadata sha256 testDebugUnitTest testBetaUnitTest \
  lintDebug assembleDebugAndroidTest assembleRelease
```

Review the new `gradle/verification-metadata.xml` against publisher checksums or signatures
before committing it. Check the Google and Maven Central modules as well as the JitPack
inputs used by the ADB libraries. Then run CI with the reviewed file and strict verification.
The generated file records the inputs downloaded by that run. Those entries require an
independent verification step before they serve as trusted pins.

## Notes

- There are no signing keys, Play Store credentials or other secrets in CI.
- The release job never publishes; `docs/RELEASING.md` covers the signed release flow.
- A green `release` job only means the unsigned build succeeded. Always sign and smoke-test
  locally before publishing.
