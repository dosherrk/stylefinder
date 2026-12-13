package com.stylesense.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Движок подбора образа — порт логики сайта (catalog/js_engine.js).
 * Отличие от веба: бюджет учитывается накопительно — каждая следующая вещь
 * ограничена остатком, поэтому итог укладывается в лимит.
 */
public final class OutfitEngine {

    public static final Map<String, String> CAT_NAME = new HashMap<>();
    public static final Map<String, String> STYLE_TAGS = new HashMap<>();
    private static final Map<String, String> NEIGHBOURS = new HashMap<>();

    static {
        CAT_NAME.put("T", "Верх");
        CAT_NAME.put("B", "Низ");
        CAT_NAME.put("D", "Платье");
        CAT_NAME.put("S", "Обувь");
        CAT_NAME.put("O", "Верхняя одежда");
        CAT_NAME.put("G", "Аксессуары");
        CAT_NAME.put("H", "Головной убор");
        CAT_NAME.put("Y", "Аксессуары");
        CAT_NAME.put("J", "Аксессуары");
        CAT_NAME.put("R", "Аксессуары");
        CAT_NAME.put("F", "Аксессуары");
        CAT_NAME.put("K", "Аксессуары");
        CAT_NAME.put("P", "Аксессуары");
        CAT_NAME.put("X", "Аксессуары");
        CAT_NAME.put("W", "Аксессуары");
        CAT_NAME.put("Q", "Купальник");

        String[][] st = {
            {"casual", "ca"}, {"smart", "sm"}, {"streetwear", "st"}, {"archive", "ar"},
            {"vintage", "vi"}, {"grunge", "gr"}, {"punk", "pu"}, {"indie", "in"},
            {"y2k", "y2"}, {"goth", "go"}, {"alt", "al"}, {"preppy", "pr"},
            {"oldmoney", "om"}, {"classic", "cl"}, {"boho", "bo"}, {"coquette", "co"},
            {"balletcore", "ba"}, {"cottagecore", "cc"}, {"sport", "sp"}, {"avantgarde", "av"},
        };
        for (String[] p : st) STYLE_TAGS.put(p[0], p[1]);

        String[][] nb = {
            {"ba", "coccsm"}, {"co", "bay2cc"}, {"cc", "bovico"}, {"bo", "ccviin"},
            {"go", "alpuav"}, {"pu", "gogoal"}, {"gr", "puvica"}, {"al", "gopugr"},
            {"ar", "avin"}, {"av", "argosm"}, {"y2", "stcov"}, {"in", "smvico"},
            {"pr", "clomsp"}, {"om", "omclpr"}, {"cl", "promsm"}, {"sm", "clcasm"},
            {"ca", "smstsp"}, {"st", "caca2"}, {"sp", "spcasca"}, {"vi", "cagrbo"},
        };
        for (String[] p : nb) NEIGHBOURS.put(p[0], p[1]);
    }

    private static final Set<String> GARMENT = new HashSet<>(Arrays.asList("T", "B", "D", "S", "O"));
    private static final List<String> ACCESSORY_CODES = Arrays.asList("G", "Y", "J", "R", "F", "K", "P", "W", "X");
    private static final Set<String> ACCESSORY_CODE_SET = new HashSet<>(ACCESSORY_CODES);
    private static final Set<String> EXPRESSIVE_STYLES = new HashSet<>(Arrays.asList(
            "archive", "grunge", "punk", "indie", "y2k", "goth", "alt",
            "avantgarde", "boho", "balletcore", "coquette"));

    private OutfitEngine() {}

    /** Returns the display/filter group while preserving H (headwear) as its own category. */
    public static String filterCategoryCode(String code) {
        return ACCESSORY_CODE_SET.contains(code) ? "X" : code;
    }

    private static int accessoryTargetCount(String styleId, String season) {
        boolean cold = "winter".equals(season) || "demi".equals(season);
        return Math.min(3, 1 + (cold ? 1 : 0) + (EXPRESSIVE_STYLES.contains(styleId) ? 1 : 0));
    }

