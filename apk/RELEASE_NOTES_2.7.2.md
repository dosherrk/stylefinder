# StyleSense Android 2.7.2

- Android package: `com.stylefinder.app`
- `versionCode`: **31** (up from 30 in 2.7.1)
- `versionName`: **2.7.2**
- APK: `apk/stylesense.apk`
- APK SHA-256: `835fe011db9449ec120bc6b067c85e4f1e640e4aef10d2d62f53ae67410bbaaa`

## Changes

- Bundles the expanded 868-item catalog and matching product photos for offline browsing.
- Adds 187 new Vintage cards. The exact duplicate image already present in Archive is merged, so 188 items carry the Vintage tag across 868 unique catalog entries.
- Keeps outfit selection isolated to each source archive. The Vintage source contains no footwear; a Vintage outfit may therefore have no shoes rather than borrowing items from another style.

## Validation

- Compiled and packaged with Android SDK platform 34 / build-tools 34.0.0.
- `aapt2` reports package `com.stylefinder.app`, versionCode 31, versionName 2.7.2, min SDK 23, and target SDK 34.
- `zipalign` check passed.
- `apksigner` verifies the APK with v1, v2, and v3 schemes; certificate SHA-256 matches the existing release certificate: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`.
- The APK contains 868 catalog rows, 188 Vintage-tagged rows, and 868 WebP photos.
- Native contract tests passed; the outfit-engine regression matrix covered 588 combinations with zero failures.
- No emulator/device-level installation test was run in this environment.

## Upgrade note

This APK uses the same signing certificate as previous releases and can update them in place.
