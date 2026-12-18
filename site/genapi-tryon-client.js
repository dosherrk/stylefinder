// Frontend adapter for the authenticated Supabase Edge Function.
// The server-side feature gate is controlled only by Supabase Edge Function secrets.

const MAX_CATALOG_ITEMS = 15; // GenAPI allows 1–16 image_urls; one reference is the person photo
const MAX_REQUEST_BYTES = 12 * 1024 * 1024; // keep in sync with TRYON_MAX_REQUEST_BYTES on the Edge Function
const ALLOWED_SEASONS = new Set(["spring", "summer", "autumn", "winter"]);
const ALLOWED_BACKGROUNDS = new Set(["studio", "moscow_city", "park", "japanese_school"]);
const ALLOWED_SCENE_TIMES = new Set(["day", "sunset_twilight"]);

export function createTryOnClient({ supabaseUrl, publishableKey, getAccessToken }) {
  if (!supabaseUrl || !publishableKey || typeof getAccessToken !== "function") {
    throw new Error("Supabase endpoint, publishable key, and authenticated session are required");
  }
  const endpoint = `${supabaseUrl.replace(/\/$/, "")}/functions/v1/tryon-gpt-image`;

  async function post(payload) {
    const body = JSON.stringify(payload);
    if (new TextEncoder().encode(body).byteLength > MAX_REQUEST_BYTES) {
      const error = new Error("request_too_large");
      error.status = 413;
      error.retrySafe = true;
      throw error;
    }
    const token = await getAccessToken();
    if (!token) throw new Error("auth_required");
    const response = await fetch(endpoint, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": `Bearer ${token}`,
        "apikey": publishableKey,
      },
      cache: "no-store",
      body,
    });
    let data = null;
    try { data = await response.json(); } catch { /* normalized below */ }
    if (!response.ok && response.status !== 202) {
      const error = new Error(data?.error || `tryon_http_${response.status}`);
      error.status = response.status;
      error.retrySafe = data?.retrySafe === true;
      throw error;
    }
    return data;
  }

  return Object.freeze({
    start({ personImage, items, season, sceneBackground = "studio", sceneTime = "day", turnstileToken }) {
      if (typeof personImage !== "string" || !personImage.startsWith("data:image/")) {
        throw new Error("A prepared image data URL is required");
      }
      if (!Array.isArray(items) || items.length < 1 || items.length > MAX_CATALOG_ITEMS) {
        throw new Error("Choose up to 15 catalog pieces (16 references including the person photo)");
      }
      const preparedItems = items.map((item) => {
        if (typeof item?.photoId !== "string" || typeof item?.role !== "string" ||
            typeof item?.imageDataUrl !== "string" || !item.imageDataUrl.startsWith("data:image/jpeg;base64,")) {
          throw new Error("Each catalog piece requires an approved JPEG data URL");
        }
        return { photoId: item.photoId, role: item.role, imageDataUrl: item.imageDataUrl };
      });
      if (season !== "" && !ALLOWED_SEASONS.has(season)) {
        throw new Error("Choose a supported season or leave it blank");
      }
      if (!ALLOWED_BACKGROUNDS.has(sceneBackground)) {
        throw new Error("Choose a supported try-on background");
      }
      if (!ALLOWED_SCENE_TIMES.has(sceneTime)) {
        throw new Error("Choose a supported time of day");
      }
      if (typeof turnstileToken !== "string" || !turnstileToken) {
        throw new Error("Complete the human verification first");
      }
      return post({ action: "start", personImage, items: preparedItems, season, sceneBackground, sceneTime, turnstileToken });
    },

    status({ jobId, jobToken }) {
      if (typeof jobId !== "string" || typeof jobToken !== "string") {
        throw new Error("A job capability is required");
      }
      return post({ action: "status", jobId, jobToken });
    },

    async waitForResult({ jobId, jobToken, intervalMs = 4500, timeoutMs = 120000, onProgress = () => {} }) {
      const started = Date.now();
      const interval = Math.max(4000, Math.min(10000, Number(intervalMs) || 4500));
      const deadline = Date.now() + Math.max(10000, Math.min(120000, Number(timeoutMs) || 120000));
      while (Date.now() < deadline) {
        const data = await post({ action: "status", jobId, jobToken });
        if (data?.status === "succeeded" && typeof data.resultUrl === "string") return data;
        if (data?.status === "failed" || data?.status === "submission_unknown" || data?.error) {
          const error = new Error(data.error || "generation_failed");
          error.retrySafe = data.retrySafe === true;
          throw error;
        }
        onProgress({ progress: Math.max(0, Math.min(100, Number(data?.progress) || 0)), elapsedMs: Date.now() - started });
        await new Promise((resolve) => setTimeout(resolve, interval));
      }
      const error = new Error("generation_timeout");
      error.retrySafe = false;
      throw error;
    },
  });
}
