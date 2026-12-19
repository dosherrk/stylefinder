// Offline smoke tests for the Supabase/Deno gateway.
// No Supabase, Turnstile, GenAPI or public-network requests are made.
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import vm from "node:vm";
import { webcrypto } from "node:crypto";

const source = await readFile(new URL("../supabase/functions/tryon-gpt-image/index.ts", import.meta.url), "utf8");
const TEST_USER_ID = "7f4a8cf1-4f45-4a0f-8e1a-8abff97f7798";

function loadHandler(env = {}) {
  let handler;
  let fetchCalls = 0;
  let authCalls = 0;
  let dailyClaimCalls = 0;
  const context = {
    Deno: {
      env: { get: (name) => env[name] ?? "" },
      serve: (fn) => { handler = fn; },
    },
    TextEncoder,
    TextDecoder,
    Response,
    URL,
    URLSearchParams,
    Headers,
    ReadableStream,
    crypto: webcrypto,
    btoa,
    atob,
    fetch: async (input, init = {}) => {
      fetchCalls++;
      const url = String(input);
      if (url.endsWith("/auth/v1/user")) {
        authCalls++;
        const authorization = new Headers(init.headers).get("authorization");
        if (authorization === "Bearer valid-test-token") {
          return new Response(JSON.stringify({
            id: TEST_USER_ID,
            email: "offline@example.test",
            email_confirmed_at: "2026-01-01T00:00:00Z",
          }), { status: 200, headers: { "content-type": "application/json" } });
        }
        return new Response(JSON.stringify({ message: "invalid token" }), { status: 401 });
      }
      if (url.endsWith("/rest/v1/rpc/tryon_claim_daily_slot")) {
        dailyClaimCalls++;
        return new Response("false", { status: 200, headers: { "content-type": "application/json" } });
      }
      throw new Error(`unexpected network call: ${url}`);
    },
    console,
  };
  vm.createContext(context);
  vm.runInContext(source, context, { filename: "tryon-gpt-image/index.ts" });
  return { handler, fetchCalls: () => fetchCalls, authCalls: () => authCalls, dailyClaimCalls: () => dailyClaimCalls, context };
}

const { handler, fetchCalls, authCalls, context } = loadHandler({
  TRYON_PUBLIC_ENABLED: "false",
  TRYON_ALLOWED_EMAILS: " offline@example.test , NOT-ALLOWED@example.test ",
  TRYON_ALLOWED_ORIGINS: "https://stylesense-eight.vercel.app",
  SUPABASE_URL: "https://sckvvierunssukuhmivv.supabase.co",
  SUPABASE_ANON_KEY: "offline-public-key",
  TRYON_MAX_REQUEST_BYTES: "1048576",
});

assert.equal(context.isAllowedTester("  OFFLINE@example.test "), true, "tester email matching is normalized and case-insensitive");
assert.equal(context.isAllowedTester("outsider@example.test"), false, "non-allowlisted accounts are denied");
assert.equal(context.isAllowedTester("not-an-email"), false, "malformed allowlist entries cannot grant access");

const quotaProbe = loadHandler({
  TRYON_ALLOWED_EMAILS: "offline@example.test",
  SUPABASE_URL: "https://sckvvierunssukuhmivv.supabase.co",
  SUPABASE_SERVICE_ROLE_KEY: "offline-service-role-key",
});
assert.equal(await quotaProbe.context.hasGenerationAllowance("offline@example.test", TEST_USER_ID), true,
  "allowlisted testers bypass the app-side daily quota");
assert.equal(quotaProbe.dailyClaimCalls(), 0, "unlimited tester requests do not consume a daily-slot RPC");
assert.equal(await quotaProbe.context.hasGenerationAllowance("future-user@example.test", TEST_USER_ID), false,
  "non-test accounts retain the database daily-slot decision if later admitted");
assert.equal(quotaProbe.dailyClaimCalls(), 1, "the quota fallback remains active for non-test accounts");

assert.equal(context.validateScene("winter", "studio").season, "winter", "supported season is accepted");
assert.equal(context.validateScene("spring", "japanese_school").background, "japanese_school", "Japanese school scene is allowlisted");
assert.equal(context.validateScene("", "studio").season, "", "an unselected season is allowed");
assert.equal(context.validateScene("", "studio").sceneTime, "day", "older clients default to daytime");
assert.equal(context.validateScene("spring", "japanese_school", "sunset_twilight").sceneTime,
  "sunset_twilight", "late-sunset/twilight is an allowlisted scene time");
