package com.stylesense.app;

/** Contract tests: only currently catalogued styles may be chosen from photo results. */
public final class StyleCatalogTest {
    private static final String[][] ALLOWED = {
            {"archive", "Archive Fashion"},
            {"indie", "Indie Sleaze"},
            {"casual", "Casual"},
            {"oldmoney", "Old Money"},
            {"vintage", "Vintage"},
            {"y2k", "Y2K"},
            {"streetwear", "Streetwear"},
    };

    private static void expect(String input, String expected) {
        String actual = StyleCatalog.canonicalId(input);
        if (!expected.equals(actual)) {
            throw new AssertionError("canonicalId(" + input + ") expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        for (String[] style : ALLOWED) {
            expect(style[0], style[0]);
            expect(style[1], style[0]);
            expect(style[1].toUpperCase(java.util.Locale.ROOT), style[0]);
            String tag = OutfitEngine.STYLE_TAGS.get(style[0]);
            if (!StyleCatalog.hasStyleTag(tag, style[0])
                    || !StyleCatalog.hasStyleTag("ar" + tag, style[0])) {
                throw new AssertionError("compact style tag wasn't matched: " + style[0]);
            }
        }
        if (!StyleCatalog.hasStyleTag("arom", "oldmoney")
                || StyleCatalog.hasStyleTag("arom", "streetwear")
                || !StyleCatalog.hasStyleTag("arin", "archive")
                || !StyleCatalog.hasStyleTag("arin", "indie")
                || StyleCatalog.hasStyleTag("arin", "streetwear")
                || StyleCatalog.hasStyleTag("ar", "grunge")) {
            throw new AssertionError("compact style tag match leaked to another/unsupported style");
        }
        if (!java.util.Arrays.equals(StyleCatalog.orderedIds(), new String[]{
                "archive", "indie", "casual", "oldmoney", "vintage", "y2k", "streetwear"})) {
            throw new AssertionError("catalog style filter order changed");
        }
        expect("Old money / Quiet luxury", "oldmoney");

        String[] retiredOrNonCanonical = {
                "Grunge", "Punk", "Goth", "Alt / Emo", "Preppy", "Smart casual",
                "Classic / Business", "Boho", "Coquette", "Balletcore", "Cottagecore",
                "Sport / Athleisure", "Avant-garde", "old", "streetwear-core",
                "Archivecore", "Y2K-inspired",
        };
        for (String style : retiredOrNonCanonical) expect(style, "");
        expect(null, "");
        expect("  ", "");

        System.out.println("StyleCatalogTest: 7 supported styles, compact tags, legacy alias, and "
                + retiredOrNonCanonical.length + " retired/partial labels passed");
    }
}
