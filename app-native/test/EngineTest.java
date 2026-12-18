import com.stylesense.app.OutfitEngine;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Проверка движка на реальном каталоге: размеры, состав, суммы. */
public class EngineTest {

    /** Разбор строки ["T","Название","Бренд",2200,"ca","u","all","поиск","pid","color",""] */
    static final Pattern ROW = Pattern.compile(
            "\\[\"([^\"]*)\",\"([^\"]*)\",\"([^\"]*)\",(\\d+),\"([^\"]*)\",\"([^\"]*)\",\"([^\"]*)\",\"[^\"]*\",\"([^\"]*)\",\"([^\"]*)\",\"[^\"]*\"\\]");

    static List<OutfitEngine.Item> parse(String json) {
        List<OutfitEngine.Item> out = new ArrayList<>();
        Matcher m = ROW.matcher(json);
        while (m.find()) {
            out.add(new OutfitEngine.Item(
                    m.group(1), m.group(2), m.group(3), Integer.parseInt(m.group(4)),
                    m.group(5), m.group(6), m.group(7), m.group(8), m.group(9)));
        }
        return out;
    }

    private static List<OutfitEngine.Item> headwearProbeCatalog(String topSeason, String coatSeason) {
        List<OutfitEngine.Item> out = new ArrayList<>();
        out.add(new OutfitEngine.Item("T", "Probe top", "Top brand", 1000, "ca", "u",
                topSeason, "probe-top", "black"));
        out.add(new OutfitEngine.Item("B", "Probe bottom", "Bottom brand", 1000, "ca", "u",
                "all", "probe-bottom", "black"));
        out.add(new OutfitEngine.Item("S", "Probe shoes", "Shoe brand", 1000, "ca", "u",
                "all", "probe-shoes", "black"));
        if (coatSeason != null) {
            out.add(new OutfitEngine.Item("O", "Probe coat", "Coat brand", 1000, "ca", "u",
                    coatSeason, "probe-coat", "black"));
        }
        out.add(new OutfitEngine.Item("G", "Probe bag", "Bag brand", 100, "ca", "u",
                "all", "probe-bag", "black"));
        out.add(new OutfitEngine.Item("H", "Probe hat", "Hat brand", 100, "ca", "u",
                "all", "probe-hat", "black"));
        return out;
    }

    private static boolean hasRole(OutfitEngine.Outfit outfit, String role) {
        return outfit.roles.contains(role);
    }

    private static boolean hasColdLayer(OutfitEngine.Outfit outfit) {
        for (OutfitEngine.Item item : outfit.items) {
            boolean layer = "O".equals(item.cat) || "T".equals(item.cat) || "D".equals(item.cat);
            boolean cold = "winter".equals(item.season) || "demi".equals(item.season);
            if (layer && cold) return true;
        }
        return false;
    }

    private static boolean hasStyleTag(String tags, String styleId) {
        String target = OutfitEngine.STYLE_TAGS.get(styleId);
        if (tags == null || target == null) return false;
        for (int i = 0; i + 1 < tags.length(); i += 2) {
            if (target.equals(tags.substring(i, i + 2))) return true;
        }
        return false;
    }

    private static boolean catalogHasStyle(List<OutfitEngine.Item> catalog, String styleId) {
        for (OutfitEngine.Item item : catalog) {
            if (hasStyleTag(item.tags, styleId)) return true;
        }
        return false;
    }

    private static boolean catalogHasCategory(List<OutfitEngine.Item> catalog, String styleId, String category) {
        for (OutfitEngine.Item item : catalog) {
            if (category.equals(item.cat) && hasStyleTag(item.tags, styleId)) return true;
        }
        return false;
    }

    private static boolean allItemsHaveStyle(OutfitEngine.Outfit outfit, String styleId) {
        for (OutfitEngine.Item item : outfit.items) {
            if (!hasStyleTag(item.tags, styleId)) return false;
        }
        return true;
    }

