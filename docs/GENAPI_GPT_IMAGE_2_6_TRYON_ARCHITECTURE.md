# StyleSense — GenAPI GPT Image 2.6 try-on

**Status: production web try-on is enabled.** The full static StyleSense site is deployed to `https://stylesense-eight.vercel.app/` as Vercel production deployment `dpl_3FaLyrrQPX4e1KSr8ypSybyjcun4` (READY/PROMOTED, commit `4228f4a2bb0ea0f4aca594be2d28eb6d0a34da1c`); the public config returns `enabled: true`. Supabase migration `20261214172144` created the jobs/usage tables, the atomic Moscow-day quota RPC, and private result bucket. `tryon-gpt-image` is ACTIVE at version 8 with `verify_jwt=false`; `TRYON_PUBLIC_ENABLED=true` and the production origin are configured. Secret names for GenAPI and Turnstile are present in Supabase, but their values are not exposed or independently proven valid. Production smoke tests confirmed the CORS preflight (204) and unauthenticated start rejection (401); offline gateway tests pass. A real signed-in browser session, successful Turnstile validation, paid generation, and result retrieval have **not** been exercised in this rollout, so end-to-end success is not yet claimed. Android's client feature gate remains false and is outside this web activation.

One paid GenAPI test was run earlier with three synthetic JPEG references and returned one PNG. It used `model=sunburst`, `image_size=1024x768`, `quality=high`, `reasoning_effort=high`, and `num_images=1`; the reported cost was `17.5`, while the user's price table suggested another cost for `high`. That discrepancy remains unresolved; 17.5 is an observed value, not a guaranteed tariff. No real user photos were sent and no additional paid provider request was made during rollout. Production generation is enabled at the user's direction; each successful/uncertain start consumes the existing one-generation-per-account-per-Europe/Moscow-day allowance and may incur the provider's current charge. The user approved the proposed pose as the default.

## Scope and user-facing behavior

- Generation is through **GenAPI only**, called server-to-server from a Supabase Edge Function. No direct ChatGPT/OpenAI Image API call is used.
- Email/password authentication is required for the whole site. Current HTML entry points: root `index.html` (2,482 catalog items) and `site/index.html` (2,110 items). `site/auth.js` owns the Supabase Auth flow. Native Android uses the same Supabase project and email/password accounts; its access/refresh tokens are encrypted with Android Keystore and excluded from backup.
- Try-on accepts the uploaded user image plus **one to fifteen** selected catalog items (16 image references total including the person photo). The user must explicitly tick a consent box and complete Turnstile before starting. The Android UI selects from the current generated outfit and follows the same limit.
- Android 2.6.6 includes the native client path, but a client-side feature gate remains false. Its Edge Function request uses `X-StyleSense-Client: android` because native HTTP has no browser `Origin`; the marker is not an auth control. The server still verifies the bearer token through Supabase Auth, requires email confirmation, validates Turnstile, and enforces the account quota.
- The server hard-codes one output, `1024x768`, `quality=high`, `reasoning_effort=high`, and `model=sunburst` by default. The client cannot override the provider prompt or these parameters.
- Scene background defaults to neutral-gray studio with soft diffused light. Other allowlisted backgrounds: Moscow City, park, Japanese school. Season starts empty; it changes only scene atmosphere/lighting and never changes the selected garments. A blank season means neutral, timeless lighting.
- The user approved the coded default pose: full body, 10–15° torso turn, face toward camera, weight on back leg, front foot slightly forward, arms relaxed away from clothes.
- Each authenticated account can claim at most one try-on start per Europe/Moscow calendar day. The database claim is atomic. The slot is not released after a failed or ambiguous provider submission, to prevent an accidental second paid POST. UI copy warns users not to retry an uncertain submission.

## GenAPI contract and limits

- Create: `POST https://api.gen-api.ru/api/v1/networks/gpt-image-2-6`.
- Status/result: `GET https://api.gen-api.ru/api/v1/request/get/{request_id}`.
- The one authorized test verified a JSON `image_urls` array with **three small** `data:image/jpeg;base64,...` values. The clients send the same representation for one person image and one to fifteen catalog images. Android compresses the person image to at most 1.5 MB and each item image to at most 450 KB; maximum provider payload behavior was not verified. Stay within server byte limits.
- The official GenAPI result example uses `https://gen-api.storage.yandexcloud.net/...`; this host is the default result allowlist. The function downloads only from that exact HTTPS host (or an explicit server allowlist), validates image bytes, and copies the generated result to private Supabase Storage.
- GenAPI documentation describes short-lived individual file links and longer-lived full results. GenAPI's input-photo retention/deletion terms and full processor/subprocessor chain have not been confirmed. Do not promise that GenAPI deletes user photos.
- Never automatically retry the provider POST after a transport timeout or an uncertain response. Unknown submissions are marked `submission_unknown` and consume the account's daily slot.

