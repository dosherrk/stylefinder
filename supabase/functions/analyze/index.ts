// StyleSense photo analysis — the prompt and every returned style are limited to the
// current seven-style contract. Clients still validate results independently as a guardrail.
const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization, apikey",
  "Access-Control-Max-Age": "86400",
};

const STYLES = [
  "Archive Fashion",
  "Indie Sleaze",
  "Casual",
  "Old Money",
  "Vintage",
  "Y2K",
  "Streetwear",
];
const STYLE_IDS = {
  archive: "Archive Fashion",
  indie: "Indie Sleaze",
  casual: "Casual",
  oldmoney: "Old Money",
  vintage: "Vintage",
  y2k: "Y2K",
  streetwear: "Streetwear",
};
const MODELS = [
  "gemini-3.6-flash",
  "gemini-3.5-flash",
  "gemini-3.5-flash-lite",
  "gemini-flash-lite-latest",
  "gemini-3.1-flash-lite",
];
const TRANSIENT_RETRIES = 1;
const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

const SCHEMA = {
  type: "OBJECT",
  properties: {
    style: { type: "STRING", enum: STYLES },
    confidence: { type: "NUMBER" },
    summary: { type: "STRING" },
    observed: { type: "ARRAY", items: { type: "STRING" } },
    outfit: { type: "ARRAY", items: { type: "STRING" } },
    alternatives: {
      type: "ARRAY",
      items: {
        type: "OBJECT",
        properties: {
          style: { type: "STRING", enum: STYLES },
          match: { type: "NUMBER" },
        },
        required: ["style", "match"],
      },
    },
    palette: { type: "ARRAY", items: { type: "STRING" } },
  },
  required: ["style", "confidence", "summary", "outfit", "alternatives", "palette", "observed"],
};

function normalizeKey(value) {
  return typeof value === "string" ? value.toLowerCase().replace(/[^a-z0-9]+/g, "") : "";
}

function normalizeStyle(value) {
  const key = normalizeKey(value);
  if (!key) return null;
  for (const [id, name] of Object.entries(STYLE_IDS)) {
    if (key === normalizeKey(id) || key === normalizeKey(name)) return name;
  }
  // This was an older display label for the currently supported Old Money style.
  if (key === "oldmoneyquietluxury") return "Old Money";
  return null;
}

function clamp01(value, fallback = 0.5) {
  const parsed = Number(value);
  if (!Number.isFinite(parsed)) return fallback;
  const normalized = parsed > 1 && parsed <= 100 ? parsed / 100 : parsed;
  return Math.min(1, Math.max(0, normalized));
}

function stringArray(value, max) {
  if (!Array.isArray(value)) return [];
  return value
    .filter((item) => typeof item === "string" && item.trim())
    .map((item) => item.trim().slice(0, 240))
    .slice(0, max);
}

function normalize(raw) {
  const style = normalizeStyle(raw?.style);
  if (!style) throw new Error("unsupported_primary_style");
  const seen = new Set([normalizeKey(style)]);
  const alternatives = [];
  if (Array.isArray(raw?.alternatives)) {
    for (const item of raw.alternatives) {
      const candidate = normalizeStyle(typeof item === "string" ? item : item?.style || item?.name);
      if (!candidate || seen.has(normalizeKey(candidate))) continue;
      seen.add(normalizeKey(candidate));
      alternatives.push({
        style: candidate,
        match: clamp01(typeof item === "object" ? item?.match : 0, 0),
      });
      if (alternatives.length === 3) break;
    }
  }
  const hex = (value) => /^#[0-9a-f]{6}$/i.test(String(value))
    ? String(value).toLowerCase()
    : "#d7d7dc";
  return {
    style,
    confidence: clamp01(raw?.confidence),
    summary: typeof raw?.summary === "string" ? raw.summary.slice(0, 600) : "",
    observed: stringArray(raw?.observed, 8),
    outfit: stringArray(raw?.outfit, 8),
    alternatives,
    palette: Array.isArray(raw?.palette) ? raw.palette.slice(0, 6).map(hex) : [],
  };
}

function buildPrompt(tags, gender) {
  const person = gender === "m" ? "мужчина" : gender === "f" ? "женщина" : "человек";
  const tagLine = tags.length
    ? `Пользователь отметил детали одежды: ${tags.join(", ")}. Учитывай их.`
    : "Пользователь не отметил детали — опирайся только на фото.";
  return [
    `Ты профессиональный fashion-стилист. На фото ${person}. Определи стиль только из этого каталога: ${STYLES.join(", ")}.`,
    "Выбирай только точный стиль из списка. Не используй, не возвращай и не предлагай другие стили или устаревшие названия.",
    tagLine,
    "Верни только JSON по заданной схеме. summary и наблюдения — кратко по-русски; оценивай только видимые одежду, цвета, посадку и аксессуары.",
    "alternatives должны содержать только другие стили из каталога, не повторяй основной стиль.",
  ].join("\n");
}

