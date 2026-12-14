# StyleSense Android 2.6.4

- Android package: `com.stylefinder.app`
- `versionCode`: **23**
- `versionName`: **2.6.4**
- Fixes photo-style selection against the current seven-style catalog. The app now normalizes built-in and external-provider responses against the exact allowlist, filters unsupported/duplicate alternatives, rejects an unsupported primary style, and removes stale saved results that refer to retired styles.
- Replaces prefix/fuzzy matching with exact style-ID/name matching; the previous `Old Money / Quiet Luxury` label remains an explicit alias for the supported `Old Money` style.
- The Supabase photo-analysis function now constrains the model schema and output to the seven supported styles. The website uses the same endpoint and has matching client-side validation.
- Keeps the **681-item** catalog bundled in the APK.

## Validation

- Native source compiled against Android API 34; package/version verified as `com.stylefinder.app`, versionCode 23 / versionName 2.6.4, min SDK 23 / target SDK 34.
- APK signature verified with v1, v2, and v3 schemes; signing certificate matches 2.6.3 (`9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`).
- `StyleCatalogTest`: seven allowed styles, legacy alias, and 17 retired/partial labels passed.
- Python outfit regressions: **10/10**; Java and JavaScript outfit-engine matrices: **588 combinations**, no failures.
- Style-contract parity and retired-style filtering tests passed for Android, both web builds, and the Supabase function.
- APK SHA-256: `bd262546a5b489b90c66f62fc5894672964371b2d47d2c1696654529ba3989d5`.
- No emulator/device-level installation test was run in this environment.

## Upgrade note

This APK uses the same signing certificate as 2.6.3 and can update that release in place.
