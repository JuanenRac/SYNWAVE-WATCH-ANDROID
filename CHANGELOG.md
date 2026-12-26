# Changelog

All notable changes to this project are documented here.

## [Unreleased]

## [0.0.3] - Show the password while typing and updated dependencies

- Project manifest: maturity `functional` and evidence `simulator`, shown by the README files and the banner. Tried with automated tests and simulation, not on real hardware.
- The password or token of the sign-in has an eye that shows what is typed and hides it again.

- Dependencies are updated (org.json, WorkManager and the watch face complications library), and the CodeQL actions are updated to their current revision.

## [0.0.2] - Stop the transmission from the watch

- CI: a push starts the workflow only on `main`, so a pull request is checked once.

### Added

- Stop the transmission from the watch (`POST /api/v1/transmitter/stop`): a STOP button that asks for confirmation, offered when the server says the role may mute. The order is shown as requested, confirmed by a reading, not confirmed or rejected, as in SYNWAVE-ANDROID, and takes the place of the line about the request to mute. It is sent once; arming and going on air cannot be done from the watch. Eight languages and tests against test doubles. Not tried on a watch or against real equipment.
- The test run names every test in its log.
- Workflow `Release APK starts` (`.github/workflows/release-smoke.yml`, with `tools/release_smoke.sh`): builds the release APK, signs it with a throwaway key made in the run, starts it twice in an emulator and fails when the app closes. It runs on pull requests that change the app or its build, and by hand. No release key is in it.

### Changed

- The project manifest and the texts of the README files (eight languages) describe what the repository does today in place of calling it a skeleton.
- README screenshot of the watch taken again: it shows the server address field.

## [0.0.1] - Live state, alarms and server connection on the watch

- Repository skeleton: Kotlin alert inbox with tests and a Wear OS screen that shows there is no link.

### Added

- Manual workflow `APK build (manual)` (`.github/workflows/apk-build.yml`): builds the release APK unsigned, twice, with `SHA256SUMS`, a build manifest and a build provenance attestation. No signing key is in the workflow; the APK is signed on the maintainer's machine. It creates no release.
- Live state of the equipment (transmitter state, RF condition, time reference, local only lock), asked again while the screen is in front and less often while the server does not answer.
- Acknowledge an alarm, offered only when the server says the role of the user may. RF, configuration and faults cannot be touched from the watch.
- New alarms vibrate. Alerts with the application closed can be switched on: a check about every 15 minutes with notifications, and a warning when the server stops answering or the session ends. Not a safety alarm.
- A watch face complication with the number of active alarms. Eight languages and tests. Not tried on a watch.
- Take the session of the phone application: it is kept encrypted with the Android Keystore and erased when the phone signs out. Signing out on the watch does not end the session of the phone. Eight languages and tests. Not tried on real devices.
- The watch connects to an installed SYNWAVE-SERVER (HTTPS, port 8471 by default) and shows its health, the state of a request to mute and the active alarms, read only. It signs in with a user and password, with the one-time code when the account has a second factor, or with an access token.
- The certificate of the server is pinned by its SHA-256 fingerprint, which the watch shows for comparison before anything is sent. The token is stored only encrypted with a key of the Android Keystore; the password and the code are not stored.
- The new texts are in the eight languages.
- Screenshots in the README files (`docs/screenshots`), with `tools/screenshots.py` and the `Screenshots` workflow that take them again. The picture shows the application without a server.

### Changed

- README (eight languages) brought up to date from the shared sources: what is here today and the features row of the status table now say what is in the repository.
- The name and e-mail of the author are now in the file headers and in an author section of the README in the eight languages.
- README (eight languages): SYNWAVE-UPDATER added to the related repositories.

- **Compiles against Android SDK 37.1:** the updated Compose libraries need that minor API level; the target and minimum versions of the app do not change.
- The workflows use the newer pinned versions of the actions they call.
