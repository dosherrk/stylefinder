package com.stylesense.app;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Strict allowlist for photo-analysis styles. Never fuzzy-match a retired style to a live one. */
final class StyleCatalog {
    private static final Map<String, String> NAMES = new HashMap<>();
    private static final Map<String, String> ALIASES = new HashMap<>();

    static {
        NAMES.put("archive", "Archive Fashion");
        NAMES.put("indie", "Indie Sleaze");
        NAMES.put("casual", "Casual");
        NAMES.put("oldmoney", "Old Money");
        NAMES.put("vintage", "Vintage");
        NAMES.put("y2k", "Y2K");
        NAMES.put("streetwear", "Streetwear");

        // A label used by the previous production prompt for the current Old Money style.
        ALIASES.put("oldmoneyquietluxury", "oldmoney");
    }

    private StyleCatalog() {}

    /** Returns a supported style ID, or an empty string for any non-catalog label. */
    static String canonicalId(String value) {
        String normalized = normalize(value);
        if (normalized.isEmpty()) return "";
        for (Map.Entry<String, String> entry : NAMES.entrySet()) {
            if (normalized.equals(normalize(entry.getKey()))
                    || normalized.equals(normalize(entry.getValue()))) return entry.getKey();
        }
        String alias = ALIASES.get(normalized);
        return alias == null ? "" : alias;
    }

    static String canonicalName(String value) {
        String id = canonicalId(value);
        String name = NAMES.get(id);
        return name == null ? "" : name;
    }

    static boolean isAllowedId(String id) {
        return id != null && NAMES.containsKey(id);
    }

    static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9а-я]+", "");
    }
}
