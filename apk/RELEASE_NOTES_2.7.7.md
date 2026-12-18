# StyleSense Android 2.7.7

- Android package: `com.stylefinder.app`
- `versionCode`: **36** (up from 35 in 2.7.6)
- `versionName`: **2.7.7**
- APK: `apk/stylesense.apk`
- APK size: **91,121,308 bytes**
- APK SHA-256: `df95d4911218b7284f084a78f72aba2dd02515c02cb6536e72b83c82e9c2e371`

## Try-on rollout — tester allowlist only

- The web UI and native Android try-on client gates are enabled.
- The Supabase Edge Function independently verifies the signed-in, email-confirmed Supabase account and checks a server-only `TRYON_ALLOWED_EMAILS` allowlist for both `start` and `status`. An empty or malformed allowlist fails closed. The tester email is intentionally not stored in Git, the APK, or public web configuration.
- `TRYON_PUBLIC_ENABLED` is enabled only after the server allowlist is deployed. Non-allowlisted accounts receive `403 tester_access_required`; the client switch is not an access-control boundary.
- Each allowlisted account remains limited to one paid generation per Europe/Moscow calendar day. Explicit photo consent and Turnstile verification remain required; the server still enforces its image/request size limits and does not automatically retry uncertain provider submissions.
- A generation sends the user's source photo and selected catalog images through Supabase to GenAPI. GenAPI's retention terms were not independently confirmed; don't promise the provider deletes source photos.

## Catalog

- Carries forward the **1,548-card catalog**, including 243 source-isolated Y2K items. The two visually compared jeans with different visible prints remain separate cards.
- The pHash heuristic produced 189 candidate pairs: six were visually reviewed and 183 were not pairwise reviewed. No unconfirmed near-duplicate merges were made; see `../catalog/y2k_import_report.md`.

## Build and validation

- Built with Android SDK platform 34 / build-tools 34.0.0; package `com.stylefinder.app`, min SDK 23, target SDK 34.
- APK contains 1,548 catalog rows and 1,548 bundled WebP photos.
- `aapt2`, `javac`, D8, `zipalign`, and `apksigner` passed. V1, V2, and V3 signatures verify.
- Signing-certificate SHA-256 matches the existing release key: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`.
- Passed 31 Python tests, all 7 Node.js test files, and all 6 Android Java test runs. The native engine passed 588 style/gender/season/budget combinations. Offline allowlist tests verify non-testers cannot start or poll a job and made no provider/network call.
- No paid end-to-end generation, genuine production Turnstile session, or emulator/device installation test was run during rollout.
