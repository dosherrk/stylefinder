package com.stylesense.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Native candidate allowlist and response validator for AI outfit selection.
 * Only exact source-archive tags plus the user's gender/season/category filters
 * affect eligibility. Estimated or descriptive fit fields are never consulted.
 */
final class AIOutfitContract {
    private static final Set<String> CATEGORY_CODES = new HashSet<>(Arrays.asList(
            "T", "B", "D", "S", "O", "H", "G", "Y", "J", "R", "F", "K", "P", "W", "X"));
    private static final Set<String> TARGET_CODES = new HashSet<>(Arrays.asList(
            "T", "B", "D", "S", "O", "H", "X"));
    private static final Set<String> OUTERWEAR_STYLES = new HashSet<>(Arrays.asList(
            "archive", "indie", "streetwear"));

    private AIOutfitContract() {}

    static final class Candidate {
        final String id;
        final OutfitEngine.Item item;

        Candidate(String id, OutfitEngine.Item item) {
            this.id = id;
            this.item = item;
        }

        JSONObject toJson() throws JSONException {
            return new JSONObject()
                    .put("id", id)
                    .put("cat", item.cat)
                    .put("catName", item.catName())
                    .put("name", item.name)
                    .put("brand", item.brand)
                    .put("price", item.price)
                    .put("tags", item.tags)
                    .put("gender", item.gender)
                    .put("season", item.season)
                    .put("color", item.color);
        }
    }

    static final class Validation {
        final boolean ok;
        final String error;
        final List<Candidate> items;

        private Validation(boolean ok, String error, List<Candidate> items) {
            this.ok = ok;
            this.error = error;
            this.items = items;
        }

        static Validation fail(String error) {
            return new Validation(false, error, new ArrayList<Candidate>());
        }

        static Validation success(List<Candidate> items) {
            return new Validation(true, "", items);
        }
    }

    static String categoryGroup(String code) {
        return OutfitEngine.isAccessoryCode(code) ? "X" : code;
    }

    private static String normalizedTarget(String target) {
        if (target == null || target.isEmpty()) return "";
        if ("X".equals(target) || OutfitEngine.isAccessoryCode(target)) return "X";
        return TARGET_CODES.contains(target) ? target : null;
    }

    private static boolean isAllowedCategory(String code, String styleId, String season) {
        if (!CATEGORY_CODES.contains(code)) return false;
        if ("H".equals(code)) {
            return "all".equals(season) || "winter".equals(season) || "demi".equals(season);
        }
        if ("O".equals(code)) {
            return "all".equals(season) || "winter".equals(season) || "demi".equals(season)
                    || OUTERWEAR_STYLES.contains(styleId);
        }
        return true;
    }

    private static boolean requiresOuterwear(String styleId, String season) {
        return "winter".equals(season) || "demi".equals(season) || OUTERWEAR_STYLES.contains(styleId);
    }

    static List<Candidate> filterEligible(List<OutfitEngine.Item> catalog, String styleId,
                                          String gender, String season, String targetCategory,
                                          Set<String> excludeIds) {
        List<Candidate> result = new ArrayList<>();
        if (catalog == null || !OutfitEngine.STYLE_TAGS.containsKey(styleId)
                || !isGender(gender) || !isSeason(season)) return result;
        String target = normalizedTarget(targetCategory);
        if (target == null) return result;
        Set<String> excluded = excludeIds == null ? new HashSet<String>() : excludeIds;

        for (int i = 0; i < catalog.size(); i++) {
            OutfitEngine.Item item = catalog.get(i);
            if (item == null || item.name == null || item.name.trim().isEmpty()
                    || item.price < 0 || !isAllowedCategory(item.cat, styleId, season)) continue;
            if (!OutfitEngine.hasStyleTag(item.tags, styleId)) continue;
            if (!OutfitEngine.isGenderEligible(item.gender, gender)
                    || !OutfitEngine.isSeasonEligible(item.season, season)) continue;
            if (!target.isEmpty() && !target.equals(categoryGroup(item.cat))) continue;
            String id = String.valueOf(i);
            if (excluded.contains(id)) continue;
            result.add(new Candidate(id, item));
        }
        return result;
    }

    static boolean canBuild(List<Candidate> candidates, String gender) {
        if (candidates == null) return false;
        boolean top = false, bottom = false, dress = false, shoes = false, accessory = false;
        for (Candidate candidate : candidates) {
            if (candidate == null || candidate.item == null) continue;
            String code = candidate.item.cat;
            if ("T".equals(code)) top = true;
            else if ("B".equals(code)) bottom = true;
            else if ("D".equals(code)) dress = true;
            else if ("S".equals(code)) shoes = true;
            if (OutfitEngine.isAccessoryCode(code)) accessory = true;
        }
        boolean separates = top && bottom;
        boolean dressAllowed = dress && ("any".equals(gender) || "f".equals(gender));
        return shoes && accessory && (separates || dressAllowed);
    }