assert.equal(context.moscowDateDaysAgo(0, new Date("2026-12-11T21:30:00.000Z")), "2026-12-12", "quota dates follow Moscow midnight, not UTC midnight");
assert.equal(context.moscowDateDaysAgo(7, new Date("2026-12-11T21:30:00.000Z")), "2026-12-05", "old quota rows are cleaned using the same Moscow calendar");
let invalidScene = "";
try { context.validateScene("monsoon", "studio"); } catch (error) { invalidScene = error.message; }
assert.equal(invalidScene, "bad_scene", "unsupported seasons are rejected");
let invalidSceneTime = "";
try { context.validateScene("", "studio", "night"); } catch (error) { invalidSceneTime = error.message; }
assert.equal(invalidSceneTime, "bad_scene", "unsupported scene times are rejected");

const emptySeasonPrompt = context.buildPrompt(
  [{ photoId: "d4911bb4e1dc", role: "top" }],
  { season: "", background: "studio" },
);
assert.match(emptySeasonPrompt, /soft, balanced neutral-white daytime studio lighting/i);
assert.match(emptySeasonPrompt, /do not add seasonal foliage, weather or styling cues/i);
assert.match(emptySeasonPrompt, /relight the face and neck/i);
assert.match(emptySeasonPrompt, /do not copy source-photo lighting/i);
assert.match(emptySeasonPrompt, /blend face, neck and body lighting seamlessly/i);
assert.match(emptySeasonPrompt, /calm, neutral expression/i);
assert.match(emptySeasonPrompt, /no smile, frown or exaggerated emotion/i);
assert.doesNotMatch(emptySeasonPrompt, /undefined/i);
const scenePrompt = context.buildPrompt(
  [{ photoId: "d4911bb4e1dc", role: "top" }, { photoId: "aabbccddeeff", role: "bottom" }],
  { season: "spring", background: "japanese_school", sceneTime: "sunset_twilight" },
);
assert.match(scenePrompt, /Japanese school/);
assert.match(scenePrompt, /last light of sunset, fading into blue-hour twilight/i);
assert.match(scenePrompt, /darkness arriving soon/i);
assert.match(scenePrompt, /spring atmosphere with fresh greenery/i);
assert.match(scenePrompt, /selected time of day alone controls lighting/i);
assert.doesNotMatch(scenePrompt, /mild soft daylight/i);
const studioTwilightPrompt = context.buildPrompt(
  [{ photoId: "d4911bb4e1dc", role: "top" }],
  { season: "", background: "studio", sceneTime: "sunset_twilight" },
);
assert.match(studioTwilightPrompt, /late-sunset-to-twilight studio lighting look/i);
assert.match(studioTwilightPrompt, /cool dusky blue-violet ambient fill/i);
assert.match(studioTwilightPrompt, /keep the seamless gray backdrop neutral gray/i);
assert.match(studioTwilightPrompt, /do not make it full night/i);
assert.match(scenePrompt, /mid-stride walking pose/i);
assert.match(scenePrompt, /hands casually inside existing pockets/i);
assert.match(scenePrompt, /gaze off-camera/i);
assert.match(scenePrompt, /rather than at the lens or center of the frame/i);
assert.match(scenePrompt, /do not invent pockets/i);
assert.match(scenePrompt, /selected season may affect only environmental foliage, weather and atmosphere/i);
assert.match(scenePrompt, /do not add, remove, recolor, replace/i);

const tinyJpegDataUrl = context.bytesToDataUrl(new Uint8Array([0xff, 0xd8, 0xff]), "image/jpeg");
const catalogInputs = [
  { photoId: "d4911bb4e1dc", role: "top", imageDataUrl: tinyJpegDataUrl },
  { photoId: "aabbccddeeff", role: "bottom", imageDataUrl: tinyJpegDataUrl },
  { photoId: "112233445566", role: "shoes", imageDataUrl: tinyJpegDataUrl },
];
const validatedItems = context.validateItems(catalogInputs);
assert.equal(validatedItems.length, 3, "more than two clothing references are accepted");
assert.equal(validatedItems[0].role, "top");
const payload = context.buildGenApiPayload({
  personDataUrl: tinyJpegDataUrl,
  itemDataUrls: validatedItems.map((item) => item.imageDataUrl),
  items: validatedItems,
  scene: { season: "", background: "studio" },
});
assert.equal(payload.image_size, "1024x768");
assert.equal(payload.quality, "high");
assert.equal(payload.reasoning_effort, "high");
assert.equal(payload.num_images, 1);
assert.equal(payload.model, "sunburst");
assert.equal(payload.image_urls.length, 4, "one person image plus every selected catalog reference");

