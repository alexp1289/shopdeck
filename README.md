# ShopDeck

A folder-shortcut launcher and file explorer for Android tablets and phones **without Google Play Services**, such as workshop diagnostic scanners. Sideload only. Android 10+ (`minSdk 29`, `targetSdk 34`), built for Android 11.

> **Disclaimer:** ShopDeck is an independent utility. It is not affiliated with, endorsed by, or supported by Autel or any other OEM. **Verify your backups before deleting originals.** The software is provided "as is", without warranty.

## Features

- Home screen with storage, file categories and folder shortcuts (aliases, reordering, JSON backup/restore) and a bottom toolbar
- File explorer for internal storage, SD cards and USB OTG drives/readers; multi-select Copy/Move with conflict prompts and verification
- SD Card tile on the home screen (when a card is mounted), and one-tap **Copy to SD** from a visible Selection mode
- Material 3 teal light and dark themes
- Recent Files
- Network Storage: back up selected files, Documents, Images, Videos or Folder Shortcuts to an SMB2/SMB3 share, with conflict prompts and size/SHA-256 verification. Passwords are encrypted with an Android Keystore key; SMB1, SFTP and WebDAV are not supported
- Built-in viewers: PDF (pinch zoom, page buttons, print), full-screen images (pinch and double-tap zoom, pan, swipe through the folder) and full-screen video (MP4, MKV, 3GP, WebM; 10-second skip and a scrub bar); tap to show or hide the controls
- Documents, Images and Videos: a separate thumbnail grid for each, with Selection mode and Copy to SD Card. Documents lists PDFs, text files (TXT, LOG, CSV, MD; read in the app) and Office files (opened in another app)
- APK Vault (install APK files, back up installed user apps)
- File Browser: long-press to select, copy or move with a clipboard, delete with confirmation, search and sort
- Wi-Fi Drop: temporary local download page with QR code; keeps sharing with the screen off, and downloads can resume
- Scan to Receive: point the camera at that QR code (tap to refocus) and save PDFs into a folder shortcut; typing the IP, port and code is under Advanced

Optional features can be switched off in Settings.

## Build and install

Requires JDK 17+ and the Android SDK (platform 34).

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Without adb, copy the APK to the device and open it from a file manager, allowing installs from that source. On first launch, grant **All files access**.

## Scope

Local storage, removable SD cards, mounted USB OTG drives/readers and Local Wi-Fi Drop only. No Google Drive, OAuth or cloud accounts, and no browsing of another phone's storage over USB.

## Known limits

- The SD card shortcut identifies the card by the name Android gives it; volumes named "USB" are ignored.
- Video codecs depend on the device; some MKV files or HEVC recordings may not play.
- Documents, Images and Videos list the folders that hold files. They take everything in the usual Android folders and folder shortcuts, pictures and videos in screenshot folders anywhere on internal storage, documents in report folders or loose at the top, and what Autel's software saves in Scan/Data. Artwork folders, Autel's vehicle software and images under 20 KB are left out. SD cards and USB drives are searched only where a shortcut points. A folder can be hidden from these views, with its subfolders, without touching its files
- `Android/data` and `Android/obb` are blocked by Android 11+. ShopDeck shows "Restricted by Android OS".
- Android 10 does not allow writing to a removable SD card by file path, so SD cards are read-only there.
- Printing needs a print service on the device (normally AOSP's *Default Print Service*, which supports IPP over Wi-Fi). If the manufacturer removed it, no printers will appear.
- Verification reads the copy back through the operating system, which may answer from its cache. It catches truncated and failed writes, not every SD card fault. Re-insert the card and check important files before deleting anything.
- Split APKs are backed up as a folder of files and need `adb install-multiple` or a split-capable installer to restore. Backups do not include app data.
- Wi-Fi Drop is unencrypted HTTP. Use it only on networks you trust.
- Scan to Receive saves PDFs only, from `http://` links with a private IPv4 address. Android's cleartext setting cannot be limited to address ranges, so the app enforces this itself.

## License

[Apache License 2.0](LICENSE)