    static Validation validate(JSONArray ids, List<Candidate> candidates, String styleId,
                               String gender, String season, String targetCategory) {
        if (ids == null) return Validation.fail("invalid_item_count");
        List<Object> values = new ArrayList<>();
        for (int i = 0; i < ids.length(); i++) values.add(ids.opt(i));
        return validateValues(values, candidates, styleId, gender, season, targetCategory);
    }

    static Validation validateIds(List<String> ids, List<Candidate> candidates, String styleId,
                                  String gender, String season, String targetCategory) {
        List<Object> values = new ArrayList<>();
        if (ids != null) values.addAll(ids);
        return validateValues(values, candidates, styleId, gender, season, targetCategory);
    }

    private static Validation validateValues(List<?> ids, List<Candidate> candidates, String styleId,
                                             String gender, String season, String targetCategory) {
        if (ids == null || ids.size() < 1 || ids.size() > 10) {
            return Validation.fail("invalid_item_count");
        }
        String target = normalizedTarget(targetCategory);
        if (target == null) return Validation.fail("invalid_target_category");

        Map<String, Candidate> byId = new HashMap<>();
        for (Candidate candidate : candidates) {
            if (candidate != null && candidate.id != null) byId.put(candidate.id, candidate);
        }
        List<Candidate> picked = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        Set<String> seenNames = new HashSet<>();
        for (int i = 0; i < ids.size(); i++) {
            Object rawId = ids.get(i);
            if (!(rawId instanceof String)) return Validation.fail("invalid_item_id");
            String id = (String) rawId;
            Candidate candidate = byId.get(id);
            if (id.isEmpty() || candidate == null || !seenIds.add(id)) {
                return Validation.fail("unknown_or_duplicate_item");
            }
            if (candidate.item == null || !seenNames.add(candidate.item.name)) {
                return Validation.fail("duplicate_catalog_item");
            }
            picked.add(candidate);
        }

        if (!target.isEmpty()) {
            if (picked.size() != 1 || !target.equals(categoryGroup(picked.get(0).item.cat))) {
                return Validation.fail("invalid_replacement");
            }
            return Validation.success(picked);
        }

        Map<String, Integer> counts = new HashMap<>();
        Set<String> accessoryTypes = new HashSet<>();
        int accessoryCount = 0;
        for (Candidate candidate : picked) {
            String code = candidate.item.cat;
            Integer count = counts.get(code);
            counts.put(code, count == null ? 1 : count + 1);
            if (OutfitEngine.isAccessoryCode(code)) {
                accessoryCount++;
                if (!accessoryTypes.add(OutfitEngine.accessorySubtypeCode(candidate.item))) {
                    return Validation.fail("duplicate_accessory_type");
                }
            }
        }

        int dress = count(counts, "D"), top = count(counts, "T"), bottom = count(counts, "B");
        boolean dressLayout = dress == 1 && top == 0 && bottom == 0
                && !"m".equals(gender);
        boolean separatesLayout = dress == 0 && top == 1 && bottom == 1;
        if ((!dressLayout && !separatesLayout) || count(counts, "S") != 1) {
            return Validation.fail("invalid_outfit_layout");
        }
        if (accessoryCount < 1 || accessoryCount > 3) {
            return Validation.fail("invalid_accessory_count");
        }
        if (count(counts, "O") > 1 || count(counts, "H") > 1) {
            return Validation.fail("duplicate_layer");
        }

        boolean outerwearCandidate = false;
        for (Candidate candidate : candidates) {
            if (candidate != null && candidate.item != null && "O".equals(candidate.item.cat)) {
                outerwearCandidate = true;
                break;
            }
        }
        if (requiresOuterwear(styleId, season) && outerwearCandidate && count(counts, "O") != 1) {
            return Validation.fail("missing_outerwear");
        }
        return Validation.success(picked);
    }

    private static int count(Map<String, Integer> counts, String code) {
        Integer value = counts.get(code);
        return value == null ? 0 : value;
    }

    private static boolean isGender(String value) {
        return "any".equals(value) || "f".equals(value) || "m".equals(value);
    }

    private static boolean isSeason(String value) {
        return "all".equals(value) || "summer".equals(value)
                || "winter".equals(value) || "demi".equals(value);
    }
}
