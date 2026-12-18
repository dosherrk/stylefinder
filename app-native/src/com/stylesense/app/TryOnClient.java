package com.stylesense.app;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Authenticated, single-submit client for the Supabase try-on Edge Function. */
final class TryOnClient {
    static final String SCENE_TIME_DAY = "day";
    static final String SCENE_TIME_EVENING = "sunset_twilight";

    private static final int CONNECT_TIMEOUT_MS = 18000;
    private static final int READ_TIMEOUT_MS = 120000;
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;
    private static final long POLL_INTERVAL_MS = 4500L;
    private static final long POLL_TIMEOUT_MS = 120000L;

    private TryOnClient() {}

    static Job start(Context context, SupabaseAuth auth, Bitmap person, List<OutfitEngine.Item> outfit,
                     String season, String sceneBackground, String sceneTime,
                     String turnstileToken) throws TryOnException {
        if (!TryOnConfig.FEATURE_ENABLED) throw new TryOnException("feature_disabled", 503, true);
        if (auth == null || !auth.isSignedIn()) throw new TryOnException("auth_required", 401, true);
        if (person == null || person.isRecycled()) throw new TryOnException("person_photo_required", 400, true);
        if (outfit == null || outfit.isEmpty() || outfit.size() > TryOnConfig.MAX_ITEMS) {
            throw new TryOnException("bad_items", 400, true);
        }
        if (turnstileToken == null || turnstileToken.trim().isEmpty()) {
            throw new TryOnException("human_check_required", 400, true);
        }
        if (season == null) season = "";
        if (!season.isEmpty() && !isSeason(season)) throw new TryOnException("bad_scene", 400, true);
        if (!isBackground(sceneBackground) || !isSceneTime(sceneTime)) {
            throw new TryOnException("bad_scene", 400, true);
        }

        try {
            String personImage = TryOnImages.personJpegDataUrl(person);
            JSONArray items = new JSONArray();
            Set<String> seen = new HashSet<>();
            for (OutfitEngine.Item item : outfit) {
                String photoId = item == null || item.pid == null ? "" : item.pid.toLowerCase(java.util.Locale.ROOT);
                String role = roleFor(item == null ? "" : item.cat);
                if (!photoId.matches("[a-f0-9]{12}") || role.isEmpty() || !seen.add(photoId)) {
                    throw new TryOnException("bad_items", 400, true);
                }
                items.put(new JSONObject().put("photoId", photoId).put("role", role)
                        .put("imageDataUrl", TryOnImages.catalogJpegDataUrl(context, photoId)));
            }
            JSONObject payload = new JSONObject()
                    .put("action", "start")
                    .put("personImage", personImage)
                    .put("items", items)
                    .put("season", season)
                    .put("sceneBackground", sceneBackground)
                    .put("sceneTime", sceneTime)
                    .put("turnstileToken", turnstileToken);
            JSONObject result = post(auth, payload);
            if ("submission_unknown".equals(result.optString("status", ""))) {
                throw new TryOnException("submission_unknown", 202, false);
            }
            String jobId = result.optString("jobId", "");
            String jobToken = result.optString("jobToken", "");
            if (jobId.isEmpty() || jobToken.isEmpty()) {
                throw new TryOnException("submission_unknown", 202, false);
            }
            return new Job(jobId, jobToken);
        } catch (TryOnException e) {
            throw e;
        } catch (SupabaseAuth.AuthException e) {
            throw new TryOnException(e.code, e.status, true);
        } catch (Exception e) {
            throw new TryOnException("image_prepare_failed", 0, true);
        }
    }

