# StyleSense Android 2.7.4

- Android package: `com.stylefinder.app`
- `versionCode`: **33** (up from 32 in 2.7.3)
- `versionName`: **2.7.4**
- APK: `apk/stylesense.apk`
- APK size: **67,085,807 bytes**
- APK SHA-256: `b8528a235995e9a999336fd200cea910cbb6210979a8adc477484205a140ebfd`

## Changes

- Bundles the expanded **1067-card** catalog and matching images for offline browsing.
- Refreshes the source record for the updated Google Drive `vintage.zip` (`12jMyuuxiCMEzlU1eHxVO9-XiZ0N-SqEl`; SHA-256 `1bd4b4e5e636e9ae9665f2e6170301a27589342f3cad7ae59392f68a7c102981`).
- Adds **42 new Vintage cards** from 230 unique archive images: **41 footwear cards and one jeans card**. All 188 previously imported Vintage images remain; existing product records and descriptive fields were preserved.
- The 42 new cards carry only the source-derived `vi` tag. The archive note “Из папки обувь” is removed from their display/search text, while the original archive paths remain recorded for provenance.
- The catalog retains the 157 source-only Old Money cards and all previous Archive, Indie Sleaze, Streetwear, and Vintage memberships. Fit estimates remain descriptive and do not affect style filters or outfit selection.
- Final provenance totals: 1115 source files, 1067 unique cards, and 48 merged exact-image duplicates.
- The repository catalog manifest stores a SHA-256 content fingerprint for each WebP; the web, site, and Android source image trees were content-verified as identical. The APK bundles the compact catalog rows and matching photos.

## Validation

- Built with Android SDK platform 34 / build-tools 34.0.0; package `com.stylefinder.app`, min SDK 23, target SDK 34.
- `aapt2`, `zipalign`, and APK signature verification passed.
- Signing certificate matches the previous release: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`.
- The APK contains 1067 catalog rows, 230 Vintage-tagged cards, 157 Old Money-only cards, seven style definitions, and 1067 WebP photos. Of the source images available as ZIPs, 910 were re-encoded and matched their stored WebP hashes; the 157 Old Money-only RAR entries were not part of that ZIP re-encode audit.
- Five Node.js regression suites, 17 Python outfit-engine tests, and six Java contract/regression test programs passed. The outfit engine covered 588 combinations with zero failures.
- No emulator/device-level installation test was run in this environment.

## Upgrade note

This APK uses the same signing certificate as the previous release and can update it in place.
