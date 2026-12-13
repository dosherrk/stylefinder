# StyleSense Android app

Native Android client source used to build the StyleSense APK in `../apk/stylesense.apk`.

## Build

Requires Android SDK build-tools 34.0.0 and platform 34. Set `ANDROID_SDK_ROOT` if the SDK is not at `/home/user/.cache/sdk`. Signing material is intentionally not stored in source control. Set `KS_PATH` to the local signing keystore and `KS_PASS` in the environment, then run:

```bash
./build.sh
```

The build script defaults to versionCode 21 / versionName 2.6.2. Never commit keystores, signing passwords, or generated files under `build/`.

## AI providers and key handling

Built-in StyleSense photo analysis remains the default. Settings also offer Gemini, OpenAI, Claude, and a custom OpenAI-compatible Chat Completions endpoint. Users can configure model IDs; the custom option includes an HTTPS base URL.

When an external provider is selected, photo requests go directly from the app to that provider. User API keys are encrypted with AES-GCM using a key held by Android Keystore, stored separately from ordinary preferences, and excluded from Android backup and device transfer. They are not sent through Supabase or a StyleSense proxy. Keys must be entered again after moving the app to another device.

## Release

Version 2.6.2 points automatic update checks at the active release branch on GitHub, with Vercel as a metadata fallback. See `../apk/RELEASE_NOTES_2.6.2.md` for the catalog and cold-layer headwear changes, signature compatibility note, and validation details.
