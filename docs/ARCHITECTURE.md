# Architecture

Single `app` module, one Activity, Jetpack Compose. No Google Play Services.

| Package | Contents | Android imports |
|---|---|---|
| `data` | Pin model, JSON codec, repository | none |
| `storage` | `TransferEngine`, `Restricted`, `FileScanner`, `MediaScan` | none |
| `storage` | `Volumes`, `StorageAccess`, `TransferManager`, `TransferService` | yes |
| `wifi` | `DropServer` (plain); `WifiAddress` | partly |
| `apk`, `system` | APK inspection/backup, intents, printing, image decoding | yes |
| `ui` | `AppViewModel` (screen stack and state), screens | yes |

## Network Storage

`nas` holds the backup code. `NasBackup` works against the small `RemoteFs` interface (`SmbFs` is the SMB2/SMB3 implementation, via smbj), so another protocol only needs that interface. Each file is uploaded as `.shopdeck-*.part`, verified, then renamed. `NasStore` keeps profiles in private preferences with passwords sealed by an Android Keystore AES key.

## Pinned folders

```kotlin
PinnedFolder(id: String, volumeId: String, relativePath: String, alias: String?)
```

`volumeId` is `primary` or the SD card UUID; list position is the order. Stored as `{"app":"ShopDeck","version":1,"pins":[...]}` in app-private storage, written to a temp file and renamed. Backups use the same format.

## Storage access and SD writes

- Android 11+: `MANAGE_EXTERNAL_STORAGE`, granted in Settings. Plain `java.io` paths work on internal storage and `/storage/XXXX-XXXX`.
- Android 10: `WRITE_EXTERNAL_STORAGE` with `requestLegacyExternalStorage`. Removable volumes are read-only.
- Each file: copy to `.shopdeck-<uuid>.part` in the destination, `fsync`, check size (and SHA-256 if enabled), check the source did not change, rename into place. Move deletes the original only then. A same-volume move is a single rename.
- A source folder is deleted only when empty, so skipped and failed files stay.