## Local architecture

```text
Static StyleSense page
  ├─ early fail-closed auth overlay; Supabase email/password session
  ├─ analysis request sends the user's access token to /functions/v1/analyze
  ├─ user selects one to fifteen catalog images, season, and background
  ├─ explicit photo-rights/processing consent + Cloudflare Turnstile
  └─ POST /functions/v1/tryon-gpt-image with user bearer token
       │
       ▼
Supabase Edge Function (source: `supabase/functions/tryon-gpt-image/index.ts`, deployed production version 8)
  ├─ validates Origin, bearer token via Supabase Auth /auth/v1/user, and email confirmation
  ├─ verifies Turnstile and validates request/body/image byte limits
  ├─ atomically claims one daily slot for auth.users.id in Europe/Moscow time
  ├─ stores no source/person photos in Supabase Storage
  ├─ builds a server-controlled prompt and sends one async GenAPI POST
  ├─ stores provider request id and SHA-256 hash of the one-time job token
  ├─ verifies job owner + token on status polls; retrieves result from GenAPI
  ├─ stores only the generated image in private `tryon-private` storage
  └─ cleanup action removes expired result objects/jobs and old quota rows
```

The service-role key and GenAPI key remain server-side. The tables have RLS enabled and no `anon`/`authenticated` policies. The RPC is executable only by `service_role`. The browser receives a 15-minute signed URL for the generated result, never a GenAPI key or provider request id.

The local Android 2.6.6 client follows the same authenticated contract: its user photo comes from the existing Photo tab, its item references come from the current Style tab outfit, its result remains in memory, and it uses the same status job token and signed result URL. Supabase access/refresh tokens are stored encrypted with Android Keystore. A native request has no browser `Origin`; it sends the public `X-StyleSense-Client: android` marker, which is not treated as authentication. The Edge Function still independently verifies the user token and Turnstile. The native client gate is false, so this request flow is not exercised by the APK until production rollout.

### Browser-to-function contract

`start` accepts:

```json
{
  "action": "start",
  "personImage": "data:image/jpeg;base64,…",
  "items": [
    { "photoId": "d4911bb4e1dc", "role": "top", "imageDataUrl": "data:image/jpeg;base64,…" }
  ],
  "season": "",
  "sceneBackground": "studio",
  "turnstileToken": "…"
}
```

Allowed `photoId` values are 12 hex characters from the local catalog. Roles are `top`, `bottom`, `one_piece`, `outerwear`, `shoes`, `bag`, and `accessory`. No arbitrary URLs or user prompt are accepted. Image data is decoded and checked by MIME, file signature, and byte size.

A successful start returns a random `jobId` and `jobToken`; the database stores only the hash of `jobToken`. The status action requires a valid user session, matching `user_id`, the job token, and an unexpired job. It polls at a minimum interval and returns a short-lived private signed result URL.

### Native Android client notes

- `app-native/src/com/stylesense/app/SupabaseAuth.java` uses the same Supabase Auth project for password sign-in, signup, recovery email, refresh, and local sign-out. The app does not store passwords. It stores the rotating refresh/access tokens and account identifier only as an AES-GCM encrypted preference, using a device-bound Android Keystore key; the preference is excluded from backup and transfer.
- Signup/password recovery redirects to `https://stylesense-eight.vercel.app/`; the production root and `/site/` are on Supabase Auth's redirect allow-list. Email confirmation is required and SMTP settings are present, but delivery/signup/recovery have not been tested. A user confirms the email in the browser, then returns to the app and signs in.
- `TryOnTab` uses the selected photo in memory and the current generated outfit, compressing the person image to at most 1.5 MB and each catalog image to at most 450 KB. `TryOnClient` sends the same `start`/`status` JSON contract with the verified user bearer token, `apikey`, and the native marker; it never automatically retries a start.
- `TurnstileSheet` renders the public site key in a WebView whose base URL is the approved website alias. Confirm Cloudflare hostnames and actual WebView verification before rollout; this has not been tested against production.
- `TryOnConfig.FEATURE_ENABLED` is false in the APK, so no photo reaches the try-on endpoint and no paid generation can run.

