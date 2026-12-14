# StyleSense Android 2.7.1

- Android package: `com.stylefinder.app`
- `versionCode`: **30** (up from 29 in 2.7.0)
- `versionName`: **2.7.1**
- APK: `apk/stylesense.apk`
- APK SHA-256: `e91b00ac335d0a422467e839aa9ff1c4575a5e35c38180f70dd0b42131852537`

## Changes

- Removed the model name and elapsed-time metadata line from the photo-analysis result.
- Removed the redundant outfit-source/model/rationale copy and the extra empty-state instruction from the outfit screen.
- Kept the Photo-tab notice explaining how the photo is transmitted to the selected AI provider and when it may be sent again.
- Kept functional actions, loading/error feedback, analysis content, outfit controls, and consent/security notices.

## Validation

- Compiled and packaged with Android SDK platform 34 / build-tools 34.0.0.
- `AIOutfitContractTest`, `StyleCatalogTest`, `TabRoutingTest`, `TryOnContractTest`, `UserDataSyncTest`, and `EngineTest` passed.
- `aapt2` reports `com.stylefinder.app`, versionCode 30, versionName 2.7.1; `zipalign` check passed.
- `apksigner` verifies the APK with v1, v2, and v3 schemes.
- Signing certificate SHA-256: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d` (matches the existing 2.7.0 APK).
- `apk/version.json` was updated to 2.7.1 after APK verification.
