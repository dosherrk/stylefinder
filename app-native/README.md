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

## Account data synchronization

Favorites, saved outfits, the latest analysis result (JSON only), and the selected style/season/gender are account-scoped in the app and sync through Supabase Auth to `public.app_user_data`, protected by row-level security. Guest changes stay on-device until sign-in; the first successful sign-in merges them into that account. The catalog and style definitions remain bundled shared data. Source photos, provider API keys, theme, language, and update settings are not uploaded.

The schema and least-privilege migrations are `../supabase/migrations/20261214032506_create_app_user_data.sql` and `../supabase/migrations/20261214032546_restrict_app_user_data_grants.sql`; both are applied to the hosted Supabase project. The app keeps an account-specific local cache for offline use and retries failed uploads later. The APK has not been rebuilt or published, so the cloud-sync client will reach users only in a separately approved app release.

## Release

The latest signed Android release is 2.6.9 (versionCode 28). It adds AI outfit selection while enforcing source-archive-only membership in the native catalog and outfit builder. Heuristic fit hints and neighboring styles do not add items; the 45 exact Archive/Indie duplicates remain in both source styles. Paid try-on generation remains disabled. See `../apk/RELEASE_NOTES_2.6.9.md` for the release details.

The next source target is 2.7.0 (versionCode 29). It contains the Profile tab fix, account sync for favorites, saved outfits, latest analysis JSON, and style/season/gender selections, plus the already-published seasonal filtering changes. The catalog and style reference remain bundled; photos and provider API keys are not synced. Its signed APK and update metadata will be prepared only after release signing is available.
