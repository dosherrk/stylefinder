package com.stylesense.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** All profile, settings and favorite data stays on this device in SharedPreferences. */
final class LocalData {
    private static final String PREFS = "sf_app";
    private static final String KEY_LATEST_ANALYSIS = "profile_latest_analysis";
    private static final String KEY_FAVORITE_ITEMS = "favorite_items_v1";
    private static final String KEY_FAVORITE_OUTFITS = "favorite_outfits_v1";
    private static final String KEY_LIGHT_THEME = "light_theme";
    private static final String KEY_AUTO_UPDATES = "auto_updates_enabled";
    private static final String KEY_LANGUAGE = "ui_language";

    private LocalData() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isLightTheme(Context context) {
        return prefs(context).getBoolean(KEY_LIGHT_THEME, false);
    }

    static void setLightTheme(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_LIGHT_THEME, enabled).apply();
    }

    static boolean areAutomaticUpdatesEnabled(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_UPDATES, true);
    }

    static void setAutomaticUpdatesEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AUTO_UPDATES, enabled).apply();
    }

    static String language(Context context) {
        String language = prefs(context).getString(KEY_LANGUAGE, "ru");
        return "en".equalsIgnoreCase(language) ? "en" : "ru";
    }

    static void setLanguage(Context context, String language) {
        prefs(context).edit().putString(KEY_LANGUAGE,
                "en".equalsIgnoreCase(language) ? "en" : "ru").apply();
    }

    static boolean isEnglish(Context context) {
        return "en".equals(language(context));
    }

    static JSONObject latestAnalysis(Context context) {
        String raw = prefs(context).getString(KEY_LATEST_ANALYSIS, "");
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return new JSONObject(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    static void saveLatestAnalysis(Context context, JSONObject result) {
        if (result == null) return;
        try {
            prefs(context).edit().putString(KEY_LATEST_ANALYSIS, result.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static void clearLatestAnalysis(Context context) {
        prefs(context).edit().remove(KEY_LATEST_ANALYSIS).apply();
    }

    static boolean isFavoriteItem(Context context, String pid) {
        if (pid == null || pid.isEmpty()) return false;
        JSONArray items = readArray(context, KEY_FAVORITE_ITEMS);
        for (int i = 0; i < items.length(); i++) {
            JSONObject value = items.optJSONObject(i);
            if (value != null && pid.equals(value.optString("pid", ""))) return true;
        }
        return false;
    }

    /** Returns true when added, false when an existing favorite was removed. */
    static boolean toggleFavoriteItem(Context context, OutfitEngine.Item item) {
        if (item == null || item.pid == null || item.pid.isEmpty()) return false;
        JSONArray items = readArray(context, KEY_FAVORITE_ITEMS);
        for (int i = 0; i < items.length(); i++) {
            JSONObject value = items.optJSONObject(i);
            if (value != null && item.pid.equals(value.optString("pid", ""))) {
                items.remove(i);
                writeArray(context, KEY_FAVORITE_ITEMS, items);
                return false;
            }
        }
        items.put(itemToJson(item));
        writeArray(context, KEY_FAVORITE_ITEMS, items);
        return true;
    }

    static void removeFavoriteItem(Context context, String pid) {
        if (pid == null) return;
        JSONArray items = readArray(context, KEY_FAVORITE_ITEMS);
        JSONArray next = new JSONArray();
        for (int i = 0; i < items.length(); i++) {
            JSONObject value = items.optJSONObject(i);
            if (value != null && !pid.equals(value.optString("pid", ""))) next.put(value);
        }
        writeArray(context, KEY_FAVORITE_ITEMS, next);
    }

    static List<OutfitEngine.Item> favoriteItems(Context context) {
        JSONArray values = readArray(context, KEY_FAVORITE_ITEMS);
        List<OutfitEngine.Item> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < values.length(); i++) {
            OutfitEngine.Item item = itemFromJson(values.optJSONObject(i));
            if (item != null && seen.add(item.pid)) result.add(item);
        }
        return result;
    }

    static final class FavoriteOutfit {
        final String id;
        final String styleId;
        final String styleName;
        final long savedAt;
        final List<OutfitEngine.Item> items;

        FavoriteOutfit(String id, String styleId, String styleName, long savedAt,
                       List<OutfitEngine.Item> items) {
            this.id = id;
            this.styleId = styleId;
            this.styleName = styleName;
            this.savedAt = savedAt;
            this.items = items;
        }
    }

    static List<FavoriteOutfit> favoriteOutfits(Context context) {
        JSONArray values = readArray(context, KEY_FAVORITE_OUTFITS);
        List<FavoriteOutfit> result = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject value = values.optJSONObject(i);
            if (value == null) continue;
            JSONArray savedItems = value.optJSONArray("items");
            List<OutfitEngine.Item> items = new ArrayList<>();
            if (savedItems != null) {
                for (int j = 0; j < savedItems.length(); j++) {
                    OutfitEngine.Item item = itemFromJson(savedItems.optJSONObject(j));
                    if (item != null) items.add(item);
                }
            }
            result.add(new FavoriteOutfit(value.optString("id", ""),
                    value.optString("styleId", ""), value.optString("styleName", ""),
                    value.optLong("savedAt", 0), items));
        }
        return result;
    }

    static boolean isFavoriteOutfit(Context context, String styleId,
                                    List<OutfitEngine.Item> items) {
        String signature = signature(styleId, items);
        for (FavoriteOutfit favorite : favoriteOutfits(context)) {
            if (signature.equals(signature(favorite.styleId, favorite.items))) return true;
        }
        return false;
    }

    /** Returns true when added, false when the same style + item set was already saved. */
    static boolean toggleFavoriteOutfit(Context context, String styleId, String styleName,
                                        List<OutfitEngine.Item> items) {
        if (items == null || items.isEmpty()) return false;
        String wanted = signature(styleId, items);
        JSONArray values = readArray(context, KEY_FAVORITE_OUTFITS);
        for (int i = 0; i < values.length(); i++) {
            JSONObject value = values.optJSONObject(i);
            if (value == null) continue;
            List<OutfitEngine.Item> existingItems = new ArrayList<>();
            JSONArray array = value.optJSONArray("items");
            if (array != null) {
                for (int j = 0; j < array.length(); j++) {
                    OutfitEngine.Item item = itemFromJson(array.optJSONObject(j));
                    if (item != null) existingItems.add(item);
                }
            }
            if (wanted.equals(signature(value.optString("styleId", ""), existingItems))) {
                values.remove(i);
                writeArray(context, KEY_FAVORITE_OUTFITS, values);
                return false;
            }
        }

        JSONObject favorite = new JSONObject();
        JSONArray savedItems = new JSONArray();
        try {
            favorite.put("id", UUID.randomUUID().toString());
            favorite.put("styleId", styleId == null ? "" : styleId);
            favorite.put("styleName", styleName == null ? "" : styleName);
            favorite.put("savedAt", System.currentTimeMillis());
            for (OutfitEngine.Item item : items) savedItems.put(itemToJson(item));
            favorite.put("items", savedItems);
            values.put(favorite);
            writeArray(context, KEY_FAVORITE_OUTFITS, values);
        } catch (Exception ignored) {
        }
        return true;
    }

    static void removeFavoriteOutfit(Context context, String id) {
        if (id == null) return;
        JSONArray values = readArray(context, KEY_FAVORITE_OUTFITS);
        JSONArray next = new JSONArray();
        for (int i = 0; i < values.length(); i++) {
            JSONObject value = values.optJSONObject(i);
            if (value != null && !id.equals(value.optString("id", ""))) next.put(value);
        }
        writeArray(context, KEY_FAVORITE_OUTFITS, next);
    }

    private static String signature(String styleId, List<OutfitEngine.Item> items) {
        StringBuilder out = new StringBuilder(styleId == null ? "" : styleId).append('|');
        if (items != null) {
            for (OutfitEngine.Item item : items) {
                if (item != null) out.append(item.pid == null ? item.name : item.pid).append(',');
            }
        }
        return out.toString();
    }

    private static JSONArray readArray(Context context, String key) {
        String raw = prefs(context).getString(key, "[]");
        try {
            return new JSONArray(raw == null ? "[]" : raw);
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    private static void writeArray(Context context, String key, JSONArray array) {
        prefs(context).edit().putString(key, array == null ? "[]" : array.toString()).apply();
    }

    private static JSONObject itemToJson(OutfitEngine.Item item) {
        JSONObject value = new JSONObject();
        try {
            value.put("cat", item.cat);
            value.put("name", item.name);
            value.put("brand", item.brand);
            value.put("price", item.price);
            value.put("tags", item.tags);
            value.put("gender", item.gender);
            value.put("season", item.season);
            value.put("pid", item.pid);
            value.put("color", item.color);
            value.put("search", item.search);
        } catch (Exception ignored) {
        }
        return value;
    }

    private static OutfitEngine.Item itemFromJson(JSONObject value) {
        if (value == null) return null;
        String pid = value.optString("pid", "");
        if (pid.isEmpty()) return null;
        return new OutfitEngine.Item(value.optString("cat", "X"),
                value.optString("name", ""), value.optString("brand", ""),
                value.optInt("price", 0), value.optString("tags", ""),
                value.optString("gender", "u"), value.optString("season", "all"),
                pid, value.optString("color", ""), value.optString("search", ""));
    }
}
