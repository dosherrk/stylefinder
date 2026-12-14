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

/** Device preferences plus account-scoped cache for the personal data synced to Supabase. */
final class LocalData {
    private static final String PREFS = "sf_app";
    private static final String KEY_LATEST_ANALYSIS = "profile_latest_analysis";
    private static final String KEY_ANALYSIS_UPDATED = "profile_analysis_updated_at_v1";
    private static final String KEY_FAVORITE_ITEMS = "favorite_items_v1";
    private static final String KEY_FAVORITE_OUTFITS = "favorite_outfits_v1";
    private static final String KEY_STYLE_PREFERENCES = "style_preferences_v1";
    private static final String KEY_DATA_UPDATED = "user_data_updated_at_v1";
    private static final String KEY_DATA_REVISION = "user_data_revision_v1";
    private static final String KEY_DATA_DIRTY = "user_data_dirty_v1";
    private static final String KEY_LIGHT_THEME = "light_theme";
    private static final String KEY_AUTO_UPDATES = "auto_updates_enabled";
    private static final String KEY_LANGUAGE = "ui_language";

    private LocalData() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String currentUserId(Context context) {
        if (context instanceof MainActivity) {
            MainActivity activity = (MainActivity) context;
            if (activity.auth != null && activity.auth.isSignedIn()) return activity.auth.userId();
        }
        return "";
    }

    private static String key(String base, String userId) {
        if (userId == null || userId.trim().isEmpty()) return base; // legacy device-only guest keys
        return "user_" + userId.replaceAll("[^A-Za-z0-9_-]", "") + "_" + base;
    }

