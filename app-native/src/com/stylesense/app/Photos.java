package com.stylesense.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.TextUtils;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Загрузка фото вещей из assets/photos с кэшем в памяти. */
final class Photos {

    private static final LruCache<String, Bitmap> CACHE;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);

    static {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        CACHE = new LruCache<String, Bitmap>(maxKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
    }

    private Photos() {}

    static void load(ImageView view, String pid) {
        if (TextUtils.isEmpty(pid)) return;
        Bitmap cached = CACHE.get(pid);
        if (cached != null) {
            view.setImageBitmap(cached);
            view.setAlpha(1f);
            view.animate().alpha(1f).setDuration(180).start();
            return;
        }
        view.setImageDrawable(null);
        view.setTag(pid);
        final int target = 480;
        POOL.execute(() -> {
            Bitmap bmp = decode(view, pid, target);
            if (bmp != null) {
                CACHE.put(pid, bmp);
                final Bitmap f = bmp;
                view.post(() -> {
                    if (pid.equals(view.getTag())) {
                        view.setImageBitmap(f);
                        view.setAlpha(0f);
                        view.animate().alpha(1f).setDuration(220).start();
                    }
                });
            }
        });
    }

    private static Bitmap decode(ImageView view, String pid, int target) {
        try {
            InputStream in = view.getContext().getAssets().open("photos/" + pid + ".webp");
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, o);
            in.close();

            int scale = 1;
            while (o.outWidth / scale > target * 2) scale *= 2;

            in = view.getContext().getAssets().open("photos/" + pid + ".webp");
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = scale;
            Bitmap b = BitmapFactory.decodeStream(in, null, o2);
            in.close();
            return b;
        } catch (Exception e) {
            return null;
        }
    }
}
