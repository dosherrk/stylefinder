# StyleSense Android 2.6.3

- Android package: `com.stylefinder.app`
- `versionCode`: **22**
- `versionName`: **2.6.3**
- Bundles the approved 437-item archive catalog and seven-style contract (Archive Fashion, Indie Sleaze, Casual, Old Money, Vintage, Y2K, Streetwear) with the matching native outfit engine and style labels.
- Includes the manually reviewed outerwear/blazer categories and accessory subtypes from the catalog import.
- Catalog prices are **heuristic estimates**, not confirmed store offers; the ruble currency assumption and currentness are not independently verified. See `../catalog/catalog_import_report.md` for the audit details.

## Validation

- Native Java sources compile against Android API 34.
- Native outfit-engine matrix: **588 combinations, 0 failures**; rebuild and cold-layer headwear probes pass.
- APK package/version verified as `com.stylefinder.app`, versionCode 22 / versionName 2.6.3.
- APK signature verified with v1, v2, and v3 schemes; signing certificate matches 2.6.2.
- APK SHA-256: `3e1ca401079fb74a010986741ae144db36b68efea32d35cd48014f243200a21f`.
- Signing certificate SHA-256: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`.
- No emulator/device-level installation test was run in this environment.

## Installation note

This build uses the same signing certificate as 2.6.2 and can update that release in place. Builds signed with the older certificate (including 2.5.3 and earlier) may require uninstalling before installing this APK; uninstalling can erase local app data, so back up anything needed first.