const maxCatalogInputs = Array.from({ length: 15 }, (_, index) => ({
  photoId: (0x1001 + index).toString(16).padStart(12, "0"),
  role: "accessory",
  imageDataUrl: tinyJpegDataUrl,
}));
const maxValidatedItems = context.validateItems(maxCatalogInputs);
assert.equal(maxValidatedItems.length, 15, "the full GenAPI catalog-reference allowance is accepted");
const maxPayload = context.buildGenApiPayload({
  personDataUrl: tinyJpegDataUrl,
  itemDataUrls: maxValidatedItems.map((item) => item.imageDataUrl),
  items: maxValidatedItems,
  scene: { season: "winter", background: "studio" },
});
assert.equal(maxPayload.image_urls.length, 16, "15 clothing references plus the person photo reach GenAPI's 16-image limit exactly");

let excessiveItemsError = "";
try {
  context.validateItems(Array.from({ length: 16 }, (_, index) => ({
    photoId: (index + 1).toString(16).padStart(12, "0"),
    role: "accessory",
    imageDataUrl: tinyJpegDataUrl,
  })));
} catch (error) { excessiveItemsError = error.message; }
assert.equal(excessiveItemsError, "bad_items", "more than 15 catalog references are rejected (the 16th model input is the person)");

let response = await handler(new Request("https://edge.example/tryon", { method: "GET" }));
assert.equal(response.status, 405, "non-POST methods are rejected");

response = await handler(new Request("https://edge.example/tryon", {
  method: "POST",
  headers: { "content-type": "application/json", origin: "https://stylesense-eight.vercel.app" },
  body: JSON.stringify({ action: "start" }),
}));
assert.equal(response.status, 401, "missing bearer token is rejected before user-facing actions");
assert.equal((await response.json()).error, "auth_required");

response = await handler(new Request("https://edge.example/tryon", {
  method: "POST",
  headers: {
    "content-type": "application/json",
    origin: "https://stylesense-eight.vercel.app",
    authorization: "Bearer valid-test-token",
    apikey: "offline-public-key",
  },
  body: JSON.stringify({ action: "start" }),
}));
assert.equal(response.status, 503, "a verified user still cannot start while the feature gate is closed");
assert.equal((await response.json()).error, "feature_disabled");
assert.equal(authCalls(), 1, "bearer token was verified with Supabase Auth");

const restricted = loadHandler({
  TRYON_PUBLIC_ENABLED: "true",
  TRYON_ALLOWED_EMAILS: "tester@example.test",
  TRYON_ALLOWED_ORIGINS: "https://stylesense-eight.vercel.app",
  SUPABASE_URL: "https://sckvvierunssukuhmivv.supabase.co",
  SUPABASE_ANON_KEY: "offline-public-key",
});
response = await restricted.handler(new Request("https://edge.example/tryon", {
  method: "POST",
  headers: {
    "content-type": "application/json",
    origin: "https://stylesense-eight.vercel.app",
    authorization: "Bearer valid-test-token",
  },
  body: JSON.stringify({ action: "start" }),
}));
assert.equal(response.status, 403, "authenticated non-testers are denied even when the production gate is enabled");
assert.equal((await response.json()).error, "tester_access_required");
response = await restricted.handler(new Request("https://edge.example/tryon", {
  method: "POST",
  headers: {
    "content-type": "application/json",
    origin: "https://stylesense-eight.vercel.app",
    authorization: "Bearer valid-test-token",
  },
  body: JSON.stringify({ action: "status", jobId: "offline-job", jobToken: "offline-capability" }),
}));
assert.equal(response.status, 403, "non-testers cannot poll a job even if they know its capability");
assert.equal(restricted.fetchCalls(), 2, "allowlist denials make only the independent Auth lookups; no paid/external call");

response = await handler(new Request("https://edge.example/tryon", {
  method: "POST",
  headers: {
    "content-type": "application/json",
    origin: "https://stylesense-eight.vercel.app",
    authorization: "Bearer bad-test-token",
    apikey: "offline-public-key",
  },
  body: JSON.stringify({ action: "start" }),
}));
assert.equal(response.status, 401, "invalid bearer token is rejected");