    private static boolean wantsHeadwear(String styleId, String season, Iterable<Item> garments) {
        if ("winter".equals(season) || "demi".equals(season)
                || "balletcore".equals(styleId) || "coquette".equals(styleId)) return true;
        if (garments == null) return false;
        for (Item item : garments) {
            if (item == null) continue;
            boolean layer = "O".equals(item.cat) || "T".equals(item.cat) || "D".equals(item.cat);
            boolean cold = "winter".equals(item.season) || "demi".equals(item.season);
            if (layer && cold) return true;
        }
        return false;
    }

    /** Одна вещь каталога. */
    public static final class Item {
        public final String cat, name, brand, season, gender, pid, color, search;
        public final int price;
        public final String tags;

        public Item(String cat, String name, String brand, int price, String tags,
                    String gender, String season, String pid, String color) {
            this(cat, name, brand, price, tags, gender, season, pid, color, "");
        }

        public Item(String cat, String name, String brand, int price, String tags,
                    String gender, String season, String pid, String color, String search) {
            this.cat = cat;
            this.name = name;
            this.brand = brand;
            this.price = price;
            this.tags = tags == null ? "" : tags;
            this.gender = gender;
            this.season = season;
            this.pid = pid;
            this.color = color == null ? "" : color;
            this.search = search == null ? "" : search;
        }

        public String catName() {
            String n = CAT_NAME.get(cat);
            return n == null ? "Вещь" : n;
        }
    }

    public static final class Outfit {
        public final List<Item> items = new ArrayList<>();
        public final List<String> roles = new ArrayList<>();
        /** True only when the cheapest complete base plus one accessory exceeds the requested budget. */
        public boolean budgetTooLow;
        public boolean adapted;
        public int minimumCost;

        public int total() {
            int t = 0;
            for (Item i : items) t += i.price;
            return t;
        }
    }

    private static boolean seasonOk(String s, String want) {
        if ("all".equals(s) || "all".equals(want)) return true;
        if (s.equals(want)) return true;
        if ("demi".equals(s)) return "winter".equals(want);
        if ("demi".equals(want)) return "summer".equals(s) || "winter".equals(s);
        return false;
    }

    private static boolean genderOk(String g, String want) {
        return "u".equals(g) || "any".equals(want) || want.equals(g);
    }

    private static boolean hasTag(String itemTags, String target) {
        if (itemTags == null || target == null || target.length() != 2) return false;
        for (int i = 0; i + 1 < itemTags.length(); i += 2) {
            if (target.equals(itemTags.substring(i, i + 2))) return true;
        }
        return false;
    }

    private static int score(Item it, List<String> tags, String gender, String season) {
        int inter = 0;
        for (String t : tags) if (hasTag(it.tags, t)) inter++;
        if (inter == 0) return 0;
        int s = inter * 12;
        if (gender.equals(it.gender)) s += 5;
        else if ("u".equals(it.gender)) s += 2;
        if (season.equals(it.season)) s += 4;
        else if ("all".equals(it.season)) s += 1;
        return s;
    }

    /** Собирает образ: сначала база (верх/низ/обувь), затем слой, сумка, аксессуары. */
    public static Outfit build(String styleId, String gender, String season, int budget,
                               List<Item> catalog) {
        return build(styleId, gender, season, budget, catalog, 0, null);
    }

