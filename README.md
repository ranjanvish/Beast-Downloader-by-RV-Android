# Beast Downloader by RV — Android

<img src="docs/rv-logo.png" width="112" alt="RV logo">

**Developed by Ranjan Vishwakarma — [@ranjanvish](https://github.com/ranjanvish).**

Android 13+ downloader with video/audio/image downloads, native preview, quality selection, trim ranges, queue/history and optional PC editing compatibility. No agent or browser extension.

## Install

Download the signed APK for Android 13+ from [Latest release](https://github.com/ranjanvish/Beast-Downloader-by-RV-Android/releases/latest). Keep around 3 GB free plus storage for media and conversion.

| Version | Supported processors | Release notes and APK |
| --- | --- | --- |
| **v8.3 (Latest)** | ARM64 and ARM32 | [Clip preview, caption search, custom exports and batch tools](https://github.com/ranjanvish/Beast-Downloader-by-RV-Android/releases/tag/v8.3) |
| v3.3.0 | ARM64 and ARM32 | [In-app updates, version history and improved download interface](https://github.com/ranjanvish/Beast-Downloader-by-RV-Android/releases/tag/v3.3.0) |
| v3.1.0 | ARM64 and ARM32 | [New mobile interface and batch downloads](https://github.com/ranjanvish/Beast-Downloader-by-RV-Android/releases/tag/v3.1.0) |
| v3.0.2 | ARM64 and ARM32 | [Bulk timecoded clips, subscriptions and download improvements](https://github.com/ranjanvish/Beast-Downloader-by-RV-Android/releases/tag/v3.0.2) |
| v1.0.3 | ARM64, ARM32, x86 and x86-64 | [Four-architecture release](https://github.com/ranjanvish/Beast-Downloader-by-RV-Android/releases/tag/v1.0.3) |

## Android v8.3

Open a link to preview it. Choose **Full video** or **Select clip** to set the range, play it on repeat and adjust the start and end. **More options** includes preview quality, playback speed, source size, caption search, transcript export and output size or bitrate targets.

For multiple links, go to **Downloads > Search & batch actions**. Filter the list before selecting items to apply one folder, audio language, quality or subtitle preference. See the [v8.3 guide](docs/Android-8.3.md) for changes and device limits.

## App updates

From v3.3.0 onward, open **Settings > App updates & version history** to check GitHub releases, read changes and download a selected APK. Android asks for installation permission and confirmation. Older releases remain downloadable; Android generally blocks installing an older version over a newer one. The new updater flow has not yet been tested end-to-end on a physical phone.

## Original or PC-compatible output

Settings → **PC / Editing compatibility** is **Off by default**. Off preserves source codecs; separate tracks may still require merging. On produces an editing-friendly MP4, preserving compatible tracks and converting other video/audio as necessary. Explicit trims/audio conversion retain their own behavior. Conversion takes extra time, battery and storage. Existing downloads are not changed by switching this setting.

Clips currently download the full source first and then cut locally. A short saved clip does not mean less network usage.

## Privacy and limits

No accounts, ads or analytics. Public HTTPS links only. Android may limit long background downloads. The app supports imported cookies and optional scheduled subscription checks. Live and DRM streams are unsupported. Source-host availability and device codecs vary.

Minimum API 33 and target API 36. The release APK supports ARM64 and ARM32. Automated tests and an Android 15 x86-64 emulator covered the interface and sample media exports using a separate debug build. Physical ARM phone and Android 16 upgrade testing is still pending. Caption search uses available source tracks. Desktop speech models and Windows editor integration are excluded.

## Ownership and licenses

Original app/branding: © 2026 Ranjan Vishwakarma. You may download and use official releases. Modification/reuse of the original app requires prior written permission as described in [LICENSE](LICENSE). Third-party components retain their own rights and credits; this restriction cannot override them. See [THIRD-PARTY.txt](THIRD-PARTY.txt), the [native inventory](third-party/native-license-inventory.json) and [source manifest](third-party/source-manifest.json).

## Source/build layout

`app/src` contains the Android shell/UI and bundled scripts. `scripts/refresh_native.py` prepares four checksum-verified native runtime bundles from the pinned official Termux indexes in `work/runtime-refresh`. For the ARM release, run it with `aarch64 arm` using Python on a development machine before building; it downloads native dependencies and generates JNI binaries/runtime assets. Native sources/patches/build recipes are distributed separately under their original licenses.

Build prerequisites: JDK 17+, Android SDK platform 36, Gradle 8.13. Configure your local SDK path and your own signing credentials when authorized to build; production signing keys are intentionally not published. The Gradle Android release tasks are `testReleaseUnitTest lintRelease assembleRelease`. Local SDK/JDK caches, signing keys, private reports and temporary files are excluded from this repository.