### Provider payload contract

```json
{
  "is_sync": false,
  "prompt": "<server-controlled try-on prompt>",
  "model": "sunburst",
  "image_urls": ["data:image/jpeg;base64,<person>", "data:image/jpeg;base64,<item 1>", "data:image/jpeg;base64,<additional items, up to 15>"],
  "quality": "high",
  "reasoning_effort": "high",
  "image_size": "1024x768",
  "background": "auto",
  "num_images": 1,
  "output_format": "png"
}
```

GenAPI's `background: "auto"` is not the user scene selector; the studio/Moscow City/park/Japanese school scene is expressed only in the server prompt. The prompt preserves the chosen catalog garments as much as the image model permits, while describing the season as an environmental treatment only. The result is an illustrative image, not a guarantee of product fidelity, size, or fit.

## Protection and privacy checklist

1. The site auth overlay must fail closed, and backend actions must independently verify user sessions. The try-on Edge Function does this directly through Supabase Auth. The separate `analyze` function's metadata reports `verify_jwt=false`; its own authentication behavior is outside this rollout and should be reviewed before relying on it. The browser sends the user access token, not the publishable key as bearer.
2. The production server gate is now `TRYON_PUBLIC_ENABLED=true` following explicit approval. The deployed function independently verifies the user token with Supabase Auth and checks the exact allowed browser Origin. The native path has no browser Origin and is recognized only by the public `X-StyleSense-Client: android` marker; this marker is not authentication. Both paths still require a confirmed Supabase user and Turnstile. `verify_jwt=false` is used because the same function has a separate secret-protected scheduled cleanup action.
3. Turnstile is required for start. The public Site Key is served in `site/tryon-public-config.js`; `TRYON_TURNSTILE_SECRET_KEY` is stored only in Supabase Edge Function secrets. CORS/unauthenticated paths are smoke-tested, but a genuine production Turnstile token has not yet been verified end-to-end.
4. Daily quota is account-based, not IP/browser-based. The claim is an atomic database RPC keyed to authenticated `user_id` and `Europe/Moscow` date.
5. The source person image is sent in-memory from browser → Supabase Edge Function → GenAPI but is **not uploaded to Supabase Storage** by this implementation. The UI has a separate explicit checkbox and must not claim GenAPI never retains input data.
6. Generated output alone is stored in a private bucket for a 24-hour job TTL. The production deployment includes a daily Vercel Cron at 03:00 UTC (06:00 Moscow), so normal cleanup can occur up to roughly 48 hours after a completed result. The cron-to-function secret match and an actual cleanup run have not been verified. The user's signed URL expires after 15 minutes.
7. No image data URLs, bearer tokens, signed URLs, GenAPI keys, or cleanup secrets should be written to logs, Git, or public files.
8. The handler enforces a streamed 12 MiB request body limit and per-image limits; there is no automatic provider retry. The user is warned that a failed/uncertain start may still use today's allowance.

## Local files and verification

- `index.html`, `site/index.html` — full StyleSense production page routes with the global auth gate and try-on UI/scene settings.
- `stylesense-icon.svg` and `stylesense-icon.png` — the exact existing `.brandmark` artwork from the site, used for the SVG favicon and PNG/Apple-touch fallbacks in both HTML entry points. `tools/favicon/` variants are generated from that same artwork.
- `site/auth.js` — Supabase email/password sign-in, registration, email confirmation, password reset, session restore, logout, and lock behavior.
- `site/genapi-tryon-client.js`, `site/tryon-ui.js`, `site/tryon-public-config.js` — auth-token client, selection/progress/result UI, and public settings with web try-on enabled.
- `app-native/src/com/stylesense/app/SupabaseAuth.java`, `SecureSessionStore.java`, `AccountSheet.java` — native shared Supabase email/password auth; encrypted device-bound session, no password persistence.
- `app-native/src/com/stylesense/app/TryOnTab.java`, `TryOnClient.java`, `TryOnImages.java`, `TurnstileSheet.java`, `TryOnConfig.java` — native client/UI; client gate intentionally false. No user image is sent from the APK until the gate and backend are separately enabled.
- `app-native/test/TryOnContractTest.java` — offline native category/image-limit/closed-gate contract checks.
- `supabase/functions/tryon-gpt-image/index.ts` — authenticated GenAPI gateway, deployed to production as ACTIVE version 8; accepts a native marker when Origin is absent, while the Android UI gate remains false.
- `supabase/migrations/20261214172144_create_tryon_gpt_image_schema.sql` — applied production schema/quota/private bucket migration.
- `api/tryon-cleanup.js`, `vercel.json` — production cleanup route and once-daily Vercel Cron; successful secret-authenticated execution remains untested.
- `tools/test_tryon_gateway.mjs` — offline tests for auth rejection, closed gate, CORS, streamed size limits, scene rules, Moscow quota dates, provider payload contract, and zero GenAPI/network calls.