function jsonResponse(value, status = 200) {
  return new Response(JSON.stringify(value), {
    status,
    headers: { ...CORS, "Content-Type": "application/json; charset=utf-8" },
  });
}

async function callGemini(model, key, prompt, mime, base64Image) {
  return await fetch(
    `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${key}`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        contents: [{ parts: [{ text: prompt }, { inline_data: { mime_type: mime, data: base64Image } }] }],
        generationConfig: {
          temperature: 0.35,
          responseMimeType: "application/json",
          responseSchema: SCHEMA,
          maxOutputTokens: 2048,
        },
      }),
    },
  );
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "POST") return jsonResponse({ error: "method_not_allowed" }, 405);

  const key = Deno.env.get("GEMINI_API_KEY");
  if (!key) return jsonResponse({ error: "no_api_key", message: "Ключ Gemini не настроен" }, 500);

  let body: any;
  try {
    body = await req.json();
  } catch {
    return jsonResponse({ error: "bad_json" }, 400);
  }

  let image = typeof body?.image === "string" ? body.image : "";
  let mimeType = typeof body?.mimeType === "string" ? body.mimeType : "image/jpeg";
  if (!image) return jsonResponse({ error: "bad_image", message: "Нет фото" }, 400);
  const dataUrl = image.match(/^data:([^;]+);base64,(.+)$/);
  if (dataUrl) {
    if (!body?.mimeType) mimeType = dataUrl[1];
    image = dataUrl[2];
  }
  const acceptedMimeTypes = ["image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"];
  const mime = acceptedMimeTypes.includes(mimeType) ? mimeType : "image/jpeg";
  if (image.length > 11_000_000) {
    return jsonResponse({ error: "image_too_large", message: "Фото слишком большое" }, 413);
  }

  const tags = Array.isArray(body?.tags)
    ? body.tags.filter((tag) => typeof tag === "string" && tag.length < 60).slice(0, 40)
    : [];
  const gender = body?.gender === "m" || body?.gender === "f" ? body.gender : "any";
  const prompt = buildPrompt(tags, gender);
  const errors: string[] = [];
  const started = Date.now();
  let quotaExhausted = 0;
  let transient = 0;

  for (const model of MODELS) {
    let nextModel = false;
    for (let attempt = 0; attempt <= TRANSIENT_RETRIES; attempt++) {
      if (nextModel) break;
      try {
        const response = await callGemini(model, key, prompt, mime, image);
        if (!response.ok) {
          const rawError = (await response.text()).slice(0, 400);
          errors.push(`${model}: ${response.status} ${rawError.slice(0, 160)}`);
          if (response.status === 400) {
            const imageIssue = /input image|image.*(invalid|unsupported|cannot)/i.test(rawError);
            if (imageIssue) {
              transient++;
              nextModel = true;
              continue;
            }
            return jsonResponse({
              error: "bad_request",
              message: "Нейросеть отклонила запрос",
              details: errors,
            }, 400);
          }
          if (response.status === 429) {
            quotaExhausted++;
            nextModel = true;
            continue;
          }
          if (response.status === 503) {
            transient++;
            if (attempt < TRANSIENT_RETRIES) {
              await sleep(500 + Math.random() * 500);
              continue;
            }
          }
          nextModel = true;
          continue;
        }

        const payload = await response.json();
        const text = payload?.candidates?.[0]?.content?.parts
          ?.map((part) => part.text || "")
          .join("") || "";
        if (!text) {
          errors.push(`${model}: empty_response`);
          nextModel = true;
          continue;
        }

        let parsed: any;
        try {
          parsed = JSON.parse(text);
        } catch {
          const match = text.match(/\{[\s\S]*\}/);
          if (!match) {
            errors.push(`${model}: unparsable_json`);
            nextModel = true;
            continue;
          }
          try {
            parsed = JSON.parse(match[0]);
          } catch {
            errors.push(`${model}: invalid_json`);
            nextModel = true;
            continue;
          }
        }

        return jsonResponse({
          ...normalize(parsed),
          model,
          elapsedMs: Date.now() - started,
        });
      } catch (error) {
        errors.push(`${model}: ${error instanceof Error ? error.message : String(error)}`);
        nextModel = true;
      }
    }
  }

  const allQuota = quotaExhausted >= MODELS.length;
  return jsonResponse({
    error: allQuota ? "quota_exhausted" : "models_unavailable",
    message: allQuota
      ? "Бесплатная квота на сегодня исчерпана. Попробуй снова позже."
      : "Все модели сейчас недоступны. Попробуй через минуту.",
    quotaExhausted,
    transient,
    details: errors,
  }, allQuota ? 429 : 503);
});