    /**
     * variation позволяет пересобрать образ с альтернативными вещами близкого рейтинга.
     * excludedNames — названия вещей из предыдущего образа, которые нужно попробовать заменить.
     */
    public static Outfit build(String styleId, String gender, String season, int budget,
                               List<Item> catalog, int variation, Set<String> excludedNames) {
        Outfit result = new Outfit();
        String tag = STYLE_TAGS.get(styleId);
        if (tag == null) tag = "ca";

        List<String> tags = new ArrayList<>();
        tags.add(tag);
        List<String> soft = new ArrayList<>();
        String neighbours = NEIGHBOURS.get(tag);
        if (neighbours != null) {
            for (int i = 0; i + 1 < neighbours.length(); i += 2) {
                String neighbour = neighbours.substring(i, i + 2);
                if (!tag.equals(neighbour)) soft.add(neighbour);
            }
        }

        Set<String> avoid = excludedNames == null ? Collections.<String>emptySet() : excludedNames;
        Set<String> noNames = new HashSet<>();
        Set<String> noBrands = new HashSet<>();

        // Prefer a dress only when it scores clearly better than a top/bottom pair,
        // or when one of those separate pieces is unavailable for this gender/style.
        boolean feminine = "f".equals(gender) || "any".equals(gender);
        Item bestTop = choose(catalog, noNames, noBrands, tags, soft, "T", gender, season,
                -1, tag, true, false, variation, avoid);
        Item bestBottom = choose(catalog, noNames, noBrands, tags, soft, "B", gender, season,
                -1, tag, true, false, variation, avoid);
        Item bestDress = feminine ? choose(catalog, noNames, noBrands, tags, soft, "D", gender,
                season, -1, tag, true, false, variation, avoid) : null;
        boolean useDress = bestDress != null && (bestTop == null || bestBottom == null
                || score(bestDress, tags, gender, season)
                    >= Math.min(score(bestTop, tags, gender, season),
                                score(bestBottom, tags, gender, season)) + 6);

        List<String> plan = new ArrayList<>();
        boolean cold = "winter".equals(season) || "demi".equals(season);
        if (cold) plan.add("O");
        if (useDress) {
            plan.add("D");
        } else {
            plan.add("T");
            plan.add("B");
        }
        plan.add("S");

        // The minimum-cost outfit is the cheapest style-compatible base plus one
        // eligible accessory. It is the only case where a budget overrun is allowed.
        Map<String, Item> minimumByCategory = new HashMap<>();
        Set<String> minimumNames = new HashSet<>();
        int minimumBase = 0;
        boolean completeMinimum = true;
        for (String code : plan) {
            Item cheapest = cheapestCategory(catalog, code, tags, soft, gender, season,
                    minimumNames, avoid);
            if (cheapest == null) {
                // A rebuild can exclude every alternate in a sparse slot; keep the
                // outfit complete rather than silently dropping a required garment.
                cheapest = cheapestCategory(catalog, code, tags, soft, gender, season,
                        minimumNames, Collections.<String>emptySet());
            }
            if (cheapest == null) {
                completeMinimum = false;
                continue;
            }
            minimumByCategory.put(code, cheapest);
            minimumNames.add(cheapest.name);
            minimumBase += cheapest.price;
        }
        Item cheapestAccessory = cheapestAccessory(catalog, gender, season, minimumNames,
                avoid, null, null);
        if (cheapestAccessory == null) {
            cheapestAccessory = cheapestAccessory(catalog, gender, season, minimumNames,
                    Collections.<String>emptySet(), null, null);
        }
        if (cheapestAccessory == null) completeMinimum = false;
        result.minimumCost = minimumBase + (cheapestAccessory == null ? 0 : cheapestAccessory.price);
        result.budgetTooLow = budget > 0
                && (!completeMinimum || result.minimumCost > budget);

        Set<String> usedNames = new HashSet<>();
        Set<String> usedBrands = new HashSet<>();
        Set<String> selectedAccessoryTypes = new HashSet<>();

        if (result.budgetTooLow) {
            for (String code : plan) {
                Item item = minimumByCategory.get(code);
                if (item != null && usedNames.add(item.name)) {
                    add(result, item, roleFor(code), usedBrands);
                    if (!hasTag(item.tags, tag)) result.adapted = true;
                }
            }
            if (cheapestAccessory == null) {
                cheapestAccessory = cheapestAccessory(catalog, gender, season, usedNames,
                        Collections.<String>emptySet(), null, null);
            }
            if (cheapestAccessory != null && usedNames.add(cheapestAccessory.name)) {
                add(result, cheapestAccessory, "Аксессуары", usedBrands);
                selectedAccessoryTypes.add(accessorySubtype(cheapestAccessory));
                if (!hasTag(cheapestAccessory.tags, tag)) result.adapted = true;
            }
            return result;
        }

        // If there is no budget, all required slots are chosen by style score.
        // With a budget, reserve the minimum remaining base and one accessory
        // before choosing each higher-scoring item.
        int spent = 0;
        for (int i = 0; i < plan.size(); i++) {
            String code = plan.get(i);
            int cap = -1;
            if (budget > 0) {
                int reserve = cheapestAccessory.price;
                for (int j = i + 1; j < plan.size(); j++) {
                    Item min = minimumByCategory.get(plan.get(j));
                    if (min != null) reserve += min.price;
                }
                cap = Math.max(budget - spent - reserve, 0);
            }
            Item item = choose(catalog, usedNames, usedBrands, tags, soft, code, gender, season,
                    cap, tag, true, false, variation, avoid);
            if (item == null || (budget > 0 && item.price > cap)) {
                item = minimumByCategory.get(code);
                if (item != null && usedNames.contains(item.name)) item = null;
            }
            if (item == null && budget > 0) {
                // The minimum should fit by construction; this handles an exclusion
                // or an unusually sparse/custom catalog without exceeding the cap.
                item = cheapestCategory(catalog, code, tags, soft, gender, season,
                        usedNames, Collections.<String>emptySet(), cap);
            }
            if (item == null) {
                result.budgetTooLow = budget > 0;
                continue;
            }
            usedNames.add(item.name);
            add(result, item, roleFor(code), usedBrands);
            spent += item.price;
            if (!hasTag(item.tags, tag)) result.adapted = true;
        }

        // In an all-season outfit an outer layer is a nice-to-have; winter and
        // demi-season outerwear is included in the required plan above.
        if ("all".equals(season)) {
            int cap = budget > 0 ? Math.max(budget - spent - cheapestAccessory.price, 0) : -1;
            Item coat = choose(catalog, usedNames, usedBrands, tags, soft, "O", gender, season,
                    cap, tag, false, false, variation, avoid);
            if (coat != null && (budget <= 0 || coat.price <= budget - spent - cheapestAccessory.price)) {
                usedNames.add(coat.name);
                add(result, coat, "Верхняя одежда", usedBrands);
                spent += coat.price;
                if (!hasTag(coat.tags, tag)) result.adapted = true;
            }
        }

        int targetAccessories = accessoryTargetCount(styleId, season);
        for (int slot = 0; slot < targetAccessories; slot++) {
            int remaining = budget > 0 ? Math.max(budget - spent, 0) : -1;
            if (budget > 0 && remaining <= 0) break;
            int preferred = budget > 0
                    ? Math.min(remaining, Math.max(cheapestAccessory.price,
                            (int) (budget * 0.15))) : -1;
            Item accessory = chooseAccessory(catalog, usedNames, usedBrands, tags, soft,
                    gender, season, preferred, tag, variation, avoid, selectedAccessoryTypes);
            if (accessory == null && budget > 0 && preferred < remaining) {
                accessory = chooseAccessory(catalog, usedNames, usedBrands, tags, soft,
                        gender, season, remaining, tag, variation, avoid, selectedAccessoryTypes);
            }
            if (accessory == null && budget <= 0) {
                accessory = chooseAccessory(catalog, usedNames, usedBrands, tags, soft,
                        gender, season, -1, tag, variation, avoid, selectedAccessoryTypes);
            }
            if (accessory == null) break;
            usedNames.add(accessory.name);
            add(result, accessory, "Аксессуары", usedBrands);
            selectedAccessoryTypes.add(accessorySubtype(accessory));
            spent += accessory.price;
            if (!hasTag(accessory.tags, tag)) result.adapted = true;
        }

        // At least one accessory is mandatory. The cheapest item was reserved,
        // so reaching this path indicates a type/exclusion edge case; use it.
        if (accessoryCount(result) == 0) {
            int remaining = budget > 0 ? Math.max(budget - spent, 0) : -1;
            Item fallback = cheapestAccessory(catalog, gender, season, usedNames,
                    Collections.<String>emptySet(), null, remaining);
            if (fallback != null) {
                usedNames.add(fallback.name);
                add(result, fallback, "Аксессуары", usedBrands);
                selectedAccessoryTypes.add(accessorySubtype(fallback));
                spent += fallback.price;
            } else if (budget > 0) {
                result.budgetTooLow = true;
            }
        }

        if (wantsHeadwear(styleId, season, result.items)) {
            int remaining = budget > 0 ? Math.max(budget - spent, 0) : -1;
            if (budget <= 0 || remaining > 0) {
                int cap = budget > 0
                        ? Math.min(Math.max((int) (budget * 0.04), 500), remaining) : -1;
                Item headwear = choose(catalog, usedNames, usedBrands, tags, soft, "H", gender,
                        season, cap, tag, false, false, variation, avoid);
                if (headwear != null) {
                    usedNames.add(headwear.name);
                    add(result, headwear, "Головной убор", usedBrands);
                    if (!hasTag(headwear.tags, tag)) result.adapted = true;
                }
            }
        }

        // Do not return an unflagged over-budget outfit, even if a custom catalog
        // violates the minimum-cost assumptions above.
        if (budget > 0 && result.total() > budget) {
            result.budgetTooLow = true;
            result.items.clear();
            result.roles.clear();
            usedBrands.clear();
            usedNames.clear();
            for (String code : plan) {
                Item item = minimumByCategory.get(code);
                if (item != null && usedNames.add(item.name)) add(result, item, roleFor(code), usedBrands);
            }
            if (cheapestAccessory != null && usedNames.add(cheapestAccessory.name)) {
                add(result, cheapestAccessory, "Аксессуары", usedBrands);
            }
        }
        return result;
    }

