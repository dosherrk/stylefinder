package com.stylesense.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure data-contract tests for account merge behavior; no network or Android UI is involved. */
public final class UserDataSyncTest {
    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) result.put(String.valueOf(pairs[i]), pairs[i + 1]);
        return result;
    }

    private static Map<String, Object> item(String pid) {
        return map("pid", pid, "cat", "T", "name", pid, "brand", "Test", "price", 100,
                "tags", "ar", "gender", "u", "season", "all", "color", "black", "search", "");
    }

    private static Map<String, Object> outfit(String id, String... pids) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (String pid : pids) items.add(item(pid));
        return map("id", id, "styleId", "archive", "styleName", "Archive",
                "savedAt", 1000L, "items", items);
    }

    private static Map<String, Object> snapshot(List<Map<String, Object>> items,
                                                 List<Map<String, Object>> outfits,
                                                 Map<String, Object> analysis, long analysisAt,
                                                 String styleId, long preferenceAt) {
        Map<String, Object> preferences = map("styleId", styleId, "season", "winter",
                "gender", "f", "updatedAt", preferenceAt);
        return map("schemaVersion", 1, "favoriteItems", items, "favoriteOutfits", outfits,
                "latestAnalysis", analysis, "analysisUpdatedAt", analysisAt,
                "stylePreferences", preferences, "preferencesUpdatedAt", preferenceAt,
                "clientUpdatedAt", preferenceAt);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> value, String key) {
        return (List<Map<String, Object>>) value.get(key);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> child(Map<String, Object> value, String key) {
        return (Map<String, Object>) value.get(key);
    }

    public static void main(String[] args) {
        Map<String, Object> remoteAnalysis = map("style", "Casual");
        Map<String, Object> guestAnalysis = map("style", "Archive Fashion");
        Map<String, Object> merged = UserDataSync.mergeSnapshotMaps(
                snapshot(Arrays.asList(item("p1")), Arrays.asList(outfit("remote-id", "p1", "p2")),
                        remoteAnalysis, 10, "casual", 10),
                snapshot(Arrays.asList(item("p1"), item("p2")),
                        Arrays.asList(outfit("guest-id", "p2", "p1"), outfit("guest-new", "p3")),
                        guestAnalysis, 20, "archive", 20));

        if (list(merged, "favoriteItems").size() != 2) {
            throw new AssertionError("favorite items should merge by product ID without duplicates");
        }
        if (list(merged, "favoriteOutfits").size() != 2) {
            throw new AssertionError("outfits should deduplicate by style + item set while keeping new outfits");
        }
        if (!"Archive Fashion".equals(child(merged, "latestAnalysis").get("style"))
                || ((Number) merged.get("analysisUpdatedAt")).longValue() != 20) {
            throw new AssertionError("the latest analysis should win by its saved timestamp");
        }
        if (!"archive".equals(child(merged, "stylePreferences").get("styleId"))
                || ((Number) merged.get("preferencesUpdatedAt")).longValue() != 20) {
            throw new AssertionError("newer style preferences should win the merge");
        }
        System.out.println("UserDataSyncTest: guest migration merge, deduplication, and timestamp precedence passed");
    }
}
