// Public pre-signup lookup requested by StyleSense UX. Deploy with verify_jwt=false:
// callers are not signed in yet. This returns only an exact-match boolean, not account
// data; because it reveals registration status, keep it scoped to signup UX.
const SITE_ORIGINS = new Set([
  "https://stylesense-eight.vercel.app",
  "https://stylefinder-eight.vercel.app",
  "https://stylefinder-strxkilla.vercel.app",
]);
const BASE_HEADERS = {
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Access-Control-Max-Age": "600",
  "Cache-Control": "no-store",
  "Vary": "Origin",
};

const SUPABASE_URL = (Deno.env.get("SUPABASE_URL") || "").replace(/\/+$/, "");
const SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";
const RATE_LIMIT_WINDOW_MS = 60_000;
const RATE_LIMIT_MAX = 15;
const requestsByIp = new Map();

function isRateLimited(request) {
  const forwarded = request.headers.get("cf-connecting-ip") || request.headers.get("x-forwarded-for") || "";
  const ip = forwarded.split(",").map((value) => value.trim()).filter(Boolean).at(-1);
  if (!ip) return false;
  const now = Date.now();
  let bucket = requestsByIp.get(ip);
  if (!bucket || now - bucket.startedAt >= RATE_LIMIT_WINDOW_MS) bucket = { startedAt: now, count: 0 };
  bucket.count += 1;
  requestsByIp.set(ip, bucket);
  if (requestsByIp.size > 5000) {
    for (const [key, value] of requestsByIp) {
      if (now - value.startedAt >= RATE_LIMIT_WINDOW_MS) requestsByIp.delete(key);
    }
  }
  return bucket.count > RATE_LIMIT_MAX;
}

function isAllowedOrigin(origin) {
  return SITE_ORIGINS.has(origin) ||
    /^https:\/\/stylefinder-[a-z0-9-]+-strxkilla\.vercel\.app$/.test(origin) ||
    /^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(origin);
}

function headersFor(origin) {
  const headers = { ...BASE_HEADERS };
  if (isAllowedOrigin(origin)) headers["Access-Control-Allow-Origin"] = origin;
  return headers;
}

function json(body, status = 200, origin = "", extraHeaders = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...headersFor(origin), "Content-Type": "application/json", ...extraHeaders },
  });
}

Deno.serve(async (request) => {
  const origin = request.headers.get("origin") || "";
  if (request.method === "OPTIONS") {
    return new Response(null, {
      status: isAllowedOrigin(origin) ? 204 : 403,
      headers: headersFor(origin),
    });
  }
  if (!isAllowedOrigin(origin)) return json({ error: "origin_not_allowed" }, 403, origin);
  if (request.method !== "POST") {
    return json({ error: "method_not_allowed" }, 405, origin, { Allow: "POST, OPTIONS" });
  }
  if (isRateLimited(request)) {
    return json({ error: "rate_limited" }, 429, origin, { "Retry-After": "60" });
  }

  let payload;
  try {
    const rawBody = await request.text();
    if (rawBody.length > 2048) return json({ error: "request_too_large" }, 413, origin);
    payload = JSON.parse(rawBody);
  } catch (_) {
    return json({ error: "invalid_request" }, 400, origin);
  }

  const email = typeof payload?.email === "string" ? payload.email.trim().toLowerCase() : "";
  if (!email || email.length > 254 || /\s/.test(email) || (email.match(/@/g) || []).length !== 1) {
    return json({ error: "invalid_email" }, 400, origin);
  }
  if (!SUPABASE_URL || !SERVICE_ROLE_KEY) {
    return json({ error: "server_misconfigured" }, 500, origin);
  }

  try {
    const adminUrl = new URL(`${SUPABASE_URL}/auth/v1/admin/users`);
    // Auth Admin's filter is a substring search, so always verify exact equality below.
    adminUrl.searchParams.set("filter", email);
    adminUrl.searchParams.set("page", "1");
    adminUrl.searchParams.set("per_page", "1000");

    const response = await fetch(adminUrl, {
      method: "GET",
      headers: {
        apikey: SERVICE_ROLE_KEY,
        Authorization: `Bearer ${SERVICE_ROLE_KEY}`,
      },
      signal: AbortSignal.timeout(8000),
    });
    if (!response.ok) return json({ error: "lookup_unavailable" }, 502, origin);

    const result = await response.json();
    if (!result || !Array.isArray(result.users)) {
      return json({ error: "lookup_unavailable" }, 502, origin);
    }
    const exists = result.users.some((user) =>
      typeof user?.email === "string" && user.email.trim().toLowerCase() === email
    );
    return json({ exists }, 200, origin);
  } catch (_) {
    return json({ error: "lookup_unavailable" }, 502, origin);
  }
});
