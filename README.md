# SMM2 Pocket Companion

An Android-first companion for browsing **Super Mario Maker 2 Course World**.

> Independent Android adaptation inspired by [SMM2Helper](https://github.com/chiyuki0325/SMM2Helper) by **Kirikaze Chiyuki (@chiyuki0325)**. Not affiliated with or endorsed by Nintendo.

## Status

**Foundation / first milestone.** This repository contains an Android app shell, mobile-first course browser, and embedded Python API adapter.

- Browse Popular and Endless Challenge courses.
- Filter by Easy, Normal, Expert, and Super Expert.
- Search by Course ID.
- Search by Maker ID and browse uploaded courses.
- View basic course and maker details.

Local save-file browsing, course downloads to emulator save slots, Super Worlds, and advanced file management are future milestones—not yet implemented.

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
- **[TheGreatRambler](https://github.com/TheGreatRambler)** — creator/maintainer of [MariOver / TGRCode SMM2 API](https://github.com/TheGreatRambler/MariOver), which supplies Course World data.
- **[Chaquopy](https://chaquo.com/chaquopy/)** — Python integration for Android.
- **[Android Open Source Project](https://source.android.com/)** — Android platform and WebView.

This Android application is maintained separately from the desktop project. Refer to the upstream repository for its history and changes.

## License

The original SMM2Helper code is MIT-licensed. The upstream copyright and permission notice are preserved. New Android-specific code is offered under MIT, subject to applicable third-party notices.
