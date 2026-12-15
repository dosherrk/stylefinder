# StyleSense Android 2.7.3

- Android package: `com.stylefinder.app`
- `versionCode`: **32** (up from 31 in 2.7.2)
- `versionName`: **2.7.3**
- APK: `apk/stylesense.apk`
- APK SHA-256: `14f25e0425c8d47e7ff79c9d8ea509fc865f667a4e2d477b363fe70697c17c31`

## Changes

- Bundles the expanded **1025-card** catalog and matching photos for offline browsing.
- Adds **157 Old Money** cards from the separate Google Drive archive `old money.rar`; 159 source files were checked and two exact duplicate pairs were merged.
- All new cards carry only the source-backed `om` tag. Outfit selection and filters do not borrow items from neighboring styles; the existing Archive, Indie Sleaze, Streetwear, and Vintage memberships are retained.
- Existing 868 product records were preserved. No Old Money source image had an exact SHA-256 match in the existing catalog.
- Estimates for prices, brands, gender, season, and color remain estimates rather than verified seller data.

## Validation

- Compiled and packaged with Android SDK platform 34 / build-tools 34.0.0.
- `aapt2` reports package `com.stylefinder.app`, versionCode 32, versionName 2.7.3, min SDK 23, and target SDK 34.
- `zipalign` and APK signature checks passed. The signing certificate matches the previous release certificate: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`.
- The APK contains 1025 catalog rows, 157 Old Money-only rows, seven style definitions, and 1025 WebP photos.
- Native contract tests passed; the outfit-engine regression matrix covered 588 combinations with zero failures.
- Catalog, AI outfit, style contract, style gallery, try-on UI, and Python outfit-engine tests passed.
- No emulator/device-level installation test was run in this environment.

## Upgrade note

This APK uses the same signing certificate as previous releases and can update them in place.
