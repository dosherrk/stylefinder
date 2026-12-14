# StyleSense Android 2.6.6

- Android package: `com.stylefinder.app`
- `versionCode`: **25**
- `versionName`: **2.6.6**
- Adds native email/password sign-in, account creation, password reset, and sign-out using the same Supabase Auth project as the website. Confirmed email accounts can sign in on either client.
- Account access and the try-on screen are available in the Android app. The try-on screen uses the selected person photo and the current outfit, lets the user select included pieces and choose a scene season/background, and is designed to use the same one-attempt-per-account-per-Moscow-day server quota as the website.
- Supabase access/refresh tokens are encrypted with an Android Keystore AES-GCM key. Passwords are never persisted; the encrypted session preference is excluded from device backup and transfer.
- **Paid image generation remains disabled in this APK.** The screen explicitly says that no image is sent. The Supabase try-on Edge Function and database migration are still local/not deployed, and email confirmation/reset redirects and SMTP still need production configuration. Do not enable the client gate until those protections are deployed and verified.
- No GenAPI request was made while implementing or validating this release.

## Validation

- Native source compiled against Android API 34; package/version: `com.stylesense.app`, versionCode 25 / versionName 2.6.6, min SDK 23 / target SDK 34.
- `StyleCatalogTest` passed.
- `TryOnContractTest` passed: supported category-role mapping, image-size limits, and closed client gate.
- Java outfit-engine regression: **681** catalog entries, **588** combinations, **0** failures.
- Offline try-on gateway test passed for website/native authorization paths, closed feature gate, CORS, input limits, and zero provider calls.
- No live account/signup, SMTP confirmation, Turnstile, Android device/emulator, or paid-generation test was run.
- APK SHA-256: `b8ad1442e2bddf18cf3b9cf343eaaff80eb93c88a031116fa82afd02502a8c2f`.

## Upgrade note

The final signed APK uses the same release certificate as 2.6.5 and was verified with v1, v2, and v3 APK signature schemes. The try-on server and account email configuration must be completed before claiming that generation or new account registration is live.
