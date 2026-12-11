package com.stylesense.app;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Фото-анализ через тот же Supabase Edge Function, которым пользуется сайт. */
final class PhotoAnalyzer {

    private static final String ENDPOINT =
            "https://sckvvierunssukuhmivv.supabase.co/functions/v1/analyze";
    // Публичный publishable-ключ сайта. Это клиентский ключ, не секретный service-role key.
    private static final String PUBLIC_KEY =
            "sb_publishable_3cJQ-Pi_B5Pq9cA0QMEFUA_rHNlUzEb";
    private static final int MAX_SOURCE_SIDE = 1600;
    private static final int MAX_API_SIDE = 1024;

    private PhotoAnalyzer() {}

    static Bitmap readBitmap(Context context, Uri uri) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IllegalArgumentException("Не удалось открыть файл.");
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IllegalArgumentException("Файл не похож на изображение.");
        }

        int largest = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (largest / sample > MAX_SOURCE_SIDE * 2) sample *= 2;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap decoded;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IllegalArgumentException("Не удалось открыть файл.");
            decoded = BitmapFactory.decodeStream(in, null, opts);
        }
        if (decoded == null) throw new IllegalArgumentException("Не удалось прочитать фото.");

        int side = Math.max(decoded.getWidth(), decoded.getHeight());
        if (side > MAX_SOURCE_SIDE) {
            float scale = (float) MAX_SOURCE_SIDE / (float) side;
            int w = Math.max(1, Math.round(decoded.getWidth() * scale));
            int h = Math.max(1, Math.round(decoded.getHeight() * scale));
            Bitmap smaller = Bitmap.createScaledBitmap(decoded, w, h, true);
            if (smaller != decoded) decoded.recycle();
            decoded = smaller;
        }
        return decoded;
    }

    static JSONObject analyze(Bitmap photo, String gender, JSONArray tags) throws Exception {
        byte[] jpeg = toJpeg(photo);
        String dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP);

        JSONObject body = new JSONObject();
        body.put("image", dataUrl);
        body.put("mimeType", "image/jpeg");
        body.put("tags", tags == null ? new JSONArray() : tags);
        body.put("gender", gender == null ? "any" : gender);
        byte[] payload = body.toString().getBytes("UTF-8");

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(25000);
            connection.setReadTimeout(120000);
            connection.setUseCaches(false);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Authorization", "Bearer " + PUBLIC_KEY);
            connection.setRequestProperty("apikey", PUBLIC_KEY);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }

            int status = connection.getResponseCode();
            InputStream responseStream = status >= 200 && status < 400
                    ? connection.getInputStream() : connection.getErrorStream();
            String responseText = readResponse(responseStream);
            JSONObject response;
            try {
                response = new JSONObject(responseText);
            } catch (Exception e) {
                throw new ApiException(status, "Нейросеть вернула некорректный ответ.", null);
            }

            if (status < 200 || status >= 300 || response.optBoolean("error", false)) {
                String message = response.optString("message", "");
                if (message.length() == 0) message = "HTTP " + status;
                throw new ApiException(status, message, response.optJSONArray("details"));
            }
            return response;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static byte[] toJpeg(Bitmap source) throws Exception {
        int side = Math.max(source.getWidth(), source.getHeight());
        float scale = side > MAX_API_SIDE ? (float) MAX_API_SIDE / (float) side : 1f;
        int width = Math.max(1, Math.round(source.getWidth() * scale));
        int height = Math.max(1, Math.round(source.getHeight() * scale));
        Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(source, null,
                new android.graphics.Rect(0, 0, width, height), paint);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        boolean ok = frame.compress(Bitmap.CompressFormat.JPEG, 88, bytes);
        frame.recycle();
        if (!ok) throw new IllegalStateException("Не получилось подготовить фото.");
        return bytes.toByteArray();
    }

    private static String readResponse(InputStream in) throws Exception {
        if (in == null) return "{}";
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            int limit = 2 * 1024 * 1024;
            while ((n = stream.read(buffer)) != -1) {
                if (out.size() + n > limit) {
                    out.write(buffer, 0, Math.max(0, limit - out.size()));
                    break;
                }
                out.write(buffer, 0, n);
            }
            return out.toString("UTF-8");
        }
    }

    static final class ApiException extends Exception {
        final int status;
        final JSONArray details;

        ApiException(int status, String message, JSONArray details) {
            super(message);
            this.status = status;
            this.details = details;
        }
    }
}
