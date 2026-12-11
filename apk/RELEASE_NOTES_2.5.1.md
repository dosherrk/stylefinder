# StyleSense Android 2.5.1

**Version code:** 16  
**Release date:** 2026-12-10

## What's new

- Replaced the purple/lavender interface with a restrained black, white, and gray palette inspired by the StyleSense website.
- Applied grayscale surfaces, borders, highlights, navigation, and status messages in both dark and light themes.
- Reworked the animated backdrop into a slower, low-contrast grayscale glow.
- Existing app flows, theme preference, provider settings, and data handling are unchanged.

## Validation

- Native build completed for versionCode 16 / versionName 2.5.1; package `com.stylefinder.app`, min SDK 23, target SDK 34.
- APK signature verified with v1, v2, and v3 schemes; signing identity matches the production 2.5.0 APK.
- Outfit engine tests: 10/10.
- APK SHA-256: `c83a56600a1ab7f0133bc7fc0b5675767709d09fa00a39f8b00e92b4f41c9bf4`.
- No Android emulator/ADB was available for device-level visual testing.

## Upgrade note

This APK uses the same signing identity as StyleSense 2.5.0, so 2.5.0 users can update in place. Due to the signing-key change in 2.4.0, users of 2.3.0 or earlier may need to uninstall the old app first; uninstalling can remove local app data. Provider and API-key privacy behavior is unchanged; see the 2.5.0 release notes for details.
