# StyleSense Android 2.6.8

- Android package: `com.stylefinder.app`
- `versionCode`: **27**
- `versionName`: **2.6.8**
- Catalog membership now follows the source ZIP only: Archive Fashion, Indie Sleaze, and Streetwear items cannot be moved into another style by heuristic fit estimates.
- Outfit generation and replacements use only items tagged for the selected source archive. Neighboring styles are not used to fill empty slots.
- The 45 exact duplicates present in both Archive and Indie Sleaze remain available in both styles.
- Paid try-on generation remains disabled; this release does not deploy or enable the server function.

## Validation

- Native source compiled against Android API 34; min SDK 23 / target SDK 34.
- Package/version verified as `com.stylefinder.app`, versionCode 27 / versionName 2.6.8.
- Outfit-engine regression passed: 681 catalog rows, 588 combinations, zero failures; strict neighbor-only probe passed.
- `StyleCatalogTest` passed for seven supported IDs and 17 retired/partial labels.
- Native try-on offline contract passed with the feature gate closed; no network or provider request was made.
- APK signature verified with v1, v2, and v3 schemes. Signing certificate matches 2.6.7 (`9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`).
- APK SHA-256: `8d77dbf0f55bdbc964e62a54d80fafbcdb438898b710c9ed23b9ae5bd4b59326`.

This release uses the same signing certificate as 2.6.7 and can update that version in place. Releases signed with the older certificate, including 2.5.3 and earlier, may require uninstalling the older app first; uninstalling can erase local app data.
