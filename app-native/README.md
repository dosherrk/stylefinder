# StyleSense Android app

Native Android client source used to build the StyleSense APK in `../apk/stylesense.apk`.

## Build

Requires Android SDK build-tools 34.0.0 and platform 34. Set `ANDROID_SDK_ROOT` if the SDK is not at `/home/user/.cache/sdk`. Signing material is intentionally not stored in source control. Set `KS_PATH`, `KS_ALIAS`, and `KS_PASS` in the environment; if the private-key password differs from the store password, set `KS_KEY_PASS` too. Then run:

```bash
./build.sh
```

The build script defaults to versionCode 28 / versionName 2.6.9 (the current release). Never commit keystores, signing passwords, credential files, or generated files under `build/`.

## AI providers and key handling

Built-in StyleSense photo analysis remains the default. Settings also offer Gemini, OpenAI, Claude, and a custom OpenAI-compatible Chat Completions endpoint. Users can configure model IDs; the custom option includes an HTTPS base URL.

When an external provider is selected, photo requests go directly from the app to that provider. User API keys are encrypted with AES-GCM using a key held by Android Keystore, stored separately from ordinary preferences, and excluded from Android backup and device transfer. They are not sent through Supabase or a StyleSense proxy. Keys must be entered again after moving the app to another device.

## Release

The 2.6.9 release adds AI outfit selection while enforcing source-archive-only membership in the native catalog and outfit builder. Heuristic fit hints and neighboring styles do not add items; the 45 exact Archive/Indie duplicates remain in both source styles. Paid try-on generation remains disabled. See `../apk/RELEASE_NOTES_2.6.9.md` for the release details.
