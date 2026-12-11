# StyleSense Android 2.5.3

**Version code:** 18

**Release date:** 2026-12-10

## What's new

- Automatic update checks now try the GitHub raw manifest first and use Vercel as a fallback for update metadata.
- The APK download URL points to the immutable GitHub raw path for this release, avoiding Vercel for the large update file and avoiding a stale cached main-branch APK.
- Existing download progress, installation flow, and update preferences are unchanged.

## Validation

- Native build completed for versionCode 18 / versionName 2.5.3; package `com.stylefinder.app`, min SDK 23, target SDK 34.
- APK signature verified with v1, v2, and v3 schemes; signing identity matches the production 2.5.2 APK.
- Outfit engine tests: 10/10.
- APK SHA-256: `491d2b9ac727573d7dc6e4686612ca013016a556554ee8cfa5479686add62517`.
- No Android emulator/ADB was available for device-level testing.

## Update-source transition

The 2.5.2 app still checks Vercel for its version manifest, but the new manifest directs its APK download to GitHub. After installing 2.5.3, automatic checks use GitHub first. If Vercel is unreachable before the first update, install this build directly from [GitHub raw](https://raw.githubusercontent.com/dosherrk/stylefinder/22f7cd16e4fe3fdb16bb16803810bdfa09613f90/apk/stylesense.apk); subsequent automatic updates will check GitHub.

The APK uses the same signing identity as 2.5.2, so users can update in place.
