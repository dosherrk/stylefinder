// StyleSense — GenAPI GPT Image 2.6 try-on gateway.
// Supabase Edge Function source; keep the public feature gate OFF unless explicitly approved.
// The hard server gate defaults to OFF; the GenAPI key is never returned to clients.

const BUCKET = "tryon-private";
const GENAPI_CREATE_URL = "https://api.gen-api.ru/api/v1/networks/gpt-image-2-6";
const GENAPI_STATUS_BASE = "https://api.gen-api.ru/api/v1/request/get/";
const TURNSTILE_VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";
const encoder = new TextEncoder();
const MAX_CATALOG_ITEMS = 15; // GenAPI's GPT Image 2.6 schema allows 1–16 image_urls; one is the person photo
const DEFAULT_MAX_REQUEST_BYTES = 12 * 1024 * 1024;
const allowedRoles = new Set(["top", "bottom", "one_piece", "outerwear", "shoes", "bag", "accessory"]);
const roleLabels = {
  top: "top garment",
  bottom: "bottom garment",
  one_piece: "one-piece garment",
  outerwear: "outerwear",
  shoes: "shoes",
  bag: "bag",
  accessory: "accessory",
};
const allowedSeasons = new Set(["spring", "summer", "autumn", "winter"]);
const allowedBackgrounds = new Set(["studio", "moscow_city", "park", "japanese_school"]);
const allowedSceneTimes = new Set(["day", "sunset_twilight"]);
const seasonPrompts = {
  spring: "spring atmosphere with fresh greenery and a few delicate blossoms",
  summer: "summer atmosphere with lush greenery",
  autumn: "autumn atmosphere with amber and russet foliage",
  winter: "winter atmosphere with bare trees, subtle snow or frost where appropriate",
};
const backgroundPrompts = {
  studio: "a clean neutral medium-gray photography studio with a seamless backdrop and soft diffused key and fill lighting",
  moscow_city: "a photorealistic outdoor plaza with the recognizable glass skyscrapers of Moscow City in the background, without logos or readable signs",
  park: "a photorealistic landscaped city park with a path and trees",
  japanese_school: "the exterior courtyard of a generic Japanese school with recognizable Japanese school architecture, no visible students, logos or readable signs",
};

function env(name, fallback = "") {
  return (Deno.env.get(name) ?? fallback).trim();
}

function allowedOrigins() {
  return env("TRYON_ALLOWED_ORIGINS").split(",").map((v) => v.trim()).filter(Boolean);
}

function makeHeaders(req, isPreflight = false) {
  const origin = req.headers.get("origin") ?? "";
  const headers = {
    "Content-Type": "application/json; charset=utf-8",
    "Vary": "Origin",
    "Cache-Control": "no-store",
  };
  if (origin && allowedOrigins().includes(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
    headers["Access-Control-Allow-Methods"] = "POST, OPTIONS";
    headers["Access-Control-Allow-Headers"] = "authorization, apikey, content-type, x-client-info, x-tryon-cleanup-secret, x-stylesense-client";
    headers["Access-Control-Max-Age"] = "86400";
  }
  return headers;
}

function json(req, body, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: makeHeaders(req) });
}

function allowedOrigin(req) {
  const origin = req.headers.get("origin") ?? "";
  if (origin) return allowedOrigins().includes(origin);
  // Native clients have no browser Origin. This public marker is not an auth control;
  // every user action still requires a verified Supabase user and Turnstile token.
  return req.headers.get("x-stylesense-client") === "android";
}

function isNativeAndroidRequest(req) {
  return !req.headers.get("origin") && req.headers.get("x-stylesense-client") === "android";
}

function enabled() {
  return env("TRYON_PUBLIC_ENABLED").toLowerCase() === "true";
}

// Server-only tester allowlist. Empty or malformed configuration fails closed.
function allowedTesterEmails() {
  return env("TRYON_ALLOWED_EMAILS").split(",")
    .map((email) => email.trim().toLowerCase())
    .filter((email) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email));
}

function isAllowedTester(email) {
  const normalized = typeof email === "string" ? email.trim().toLowerCase() : "";
  return Boolean(normalized && allowedTesterEmails().includes(normalized));
}

function supabaseConfig() {
  const base = env("SUPABASE_URL").replace(/\/$/, "");
  const key = env("SUPABASE_SERVICE_ROLE_KEY");
  if (!base || !key) throw new Error("server_config_missing");
  return { base, key };
}

function serviceHeaders(extra = {}) {
  const { key } = supabaseConfig();
  return {
    "apikey": key,
    "Authorization": `Bearer ${key}`,
    ...extra,
  };
}

