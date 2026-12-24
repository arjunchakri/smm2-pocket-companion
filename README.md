# SMM2 Pocket Companion

An Android-first companion for browsing **Super Mario Maker 2 Course World**.

> Independent Android adaptation inspired by [SMM2Helper](https://github.com/chiyuki0325/SMM2Helper) by **Kirikaze Chiyuki (@chiyuki0325)**. Not affiliated with or endorsed by Nintendo.

## Status

**Active development.** The Android app has a mobile-first course browser, multi-source feed fallback, a persistent Saved library, and basic Eden save-folder integration.

- Browse Popular, New, and Endless Challenge feeds when TGRCode is available.
- If TGRCode is unavailable, fall back to OpenCourse World's public latest-course catalogue. The fallback is a latest feed, not a replacement for TGRCode's popularity rankings or difficulty filters.
- Search by Course ID and Maker ID through TGRCode when it is available.
- Every loaded feed, course lookup, and maker upload is cached in the **Saved** tab.
- Existing local feed caches are migrated into the Saved library on first launch after this update.
- Course metadata is stored in a local SQLite database. Course files successfully downloaded for installation are also retained locally and can be installed again without a network connection.
- Connect an Eden folder and inspect the SMM2 save slots.

The historical 26.6-million-course archive index, Super Worlds, and complete Coursebot thumbnail/metadata handling are not implemented yet. Course installation currently writes and verifies the course-data file only; it does not update save metadata or generate a new thumbnail.

## Architecture

- Android: Kotlin + WebView.
- UI: HTML, CSS, JavaScript.
- API adapter: Python embedded with [Chaquopy](https://chaquo.com/chaquopy/).
- Data source: public TGRCode / MariOver API.

The original desktop PyWebView bridge is replaced by an Android JavaScript interface. Network calls run off the UI thread.

## Build

Requirements: Android Studio, JDK 17, Android SDK 35.

1. Clone this repository and open it in Android Studio.
2. Allow Gradle sync to finish.
3. Run the `app` configuration on an Android device or emulator.

Or run `./gradlew assembleDebug` from the project root. The first build needs internet access to download Gradle and Chaquopy dependencies.

## Storage

The online browser does not request storage permissions. Future local-file features will prefer Android's Storage Access Framework (SAF). An all-files-access option will only be considered if a concrete feature requires it. Android still restricts access to protected app-specific directories.

## Credits & acknowledgements

- **[Kirikaze Chiyuki (@chiyuki0325)](https://github.com/chiyuki0325)** — creator of the original [SMM2Helper desktop application](https://github.com/chiyuki0325/SMM2Helper). Its course-browser workflows and Python API integration are the upstream inspiration for this Android adaptation. Original MIT copyright and license notice retained in [LICENSE](LICENSE).
- **[TheGreatRambler](https://github.com/TheGreatRambler)** — creator/maintainer of [MariOver / TGRCode SMM2 API](https://github.com/TheGreatRambler/MariOver), which supplies Course World data and the historical `mm2_level` dataset.
- **[OpenCourse World](https://opencourse.world/)** — independent SMM2 community service; its public latest-course feed and course-file endpoint provide a separate fallback for courses hosted there.
- **[Chaquopy](https://chaquo.com/chaquopy/)** — Python integration for Android.
- **[Android Open Source Project](https://source.android.com/)** — Android platform and WebView.

This Android application is maintained separately from the desktop project. Refer to the upstream repository for its history and changes.

## License

The original SMM2Helper code is MIT-licensed. The upstream copyright and permission notice are preserved. New Android-specific code is offered under MIT, subject to applicable third-party notices.
