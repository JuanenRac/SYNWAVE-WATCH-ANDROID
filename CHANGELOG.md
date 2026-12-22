# Changelog

All notable changes to this project are documented here.

## [Unreleased]

### Added

- Screenshots in the README files (`docs/screenshots`), with `tools/screenshots.py` and the `Screenshots` workflow that take them again. The watch application does not connect to a server yet.

### Changed

- The name and e-mail of the author are now in the file headers and in an author section of the README in the eight languages.
- README (eight languages): SYNWAVE-UPDATER added to the related repositories.

- **Compiles against Android SDK 37.1:** the updated Compose libraries need that minor API level; the target and minimum versions of the app do not change.
- The workflows use the newer pinned versions of the actions they call.

## [0.0.1]

- Repository skeleton: Kotlin alert inbox with tests and a Wear OS screen that shows there is no link.