// Independently verify the user access token with Supabase Auth. This function
// keeps verify_jwt=false so its secret-protected cleanup action can be called by
// Vercel Cron; user-facing actions never trust an unverified JWT claim.
async function authenticatedUser(req) {
  const match = (req.headers.get("authorization") ?? "").match(/^Bearer\s+([^\s]+)$/i);
  if (!match) return null;
  const base = env("SUPABASE_URL").replace(/\/$/, "");
  if (!base) throw new Error("auth_url_missing");
  const publicKey = env("SUPABASE_ANON_KEY") || env("SUPABASE_PUBLISHABLE_KEY");
  if (!publicKey) throw new Error("auth_key_missing");
  const res = await fetch(`${base}/auth/v1/user`, {
    method: "GET",
    headers: {
      "apikey": publicKey,
      "Authorization": `Bearer ${match[1]}`,
      "Accept": "application/json",
    },
  });
  if (res.status === 401 || res.status === 403) return null;
  if (!res.ok) throw new Error("auth_service_unavailable");
  const user = await res.json();
  const id = typeof user?.id === "string" ? user.id : "";
  const email = typeof user?.email === "string" ? user.email.trim().toLowerCase() : "";
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(id)) return null;
  if (!email || !(user.email_confirmed_at || user.confirmed_at)) return null;
  return { id, email };
}

function encodeStoragePath(path) {
  return path.split("/").map((part) => encodeURIComponent(part)).join("/");
}

async function storageUpload(path, bytes, mime) {
  const { base } = supabaseConfig();
  const res = await fetch(`${base}/storage/v1/object/${BUCKET}/${encodeStoragePath(path)}`, {
    method: "POST",
    headers: serviceHeaders({
      "Content-Type": mime,
      "x-upsert": "true",
    }),
    body: bytes,
  });
  if (!res.ok) throw new Error("storage_upload_failed");
}

async function storageSign(path, expiresIn = 900) {
  const { base } = supabaseConfig();
  const res = await fetch(`${base}/storage/v1/object/sign/${BUCKET}/${encodeStoragePath(path)}`, {
    method: "POST",
    headers: serviceHeaders({ "Content-Type": "application/json" }),
    body: JSON.stringify({ expiresIn }),
  });
  if (!res.ok) throw new Error("storage_sign_failed");
  const data = await res.json();
  const raw = data.signedURL ?? data.signedUrl ?? data.signed_url;
  if (typeof raw !== "string" || !raw) throw new Error("storage_sign_bad_response");
  if (/^https:\/\//i.test(raw)) return raw;
  if (raw.startsWith("/storage/v1/")) return `${base}${raw}`;
  return `${base}/storage/v1${raw.startsWith("/") ? raw : `/${raw}`}`;
}

async function storageDelete(path) {
  if (!path) return;
  const { base } = supabaseConfig();
  const res = await fetch(`${base}/storage/v1/object/${BUCKET}`, {
    method: "DELETE",
    headers: serviceHeaders({ "Content-Type": "application/json" }),
    body: JSON.stringify({ prefixes: [path] }),
  });
  if (!res.ok && res.status !== 404) throw new Error("storage_delete_failed");
}

async function restRequest(path, options = {}) {
  const { base } = supabaseConfig();
  const res = await fetch(`${base}/rest/v1/${path}`, {
    ...options,
    headers: serviceHeaders({
      "Content-Type": "application/json",
      ...(options.headers ?? {}),
    }),
  });
  if (!res.ok) throw new Error("database_request_failed");
  const text = await res.text();
  return text ? JSON.parse(text) : null;
}

async function insertJob(record) {
  await restRequest("tryon_jobs", {
    method: "POST",
    headers: { "Prefer": "return=minimal" },
    body: JSON.stringify(record),
  });
}

async function patchJob(id, updates) {
  const query = new URLSearchParams({ id: `eq.${id}` });
  await restRequest(`tryon_jobs?${query.toString()}`, {
    method: "PATCH",
    headers: { "Prefer": "return=minimal" },
    body: JSON.stringify({ ...updates, updated_at: new Date().toISOString() }),
  });
}

async function getJob(id) {
  const query = new URLSearchParams({
    select: "id,user_id,job_token_hash,status,provider_request_id,progress,result_path,expires_at,last_polled_at,provider_cost_rub,error_code",
    id: `eq.${id}`,
    limit: "1",
  });
  const rows = await restRequest(`tryon_jobs?${query.toString()}`, { method: "GET" });
  return Array.isArray(rows) ? (rows[0] ?? null) : null;
}

async function claimDailySlot(userId) {
  const result = await restRequest("rpc/tryon_claim_daily_slot", {
    method: "POST",
    body: JSON.stringify({ p_user_id: userId }),
  });
  return result === true;
}

// Server-allowlisted testers are exempt from the app's daily quota.
// Keep the atomic database claim for any future non-tester rollout.
async function hasGenerationAllowance(email, userId) {
  if (isAllowedTester(email)) return true;
  return claimDailySlot(userId);
}

function hex(bytes) {
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

async function sha256(value) {
  return hex(new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(value))));
}

