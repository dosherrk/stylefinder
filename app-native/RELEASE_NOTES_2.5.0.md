# StyleSense Android 2.5.0

**Version code:** 15

**Release date:** 2026-12-10

## What's new

- Glass-inspired surfaces with an animated, shifting iridescent background in both light and dark themes.
- Photo-analysis provider selection: built-in StyleSense (default), Gemini, OpenAI, Claude, or a configurable OpenAI-compatible Chat Completions API.
- Editable model IDs, a custom HTTPS endpoint, and password-masked API-key entry.
- External-provider requests are sent directly from the app to that provider. The existing built-in StyleSense route remains unchanged and is still the default.

## API-key privacy and storage

- User-entered API keys are encrypted with AES-GCM using a key held by Android Keystore; they are not stored as plaintext in SharedPreferences.
- The encrypted-key preferences file is excluded from Android backup and device transfer. Re-enter keys after moving the app to another device.
- For external providers, the user's key is sent in the HTTPS request directly to the selected provider, never through Supabase or a StyleSense proxy.
- Custom endpoints must use HTTPS; URL credentials, query strings, and fragments are rejected.

Editable default model IDs: Gemini `gemini-3.8-flash`, OpenAI `gpt-6-luna`, Claude `claude-haiku-5-5`.

## Validation

- Native build completed for versionCode 15 / versionName 2.5.0; package `com.stylefinder.app`, min SDK 23, target SDK 34.
- APK signature verified with v1, v2, and v3 schemes.
- Outfit engine tests: 10/10; custom-endpoint URL checks: 3/3; English translation smoke checks: 4/4.
- APK SHA-256: `e018d1df36b6e3fbef92e2d8f2e1793c55f9ad41fcabb3ef1a79dd5426782d28`.
- No Android emulator/ADB was available for device-level UI, Keystore, or live provider tests.

## Upgrade note

This APK uses the same signing identity as StyleSense 2.4.0, so 2.4.0 users can update in place. Due to the signing-key change in 2.4.0, users of 2.3.0 or earlier may still need to uninstall the old app first; uninstalling can remove local app data.
