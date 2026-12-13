# StyleSense — GenAPI GPT Image 2.6 try-on

**Status: local implementation under review; try-on remains disabled.** The two local HTML entry points now have a site-wide email/password gate, the analysis client passes the authenticated access token, and the try-on UI/client adapter are wired locally. The public try-on config remains `enabled: false` and contains the public Turnstile Site Key. The matching `TRYON_TURNSTILE_SECRET_KEY` has been stored in the production Supabase project's Edge Function secrets; this is the only production change made for the try-on setup so far. The Edge Function and migration are still local only. Do not open the public gate or enable paid generation until the remaining service configuration and deployment checks are complete.

Only **one paid GenAPI test** was run earlier, using three synthetic JPEG references (one person-like image and two item-like images). It succeeded with one PNG result. The request used `model=sunburst`, `image_size=1024x768`, `quality=high`, `reasoning_effort=high`, and `num_images=1`; the reported cost was `17.5`, while the user's price table suggested a different cost for `high`. The discrepancy is unresolved. The user accepted 17.5 as the only observed cost for planning (not a guaranteed fixed tariff). No real user photos were sent, and **no further paid GenAPI requests are allowed or have been made**. The user approved the proposed pose as the default.

## Scope and user-facing behavior

- Generation is through **GenAPI only**, called server-to-server from a Supabase Edge Function. No direct ChatGPT/OpenAI Image API call is used.
- Email/password authentication is required for the whole site. Current HTML entry points: root `index.html` (2,482 catalog items) and `site/index.html` (2,110 items). `site/auth.js` owns the shared Supabase Auth gate.
- Try-on accepts the uploaded user image plus **one or two** selected catalog items. The user must explicitly tick a consent box and complete Turnstile before starting.
- The server hard-codes one output, `1024x768`, `quality=high`, `reasoning_effort=high`, and `model=sunburst` by default. The client cannot override the provider prompt or these parameters.
- Scene background defaults to neutral-gray studio with soft diffused light. Other allowlisted backgrounds: Moscow City, park, Japanese school. Season starts empty; it changes only scene atmosphere/lighting and never changes the selected garments. A blank season means neutral, timeless lighting.
- The user approved the coded default pose: full body, 10–15° torso turn, face toward camera, weight on back leg, front foot slightly forward, arms relaxed away from clothes.
- Each authenticated account can claim at most one try-on start per Europe/Moscow calendar day. The database claim is atomic. The slot is not released after a failed or ambiguous provider submission, to prevent an accidental second paid POST. UI copy warns users not to retry an uncertain submission.

## GenAPI contract and limits

- Create: `POST https://api.gen-api.ru/api/v1/networks/gpt-image-2-6`.
- Status/result: `GET https://api.gen-api.ru/api/v1/request/get/{request_id}`.
- The one authorized test verified a JSON `image_urls` array with **three small** `data:image/jpeg;base64,...` values. This implementation sends that same representation for one person image and one or two catalog images. Maximum payload size and larger-input behavior remain unverified; stay within the server byte limits.
- The official GenAPI result example uses `https://gen-api.storage.yandexcloud.net/...`; this host is the default result allowlist. The function downloads only from that exact HTTPS host (or an explicit server allowlist), validates image bytes, and copies the generated result to private Supabase Storage.
- GenAPI documentation describes short-lived individual file links and longer-lived full results. GenAPI's input-photo retention/deletion terms and full processor/subprocessor chain have not been confirmed. Do not promise that GenAPI deletes user photos.
- Never automatically retry the provider POST after a transport timeout or an uncertain response. Unknown submissions are marked `submission_unknown` and consume the account's daily slot.

## Local architecture