    private static String key(Context context, String base) {
        return key(base, currentUserId(context));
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

    static synchronized JSONObject latestAnalysis(Context context) {
        String raw = prefs(context).getString(key(context, KEY_LATEST_ANALYSIS), "");
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return new JSONObject(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    static synchronized void saveLatestAnalysis(Context context, JSONObject result) {
        if (result == null) return;
        String userId = currentUserId(context);
        String dataKey = key(KEY_LATEST_ANALYSIS, userId);
        try {
            long now = System.currentTimeMillis();
            prefs(context).edit()
                    .putString(dataKey, result.toString())
                    .putLong(key(KEY_ANALYSIS_UPDATED, userId), now)
                    .apply();
            markChanged(context, userId);
        } catch (Exception ignored) {
        }
    }

    static synchronized void clearLatestAnalysis(Context context) {
        String userId = currentUserId(context);
        SharedPreferences p = prefs(context);
        if (!p.contains(key(KEY_LATEST_ANALYSIS, userId))) return;
        p.edit().remove(key(KEY_LATEST_ANALYSIS, userId))
                .remove(key(KEY_ANALYSIS_UPDATED, userId)).apply();
        markChanged(context, userId);
    }

    static synchronized JSONObject stylePreferences(Context context) {
        return stylePreferencesForScope(context, currentUserId(context));
    }

    private static synchronized JSONObject stylePreferencesForScope(Context context, String userId) {
        String raw = prefs(context).getString(key(KEY_STYLE_PREFERENCES, userId), "");
        if (raw != null && !raw.trim().isEmpty()) {
            try { return new JSONObject(raw); }
            catch (Exception ignored) {}
        }
        JSONObject defaults = new JSONObject();
        try {
            defaults.put("styleId", "casual");
            defaults.put("season", "all");
            defaults.put("gender", "any");
            defaults.put("updatedAt", 0);
        } catch (Exception ignored) {}
        return defaults;
    }

    static synchronized void saveStylePreferences(Context context, String styleId, String season, String gender) {
        if (styleId == null || !OutfitEngine.STYLE_TAGS.containsKey(styleId)) return;
        if (!("all".equals(season) || "summer".equals(season)
                || "winter".equals(season) || "demi".equals(season))) return;
        if (!("any".equals(gender) || "f".equals(gender) || "m".equals(gender))) return;

        String userId = currentUserId(context);
        JSONObject previous = stylePreferencesForScope(context, userId);
        if (styleId.equals(previous.optString("styleId", "casual"))
                && season.equals(previous.optString("season", "all"))
                && gender.equals(previous.optString("gender", "any"))) return;
        JSONObject value = new JSONObject();
        try {
            value.put("styleId", styleId);
            value.put("season", season);
            value.put("gender", gender);
            value.put("updatedAt", System.currentTimeMillis());
            prefs(context).edit().putString(key(KEY_STYLE_PREFERENCES, userId), value.toString()).apply();
            markChanged(context, userId);
        } catch (Exception ignored) {
        }
    }

    static synchronized boolean isFavoriteItem(Context context, String pid) {
        if (pid == null || pid.isEmpty()) return false;
        JSONArray items = readArray(context, KEY_FAVORITE_ITEMS);
        for (int i = 0; i < items.length(); i++) {
            JSONObject value = items.optJSONObject(i);
            if (value != null && pid.equals(value.optString("pid", ""))) return true;
        }
        return false;
    }

    /** Returns true when added, false when an existing favorite was removed. */
    static synchronized boolean toggleFavoriteItem(Context context, OutfitEngine.Item item) {
        if (item == null || item.pid == null || item.pid.isEmpty()) return false;
        JSONArray items = readArray(context, KEY_FAVORITE_ITEMS);
        for (int i = 0; i < items.length(); i++) {
            JSONObject value = items.optJSONObject(i);
            if (value != null && item.pid.equals(value.optString("pid", ""))) {
                items.remove(i);
                writeArray(context, KEY_FAVORITE_ITEMS, items);
                markChanged(context, currentUserId(context));
                return false;
            }
        }
        items.put(itemToJson(item));
        writeArray(context, KEY_FAVORITE_ITEMS, items);
        markChanged(context, currentUserId(context));
        return true;
    }

    static synchronized void removeFavoriteItem(Context context, String pid) {
        if (pid == null) return;
        JSONArray items = readArray(context, KEY_FAVORITE_ITEMS);
        JSONArray next = new JSONArray();
        for (int i = 0; i < items.length(); i++) {
            JSONObject value = items.optJSONObject(i);
            if (value != null && !pid.equals(value.optString("pid", ""))) next.put(value);
        }
        if (next.length() != items.length()) {
            writeArray(context, KEY_FAVORITE_ITEMS, next);
            markChanged(context, currentUserId(context));
        }
    }

    static synchronized List<OutfitEngine.Item> favoriteItems(Context context) {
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

    static synchronized List<FavoriteOutfit> favoriteOutfits(Context context) {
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

    static synchronized boolean isFavoriteOutfit(Context context, String styleId,
                                    List<OutfitEngine.Item> items) {
        String signature = signature(styleId, items);
        for (FavoriteOutfit favorite : favoriteOutfits(context)) {
            if (signature.equals(signature(favorite.styleId, favorite.items))) return true;
        }
        return false;
    }

    /** Returns true when added, false when the same style + item set was already saved. */
    static synchronized boolean toggleFavoriteOutfit(Context context, String styleId, String styleName,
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
                markChanged(context, currentUserId(context));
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
            markChanged(context, currentUserId(context));
        } catch (Exception ignored) {
        }
        return true;
    }

    static synchronized void removeFavoriteOutfit(Context context, String id) {
        if (id == null) return;
        JSONArray values = readArray(context, KEY_FAVORITE_OUTFITS);
        JSONArray next = new JSONArray();
        for (int i = 0; i < values.length(); i++) {
            JSONObject value = values.optJSONObject(i);
            if (value != null && !id.equals(value.optString("id", ""))) next.put(value);
        }
        if (next.length() != values.length()) {
            writeArray(context, KEY_FAVORITE_OUTFITS, next);
            markChanged(context, currentUserId(context));
        }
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

    private static synchronized JSONArray readArray(Context context, String key) {
        return readArrayForScope(context, key, currentUserId(context));
    }

    private static synchronized JSONArray readArrayForScope(Context context, String base, String userId) {
        String raw = prefs(context).getString(key(base, userId), "[]");
        try {
            return new JSONArray(raw == null ? "[]" : raw);
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    private static void writeArray(Context context, String base, JSONArray array) {
        prefs(context).edit().putString(key(context, base), array == null ? "[]" : array.toString()).apply();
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

    static String activeUserId(Context context) {
        return currentUserId(context);
    }

    static synchronized JSONObject snapshot(Context context) {
        return snapshotForScope(context, currentUserId(context));
    }

    static synchronized JSONObject guestSnapshot(Context context) {
        return snapshotForScope(context, "");
    }

    static synchronized JSONObject snapshotForUser(Context context, String userId) {
        return snapshotForScope(context, userId);
    }

    private static synchronized JSONObject snapshotForScope(Context context, String userId) {
        SharedPreferences p = prefs(context);
        JSONObject snapshot = new JSONObject();
        try {
            snapshot.put("schemaVersion", 1);
            snapshot.put("favoriteItems", readArrayForScope(context, KEY_FAVORITE_ITEMS, userId));
            snapshot.put("favoriteOutfits", readArrayForScope(context, KEY_FAVORITE_OUTFITS, userId));
            String analysisRaw = p.getString(key(KEY_LATEST_ANALYSIS, userId), "");
            JSONObject analysis = null;
            try { if (analysisRaw != null && !analysisRaw.trim().isEmpty()) analysis = new JSONObject(analysisRaw); }
            catch (Exception ignored) {}
            snapshot.put("latestAnalysis", analysis == null ? JSONObject.NULL : analysis);
            snapshot.put("analysisUpdatedAt", p.getLong(key(KEY_ANALYSIS_UPDATED, userId), 0));
            JSONObject preferences = stylePreferencesForScope(context, userId);
            snapshot.put("stylePreferences", preferences);
            snapshot.put("preferencesUpdatedAt", preferences.optLong("updatedAt", 0));
            snapshot.put("clientUpdatedAt", p.getLong(key(KEY_DATA_UPDATED, userId), 0));
        } catch (Exception ignored) {
        }
        return snapshot;
    }

    static synchronized boolean snapshotHasData(JSONObject snapshot) {
        if (snapshot == null) return false;
        JSONArray items = snapshot.optJSONArray("favoriteItems");
        JSONArray outfits = snapshot.optJSONArray("favoriteOutfits");
        JSONObject analysis = snapshot.optJSONObject("latestAnalysis");
        JSONObject preferences = snapshot.optJSONObject("stylePreferences");
        return (items != null && items.length() > 0)
                || (outfits != null && outfits.length() > 0)
                || analysis != null
                || (preferences != null && preferences.optLong("updatedAt", 0) > 0);
    }

    /** Replace a local cache from a validated cloud snapshot, optionally keeping it queued for upload. */
    static synchronized void restoreSnapshotForUser(Context context, String userId, JSONObject snapshot,
                                       boolean dirty) {
        if (userId == null || userId.trim().isEmpty()) return;
        SharedPreferences p = prefs(context);
        JSONArray items = snapshot == null ? new JSONArray() : snapshot.optJSONArray("favoriteItems");
        JSONArray outfits = snapshot == null ? new JSONArray() : snapshot.optJSONArray("favoriteOutfits");
        JSONObject analysis = snapshot == null ? null : snapshot.optJSONObject("latestAnalysis");
        JSONObject style = snapshot == null ? null : snapshot.optJSONObject("stylePreferences");
        if (items == null) items = new JSONArray();
        if (outfits == null) outfits = new JSONArray();
        if (style == null) style = stylePreferencesForScope(context, userId);

        long now = snapshot == null ? 0 : snapshot.optLong("clientUpdatedAt", 0);
        long analysisUpdatedAt = snapshot == null ? 0 : snapshot.optLong("analysisUpdatedAt", 0);
        long preferencesUpdatedAt = snapshot == null
                ? style.optLong("updatedAt", 0) : snapshot.optLong("preferencesUpdatedAt", style.optLong("updatedAt", 0));
        try { style.put("updatedAt", preferencesUpdatedAt); }
        catch (Exception ignored) {}
        long oldRevision = p.getLong(key(KEY_DATA_REVISION, userId), 0);
        SharedPreferences.Editor edit = p.edit()
                .putString(key(KEY_FAVORITE_ITEMS, userId), items.toString())
                .putString(key(KEY_FAVORITE_OUTFITS, userId), outfits.toString())
                .putString(key(KEY_STYLE_PREFERENCES, userId), style.toString())
                .putLong(key(KEY_ANALYSIS_UPDATED, userId), analysisUpdatedAt)
                .putLong(key(KEY_DATA_UPDATED, userId), now)
                .putBoolean(key(KEY_DATA_DIRTY, userId), dirty)
                .putLong(key(KEY_DATA_REVISION, userId), oldRevision + (dirty ? 1 : 0));
        if (analysis == null) edit.remove(key(KEY_LATEST_ANALYSIS, userId));
        else edit.putString(key(KEY_LATEST_ANALYSIS, userId), analysis.toString());
        edit.apply();
    }

    static synchronized void restoreSnapshotForGuest(Context context, JSONObject snapshot) {
        restoreSnapshotForScope(context, "", snapshot);
    }

    private static synchronized void restoreSnapshotForScope(Context context, String userId, JSONObject snapshot) {
        SharedPreferences p = prefs(context);
        JSONArray items = snapshot == null ? new JSONArray() : snapshot.optJSONArray("favoriteItems");
        JSONArray outfits = snapshot == null ? new JSONArray() : snapshot.optJSONArray("favoriteOutfits");
        JSONObject analysis = snapshot == null ? null : snapshot.optJSONObject("latestAnalysis");
        JSONObject style = snapshot == null ? null : snapshot.optJSONObject("stylePreferences");
        if (items == null) items = new JSONArray();
        if (outfits == null) outfits = new JSONArray();
        if (style == null) style = stylePreferencesForScope(context, userId);
        long analysisAt = snapshot == null ? 0 : snapshot.optLong("analysisUpdatedAt", 0);
        long updatedAt = snapshot == null ? 0 : snapshot.optLong("clientUpdatedAt", 0);
        SharedPreferences.Editor edit = p.edit()
                .putString(key(KEY_FAVORITE_ITEMS, userId), items.toString())
                .putString(key(KEY_FAVORITE_OUTFITS, userId), outfits.toString())
                .putString(key(KEY_STYLE_PREFERENCES, userId), style.toString())
                .putLong(key(KEY_ANALYSIS_UPDATED, userId), analysisAt)
                .putLong(key(KEY_DATA_UPDATED, userId), updatedAt);
        if (analysis == null) edit.remove(key(KEY_LATEST_ANALYSIS, userId));
        else edit.putString(key(KEY_LATEST_ANALYSIS, userId), analysis.toString());
        edit.apply();
    }

    static synchronized void clearGuestSnapshot(Context context) {
        SharedPreferences p = prefs(context);
        p.edit().remove(KEY_LATEST_ANALYSIS).remove(KEY_ANALYSIS_UPDATED)
                .remove(KEY_FAVORITE_ITEMS).remove(KEY_FAVORITE_OUTFITS)
                .remove(KEY_STYLE_PREFERENCES).remove(KEY_DATA_UPDATED)
                .remove(KEY_DATA_REVISION).remove(KEY_DATA_DIRTY).apply();
    }

    static synchronized long guestRevision(Context context) {
        return prefs(context).getLong(KEY_DATA_REVISION, 0);
    }

    static synchronized void clearGuestSnapshotIfRevision(Context context, long expectedRevision) {
        if (guestRevision(context) == expectedRevision) clearGuestSnapshot(context);
    }

    static synchronized boolean isDirtyForUser(Context context, String userId) {
        return prefs(context).getBoolean(key(KEY_DATA_DIRTY, userId), false);
    }

    static synchronized long revisionForUser(Context context, String userId) {
        return prefs(context).getLong(key(KEY_DATA_REVISION, userId), 0);
    }

    static synchronized void markCleanForUser(Context context, String userId, long expectedRevision) {
        if (userId == null || userId.trim().isEmpty()) return;
        SharedPreferences p = prefs(context);
        if (p.getLong(key(KEY_DATA_REVISION, userId), 0) != expectedRevision) return;
        p.edit().putBoolean(key(KEY_DATA_DIRTY, userId), false).apply();
    }

    private static synchronized void markChanged(Context context, String userId) {
        SharedPreferences p = prefs(context);
        String revisionKey = key(KEY_DATA_REVISION, userId);
        p.edit().putLong(revisionKey, p.getLong(revisionKey, 0) + 1)
                .putLong(key(KEY_DATA_UPDATED, userId), System.currentTimeMillis())
                .putBoolean(key(KEY_DATA_DIRTY, userId), true).apply();
        if (context instanceof MainActivity) ((MainActivity) context).scheduleUserDataSync();
    }
}
