# StyleSense Android 2.6.9

- Android package: `com.stylefinder.app`
- `versionCode`: **28** (up from 27 in 2.6.8)
- `versionName`: **2.6.9**
- Added AI-based outfit selection and item replacement using the analyzed photo, analysis context, and the user's selected style.
- AI choices are restricted to valid catalog IDs carrying the exact source-archive style tag; gender, season, category, outfit structure, and replacement constraints are validated on the server and again on-device.
- If AI selection is unavailable or rejected, the app offers an explicit local-algorithm fallback; it does not silently broaden to neighboring style archives.
- Paid virtual try-on and image generation remain disabled. The native feature gate is still off; this release does not deploy the try-on function or call GenAPI.

## Validation

- Native app compiled against Android API 34; package/version verified as `com.stylefinder.app`, versionCode 28 / versionName 2.6.9, min SDK 23 / target SDK 34.
- APK signature verified with v1, v2, and v3 schemes. The SHA-256 signing certificate matches the installed 2.6.8 release: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`.
- APK SHA-256: `a2a40795b32b652b3d8e70a96b2d49487158dfd58c5ff73294d1da2ca0206386`.
- Catalog, web/native contract, outfit-engine, and native regression checks passed.

This release is signed with the same certificate as 2.6.8 and can update it in place. Releases signed with the older certificate, including 2.5.3 and earlier, may require uninstalling the older app first; uninstalling can erase local app data.