```text
Static StyleSense page
  ├─ early fail-closed auth overlay; Supabase email/password session
  ├─ analysis request sends the user's access token to /functions/v1/analyze
  ├─ user selects one or two catalog images, season, and background
  ├─ explicit photo-rights/processing consent + Cloudflare Turnstile
  └─ POST /functions/v1/tryon-gpt-image with user bearer token
       │
       ▼
Supabase Edge Function (local source: supabase/functions/tryon-gpt-image/index.ts)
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

### Provider payload contract

```json
{
  "is_sync": false,
  "prompt": "<server-controlled try-on prompt>",
  "model": "sunburst",
  "image_urls": ["data:image/jpeg;base64,<person>", "data:image/jpeg;base64,<item 1>", "data:image/jpeg;base64,<optional item 2>"],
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

1. Site gate must fail closed. `analyze` must reject unauthenticated requests at the Supabase gateway (`verify_jwt=true`) before the new public page is deployed. The local browser sends a user access token, not the publishable key as bearer.
2. Try-on function stays behind `TRYON_PUBLIC_ENABLED=false` until all config is ready. It independently checks the user token with Supabase Auth and exact allowed Origins; `verify_jwt=false` is used only because the same function has a separate secret-protected scheduled cleanup action.
3. Turnstile is required for start. The public Site Key is in local `site/tryon-public-config.js`; `TRYON_TURNSTILE_SECRET_KEY` is stored only in Supabase Edge Function secrets. The function is not deployed, so Turnstile verification has not yet been tested.
4. Daily quota is account-based, not IP/browser-based. The claim is an atomic database RPC keyed to authenticated `user_id` and `Europe/Moscow` date.
5. The source person image is sent in-memory from browser → Supabase Edge Function → GenAPI but is **not uploaded to Supabase Storage** by this implementation. The UI has a separate explicit checkbox and must not claim GenAPI never retains input data.
6. Generated output alone is stored in a private bucket for a 24-hour job TTL. The planned daily Vercel Cron cleanup runs at 03:00 UTC (06:00 Moscow), so normal cleanup can occur up to roughly 48 hours after a completed result; the actual cron and secrets are not deployed yet. The user's signed URL expires after 15 minutes.
7. No image data URLs, bearer tokens, signed URLs, GenAPI keys, or cleanup secrets should be written to logs, Git, or public files.
8. The handler enforces a streamed 8 MB request body limit and per-image limits; there is no automatic provider retry. The user is warned that a failed/uncertain start may still use today's allowance.

## Local files and verification

- `index.html`, `site/index.html` — locally gated StyleSense page versions and try-on UI/scene settings; not deployed.
- `stylesense-icon.svg` and `stylesense-icon.png` — the exact existing `.brandmark` artwork from the site, used for the SVG favicon and PNG/Apple-touch fallbacks in both HTML entry points. `tools/favicon/` variants are generated from that same artwork.
- `site/auth.js` — Supabase email/password sign-in, registration, email confirmation, password reset, session restore, logout, and lock behavior.
- `site/genapi-tryon-client.js`, `site/tryon-ui.js`, `site/tryon-public-config.js` — auth-token client, selection/progress/result UI, and intentionally disabled public settings.
- `supabase/functions/tryon-gpt-image/index.ts` — local authenticated GenAPI gateway; not deployed.
- `supabase/migrations/20261212210000_create_tryon_gpt_image_schema.sql` — local schema/quota/private bucket migration; not applied.
- `api/tryon-cleanup.js`, `vercel.json` — local once-daily cleanup route/schedule; not deployed.
- `tools/test_tryon_gateway.mjs` — offline tests for auth rejection, closed gate, CORS, streamed size limits, scene rules, Moscow quota dates, provider payload contract, and zero GenAPI/network calls.

Offline checks currently pass for the gateway test, JavaScript syntax, inline HTML scripts, and `git diff --check`. They do **not** verify real Supabase signup/login, SMTP delivery, a real browser session, production JWT gateway behavior, Turnstile, the database migration against PostgreSQL, the Vercel Cron, or another GenAPI request.

## Production state and remaining blockers

Read-only Supabase inspection found only the existing `analyze` and `site` Edge Functions; no `tryon-gpt-image` function is deployed. Queries returned no current `tryon_%` public tables/functions or try-on bucket. The migration history contains earlier experiment/cleanup entries, so the new migration must still be applied only after its final SQL review. The existing analysis function is `verify_jwt=false` and must be protected before rollout.

Supabase Auth is currently configured with `site_url=http://localhost:3000`, an empty redirect allow-list, email/password enabled, email confirmation required, and no custom SMTP host/user. A production public signup flow therefore needs a real, deliverable custom SMTP configuration; the available connector cannot configure SMTP. Do not turn on auto-confirm merely to avoid SMTP without a separate security decision.

The known Vercel production alias is `https://stylesense-eight.vercel.app`; no website, schema, Edge Function, or Vercel deployment has been made. The Turnstile secret is stored in Supabase as the only production configuration change made for this try-on setup. Root and `/site/` contain different catalog snapshots. Both local entry points are gated; decide whether both remain public routes and configure only exact redirect/origin URLs.

Before deploy/rollout, still required:

- configure custom SMTP in Supabase Auth and add exact production redirect URLs;
- verify the Cloudflare Turnstile widget's allowed hostnames and test server-side verification after function deployment; its public site key is in local config and its secret is stored in Supabase;
- review the migration and production function changes, then apply schema and deploy the `analyze` auth change plus the disabled try-on function;
- configure the cleanup secret in Supabase and matching `CRON_SECRET` in Vercel;
- test the auth gate, signup confirmation, login/reset/logout, unauthenticated API rejection, valid authenticated path with the feature gate still closed, CORS, quota RPC, private storage/signing, and cleanup;
- only after those checks, deploy the two gated HTML pages with `enabled=true` locally but keep the server gate false until final coordinated rollout. Enable generation only after explicit go/no-go confirmation; do not issue a new paid GenAPI request during these checks.

No migration, Edge Function deployment, Vercel deployment, commit, or push has been performed in this local work.
