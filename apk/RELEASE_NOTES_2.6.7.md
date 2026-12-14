# StyleSense Android 2.6.7

- Android package: `com.stylefinder.app`
- `versionCode`: **26**
- `versionName`: **2.6.7**
- Adds a **Try on this outfit** button to the Outfit screen; it opens the native try-on tab with the current outfit selected.
- Reorders the bottom navigation so **Try-on** is immediately before the final **Profile** tab.
- The consent checkbox can now be toggled. The server-limit notice was removed from the screen; server-side quota enforcement is unchanged.
- **Generation remains intentionally disabled.** The client gate is false, no photo is sent, and no paid generation starts until the server rollout is verified and separately approved.
- Retains the native Supabase email/password account flow and encrypted session storage from 2.6.6.

## Validation

- Native source compiled against Android API 34; package/version verified as `com.stylefinder.app`, versionCode 26 / versionName 2.6.7, min SDK 23 / target SDK 34.
- APK signature verified with v1, v2, and v3 schemes; certificate matches the previous release.
- `StyleCatalogTest`, `TryOnContractTest`, and the outfit-engine regression passed: 681 catalog entries, 588 combinations, 0 failures.
- Offline gateway tests passed with the feature gate closed and zero provider calls; `git diff --check` passed.
- No live Supabase Auth, Android device/emulator, Turnstile, migration, Edge Function, or paid GenAPI test/deployment was performed.
- APK SHA-256: `e4b39027af7d1b36c337cc7526be3a6b489ed14a22886d0e0f4b23848c243153`.
