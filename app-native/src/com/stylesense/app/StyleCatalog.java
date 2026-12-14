package com.stylesense.app;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Canonical style allowlist and compact-tag matcher for catalog items. */
final class StyleCatalog {
    private static final Map<String, String> NAMES = new HashMap<>();
    private static final Map<String, String> ALIASES = new HashMap<>();
    private static final String[] ORDERED_IDS = {
            "archive", "indie", "casual", "oldmoney", "vintage", "y2k", "streetwear"
    };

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

    static String[] orderedIds() {
        return ORDERED_IDS.clone();
    }

    /** Matches a compact two-character style tag in the catalog's paired tag string. */
    static boolean hasStyleTag(String tags, String styleId) {
        if (tags == null || !isAllowedId(styleId)) return false;
        String target = OutfitEngine.STYLE_TAGS.get(styleId);
        if (target == null || target.length() != 2) return false;
        for (int i = 0; i + 1 < tags.length(); i += 2) {
            if (target.equals(tags.substring(i, i + 2))) return true;
        }
        return false;
    }

    static boolean isAllowedId(String id) {
        return id != null && NAMES.containsKey(id);
    }

    static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9а-я]+", "");
    }
}
