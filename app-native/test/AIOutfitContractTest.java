package com.stylesense.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Offline checks for source-tag allowlisting and validation of AI-selected native catalog IDs. */
public final class AIOutfitContractTest {
    private static OutfitEngine.Item item(String cat, String name, String tags,
                                          String gender, String season) {
        return new OutfitEngine.Item(cat, name, "Probe", 1000, tags, gender, season,
                "probe-" + name.replace(' ', '-'), "black");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Set<String> ids(List<AIOutfitContract.Candidate> candidates) {
        Set<String> result = new HashSet<>();
        for (AIOutfitContract.Candidate candidate : candidates) result.add(candidate.id);
        return result;
    }

    private static void rejected(List<String> selected, List<AIOutfitContract.Candidate> candidates,
                                 String style, String gender, String season, String expectedError) {
        AIOutfitContract.Validation validation = AIOutfitContract.validateIds(
                selected, candidates, style, gender, season, "");
        check(!validation.ok, "Expected validation failure: " + expectedError);
        check(expectedError.equals(validation.error),
                "Expected " + expectedError + ", got " + validation.error);
    }

    public static void main(String[] args) {
        List<OutfitEngine.Item> catalog = new ArrayList<>();
        catalog.add(item("T", "Archive top", "ar", "u", "all"));       // 0
        catalog.add(item("B", "Archive bottom", "ar", "u", "all"));   // 1
        catalog.add(item("S", "Archive shoes", "ar", "u", "all"));    // 2
        catalog.add(item("G", "Archive bag", "ar", "u", "all"));      // 3
        catalog.add(item("O", "Archive coat", "ar", "u", "all"));    // 4
        catalog.add(item("H", "Archive hat", "ar", "u", "all"));     // 5
        catalog.add(item("T", "Estimate-only top", "in", "u", "all")); // 6
        catalog.add(item("T", "Non-pair tag top", "xar", "u", "all")); // 7
        catalog.add(item("T", "Wrong-gender top", "ar", "m", "all")); // 8
        catalog.add(item("T", "Summer top", "ar", "u", "summer"));   // 9
        catalog.add(item("Q", "Unsupported swimsuit", "ar", "u", "all")); // 10
        catalog.add(item("D", "Archive dress", "ar", "f", "all"));   // 11
        catalog.add(item("T", "Indie neighbor", "in", "u", "all")); // 12

        List<AIOutfitContract.Candidate> archive = AIOutfitContract.filterEligible(
                catalog, "archive", "any", "all", "", null);
        check(ids(archive).equals(new HashSet<>(Arrays.asList("0", "1", "2", "3", "4", "5", "8", "11"))),
                "Archive allowlist must use exact source tags, category, gender, and season rules: " + ids(archive));
        check(!ids(archive).contains("9"), "Summer-only items must be excluded from round-year AI candidates");
        check(!ids(archive).contains("6"), "A neighboring style tag must not grant archive membership");
        check(!ids(archive).contains("7"), "A tag substring must not grant archive membership");
        check(!ids(archive).contains("10"), "Unsupported catalog categories must not be sent");
        check(!ids(archive).contains("12"), "An Indie-only item must not enter Archive candidates");

        List<AIOutfitContract.Candidate> indie = AIOutfitContract.filterEligible(
                catalog, "indie", "any", "all", "", null);
        check(ids(indie).contains("6") && ids(indie).contains("12"),
                "Exact Indie source tags must remain eligible, including exact cross-style archive tags only when present");
        check(!ids(indie).contains("0"), "Archive-only item must not enter Indie candidates");

        List<AIOutfitContract.Candidate> female = AIOutfitContract.filterEligible(
                catalog, "archive", "f", "all", "", null);
        check(!ids(female).contains("8"), "Gender filter must be applied before sending candidates");
        List<AIOutfitContract.Candidate> summer = AIOutfitContract.filterEligible(
                catalog, "archive", "any", "summer", "", null);
        check(ids(summer).contains("9"), "Summer-only items must remain eligible for summer");
        check(!ids(summer).contains("5"), "Headwear must be filtered out for summer");
        check(ids(summer).contains("4"), "Archive allows its source-tagged outerwear in warm seasons");
        List<OutfitEngine.Item> casualCoats = Arrays.asList(
                item("O", "Casual coat", "ca", "u", "summer"));
        check(AIOutfitContract.filterEligible(casualCoats, "casual", "any", "summer", "", null).isEmpty(),
                "Non-outerwear styles must not admit coats in summer");

        check(AIOutfitContract.canBuild(archive, "any"), "Valid source-tagged catalog should support an outfit");
        AIOutfitContract.Validation valid = AIOutfitContract.validateIds(
                Arrays.asList("0", "1", "2", "3", "4"), archive,
                "archive", "any", "all", "");
        check(valid.ok && valid.items.size() == 5, "Complete AI selection should validate");
        rejected(Arrays.asList("0", "1", "2", "3"), archive,
                "archive", "any", "all", "missing_outerwear");
        rejected(Arrays.asList("0", "1", "2", "3", "4", "0"), archive,
                "archive", "any", "all", "unknown_or_duplicate_item");
        rejected(Arrays.asList("0", "1", "2", "3", "999"), archive,
                "archive", "any", "all", "unknown_or_duplicate_item");

        List<AIOutfitContract.Candidate> replacementCandidates = AIOutfitContract.filterEligible(
                catalog, "archive", "any", "all", "X", null);
        AIOutfitContract.Validation replacement = AIOutfitContract.validateIds(
                Arrays.asList("3"), replacementCandidates, "archive", "any", "all", "X");
        check(replacement.ok && replacement.items.get(0).item.cat.equals("G"),
                "Accessory replacement must validate only against eligible X-group candidates");
        check(AIOutfitContract.filterEligible(catalog, "archive", "any", "all", "", new HashSet<>(Arrays.asList("0")))
                        .stream().noneMatch(candidate -> "0".equals(candidate.id)),
                "Excluded IDs must be removed from the AI candidate list");

        System.out.println("AIOutfitContractTest: exact source tags, filters, allowlist validation, replacements, and exclusions passed");
    }
}