    private static boolean strictSourceIsolationProbe() {
        List<OutfitEngine.Item> probe = new ArrayList<>();
        probe.add(new OutfitEngine.Item("T", "Rick Owens Archive Leather Jacket", "Rick Owens",
                1000, "ar", "u", "all", "source-top", "black"));
        probe.add(new OutfitEngine.Item("T", "Indie Sleaze Neighbor Jacket", "Other",
                900, "in", "u", "all", "neighbor-top", "black"));
        probe.add(new OutfitEngine.Item("B", "Indie Sleaze Neighbor Trousers", "Other",
                900, "in", "u", "all", "neighbor-bottom", "black"));
        probe.add(new OutfitEngine.Item("S", "Indie Sleaze Neighbor Boots", "Other",
                900, "in", "u", "all", "neighbor-shoes", "black"));
        probe.add(new OutfitEngine.Item("G", "Indie Sleaze Neighbor Bag", "Other",
                50, "in", "u", "all", "neighbor-bag", "black"));

        OutfitEngine.Outfit archive = OutfitEngine.build("archive", "any", "all", 0, probe);
        if (archive.items.size() != 1 || !"source-top".equals(archive.items.get(0).pid)
                || !allItemsHaveStyle(archive, "archive")) return false;
        List<OutfitEngine.Item> neighborOnly = new ArrayList<>();
        for (OutfitEngine.Item item : probe) if ("in".equals(item.tags)) neighborOnly.add(item);
        OutfitEngine.Outfit empty = OutfitEngine.build("archive", "any", "all", 0, neighborOnly);
        return empty.items.isEmpty();
    }

