package com.stylesense.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Хранилище: каталог и стили из assets, разбор в фоне. */
public final class Store {

    public interface Ready {
        void onStoreReady();
    }

    public static final class Style {
        public String id, name, tag, desc;
        public String[] colors = new String[0];
        public String[] outfit = new String[0];
    }

    private static Store INSTANCE;

    public static Store get() {
        if (INSTANCE == null) INSTANCE = new Store();
        return INSTANCE;
    }

    public final List<OutfitEngine.Item> items = new ArrayList<>();
    public final List<Style> styles = new ArrayList<>();
    private boolean loaded = false;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final List<Ready> waiting = new ArrayList<>();

    private Store() {}

    public void load(Context ctx, Ready cb) {
        if (loaded) {
            cb.onStoreReady();
            return;
        }
        synchronized (waiting) {
            waiting.add(cb);
        }
        bg.execute(() -> {
            try {
                Context app = ctx.getApplicationContext();
                String cat = readAsset(app, "catalog.json");
                String sty = readAsset(app, "styles.json");

                JSONArray a = new JSONArray(cat);
                List<OutfitEngine.Item> tmp = new ArrayList<>(a.length());
                for (int i = 0; i < a.length(); i++) {
                    JSONArray it = a.getJSONArray(i);
                    tmp.add(new OutfitEngine.Item(
                            it.getString(0),   // cat
                            it.getString(1),   // name
                            it.getString(2),   // brand
                            it.getInt(3),      // price
                            it.getString(4),   // tags
                            it.getString(5),   // gender
                            it.getString(6),   // season
                            it.getString(8),   // pid
                            it.optString(9, ""), // color
                            it.optString(7, "") // search query for store links
                    ));
                }

                JSONArray sa = new JSONArray(sty);
                List<Style> st = new ArrayList<>();
                Set<String> seenStyleIds = new HashSet<>();
                for (int i = 0; i < sa.length(); i++) {
                    JSONObject o = sa.getJSONObject(i);
                    Style s = new Style();
                    s.id = o.getString("id");
                    if (!OutfitEngine.STYLE_TAGS.containsKey(s.id) || !seenStyleIds.add(s.id)) continue;
                    s.name = o.getString("name");
                    s.tag = o.optString("tag", "");
                    s.desc = o.optString("desc", "");
                    JSONArray c = o.optJSONArray("colors");
                    if (c != null) {
                        s.colors = new String[c.length()];
                        for (int k = 0; k < c.length(); k++) s.colors[k] = c.getString(k);
                    }
                    JSONArray of = o.optJSONArray("outfit");
                    if (of != null) {
                        s.outfit = new String[of.length()];
                        for (int k = 0; k < of.length(); k++) s.outfit[k] = of.getString(k);
                    }
                    st.add(s);
                }

                if (!seenStyleIds.equals(OutfitEngine.STYLE_TAGS.keySet())) {
                    throw new IllegalStateException("styles.json must contain every allowed style ID exactly once");
                }

                items.clear();
                items.addAll(tmp);
                styles.clear();
                styles.addAll(st);
                loaded = true;
            } catch (Exception e) {
                e.printStackTrace();
            }
            List<Ready> copy;
            synchronized (waiting) {
                copy = new ArrayList<>(waiting);
                waiting.clear();
            }
            ui.post(() -> {
                for (Ready r : copy) r.onStoreReady();
            });
        });
    }

    private static String readAsset(Context c, String name) throws Exception {
        InputStream in = c.getAssets().open(name);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } finally {
            in.close();
        }
    }
}
