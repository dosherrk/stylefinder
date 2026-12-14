package com.stylesense.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.regex.Pattern;

/** In-memory image preparation matching the website's JPEG limits. No source photo is written to disk. */
final class TryOnImages {
    private static final Pattern PHOTO_ID = Pattern.compile("^[a-f0-9]{12}$");
    private static final int[] QUALITIES = {84, 76, 68, 60, 52, 44};

    private TryOnImages() {}

    static String personJpegDataUrl(Bitmap person) throws Exception {
        if (person == null || person.isRecycled() || person.getWidth() <= 0 || person.getHeight() <= 0) {
            throw new IllegalArgumentException("person_photo_required");
        }
        return jpegDataUrl(person, 1024, TryOnConfig.MAX_PERSON_BYTES);
    }

    static String catalogJpegDataUrl(Context context, String photoId) throws Exception {
        if (photoId == null || !PHOTO_ID.matcher(photoId.toLowerCase(java.util.Locale.ROOT)).matches()) {
            throw new IllegalArgumentException("bad_catalog_photo_id");
        }
        String asset = "photos/" + photoId.toLowerCase(java.util.Locale.ROOT) + ".webp";
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = context.getAssets().open(asset)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IllegalArgumentException("catalog_image_invalid");
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 1536) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap;
        try (InputStream in = context.getAssets().open(asset)) {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) throw new IllegalArgumentException("catalog_image_unavailable");
        try {
            return jpegDataUrl(bitmap, 768, TryOnConfig.MAX_ITEM_BYTES);
        } finally {
            if (!bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private static String jpegDataUrl(Bitmap source, int maxDimension, int maxBytes) throws Exception {
        float scale = Math.min(1f, (float) maxDimension /
                (float) Math.max(source.getWidth(), source.getHeight()));
        for (int pass = 0; pass < 8; pass++) {
            int width = Math.max(1, Math.round(source.getWidth() * scale));
            int height = Math.max(1, Math.round(source.getHeight() * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(source, width, height, true);
            Bitmap rgb = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
            Canvas canvas = new Canvas(rgb);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(scaled, 0f, 0f, null);
            if (scaled != source && !scaled.isRecycled()) scaled.recycle();

            try {
                for (int quality : QUALITIES) {
                    ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(maxBytes, 256 * 1024));
                    if (!rgb.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                        throw new IllegalStateException("image_compression_failed");
                    }
                    byte[] bytes = output.toByteArray();
                    if (bytes.length <= maxBytes) {
                        return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP);
                    }
                }
            } finally {
                if (!rgb.isRecycled()) rgb.recycle();
            }
            scale *= 0.78f;
        }
        throw new IllegalArgumentException("image_too_large_after_compression");
    }
}
