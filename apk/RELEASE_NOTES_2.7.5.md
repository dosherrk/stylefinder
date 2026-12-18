# StyleSense Android 2.7.5

- Android package: `com.stylefinder.app`
- `versionCode`: **34** (up from 33 in 2.7.4)
- `versionName`: **2.7.5**
- APK: `apk/stylesense.apk`
- APK size: **67,085,807 bytes**
- APK SHA-256: `1e593be10a779984835864d50e2adcf24a0aee07dc6f483f610db42cca3d1c04`

## Changes

- Adds a native try-on scene setting for time of day: **Day / Evening**, defaulting to Day. Existing season and background choices remain available.
- Localizes the selector for Russian and English. The evening choice sends `sceneTime: "sunset_twilight"`; Day sends `sceneTime: "day"`, matching the web client and Supabase Edge Function allowlist.
- Changing the time of day clears the previous try-on result, like the other scene choices.
- Production generation remains disabled by `TryOnConfig.FEATURE_ENABLED = false`; this release does not enable photo submission or paid generation.

## Validation

- Built with Android SDK platform 34 / build-tools 34.0.0; package `com.stylefinder.app`, min SDK 23, target SDK 34.
- `aapt2`, `javac`, D8, `zipalign`, and `apksigner` verification passed.
- Signing certificate matches the previous 2.7.4 APK: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`.
- Native offline contract test passed, including the day/evening allowlist and closed feature gate.
- `node catalog/test_tryon_ui_selection.cjs` passed.
- No emulator/device-level installation test was run in this environment.

## Upgrade note

The APK uses the same signing certificate as 2.7.4 and can update it in place.