response = await handler(new Request("https://edge.example/tryon", {
  method: "POST",
  headers: {
    "content-type": "application/json",
    "x-stylesense-client": "android",
    authorization: "Bearer valid-test-token",
    apikey: "offline-public-key",
  },
  body: JSON.stringify({ action: "start" }),
}));
assert.equal(response.status, 503, "native Android can reach the closed server gate without a browser Origin");
assert.equal((await response.json()).error, "feature_disabled");
assert.equal(authCalls(), 3, "native user tokens are also verified through Supabase Auth");

response = await handler(new Request("https://edge.example/tryon", {
  method: "POST",
  headers: { "content-type": "application/json", authorization: "Bearer valid-test-token" },
  body: JSON.stringify({ action: "start" }),
}));
assert.equal(response.status, 403, "non-browser requests without the explicit Android client marker are rejected");

response = await handler(new Request("https://edge.example/tryon", {
  method: "OPTIONS",
  headers: { origin: "https://stylesense-eight.vercel.app" },
}));
assert.equal(response.status, 204, "configured origin passes preflight");
assert.equal(response.headers.get("access-control-allow-origin"), "https://stylesense-eight.vercel.app");

response = await handler(new Request("https://edge.example/tryon", {
  method: "OPTIONS",
  headers: { origin: "https://not-allowed.example" },
}));
assert.equal(response.status, 403, "unknown origin is rejected");

const oversized = {
  method: "POST",
  headers: new Headers({ "content-length": "9000000" }),
  body: null,
  json: async () => { throw new Error("must reject from length before reading"); },
};
response = await handler(oversized);
assert.equal(response.status, 413, "oversized requests are rejected before parsing or auth");

let streamError = "";
try {
  await context.readJsonLimited({
    headers: new Headers(),
    body: new ReadableStream({ start(controller) { controller.enqueue(new TextEncoder().encode("123456")); controller.close(); } }),
  }, 4);
} catch (error) { streamError = error.message; }
assert.equal(streamError, "request_too_large", "chunked bodies are limited even without Content-Length");

const personDataUrlAtBudget = `data:image/jpeg;base64,${"A".repeat(2_000_000)}`; // 1.5 MB decoded image
const itemDataUrlAtBudget = `data:image/jpeg;base64,${"A".repeat(600_000)}`; // 450 KB decoded image
const maxRequestBodyBytes = new TextEncoder().encode(JSON.stringify({
  action: "start",
  personImage: personDataUrlAtBudget,
  items: Array.from({ length: 15 }, (_, index) => ({
    photoId: (0x2001 + index).toString(16).padStart(12, "0"),
    role: "accessory",
    imageDataUrl: itemDataUrlAtBudget,
  })),
  season: "winter",
  sceneBackground: "studio",
  sceneTime: "day",
  turnstileToken: "t".repeat(2048),
})).byteLength;
assert.ok(maxRequestBodyBytes > 10_000_000, "boundary payload includes 15 base64-encoded item references and the person photo");
assert.ok(maxRequestBodyBytes <= 12 * 1024 * 1024, "the configured 12 MiB request limit covers the largest browser-compressed outfit");