Offline checks pass for the gateway test (web and native auth paths with the test gate closed and zero provider calls), native category/image-limit/gate tests, native source compilation, JavaScript syntax, inline HTML scripts, `StyleCatalogTest`, and `git diff --check`. Production smoke checks verified both HTML routes and the enabled public config, Edge Function CORS preflight (204), and unauthenticated start rejection (401); the applied migration objects were also confirmed in Supabase. They do **not** verify a real Supabase login/signup session, SMTP delivery, a genuine production Turnstile token, paid GenAPI generation/result retrieval, the cron-secret match or cleanup execution, or Android UI on a device/emulator.

## Production state and remaining verification

- **Web:** the full repository was built and promoted to production as `dpl_3FaLyrrQPX4e1KSr8ypSybyjcun4` from commit `4228f4a2bb0ea0f4aca594be2d28eb6d0a34da1c`. Both `/` and `/site/` return HTTP 200 and include the auth and try-on UI; `/site/tryon-public-config.js` returns `enabled: true`.
- **Supabase:** migration `20261214172144` is applied. Live SQL inspection confirmed `tryon_jobs`, `tryon_daily_usage`, `tryon_claim_daily_slot`, and private bucket `tryon-private`. The RPC enforces one generation per authenticated account per Europe/Moscow calendar day.
- **Edge Function:** `tryon-gpt-image` is ACTIVE at version 8 with `verify_jwt=false`; its handler independently verifies Supabase user tokens and email confirmation. The server gate `TRYON_PUBLIC_ENABLED=true` and exact production allowed origin are configured. GenAPI and Turnstile secret names are present, but secret values were not read and validity was not independently established.
- **Auth:** Supabase Auth is configured with the production site URL and redirects for the root and `/site/`; email/password is enabled and email confirmation remains required. SMTP settings exist, but delivery and a real login/confirmation flow have not been tested. The separate `analyze` function was not modified in this rollout; its Supabase metadata reports `verify_jwt=false`, so its authentication behavior should be reviewed independently.
- **Quota and provider:** the UI and server accept one to fifteen catalog items plus the person image. One previous synthetic test was paid; no extra provider call was made during rollout. Production generation can incur GenAPI's current charge. A failed/ambiguous provider submission consumes the daily allowance to prevent duplicate paid calls.
- **Cleanup:** the production deployment contains the daily 03:00 UTC Vercel Cron. The Vercel-to-Supabase cleanup-secret match and a successful cleanup run remain unverified; result URLs last 15 minutes and jobs/results are intended to expire after 24 hours.

### Smoke-tested

- Full production HTML routes, try-on assets and `enabled: true` config.
- Supabase Edge Function CORS preflight from the production origin returns 204 with the expected allow-origin/headers.
- An unauthenticated `start` request returns 401 before reaching Turnstile, quota, or GenAPI.
- Offline gateway test passes for web/native auth paths, 15-item selection, the 16-image provider boundary, Moscow-date calculations, payload limits, closed test gate, and zero provider calls; `git diff --check` passes.

### Not yet proven end-to-end

No production account session, real Turnstile token, paid start request, generated-image download/storage, or result URL has been exercised in this rollout. This needs a user signed into the production site, their chosen source photo and catalog items, explicit consent, and a genuine Turnstile pass. The user should submit **one** test generation only, then confirm the image appears; do not retry on the same Moscow calendar day if the status is unclear. Signup confirmation delivery and scheduled cleanup should also be checked separately. Android remains disabled in `TryOnConfig.FEATURE_ENABLED` and was not part of this web rollout.

The deployed migration and Edge Function are also present as local source, and the activation/config change is committed and pushed to `feature/genapi-gpt-image-2-6-tryon`. Other unrelated local Android/promo changes remain uncommitted.