    static String waitForResult(SupabaseAuth auth, Job job, Progress progress) throws TryOnException {
        long deadline = System.currentTimeMillis() + POLL_TIMEOUT_MS;
        if (progress != null) progress.onProgress("processing", 0);
        while (System.currentTimeMillis() < deadline) {
            JSONObject result;
            try {
                result = post(auth, new JSONObject().put("action", "status")
                        .put("jobId", job.id).put("jobToken", job.token));
            } catch (TryOnException e) {
                throw e;
            } catch (Exception e) {
                throw new TryOnException("status_check_failed", 0, false);
            }
            String state = result.optString("status", "");
            if ("succeeded".equals(state)) {
                String url = result.optString("resultUrl", "");
                if (!safeResultUrl(url)) throw new TryOnException("bad_result_url", 0, false);
                if (progress != null) progress.onProgress("succeeded", 100);
                return url;
            }
            if ("failed".equals(state) || "submission_unknown".equals(state) || result.has("error")) {
                String code = result.optString("error", "generation_failed");
                throw new TryOnException(code, 0, result.optBoolean("retrySafe", false));
            }
            int percent = Math.max(0, Math.min(100, result.optInt("progress", 0)));
            if (progress != null) progress.onProgress(state.isEmpty() ? "processing" : state, percent);
            try { Thread.sleep(POLL_INTERVAL_MS); }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new TryOnException("generation_interrupted", 0, false);
            }
        }
        throw new TryOnException("generation_timeout", 0, false);
    }

    private static JSONObject post(SupabaseAuth auth, JSONObject body) throws Exception {
        byte[] payload = body.toString().getBytes("UTF-8");
        if (payload.length > TryOnConfig.MAX_REQUEST_BYTES) {
            throw new TryOnException("request_too_large", 413, true);
        }
        String accessToken;
        try { accessToken = auth.accessToken(); }
        catch (SupabaseAuth.AuthException e) { throw new TryOnException(e.code, e.status, true); }

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(SupabaseConfig.TRYON_FUNCTION).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY);
            connection.setRequestProperty("Authorization", "Bearer " + accessToken);
            connection.setRequestProperty("X-StyleSense-Client", "android");
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) { out.write(payload); }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 400
                    ? connection.getInputStream() : connection.getErrorStream();
            String text = readLimited(stream, MAX_RESPONSE_BYTES);
            JSONObject result;
            try { result = text.trim().isEmpty() ? new JSONObject() : new JSONObject(text); }
            catch (Exception e) { throw new TryOnException("invalid_server_response", status, status == 413); }
            if (status < 200 || status >= 300) {
                String code = result.optString("error", "tryon_http_" + status);
                boolean retrySafe = result.optBoolean("retrySafe", status == 400 || status == 413 || status == 429);
                throw new TryOnException(code, status, retrySafe);
            }
            return result;
        } catch (TryOnException e) {
            throw e;
        } catch (Exception e) {
            // A lost start response may still correspond to a paid submission. Never retry it automatically.
            throw new TryOnException("network_status_unknown", 0, false);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readLimited(InputStream stream, int limit) throws Exception {
        if (stream == null) return "";
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            int total = 0;
            while ((count = in.read(buffer)) != -1) {
                total += count;
                if (total > limit) throw new IllegalStateException("response_too_large");
                out.write(buffer, 0, count);
            }
            return out.toString("UTF-8");
        }
    }

    static String roleFor(String category) {
        if ("T".equals(category)) return "top";
        if ("B".equals(category)) return "bottom";
        if ("D".equals(category) || "Q".equals(category)) return "one_piece";
        if ("O".equals(category)) return "outerwear";
        if ("S".equals(category)) return "shoes";
        if ("G".equals(category)) return "bag";
        if ("H".equals(category) || "Y".equals(category) || "J".equals(category)
                || "R".equals(category) || "F".equals(category) || "K".equals(category)
                || "P".equals(category) || "X".equals(category)) return "accessory";
        return "";
    }

    private static boolean isSeason(String value) {
        return "spring".equals(value) || "summer".equals(value)
                || "autumn".equals(value) || "winter".equals(value);
    }

    private static boolean isBackground(String value) {
        return "studio".equals(value) || "moscow_city".equals(value)
                || "park".equals(value) || "japanese_school".equals(value);
    }

    static boolean isSceneTime(String value) {
        return SCENE_TIME_DAY.equals(value) || SCENE_TIME_EVENING.equals(value);
    }

    private static boolean safeResultUrl(String value) {
        try {
            URL url = new URL(value);
            return "https".equalsIgnoreCase(url.getProtocol())
                    && "sckvvierunssukuhmivv.supabase.co".equalsIgnoreCase(url.getHost())
                    && url.getUserInfo() == null && url.getRef() == null;
        } catch (Exception e) {
            return false;
        }
    }

    interface Progress { void onProgress(String state, int percent); }

    static final class Job {
        final String id;
        final String token;
        Job(String id, String token) { this.id = id; this.token = token; }
    }

    static final class TryOnException extends Exception {
        final String code;
        final int status;
        final boolean retrySafe;
        TryOnException(String code, int status, boolean retrySafe) {
            super(code);
            this.code = code == null ? "tryon_failed" : code;
            this.status = status;
            this.retrySafe = retrySafe;
        }
    }
}