function clientIp(req) {
  const direct = req.headers.get("cf-connecting-ip") ?? req.headers.get("x-real-ip");
  const forwarded = req.headers.get("x-forwarded-for")?.split(",")[0]?.trim();
  const ip = (direct ?? forwarded ?? "").trim();
  return ip && ip.length <= 80 ? ip : "";
}

function randomToken() {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function constantTimeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

function decodeImageDataUrl(dataUrl, limitBytes = null) {
  const configuredBytes = Number(limitBytes) || Number(env("TRYON_MAX_IMAGE_BYTES", "1500000")) || 1500000;
  const maxBytes = Math.max(1024, Math.min(2 * 1024 * 1024, configuredBytes));
  if (typeof dataUrl !== "string" || dataUrl.length > Math.ceil(maxBytes * 4 / 3) + 256) {
    throw new Error("bad_image_size");
  }
  const match = dataUrl.match(/^data:(image\/(?:jpeg|png|webp));base64,([A-Za-z0-9+/]+={0,2})$/i);
  if (!match) throw new Error("bad_image_format");
  const mime = match[1].toLowerCase();
  const binary = atob(match[2]);
  if (!binary.length || binary.length > maxBytes) throw new Error("bad_image_size");
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  if (!imageMagicMatches(bytes, mime)) throw new Error("bad_image_content");
  return { bytes, mime };
}

function imageMagicMatches(bytes, mime) {
  if (mime === "image/jpeg") return bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
  if (mime === "image/png") return bytes.length >= 8 && bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47 && bytes[4] === 0x0d && bytes[5] === 0x0a && bytes[6] === 0x1a && bytes[7] === 0x0a;
  if (mime === "image/webp") return bytes.length >= 12 && String.fromCharCode(...bytes.slice(0, 4)) === "RIFF" && String.fromCharCode(...bytes.slice(8, 12)) === "WEBP";
  return false;
}

function outputMime(bytes, header) {
  const h = header.toLowerCase().split(";")[0].trim();
  if (h === "image/png" && imageMagicMatches(bytes, h)) return "image/png";
  if ((h === "image/jpeg" || h === "image/jpg") && imageMagicMatches(bytes, "image/jpeg")) return "image/jpeg";
  if (h === "image/webp" && imageMagicMatches(bytes, h)) return "image/webp";
  if (imageMagicMatches(bytes, "image/png")) return "image/png";
  if (imageMagicMatches(bytes, "image/jpeg")) return "image/jpeg";
  if (imageMagicMatches(bytes, "image/webp")) return "image/webp";
  return "";
}

async function verifyTurnstile(token, ip, origin, nativeAndroid) {
  const secret = env("TRYON_TURNSTILE_SECRET_KEY");
  if (!secret || !token || token.length > 4096) return false;
  const form = new URLSearchParams({ secret, response: token });
  if (ip) form.set("remoteip", ip);
  const res = await fetch(TURNSTILE_VERIFY_URL, { method: "POST", body: form });
  if (!res.ok) return false;
  const data = await res.json();
  if (data.success !== true) return false;
  if (data.action && data.action !== "tryon_start") return false;
  let expectedHost = "";
  try {
    expectedHost = nativeAndroid
      ? env("TRYON_ANDROID_TURNSTILE_HOST", "stylesense-eight.vercel.app")
      : new URL(origin).hostname;
  } catch {
    return false;
  }
  if (!expectedHost || (data.hostname && data.hostname !== expectedHost)) return false;
  return true;
}

function validateItems(value) {
  // GenAPI permits at most 16 image_urls total: one person plus 15 catalog items.
  if (!Array.isArray(value) || value.length < 1 || value.length > MAX_CATALOG_ITEMS) throw new Error("bad_items");
  const seen = new Set();
  const itemMaxBytes = Math.max(64 * 1024, Math.min(1024 * 1024, Number(env("TRYON_MAX_ITEM_IMAGE_BYTES", "450000")) || 450000));
  return value.map((item) => {
    const photoId = typeof item?.photoId === "string" ? item.photoId.toLowerCase() : "";
    const role = typeof item?.role === "string" ? item.role : "";
    if (!/^[a-f0-9]{12}$/.test(photoId) || !allowedRoles.has(role) || seen.has(photoId)) throw new Error("bad_items");
    let image;
    try { image = decodeImageDataUrl(item?.imageDataUrl, itemMaxBytes); } catch { throw new Error("bad_item_image"); }
    if (image.mime !== "image/jpeg") throw new Error("bad_item_image_format");
    seen.add(photoId);
    return { photoId, role, imageDataUrl: bytesToDataUrl(image.bytes, image.mime), imageBytes: image.bytes.length };
  });
}

function validateScene(seasonValue, backgroundValue, sceneTimeValue) {
  const season = typeof seasonValue === "string" ? seasonValue : "";
  const background = typeof backgroundValue === "string" ? backgroundValue : "studio";
  const sceneTime = typeof sceneTimeValue === "string" ? sceneTimeValue : "day";
  if ((season !== "" && !allowedSeasons.has(season)) || !allowedBackgrounds.has(background) ||
      !allowedSceneTimes.has(sceneTime)) throw new Error("bad_scene");
  return { season, background, sceneTime };
}

function bytesToDataUrl(bytes, mime) {
  const chunks = [];
  const step = 0x8000;
  for (let offset = 0; offset < bytes.length; offset += step) {
    chunks.push(String.fromCharCode(...bytes.subarray(offset, Math.min(offset + step, bytes.length))));
  }
  return `data:${mime};base64,${btoa(chunks.join(""))}`;
}

function buildPrompt(items, scene) {
  const refs = items.map((item, index) => `${index + 2}: ${roleLabels[item.role]}`).join("; ");
  const season = scene.season ? seasonPrompts[scene.season] : "";
  const background = backgroundPrompts[scene.background];
  const sceneTime = scene.sceneTime || "day";
  const seasonTreatment = !scene.season
    ? "Do not add seasonal foliage, weather or styling cues."
    : scene.background === "studio"
      ? `Evoking ${season}, if appropriate, must be limited to a restrained environmental cue; keep the gray backdrop neutral, uncluttered and prop-free.`
      : `The environment should feel like ${season}.`;
  const timeTreatment = sceneTime === "sunset_twilight"
    ? scene.background === "studio"
      ? "Use a late-sunset-to-twilight studio lighting look, not a literal outdoor sky: a low, warm amber side key with soft elongated shadows, balanced by cool dusky blue-violet ambient fill. Make it feel as though the sun has just reached the horizon and darkness is approaching. Keep the seamless gray backdrop neutral gray, not orange or blue. Maintain enough realistic exposure and soft fill to clearly see the person's face and every garment; do not make it full night."
      : "Set the outdoor scene at the last light of sunset, fading into blue-hour twilight: the sun is barely above or just below the horizon, a narrow warm amber glow is fading at the horizon, the sky is deepening into dusky blue-violet, warm natural light is fading quickly, shadows are long and soft, and a few distant practical lights are just beginning to glow. Make it unmistakably late sunset with darkness arriving soon—not daytime or bright golden hour, but not full night. Keep realistic restrained colors and enough soft fill/exposure to clearly see the person's face and every garment."
    : scene.background === "studio"
      ? "Use soft, balanced neutral-white daytime studio lighting with even key and fill. Avoid sunset colors, blue-hour lighting or a night-time look."
      : "Set the scene in daytime with clear, soft natural daylight and balanced exposure. Avoid sunset colors, twilight or a night-time sky.";
  return [
    "Create one photorealistic full-body fashion try-on image, not a collage.",
    "Reference image 1 is the person. Preserve the person's identity, recognizable facial structure and features, hairstyle, natural underlying skin tone, body proportions and visible anatomy, but do not copy source-photo lighting or pose when they conflict with the generated scene.",
    "Relight the face and neck to match the generated environment: use the scene's light direction, intensity, softness, color temperature, exposure and ambient bounce/reflections. Replace the source photo's highlights, shadows and color cast with lighting consistent with the scene. Keep natural skin texture and tone, blend face, neck and body lighting seamlessly, and avoid a pasted-on or separately studio-lit face. Do not change identity or beautify facial features.",
    "Keep the face with a calm, neutral expression: relaxed facial muscles and brows, relaxed closed lips, no smile, frown or exaggerated emotion. Preserve the person's identity, facial features and natural underlying skin tone; do not change or beautify them.",
    "Show the person in a natural, relaxed mid-stride walking pose, as if casually walking past the camera. Turn the head slightly to one side and direct the gaze off-camera, rather than at the lens or center of the frame. Place both hands casually inside existing pockets of the selected garments where possible; do not invent pockets or alter clothing. If no suitable pockets are present, keep the hands relaxed and natural close to the body. Keep movement subtle, anatomy realistic, and garments visible. No crossed arms or legs, props, bags, or hands covering garment details.",
    `The remaining reference images are the selected catalog items in this order: ${refs}. Use each reference as the corresponding garment/accessory and combine the selected pieces into one coherent outfit.`,
    "Preserve the selected garments exactly as references allow: do not add, remove, recolor, replace or seasonally layer clothing. The selected season may affect only environmental foliage, weather and atmosphere; the selected time of day alone controls lighting. Neither selection may change the outfit.",
    `Set the scene to ${background}. ${seasonTreatment} ${timeTreatment}`,
    "Keep the whole person visible from head to toe, with realistic fabric folds and natural proportions. No extra people, text, labels, watermarks, split panels or before/after layout.",
    "This is an illustrative styling visualization; do not imply exact size, fit, fabric or product fidelity.",
  ].join(" ");
}

function buildGenApiPayload({ personDataUrl, itemDataUrls, items, scene, variant = "sunburst" }) {
  if (typeof personDataUrl !== "string" || !personDataUrl.startsWith("data:image/")) throw new Error("bad_person_data_url");
  if (!Array.isArray(itemDataUrls) || itemDataUrls.length !== items.length || itemDataUrls.length < 1 || itemDataUrls.length > MAX_CATALOG_ITEMS) {
    throw new Error("bad_item_data_urls");
  }
  return {
    is_sync: false,
    prompt: buildPrompt(items, scene),
    model: variant,
    image_urls: [personDataUrl, ...itemDataUrls],
    quality: "high",
    reasoning_effort: "high",
    image_size: "1024x768",
    background: "auto",
    num_images: 1,
    output_format: "png",
  };
}

async function startGenApi(apiKey, payload) {
  const res = await fetch(GENAPI_CREATE_URL, {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${apiKey}`,
      "Content-Type": "application/json",
      "Accept": "application/json",
    },
    body: JSON.stringify(payload),
  });
  let data = null;
  try { data = await res.json(); } catch { /* handled below */ }
  if (!res.ok) {
    const code = res.status === 401 ? "provider_auth_failed"
      : res.status === 422 ? "provider_rejected_payload"
      : res.status === 429 ? "provider_limit_or_balance"
      : "provider_unavailable";
    throw new Error(code);
  }
  const id = String(data?.request_id ?? data?.id ?? "");
  if (!/^\d+$/.test(id)) throw new Error("provider_bad_response");
  return { id, status: String(data?.status ?? "processing") };
}

async function getGenApiStatus(apiKey, requestId) {
  if (!/^\d+$/.test(String(requestId))) throw new Error("bad_provider_request_id");
  const res = await fetch(`${GENAPI_STATUS_BASE}${encodeURIComponent(String(requestId))}`, {
    method: "GET",
    headers: { "Authorization": `Bearer ${apiKey}`, "Accept": "application/json" },
  });
  if (!res.ok) throw new Error(res.status === 401 ? "provider_auth_failed" : "provider_status_unavailable");
  return await res.json();
}

function extractResultUrl(data) {
  if (Array.isArray(data?.result)) {
    const url = data.result.find((v) => typeof v === "string" && /^https:\/\//i.test(v));
    if (url) return url;
  }
  if (Array.isArray(data?.full_response)) {
    for (const item of data.full_response) {
      const url = item?.url ?? item?.image_url ?? item?.result;
      if (typeof url === "string" && /^https:\/\//i.test(url)) return url;
    }
  }
  return "";
}

function allowedResultUrl(raw) {
  try {
    const url = new URL(raw);
    const hosts = env("GENAPI_RESULT_HOSTS", "gen-api.storage.yandexcloud.net")
      .split(",").map((v) => v.trim().toLowerCase()).filter(Boolean);
    return url.protocol === "https:" && hosts.includes(url.hostname.toLowerCase()) && !url.username && !url.password;
  } catch {
    return false;
  }
}

async function fetchAndStoreResult(jobId, rawUrl) {
  if (!allowedResultUrl(rawUrl)) throw new Error("provider_result_host_blocked");
  const res = await fetch(rawUrl, { method: "GET", redirect: "error" });
  if (!res.ok) throw new Error("provider_result_download_failed");
  const maxBytes = 20 * 1024 * 1024;
  const declared = Number(res.headers.get("content-length") ?? 0);
  if (declared > maxBytes) throw new Error("provider_result_too_large");
  const bytes = new Uint8Array(await res.arrayBuffer());
  if (!bytes.length || bytes.length > maxBytes) throw new Error("provider_result_too_large");
  const mime = outputMime(bytes, res.headers.get("content-type") ?? "");
  if (!mime) throw new Error("provider_result_not_image");
  const ext = mime === "image/png" ? "png" : mime === "image/webp" ? "webp" : "jpg";
  const path = `results/${jobId}/result.${ext}`;
  await storageUpload(path, bytes, mime);
  return path;
}

function safeProgress(value) {
  const n = Number(value);
  return Number.isFinite(n) ? Math.max(0, Math.min(100, Math.round(n))) : 0;
}

async function startAction(req, body, userId, userEmail) {
  if (!enabled()) return json(req, { error: "feature_disabled" }, 503);
  if (!allowedOrigin(req)) return json(req, { error: "origin_not_allowed" }, 403);
  const apiKey = env("GENAPI_API_KEY");
  if (!apiKey || !env("TRYON_TURNSTILE_SECRET_KEY")) return json(req, { error: "server_not_configured" }, 503);

  const origin = req.headers.get("origin") ?? "";
  const ip = clientIp(req);
  if (!(await verifyTurnstile(body.turnstileToken, ip, origin, isNativeAndroidRequest(req)))) {
    return json(req, { error: "human_check_failed" }, 403);
  }

  let items;
  let image;
  let scene;
  try {
    items = validateItems(body.items);
    image = decodeImageDataUrl(body.personImage);
    scene = validateScene(body.season, body.sceneBackground, body.sceneTime);
    if (image.mime !== "image/jpeg") throw new Error("person_image_must_be_jpeg");
  } catch (error) {
    const code = error instanceof Error ? error.message : "bad_request";
    return json(req, { error: code }, 400);
  }

  const totalImageBytes = image.bytes.length + items.reduce((total, item) => total + item.imageBytes, 0);
  if (totalImageBytes > 10_000_000) return json(req, { error: "images_too_large" }, 413);

  // Server-allowlisted testers have no app-side daily cap; future non-test access
  // still falls back to the atomic one-per-account-per-Moscow-day database claim.
  let allowed;
  try { allowed = await hasGenerationAllowance(userEmail, userId); } catch {
    return json(req, { error: "rate_limit_unavailable" }, 503);
  }
  if (!allowed) return json(req, { error: "daily_limit_reached" }, 429);

  const jobId = crypto.randomUUID();
  const jobToken = randomToken();
  const jobTokenHash = await sha256(jobToken);
  const variantValue = env("GENAPI_IMAGE_VARIANT", "sunburst").toLowerCase();
  const variant = variantValue === "flare" ? "flare" : "sunburst";
  // Release contract: do not change these without a separate cost review.
  const imageSize = "1024x768";
  const quality = "high";
  const jobTtlHours = Math.max(1, Math.min(24, Number(env("TRYON_JOB_TTL_HOURS", "24")) || 24));
  let jobCreated = false;
  let genApiCallStarted = false;

  try {
    await insertJob({
      id: jobId,
      user_id: userId,
      job_token_hash: jobTokenHash,
      status: "submitting",
      progress: 0,
      item_photo_ids: items.map((item) => item.photoId),
      item_roles: items.map((item) => ({ photoId: item.photoId, role: item.role })),
      model_variant: variant,
      image_size: imageSize,
      quality,
      expires_at: new Date(Date.now() + jobTtlHours * 60 * 60 * 1000).toISOString(),
    });
    jobCreated = true;

    const payload = buildGenApiPayload({
      personDataUrl: bytesToDataUrl(image.bytes, image.mime),
      itemDataUrls: items.map((item) => item.imageDataUrl),
      items,
      scene,
      variant,
    });

    // Exactly one POST. Never retry when the provider outcome is ambiguous.
    genApiCallStarted = true;
    const provider = await startGenApi(apiKey, payload);
    await patchJob(jobId, {
      status: "processing",
      provider_request_id: provider.id,
      progress: safeProgress(provider.status === "success" ? 100 : 0),
    });
    return json(req, { jobId, jobToken, status: "processing" }, 202);
  } catch (error) {
    const code = error instanceof Error ? error.message : "start_failed";
    if (!jobCreated) return json(req, { error: "job_setup_failed", retrySafe: false }, 503);

    const deterministicProviderRejection = [
      "provider_auth_failed",
      "provider_rejected_payload",
      "provider_limit_or_balance",
    ].includes(code);
    const state = genApiCallStarted && !deterministicProviderRejection ? "submission_unknown" : "failed";
    const publicCode = code.startsWith("provider_")
      ? code
      : genApiCallStarted ? "submission_unknown" : "job_setup_failed";
    try { await patchJob(jobId, { status: state, error_code: publicCode }); } catch { /* expiration cleanup retries */ }

    // A daily slot is an attempt allowance and is not released after a failed
    // or ambiguous provider submission; this prevents duplicate paid calls.
    if (state === "failed") return json(req, { error: publicCode, retrySafe: false }, 502);
    return json(req, { jobId, jobToken, status: "submission_unknown", error: publicCode, retrySafe: false }, 202);
  }
}

async function statusAction(req, body, userId) {
  if (!enabled()) return json(req, { error: "feature_disabled" }, 503);
  if (!allowedOrigin(req)) return json(req, { error: "origin_not_allowed" }, 403);
  const apiKey = env("GENAPI_API_KEY");
  if (!apiKey) return json(req, { error: "server_not_configured" }, 503);
  const jobId = typeof body.jobId === "string" ? body.jobId : "";
  const jobToken = typeof body.jobToken === "string" ? body.jobToken : "";
  if (!/^[0-9a-f-]{36}$/i.test(jobId) || jobToken.length < 32 || jobToken.length > 128) {
    return json(req, { error: "bad_job_token" }, 400);
  }

  let job;
  try { job = await getJob(jobId); } catch {
    return json(req, { error: "job_lookup_failed" }, 503);
  }
  if (!job || job.user_id !== userId || !constantTimeEqual(job.job_token_hash, await sha256(jobToken))) {
    return json(req, { error: "job_not_found" }, 404);
  }
  if (Date.parse(job.expires_at) <= Date.now()) return json(req, { error: "job_expired" }, 410);

  if (job.status === "succeeded" && job.result_path) {
    try {
      const resultUrl = await storageSign(job.result_path, 900);
      return json(req, { status: "succeeded", progress: 100, resultUrl });
    } catch {
      return json(req, { error: "result_unavailable" }, 503);
    }
  }
  if (job.status === "failed" || job.status === "submission_unknown") {
    return json(req, { status: job.status, error: job.error_code ?? "generation_failed", retrySafe: false });
  }
  if (!job.provider_request_id) return json(req, { status: "processing", progress: safeProgress(job.progress) }, 202);

  const lastPoll = Date.parse(job.last_polled_at ?? "");
  if (Number.isFinite(lastPoll) && Date.now() - lastPoll < 3500) {
    return json(req, { status: "processing", progress: safeProgress(job.progress) }, 202);
  }

  try {
    await patchJob(jobId, { last_polled_at: new Date().toISOString() });
    const data = await getGenApiStatus(apiKey, job.provider_request_id);
    const providerStatus = String(data?.status ?? "").toLowerCase();
    const progress = safeProgress(data?.progress);

    if (["processing", "starting", "queued", "pending"].includes(providerStatus)) {
      await patchJob(jobId, { status: "processing", progress });
      return json(req, { status: "processing", progress }, 202);
    }

    if (providerStatus === "error" || providerStatus === "failed") {
      await patchJob(jobId, { status: "failed", progress, error_code: "provider_generation_failed" });
      return json(req, { status: "failed", error: "provider_generation_failed", retrySafe: false });
    }

    if (providerStatus !== "success") {
      await patchJob(jobId, { status: "failed", error_code: "provider_unknown_status" });
      return json(req, { status: "failed", error: "provider_unknown_status", retrySafe: false });
    }

    const rawUrl = extractResultUrl(data);
    if (!rawUrl) throw new Error("provider_result_missing");
    const resultPath = await fetchAndStoreResult(jobId, rawUrl);
    const providerCost = Number(data?.cost);
    await patchJob(jobId, {
      status: "succeeded",
      progress: 100,
      result_path: resultPath,
      provider_cost_rub: Number.isFinite(providerCost) && providerCost >= 0 ? providerCost : null,
      error_code: null,
    });
    const resultUrl = await storageSign(resultPath, 900);
    return json(req, { status: "succeeded", progress: 100, resultUrl });
  } catch (error) {
    const code = error instanceof Error ? error.message : "status_failed";
    if (code === "provider_result_host_blocked" || code === "provider_result_not_image" || code === "provider_result_too_large") {
      try { await patchJob(jobId, { status: "failed", error_code: code }); } catch { /* cleanup retries */ }
      return json(req, { status: "failed", error: code, retrySafe: false }, 502);
    }
    return json(req, { error: "provider_status_unavailable" }, 502);
  }
}

function moscowDateDaysAgo(days, instant = new Date()) {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: "Europe/Moscow",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(instant);
  const values = Object.fromEntries(parts.filter((part) => part.type !== "literal").map((part) => [part.type, part.value]));
  const utcMidnight = Date.UTC(Number(values.year), Number(values.month) - 1, Number(values.day) - days);
  return new Date(utcMidnight).toISOString().slice(0, 10);
}

async function cleanupAction(req) {
  const expected = env("TRYON_CLEANUP_SECRET");
  const supplied = req.headers.get("x-tryon-cleanup-secret") ?? "";
  if (!expected || !constantTimeEqual(expected, supplied)) return json(req, { error: "unauthorized" }, 401);
  const now = new Date().toISOString();
  const expiredQuery = new URLSearchParams({
    select: "id,result_path",
    expires_at: `lt.${now}`,
    limit: "100",
  });
  let expiredRows;
  try { expiredRows = await restRequest(`tryon_jobs?${expiredQuery.toString()}`, { method: "GET" }); } catch {
    return json(req, { error: "cleanup_database_failed" }, 503);
  }

  let deletedJobs = 0;
  let deletedObjects = 0;
  for (const row of Array.isArray(expiredRows) ? expiredRows : []) {
    if (row.result_path) {
      try { await storageDelete(row.result_path); deletedObjects++; } catch { continue; }
    }
    try {
      const idQuery = new URLSearchParams({ id: `eq.${row.id}` });
      await restRequest(`tryon_jobs?${idQuery.toString()}`, { method: "DELETE", headers: { "Prefer": "return=minimal" } });
      deletedJobs++;
    } catch { /* next scheduled run retries */ }
  }

  const oldDay = moscowDateDaysAgo(7);
  try {
    const usageQuery = new URLSearchParams({ quota_day: `lt.${oldDay}` });
    await restRequest(`tryon_daily_usage?${usageQuery.toString()}`, { method: "DELETE", headers: { "Prefer": "return=minimal" } });
  } catch { /* quota cleanup is best-effort; next scheduled run retries */ }
  return json(req, { ok: true, expiredJobs: deletedJobs, deletedObjects });
}

async function readJsonLimited(req, maxBytes) {
  const declaredLength = Number(req.headers.get("content-length") ?? 0);
  if (Number.isFinite(declaredLength) && declaredLength > maxBytes) throw new Error("request_too_large");
  if (!req.body) return await req.json();
  const reader = req.body.getReader();
  const chunks = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > maxBytes) {
        try { await reader.cancel(); } catch { /* body already rejected */ }
        throw new Error("request_too_large");
      }
      chunks.push(value);
    }
  } finally {
    try { reader.releaseLock(); } catch { /* no-op */ }
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
  return JSON.parse(new TextDecoder().decode(bytes));
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") {
    if (!allowedOrigin(req)) return new Response(null, { status: 403, headers: makeHeaders(req, true) });
    return new Response(null, { status: 204, headers: makeHeaders(req, true) });
  }
  if (req.method !== "POST") return json(req, { error: "method_not_allowed" }, 405);

  const maxRequestBytes = Math.max(1024 * 1024, Math.min(16 * 1024 * 1024,
    Number(env("TRYON_MAX_REQUEST_BYTES", String(DEFAULT_MAX_REQUEST_BYTES))) || DEFAULT_MAX_REQUEST_BYTES));
  let body;
  try { body = await readJsonLimited(req, maxRequestBytes); } catch (error) {
    return json(req, { error: error instanceof Error && error.message === "request_too_large" ? "request_too_large" : "bad_json" },
      error instanceof Error && error.message === "request_too_large" ? 413 : 400);
  }
  const action = typeof body?.action === "string" ? body.action : "";
  if (action === "cleanup") return await cleanupAction(req);
  if (action !== "start" && action !== "status") return json(req, { error: "unknown_action" }, 400);

  if (!allowedOrigin(req)) return json(req, { error: "origin_not_allowed" }, 403);
  let user;
  try { user = await authenticatedUser(req); } catch {
    return json(req, { error: "auth_service_unavailable" }, 503);
  }
  if (!user) return json(req, { error: "auth_required" }, 401);
  if (!isAllowedTester(user.email)) return json(req, { error: "tester_access_required" }, 403);
  if (action === "start") return await startAction(req, body, user.id, user.email);
  return await statusAction(req, body, user.id);
});
