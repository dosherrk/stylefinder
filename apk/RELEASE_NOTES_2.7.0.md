# StyleSense Android 2.7.0

- Android package: `com.stylefinder.app`
- `versionCode`: **29** (up from 28 in 2.6.9)
- `versionName`: **2.7.0**
- Fixed navigation to the Profile tab.
- Added account-backed sync for favorites, saved outfits, the latest analysis result (JSON only), and the selected style, season, and gender.
- Guest changes remain local until sign-in, then merge into the signed-in account.
- Photos and provider API keys are not uploaded. The product catalog and style reference remain bundled in the app.
- Updated seasonal outfit filtering and its regression coverage.
- Paid try-on generation remains disabled; this release does not deploy the try-on function or call GenAPI.

## Validation

- Native app compiled against Android API 34; package/version verified as `com.stylefinder.app`, versionCode 29 / versionName 2.7.0, min SDK 23 / target SDK 34.
- APK signature verified with v1, v2, and v3 schemes. Its certificate SHA-256 is `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`, matching the 2.6.9 signing certificate so the app can update in place.
- APK SHA-256: `b733e57a98d7f65d7acfa1b3d509f88053b1799c537256ed68ad1d63d8bd6097`.
- Android routing, sync, catalog, AI outfit, try-on contract, and engine regression tests passed.

Releases signed with the older certificate, including 2.5.3 and earlier, may require uninstalling the older app first; uninstalling can erase local app data.
