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
        CAT_NAME.put("G", "Сумка");
        CAT_NAME.put("H", "Головной убор");
        CAT_NAME.put("Y", "Очки");
        CAT_NAME.put("J", "Украшения");
        CAT_NAME.put("R", "Ремень");
        CAT_NAME.put("F", "Шарф");
        CAT_NAME.put("K", "Галстук");
        CAT_NAME.put("C", "Носки");
        CAT_NAME.put("P", "Перчатки");
        CAT_NAME.put("X", "Аксессуар");
        CAT_NAME.put("W", "Брошь");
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

    private OutfitEngine() {}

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
        Outfit res = new Outfit();
        String tag = STYLE_TAGS.get(styleId);
        if (tag == null) tag = "ca";

        List<String> tags = new ArrayList<>();
        tags.add(tag);

        List<String> soft = new ArrayList<>();
        String nbh = NEIGHBOURS.get(tag);
        if (nbh != null) {
            for (int i = 0; i + 2 <= nbh.length(); i += 2) {
                String t = nbh.substring(i, i + 2);
                if (!t.equals(tag)) soft.add(t);
            }
        }

        Set<String> usedNames = new HashSet<>();
        Set<String> usedBrands = new HashSet<>();

        int remaining = budget; // 0 = без лимита

        // ---- 1. база ------------------------------------------------------
        int baseShare = budget > 0 ? (int) (budget * 0.72) : 0;   // верх+низ+обувь
        int coatShare = budget > 0 ? (int) (budget * 0.18) : 0;   // верхняя одежда
        int accShare  = budget > 0 ? (int) (budget * 0.10) : 0;   // аксессуары

        Item top = choose(catalog, usedNames, usedBrands, tags, soft, "T",
                gender, season, baseShare > 0 ? baseShare : 0, tag, true, false,
                variation, excludedNames);
        if (top != null) { res.items.add(top); res.roles.add("Верх"); mark(usedNames, usedBrands, top); }

        Item bottom = choose(catalog, usedNames, usedBrands, tags, soft, "B",
                gender, season, baseShare > 0 ? baseShare / 2 : 0, tag, true, false,
                variation, excludedNames);
        Item dress = choose(catalog, usedNames, usedBrands, tags, soft, "D",
                gender, season, baseShare > 0 ? baseShare / 2 : 0, tag, true, false,
                variation, excludedNames);

        // предпочитаем низ; платье — если оно точнее по стилю
        if (bottom != null) {
            res.items.add(bottom); res.roles.add("Низ"); mark(usedNames, usedBrands, bottom);
        } else if (dress != null) {
            res.items.add(dress); res.roles.add("Платье"); mark(usedNames, usedBrands, dress);
        }

        Item shoes = choose(catalog, usedNames, usedBrands, tags, soft, "S",
                gender, season, baseShare > 0 ? baseShare / 3 : 0, tag, true, false,
                variation, excludedNames);
        if (shoes != null) { res.items.add(shoes); res.roles.add("Обувь"); mark(usedNames, usedBrands, shoes); }

        // ---- 2. верхняя одежда (зимой/демисезоном важнее) ----------------
        boolean needCoat = "winter".equals(season) || "demi".equals(season) || "all".equals(season);
        if (needCoat) {
            Item coat = choose(catalog, usedNames, usedBrands, tags, soft, "O",
                    gender, season, coatShare, tag, false, false, variation, excludedNames);
            if (coat != null) { res.items.add(coat); res.roles.add("Верхняя одежда"); mark(usedNames, usedBrands, coat); }
        }

        // ---- 3. сумка -----------------------------------------------------
        Item bag = choose(catalog, usedNames, usedBrands, tags, soft, "G",
                gender, season, accShare / 2, tag, false, false, variation, excludedNames);
        if (bag != null) { res.items.add(bag); res.roles.add("Сумка"); mark(usedNames, usedBrands, bag); }

        // ---- 4. аксессуары: до трёх, по остатку ---------------------------
        int accLeft = accShare > 0 ? accShare / 2 : 0;
        String[] accCats = {"J", "Y", "H", "R", "W", "C", "F", "K"};
        int accCount = 0;
        for (String c : accCats) {
            if (accCount >= 3) break;
            Item acc = choose(catalog, usedNames, usedBrands, tags, soft, c,
                    gender, season, accLeft, tag, false, false, variation, excludedNames);
            if (acc != null) {
                res.items.add(acc);
                res.roles.add(CAT_NAME.containsKey(acc.cat) ? CAT_NAME.get(acc.cat) : "Аксессуар");
                mark(usedNames, usedBrands, acc);
                accCount++;
            }
        }

        // ---- 5. если бюджет задан, но сумма вышла за него — ужимаем --------
        if (budget > 0) {
            int guard = 0;
            while (res.total() > budget && res.items.size() > 3 && guard++ < 12) {
                // убираем самый дорогой необязательный элемент (аксессуары и сумку)
                int worst = -1;
                for (int i = res.items.size() - 1; i >= 3; i--) {
                    if (worst == -1 || res.items.get(i).price > res.items.get(worst).price) worst = i;
                }
                if (worst == -1) break;
                res.items.remove(worst);
                res.roles.remove(worst);
            }
        }

        return res;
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
            if (cap > 0 && it.price > cap) continue;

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