    public static void main(String[] a) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(a[0])), StandardCharsets.UTF_8);
        List<OutfitEngine.Item> items = parse(json);
        System.out.println("catalog parsed: " + items.size());
        if (items.size() != 1548) {
            System.out.println("RESULT: FAIL (size; expected the 1548-item catalog)");
            System.exit(1);
        }
        int vintageCount = 0;
        int vintageOnlyCount = 0;
        int archiveVintageMergeCount = 0;
        int vintageFootwearCount = 0;
        int oldMoneyCount = 0;
        int oldMoneyOnlyCount = 0;
        int casualCount = 0;
        int casualOnlyCount = 0;
        int y2kCount = 0;
        int y2kOnlyCount = 0;
        for (OutfitEngine.Item item : items) {
            if ("C".equals(item.cat)) {
                System.out.println("RESULT: FAIL (removed socks category C is still present)");
                System.exit(1);
            }
            if (hasStyleTag(item.tags, "vintage")) {
                vintageCount++;
                if ("S".equals(item.cat)) vintageFootwearCount++;
                if ("vi".equals(item.tags)) vintageOnlyCount++;
                else if ("arvi".equals(item.tags) && "fc578709fe29".equals(item.pid)) archiveVintageMergeCount++;
                else {
                    System.out.println("RESULT: FAIL (Vintage tag is not source-isolated or exact-duplicate merge is unexpected)");
                    System.exit(1);
                }
            }
            if (hasStyleTag(item.tags, "oldmoney")) {
                oldMoneyCount++;
                if ("om".equals(item.tags)) oldMoneyOnlyCount++;
                else {
                    System.out.println("RESULT: FAIL (Old Money tag leaked across style archives)");
                    System.exit(1);
                }
            }
            if (hasStyleTag(item.tags, "casual")) {
                casualCount++;
                if ("ca".equals(item.tags)) casualOnlyCount++;
                else {
                    System.out.println("RESULT: FAIL (Casual tag leaked across style archives)");
                    System.exit(1);
                }
            }
            if (hasStyleTag(item.tags, "y2k")) {
                y2kCount++;
                if ("y2".equals(item.tags)) y2kOnlyCount++;
                else {
                    System.out.println("RESULT: FAIL (Y2K tag leaked across style archives)");
                    System.exit(1);
                }
            }
        }
        if (vintageCount != 230 || vintageOnlyCount != 229 || archiveVintageMergeCount != 1) {
            System.out.println("RESULT: FAIL (Vintage membership counts: " + vintageCount + "/" + vintageOnlyCount + "/" + archiveVintageMergeCount + ")");
            System.exit(1);
        }
        if (vintageFootwearCount != 41) {
            System.out.println("RESULT: FAIL (expected 41 source-backed Vintage shoes, found " + vintageFootwearCount + ")");
            System.exit(1);
        }
        System.out.println("Vintage membership: 230 cards, including 41 source-backed shoes");
        if (oldMoneyCount != 157 || oldMoneyOnlyCount != 157) {
            System.out.println("RESULT: FAIL (Old Money source-only membership counts: " + oldMoneyCount + "/" + oldMoneyOnlyCount + ")");
            System.exit(1);
        }
        System.out.println("Old Money membership: 157 cards, all tagged only om");
        if (casualCount != 238 || casualOnlyCount != 238) {
            System.out.println("RESULT: FAIL (Casual source-only membership counts: " + casualCount + "/" + casualOnlyCount + ")");
            System.exit(1);
        }
        System.out.println("Casual membership: 238 cards, all tagged only ca");
        if (y2kCount != 243 || y2kOnlyCount != 243) {
            System.out.println("RESULT: FAIL (Y2K source-only membership counts: " + y2kCount + "/" + y2kOnlyCount + ")");
            System.exit(1);
        }
        System.out.println("Y2K membership: 243 cards, all tagged only y2");
        String[] accessoryCodes = {"G", "Y", "J", "R", "F", "K", "P", "W", "X"};
        boolean mappingOk = !OutfitEngine.CAT_NAME.containsKey("C")
                && "Головной убор".equals(OutfitEngine.CAT_NAME.get("H"))
                && "H".equals(OutfitEngine.filterCategoryCode("H"));
        for (String code : accessoryCodes) {
            mappingOk &= "Аксессуары".equals(OutfitEngine.CAT_NAME.get(code))
                    && "X".equals(OutfitEngine.filterCategoryCode(code));
        }
        if (!mappingOk) {
            System.out.println("RESULT: FAIL (category mapping)");
            System.exit(1);
        }
        boolean seasonRulesOk = OutfitEngine.isSeasonEligible("all", "winter")
                && OutfitEngine.isSeasonEligible("winter", "all")
                && OutfitEngine.isSeasonEligible("summer", "summer")
                && !OutfitEngine.isSeasonEligible("summer", "winter")
                && !OutfitEngine.isSeasonEligible("summer", "all");
        if (!seasonRulesOk) {
            System.out.println("RESULT: FAIL (summer-only items must not enter winter or round-year outfits)");
            System.exit(1);
        }
        System.out.println("season policy: summer-only items excluded from winter/round-year outfits");
        String[][] contractStyles = {
                {"archive", "ar"}, {"indie", "in"}, {"casual", "ca"},
                {"oldmoney", "om"}, {"vintage", "vi"}, {"y2k", "y2"}, {"streetwear", "st"},
        };
        Map<String, String> expectedStyles = new HashMap<>();
        for (String[] style : contractStyles) expectedStyles.put(style[0], style[1]);
        if (!expectedStyles.equals(OutfitEngine.STYLE_TAGS)) {
            System.out.println("RESULT: FAIL (seven-style map)");
            System.exit(1);
        }
        OutfitEngine.Outfit retiredStyle = OutfitEngine.build("goth", "any", "all", 0, items);
        if (!retiredStyle.items.isEmpty()) {
            System.out.println("RESULT: FAIL (retired style silently accepted)");
            System.exit(1);
        }
        if (!strictSourceIsolationProbe()) {
            System.out.println("RESULT: FAIL (outfit crossed the source-archive boundary)");
            System.exit(1);
        }
        System.out.println("strict source-archive probe: neighbor-only slots remain empty");

        OutfitEngine.Outfit coldLayerProbe = OutfitEngine.build("casual", "any", "all", 0,
                headwearProbeCatalog("winter", "winter"));
        OutfitEngine.Outfit warmLayerProbe = OutfitEngine.build("casual", "any", "all", 0,
                headwearProbeCatalog("all", "all"));
        boolean coldLayerHeadwearOk = hasColdLayer(coldLayerProbe)
                && hasRole(coldLayerProbe, "Головной убор")
                && !hasRole(warmLayerProbe, "Головной убор");
        System.out.println("season-all headwear probe: cold layer adds H, warm layer stays without H "
                + (coldLayerHeadwearOk ? "ok" : "BAD"));
        if (!coldLayerHeadwearOk) {
            System.out.println("RESULT: FAIL (season-all headwear)");
            System.exit(1);
        }

        String[][] cases = {
                {"archive", "any", "all", "0"},
                {"indie", "f", "summer", "30000"},
                {"casual", "any", "all", "0"},
                {"oldmoney", "m", "all", "60000"},
                {"vintage", "f", "summer", "0"},
                {"y2k", "f", "all", "30000"},
                {"streetwear", "m", "winter", "0"},
        };

        int ok = 0;
        for (String[] c : cases) {
            int budget = Integer.parseInt(c[3]);
            OutfitEngine.Outfit o = OutfitEngine.build(c[0], c[1], c[2], budget, items);
            StringBuilder ids = new StringBuilder();
            int accessoryCount = 0;
            boolean categoryLabelsOk = true;
            for (int i = 0; i < o.items.size(); i++) {
                OutfitEngine.Item it = o.items.get(i);
                ids.append(it.cat);
                if ("Аксессуары".equals(o.roles.get(i))) {
                    accessoryCount++;
                    if (!"Аксессуары".equals(it.catName()) || "H".equals(it.cat)) categoryLabelsOk = false;
                }
                if ("Головной убор".equals(o.roles.get(i))
                        && (!"H".equals(it.cat) || !"Головной убор".equals(it.catName()))) categoryLabelsOk = false;
            }
            boolean within = budget == 0 || o.budgetTooLow || o.total() <= budget;
            boolean sourceStyleExists = catalogHasStyle(items, c[0]);
            boolean strictTagsOk = allItemsHaveStyle(o, c[0]);
            boolean nonEmpty = o.items.size() >= 3;
            boolean accessoriesOk = accessoryCount >= 1 && accessoryCount <= 3;
            boolean good = sourceStyleExists
                    ? within && nonEmpty && accessoriesOk && categoryLabelsOk && strictTagsOk && !o.adapted
                    : o.items.isEmpty() && !o.adapted;
            if (good) ok++;
            System.out.println(String.format("%-12s %-4s %-7s %7d -> %d items (%d accessories), %8d RUB %s [%s]",
                    c[0], c[1], c[2], budget, o.items.size(), accessoryCount, o.total(),
                    good ? "ok" : "BAD", ids));
        }
        OutfitEngine.Outfit lowBudget = OutfitEngine.build("archive", "f", "summer", 15000, items);
        int lowBudgetAccessories = 0;
        for (String role : lowBudget.roles) if ("Аксессуары".equals(role)) lowBudgetAccessories++;
        boolean lowBudgetOk = lowBudget.budgetTooLow
                && lowBudget.minimumCost > 15000
                && lowBudgetAccessories >= 1 && lowBudgetAccessories <= 3
                && allItemsHaveStyle(lowBudget, "archive") && !lowBudget.adapted;
        System.out.println(String.format("archive budget stress: %d RUB -> %d RUB, minimum %d RUB, %d accessories, tooLow=%s %s",
                15000, lowBudget.total(), lowBudget.minimumCost, lowBudgetAccessories,
                lowBudget.budgetTooLow, lowBudgetOk ? "ok" : "BAD"));
        if (!catalogHasCategory(items, "vintage", "S")) {
            System.out.println("RESULT: FAIL (Vintage shoes are absent from the source-only category catalog)");
            System.exit(1);
        }
        System.out.println("Vintage source coverage: 41 shoes; selection remains source-isolated.");
        String[] matrixStyles = {"archive", "indie", "casual", "oldmoney", "vintage", "y2k", "streetwear"};
        String[] genders = {"any", "m", "f"};
        String[] seasons = {"all", "summer", "winter", "demi"};
        int[] budgets = {0, 10000, 15000, 20000, 30000, 50000, 60000};
        int matrixCases = 0;
        int tooLowCases = 0;
        int matrixErrors = 0;
        for (String style : matrixStyles) for (String gender : genders)
                for (String season : seasons) for (int budget : budgets) {
            OutfitEngine.Outfit outfit = OutfitEngine.build(style, gender, season, budget, items);
            int accessoryCount = 0;
            boolean labelsOk = true;
            for (int i = 0; i < outfit.items.size(); i++) {
                OutfitEngine.Item item = outfit.items.get(i);
                String role = outfit.roles.get(i);
                if ("Аксессуары".equals(role)) {
                    accessoryCount++;
                    if (!"Аксессуары".equals(item.catName()) || "H".equals(item.cat)) labelsOk = false;
                }
                if ("Головной убор".equals(role)
                        && (!"H".equals(item.cat) || !"Головной убор".equals(item.catName()))) labelsOk = false;
            }
            boolean feminineRequest = "any".equals(gender) || "f".equals(gender);
            boolean coldRequest = "winter".equals(season) || "demi".equals(season);
            boolean completeBaseCoverage = catalogHasCategory(items, style, "S")
                    && ((catalogHasCategory(items, style, "T") && catalogHasCategory(items, style, "B"))
                        || (feminineRequest && catalogHasCategory(items, style, "D")))
                    && (!coldRequest || catalogHasCategory(items, style, "O"));
            boolean tooLowConsistent = budget <= 0 || !outfit.budgetTooLow
                    || outfit.minimumCost > budget || !completeBaseCoverage;
            boolean budgetOk = budget <= 0 || outfit.budgetTooLow || outfit.total() <= budget;
            boolean sourceStyleExists = catalogHasStyle(items, style);
            boolean strictTagsOk = allItemsHaveStyle(outfit, style) && !outfit.adapted;
            boolean good = sourceStyleExists
                    ? accessoryCount >= 1 && accessoryCount <= 3 && labelsOk
                        && outfit.items.size() >= 3 && tooLowConsistent && budgetOk && strictTagsOk
                    : outfit.items.isEmpty() && strictTagsOk;
            if (!good) {
                matrixErrors++;
                System.out.println("MATRIX FAIL: " + style + " / " + gender + " / " + season + " / " + budget
                        + " => items=" + outfit.items.size() + ", accessories=" + accessoryCount
                        + ", tooLow=" + outfit.budgetTooLow + ", minimum=" + outfit.minimumCost
                        + ", total=" + outfit.total() + ", labels=" + labelsOk + ", strict=" + strictTagsOk);
            }
            if (outfit.budgetTooLow) tooLowCases++;
            matrixCases++;
        }

        java.util.Set<String> previousNames = new java.util.HashSet<>();
        OutfitEngine.Outfit original = OutfitEngine.build("archive", "any", "all", 150000, items);
        for (OutfitEngine.Item item : original.items) previousNames.add(item.name);
        OutfitEngine.Outfit rebuilt = OutfitEngine.build("archive", "any", "all", 150000,
                items, 2, previousNames);
        int rebuiltAccessories = 0;
        for (String role : rebuilt.roles) if ("Аксессуары".equals(role)) rebuiltAccessories++;
        boolean rebuildOk = (rebuilt.budgetTooLow || rebuilt.total() <= 150000)
                && rebuiltAccessories >= 1 && rebuiltAccessories <= 3
                && allItemsHaveStyle(rebuilt, "archive") && !rebuilt.adapted;

        System.out.println("MATRIX: " + matrixCases + " combinations, " + tooLowCases
                + " explicitly flagged too-low, " + matrixErrors + " failures");
        System.out.println("REBUILD: " + (rebuildOk ? "budget/accessory checks passed" : "FAILED"));
        System.out.println("RESULT: " + ok + "/" + cases.length + " наборов собраны корректно");
        if (ok < cases.length || !lowBudgetOk || matrixErrors > 0 || !rebuildOk) System.exit(1);
    }
}