const clientSource = await readFile(new URL("../site/genapi-tryon-client.js", import.meta.url), "utf8");
const clientContext = {
  TextEncoder,
  Response,
  fetch: async (_url, init) => {
    clientFetchCalls++;
    capturedClientBody = String(init.body);
    return new Response(JSON.stringify({ jobId: "offline-job", jobToken: "offline-capability" }), {
      status: 202,
      headers: { "content-type": "application/json" },
    });
  },
};
let clientFetchCalls = 0;
let capturedClientBody = "";
vm.createContext(clientContext);
vm.runInContext(
  clientSource.replace("export function createTryOnClient", "function createTryOnClient") +
    "\nglobalThis.createTryOnClient = createTryOnClient;",
  clientContext,
  { filename: "site/genapi-tryon-client.js" },
);
const client = clientContext.createTryOnClient({
  supabaseUrl: "https://example.supabase.co",
  publishableKey: "offline-public-key",
  getAccessToken: async () => "valid-test-token",
});
const clientItems = Array.from({ length: 15 }, (_, index) => ({
  photoId: (0x3001 + index).toString(16).padStart(12, "0"),
  role: "accessory",
  imageDataUrl: tinyJpegDataUrl,
}));
await client.start({
  personImage: tinyJpegDataUrl,
  items: clientItems,
  season: "",
  sceneBackground: "studio",
  sceneTime: "sunset_twilight",
  turnstileToken: "offline-turnstile-token",
});
assert.equal(clientFetchCalls, 1, "the frontend sends a single start request for all 15 catalog pieces");
assert.equal(JSON.parse(capturedClientBody).items.length, 15, "the client forwards every selected catalog piece");
assert.equal(JSON.parse(capturedClientBody).sceneTime, "sunset_twilight", "the selected twilight mode reaches the Edge Function");
await client.start({
  personImage: tinyJpegDataUrl,
  items: clientItems.slice(0, 1),
  season: "",
  sceneBackground: "studio",
  turnstileToken: "offline-turnstile-token",
});
assert.equal(clientFetchCalls, 2, "a backward-compatible daytime request is accepted");
assert.equal(JSON.parse(capturedClientBody).sceneTime, "day", "omitting sceneTime defaults to daytime");
assert.throws(() => client.start({
  personImage: tinyJpegDataUrl,
  items: clientItems.slice(0, 1),
  season: "",
  sceneBackground: "studio",
  sceneTime: "night",
  turnstileToken: "offline-turnstile-token",
}), /Choose a supported time of day/, "the frontend rejects unsupported scene times");
assert.throws(() => client.start({
  personImage: tinyJpegDataUrl,
  items: [...clientItems, { ...clientItems[0], photoId: "ffffffffffff" }],
  season: "",
  sceneBackground: "studio",
  turnstileToken: "offline-turnstile-token",
}), /Choose up to 15 catalog pieces/, "the frontend enforces GenAPI's real 16-reference ceiling");
await assert.rejects(client.start({
  personImage: `data:image/jpeg;base64,${"A".repeat(12 * 1024 * 1024)}`,
  items: [clientItems[0]],
  season: "",
  sceneBackground: "studio",
  turnstileToken: "offline-turnstile-token",
}), /request_too_large/, "the client refuses a payload beyond the Edge Function body limit before sending it");
assert.equal(clientFetchCalls, 2, "oversized, invalid and over-limit inputs never reach the Edge Function");

const uiSource = await readFile(new URL("../site/tryon-ui.js", import.meta.url), "utf8");
assert.match(uiSource, /function initialSelection\(entries\)\s*\{\s*return new Set\(entries\.map\(\(entry\) => entry\.index\)\);/);
assert.doesNotMatch(uiSource, /selected\.size\s*>=\s*2|selected\.size\s*<\s*2/, "the old two-item UI cap is removed");
assert.match(uiSource, /function beginProgress\(/, "the try-on UI starts a live progress display");
assert.match(uiSource, /function completeProgress\(/, "the progress display reaches 100% only after a result is received");
assert.match(uiSource, /MAX_IN_FLIGHT_PROGRESS = 94/, "the estimated bar stays below 100% until completion is confirmed");
assert.match(uiSource, /onProgress: \(\{ progress \}\) => updateProgress\(progress\)/, "provider progress is merged into the live estimate");
assert.match(uiSource, /sceneTime:\s*scene\.sceneTime/, "the UI forwards the selected scene time");
assert.match(uiSource, /tryonSceneTime/, "the time field participates in custom-select setup");
const progressPages = await Promise.all([
  readFile(new URL("../index.html", import.meta.url), "utf8"),
  readFile(new URL("../site/index.html", import.meta.url), "utf8"),
]);
for (const markup of progressPages) {
  assert.match(markup, /id="tryonProgress" class="tryon-progress" hidden/, "both web routes include the animated progress card");
  assert.match(markup, /role="progressbar"[^>]*aria-valuenow="0"/, "the progress bar exposes accessible status");
  assert.match(markup, /id="tryonProgressEta"/, "the user sees an estimated remaining time");
  assert.match(markup, /id="tryonSceneTime"[\s\S]*?value="sunset_twilight"/, "both web routes expose the dusk lighting selection");
  assert.match(markup, /sceneTime:\s*(?:timeEl|time)\s*\?\s*(?:timeEl|time)\.value\s*:\s*['"]day['"]/, "both web routes return the selected time with a daytime fallback");
  assert.match(markup, /@keyframes tryonProgressShimmer/, "the progress bar has a shimmer animation");
  assert.ok(markup.includes("prefers-reduced-motion:reduce){.tryon-progress:not([hidden])"), "the animation respects reduced-motion preferences");
}

assert.equal(fetchCalls(), 3, "only three mocked Auth lookups ran; no Turnstile, GenAPI or external request was made");
console.log("try-on offline tests passed (tester allowlist, unlimited tester quota bypass, quota fallback, non-tester denial, day/twilight contract, payload and auth guards, zero provider calls)");
