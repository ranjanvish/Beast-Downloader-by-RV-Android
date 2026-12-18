## Beast Downloader by RV for Android v8.3

This Android release follows the PC 8.3 version number. It updates v3.3.0 directly and keeps the RV app identity.

### What's new

- Preview video at a separate quality, change playback speed, loop a selection and fine-tune clip boundaries with frame steps. Use Space and the left/right arrows with a keyboard.
- Open **More options** to check full source sizes, choose a target size or bitrate for MP4 and MP3 exports, or resize images by width, height or size. Targets are approximate. Source output stays the default.
- Read, search, copy and export available uploaded or automatic captions. Tap a line to seek. Save a transcript as TXT or timed SRT for the full video or the selected clip.
- Filter and sort the queue by media, status, date, length or saved size. Copy links with times, refresh selected links, retry failed jobs and pause or resume downloads.
- Apply a folder, resolution, audio language, bitrate, thumbnail and subtitle preferences to a batch. Track full downloads and clips separately.
- Fixed selection across filters, audio-only link detection, clip subtitle timing and cancellation handling. APK installation checks the package and signing certificate, checks GitHub's SHA-256 when supplied and blocks downgrades.

### Install

Download the **-release.apk** asset on Android 13 or later (ARM64 or ARM32), or use Settings > App updates & version history. Confirm installation in Android. Keep the previous app installed to retain local data. The .sha256 file is for optional checksum verification.

### Scope and testing

Source support depends on the site, permissions and available tracks. Clips can require downloading the full source. The Android app uses source captions. Desktop Whisper models, Windows editor integration, the AI agent and browser extensions are excluded.

Tested with automated checks and an Android 15 x86-64 emulator using a separate debug build. A physical ARM phone and an end-to-end in-place upgrade on Android 16 were unavailable for this release.

Developed by Ranjan Vishwakarma (@ranjanvish). See the repository for license terms and third-party credits.

