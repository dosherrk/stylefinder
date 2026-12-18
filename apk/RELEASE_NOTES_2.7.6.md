# StyleSense Android 2.7.6

- Android package: `com.stylefinder.app`
- `versionCode`: **35** (up from 34 in 2.7.5)
- `versionName`: **2.7.6**
- APK: `apk/stylesense.apk`
- APK size: **91,121,308 bytes**
- APK SHA-256: `cfc3248e0be7a03bc2cd3868881dece7f90425d48ad5db942b516fdf2cc8100d`

## Changes

- Bundles the expanded **1,548-card catalog**, including **243 Y2K** items from 243 source JPEGs; all existing 1,305 cards were retained.
- Y2K membership is source-only (`Y2K.zip`, tag `y2`). No exact image duplicates were found against the 1,305-card base.
- Two similar-looking jeans images have visibly different back-pocket prints and remain separate catalog cards. No unconfirmed pHash candidates were merged.
- Review note: the pHash heuristic produced 189 candidate pairs; six were visually checked, while the remaining 183 were not pairwise reviewed. See `../catalog/y2k_import_report.md` for the audit limits and category totals.
- Retains the native try-on Day / Evening scene selector and keeps production generation disabled by `TryOnConfig.FEATURE_ENABLED = false`.

## Validation

- Built with Android SDK platform 34 / build-tools 34.0.0; package `com.stylefinder.app`, min SDK 23, target SDK 34.
- APK contains 1,548 catalog rows and 1,548 bundled WebP photos.
- `aapt2`, `javac`, D8, `zipalign`, and `apksigner` verification passed. V1, V2, and V3 signing schemes verify.
- Signing-certificate SHA-256 matches 2.7.5 and the verified release keystore: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`.
- Offline test suites passed: 31 Python tests, 7 Node.js tests, and 6 Java test runs; the native engine passed 588 style/gender/season/budget combinations.
- No emulator/device installation test was run in this environment.

## Upgrade note

The APK uses the same signing certificate as 2.7.5 and can update it in place.