    private static void add(Outfit outfit, Item item, String role, Set<String> usedBrands) {
        outfit.items.add(item);
        outfit.roles.add(role);
        usedBrands.add(item.brand);
    }

    private static String roleFor(String code) {
        if ("T".equals(code)) return "Верх";
        if ("B".equals(code)) return "Низ";
        if ("D".equals(code)) return "Платье";
        if ("S".equals(code)) return "Обувь";
        if ("O".equals(code)) return "Верхняя одежда";
        return CAT_NAME.containsKey(code) ? CAT_NAME.get(code) : "Вещь";
    }

    private static int accessoryCount(Outfit outfit) {
        int count = 0;
        for (String role : outfit.roles) if ("Аксессуары".equals(role)) count++;
        return count;
    }

    private static boolean hasAnyTag(String itemTags, List<String> tags) {
        if (tags == null) return false;
        for (String t : tags) if (hasTag(itemTags, t)) return true;
        return false;
    }

    private static Item cheapestCategory(List<Item> catalog, String category,
                                         List<String> tags, List<String> soft,
                                         String gender, String season,
                                         Set<String> usedNames, Set<String> excludedNames) {
        return cheapestCategory(catalog, category, tags, soft, gender, season,
                usedNames, excludedNames, -1);
    }

    private static Item cheapestCategory(List<Item> catalog, String category,
                                         List<String> tags, List<String> soft,
                                         String gender, String season,
                                         Set<String> usedNames, Set<String> excludedNames, int cap) {
        List<Item> candidates = new ArrayList<>();
        for (int pass = 0; pass < 3; pass++) {
            candidates.clear();
            for (Item item : catalog) {
                if (!category.equals(item.cat) || usedNames.contains(item.name)) continue;
                if (excludedNames != null && excludedNames.contains(item.name)) continue;
                if (!genderOk(item.gender, gender) || !seasonOk(item.season, season)) continue;
                if (cap >= 0 && item.price > cap) continue;
                boolean mainMatch = hasAnyTag(item.tags, tags);
                boolean softMatch = hasAnyTag(item.tags, soft);
                if (pass == 0 && !mainMatch) continue;
                if (pass == 1 && (mainMatch || !softMatch)) continue;
                if (pass == 2 && (mainMatch || softMatch)) continue;
                candidates.add(item);
            }
            if (!candidates.isEmpty()) break;
        }
        Collections.sort(candidates, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                int byPrice = Integer.compare(a.price, b.price);
                if (byPrice != 0) return byPrice;
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    private static Item cheapestAccessory(List<Item> catalog, String gender, String season,
                                          Set<String> usedNames, Set<String> excludedNames,
                                          Set<String> excludedTypes, Integer cap) {
        List<Item> candidates = new ArrayList<>();
        for (Item item : catalog) {
            if (!ACCESSORY_CODE_SET.contains(item.cat) || usedNames.contains(item.name)) continue;
            if (excludedNames != null && excludedNames.contains(item.name)) continue;
            if (excludedTypes != null && excludedTypes.contains(accessorySubtype(item))) continue;
            if (!genderOk(item.gender, gender) || !seasonOk(item.season, season)) continue;
            if (cap != null && item.price > cap) continue;
            candidates.add(item);
        }
        Collections.sort(candidates, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                int byPrice = Integer.compare(a.price, b.price);
                if (byPrice != 0) return byPrice;
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    private static Item chooseAccessory(List<Item> catalog, Set<String> usedNames,
                                        Set<String> usedBrands, List<String> tags,
                                        List<String> soft, String gender, String season,
                                        int cap, String tag, int variation,
                                        Set<String> excludedNames, Set<String> excludedTypes) {
        Item item = chooseUnifiedAccessory(catalog, usedNames, usedBrands, tags, soft,
                gender, season, cap, tag, variation, excludedNames, excludedTypes);
        if (item == null) {
            item = chooseUnifiedAccessory(catalog, usedNames, usedBrands, tags, soft,
                    gender, season, cap, tag, variation, excludedNames,
                    Collections.<String>emptySet());
        }
        if (item == null) {
            item = chooseAnyAccessory(catalog, usedNames, tags, soft, gender, season,
                    cap, excludedNames, excludedTypes);
        }
        if (item == null) {
            item = chooseAnyAccessory(catalog, usedNames, tags, soft, gender, season,
                    cap, excludedNames, Collections.<String>emptySet());
        }
        if (item == null) {
            item = cheapestAccessory(catalog, gender, season, usedNames, excludedNames,
                    excludedTypes, cap < 0 ? null : Integer.valueOf(cap));
        }
        return item;
    }

    private static Item chooseUnifiedAccessory(List<Item> catalog, Set<String> usedNames,
                                                Set<String> usedBrands, List<String> tags,
                                                List<String> soft, String gender, String season,
                                                int cap, String tag, int variation,
                                                Set<String> excludedNames, Set<String> excludedTypes) {
        for (int pass = 0; pass < 2; pass++) {
            List<String> useTags = new ArrayList<>(tags);
            if (pass == 1) useTags.addAll(soft);
            List<ScoredItem> candidates = new ArrayList<>();
            for (Item item : catalog) {
                if (!ACCESSORY_CODE_SET.contains(item.cat)) continue;
                if (excludedTypes != null && excludedTypes.contains(accessorySubtype(item))) continue;
                if (usedNames.contains(item.name)) continue;
                if (excludedNames != null && excludedNames.contains(item.name)) continue;
                if (!genderOk(item.gender, gender) || !seasonOk(item.season, season)) continue;
                if (cap >= 0 && item.price > cap) continue;
                int itemScore = score(item, useTags, gender, season);
                if (itemScore <= 0) continue;
                if ("all".equals(season) && "all".equals(item.season)) itemScore += 3;
                if (usedBrands.contains(item.brand)) itemScore -= 8;
                candidates.add(new ScoredItem(item, itemScore));
            }
            if (candidates.isEmpty()) continue;
            Collections.sort(candidates, new Comparator<ScoredItem>() {
                @Override public int compare(ScoredItem a, ScoredItem b) {
                    int byScore = Integer.compare(b.score, a.score);
                    if (byScore != 0) return byScore;
                    int byPrice = Integer.compare(a.item.price, b.item.price);
                    if (byPrice != 0) return byPrice;
                    return a.item.name.compareToIgnoreCase(b.item.name);
                }
            });
            int max = candidates.get(0).score;
            int nearCount = 0;
            while (nearCount < candidates.size() && nearCount < 8
                    && candidates.get(nearCount).score >= max - 8) nearCount++;
            int index = variation <= 0 ? 0 : Math.floorMod(variation, nearCount);
            return candidates.get(index).item;
        }
        return null;
    }

    private static String accessorySubtype(Item item) {
        if (!"X".equals(item.cat)) return item.cat;
        String name = item.name == null ? "" : item.name.toLowerCase(java.util.Locale.ROOT);
        if (containsAny(name, "sunglasses", "eyewear", "glasses", "spectacles", "очки")) return "Y";
        if (containsAny(name, "glove", "перчатк", "варежк")) return "P";
        if (containsAny(name, "scarf", "scarves", "шарф", "платок")) return "F";
        if (containsAny(name, "bow tie", "cummerbund", "галстук", "tie ")) return "K";
        if (containsAny(name, "belt", "ремень", "пояс")) return "R";
        if (containsAny(name, "bag", "tote", "wallet", "purse", "messenger", "backpack", "сумк", "рюкзак", "кошел")) return "G";
        if (containsAny(name, "brooch", "брош")) return "W";
        if (containsAny(name, "ring", "bracelet", "necklace", "earring", "jewelry", "jewellery", "cuff", "chain", "watch", "кольц", "браслет", "колье", "серьг", "цеп", "украш")) return "J";
        return "X";
    }

    private static boolean containsAny(String value, String... needles) {
        for (String needle : needles) if (value.contains(needle)) return true;
        return false;
    }

    private static Item chooseAnyAccessory(List<Item> catalog, Set<String> usedNames,
                                           List<String> tags, List<String> soft,
                                           String gender, String season, int cap,
                                           Set<String> excludedNames, Set<String> excludedTypes) {
        Item best = null;
        int bestScore = Integer.MIN_VALUE;
        List<String> allTags = new ArrayList<>(tags);
        allTags.addAll(soft);
        for (Item item : catalog) {
            if (!ACCESSORY_CODE_SET.contains(item.cat)) continue;
            if (excludedTypes != null && excludedTypes.contains(accessorySubtype(item))) continue;
            if (usedNames.contains(item.name)) continue;
            if (excludedNames != null && excludedNames.contains(item.name)) continue;
            if (!genderOk(item.gender, gender) || !seasonOk(item.season, season)) continue;
            if (cap >= 0 && item.price > cap) continue;
            int itemScore = score(item, allTags, gender, season);
            if (best == null || itemScore > bestScore
                    || (itemScore == bestScore && item.price < best.price)
                    || (itemScore == bestScore && item.price == best.price
                        && item.name.compareToIgnoreCase(best.name) < 0)) {
                best = item;
                bestScore = itemScore;
            }
        }
        return best;
    }

    private static void mark(Set<String> names, Set<String> brands, Item it) {
        names.add(it.name);
        brands.add(it.brand);
    }

    private static final class ScoredItem {
        final Item item;
        final int score;
        ScoredItem(Item item, int score) { this.item = item; this.score = score; }
    }

    /**
     * Выбор лучшей вещи по категории. При пересборке допускается вариант
     * с рейтингом максимум на 8 пунктов ниже лидера — это даёт разные, но
     * всё ещё близкие по стилю комплекты.
     */
    private static Item choose(List<Item> catalog, Set<String> usedNames, Set<String> usedBrands,
                               List<String> tags, List<String> soft, String cat,
                               String gender, String season, int cap, String tag,
                               boolean strict, boolean softMode, int variation,
                               Set<String> excludedNames) {
        List<String> useTags = new ArrayList<>(tags);
        if (softMode) useTags.addAll(soft);

        List<ScoredItem> candidates = new ArrayList<>();
        for (Item it : catalog) {
            if (!it.cat.equals(cat)) continue;
            if (usedNames.contains(it.name)) continue;
            if (excludedNames != null && excludedNames.contains(it.name)) continue;
            if (!genderOk(it.gender, gender)) continue;
            if (!seasonOk(it.season, season)) continue;
            if (cap >= 0 && it.price > cap) continue;

            int sc = score(it, useTags, gender, season);
            if (sc <= 0) continue;

            if (strict && GARMENT.contains(it.cat) && !hasTag(it.tags, tag)) {
                boolean ok = false;
                if (softMode) {
                    for (String s : soft) if (hasTag(it.tags, s)) { ok = true; break; }
                }
                if (!ok) continue;
            }
            if ("all".equals(season) && "all".equals(it.season)) sc += 3;
            if (usedBrands.contains(it.brand)) sc -= 8;
            candidates.add(new ScoredItem(it, sc));
        }

        Collections.sort(candidates, new Comparator<ScoredItem>() {
            @Override public int compare(ScoredItem a, ScoredItem b) {
                int byScore = Integer.compare(b.score, a.score);
                if (byScore != 0) return byScore;
                int byPrice = Integer.compare(a.item.price, b.item.price);
                if (byPrice != 0) return byPrice;
                return a.item.name.compareToIgnoreCase(b.item.name);
            }
        });

        // если в категории ничего не нашлось — пробуем ближайшие стили
        if (candidates.isEmpty() && strict) {
            return choose(catalog, usedNames, usedBrands, tags, soft, cat,
                    gender, season, cap, tag, false, true, variation, excludedNames);
        }
        if (candidates.isEmpty()) return null;

        int max = candidates.get(0).score;
        int nearCount = 0;
        while (nearCount < candidates.size() && nearCount < 8
                && candidates.get(nearCount).score >= max - 8) {
            nearCount++;
        }
        int index = variation <= 0 ? 0 : Math.floorMod(variation, nearCount);
        return candidates.get(index).item;
    }
}
