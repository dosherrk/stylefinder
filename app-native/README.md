# StyleSense Android app

Native Android client source used to build the StyleSense APK in `../apk/stylesense.apk`.

## Build

Requires Android SDK build-tools 34.0.0 and platform 34. Set `ANDROID_SDK_ROOT` if the SDK is not at `/home/user/.cache/sdk`. Signing material is intentionally not stored in source control. Set `KS_PATH`, `KS_ALIAS`, and `KS_PASS` in the environment; if the private-key password differs from the store password, set `KS_KEY_PASS` too. Then run:

```bash
./build.sh
```

The build script defaults to versionCode 35 / versionName 2.7.6. Never commit keystores, signing passwords, credential files, or generated files under `build/`.

## AI providers and key handling

Built-in StyleSense photo analysis remains the default. Settings also offer Gemini, OpenAI, Claude, and a custom OpenAI-compatible Chat Completions endpoint. Users can configure model IDs; the custom option includes an HTTPS base URL.

When an external provider is selected, photo requests go directly from the app to that provider. User API keys are encrypted with AES-GCM using a key held by Android Keystore, stored separately from ordinary preferences, and excluded from Android backup and device transfer. They are not sent through Supabase or a StyleSense proxy. Keys must be entered again after moving the app to another device.

## Account data synchronization

Favorites, saved outfits, the latest analysis result (JSON only), and the selected style/season/gender are account-scoped in the app and sync through Supabase Auth to `public.app_user_data`, protected by row-level security. Guest changes stay on-device until sign-in; the first successful sign-in merges them into that account. The catalog and style definitions remain bundled shared data. Source photos, provider API keys, theme, language, and update settings are not uploaded.

The schema and least-privilege migrations are `../supabase/migrations/20261214032506_create_app_user_data.sql` and `../supabase/migrations/20261214032546_restrict_app_user_data_grants.sql`; both are applied to the hosted Supabase project. The app keeps an account-specific local cache for offline use and retries failed uploads later. This client ships in 2.7.0.

## Release

The 2.7.6 release bundles the 1548-item source catalog, including 243 Y2K cards added to the 1305-item base. The importer keeps the two visually inspected, different-print jeans as separate cards and merges no unconfirmed pHash candidates. The native try-on scene time selector (Day / Evening) remains; Evening maps to the server-supported `sunset_twilight` value, and production generation stays disabled by the release gate. See `../apk/RELEASE_NOTES_2.7.6.md` for the signed build details, `../catalog/y2k_import_report.md` for import review limits, and `../apk/RELEASE_NOTES_2.7.5.md` for the prior release.
