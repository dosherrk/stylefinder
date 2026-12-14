package com.stylesense.app;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Bottom-sheet фильтров каталога с фасетными счётчиками по текущему поиску. */
final class CatalogFilterSheet {

    interface Listener {
        void onApply(String query, String category, String style, String season, String gender);
    }

    private final MainActivity a;
    private final List<OutfitEngine.Item> items;
    private String query;
    private final Listener listener;
    private final FrameLayout overlay;
    private final LinearLayout sheet;
    private final EditText searchInput;
    private final LinearLayout categoriesBox;
    private final LinearLayout stylesBox;
    private final LinearLayout seasonsBox;
    private final LinearLayout gendersBox;
    private final TextView summary;
    private final TextView applyButton;
    private final Set<String> categories = new LinkedHashSet<>();

    private String category;
    private String style;
    private String season;
    private String gender;

    static void show(MainActivity a, List<OutfitEngine.Item> items, String query,
                     String category, String style, String season, String gender, Listener listener) {
        new CatalogFilterSheet(a, items, query, category, style, season, gender, listener).show();
    }

    private CatalogFilterSheet(MainActivity a, List<OutfitEngine.Item> items, String query,
                               String category, String style, String season, String gender, Listener listener) {
        this.a = a;
        this.items = items == null ? new ArrayList<>() : items;
        this.query = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        this.category = category == null || "all".equals(category)
                ? "all" : OutfitEngine.filterCategoryCode(category);
        this.style = style == null || "all".equals(style) || !StyleCatalog.isAllowedId(style)
                ? "all" : style;
        this.season = season == null ? "all" : season;
        this.gender = gender == null ? "any" : gender;
        this.listener = listener;
        for (OutfitEngine.Item item : this.items) categories.add(OutfitEngine.filterCategoryCode(item.cat));

        overlay = new FrameLayout(a);
        overlay.setBackgroundColor(MainActivity.DIM);
        overlay.setClickable(true);
        overlay.setFocusableInTouchMode(true);
        overlay.setOnClickListener(v -> a.dismissModalOverlay(overlay));

        sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(24)));
        sheet.setPadding(a.dp(18), a.dp(17), a.dp(18), a.dp(14));
        sheet.setOnClickListener(v -> {});

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.label("Фильтры", 22, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = a.label("×", 24, MainActivity.MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(99)));
        header.addView(close, new LinearLayout.LayoutParams(a.dp(38), a.dp(38)));
        close.setOnClickListener(v -> a.dismissModalOverlay(overlay));
        a.addPressEffect(close);
        sheet.addView(header);

        searchInput = new EditText(a);
        searchInput.setHint(a.t("Поиск по названию или бренду"));
        searchInput.setHintTextColor(MainActivity.MUTED2);
        searchInput.setTextColor(MainActivity.INK);
        searchInput.setTextSize(14);
        searchInput.setSingleLine(true);
        searchInput.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        searchInput.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(15)));
        searchInput.setPadding(a.dp(13), a.dp(10), a.dp(13), a.dp(10));
        searchInput.setText(query);
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.topMargin = a.dp(10);
        sheet.addView(searchInput, searchLp);

        summary = a.label("", 11.5f, MainActivity.MUTED);
        summary.setSingleLine(true);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams summaryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryLp.topMargin = a.dp(8);
        sheet.addView(summary, summaryLp);

        ScrollView optionsScroll = new ScrollView(a);
        optionsScroll.setVerticalScrollBarEnabled(false);
        optionsScroll.setFillViewport(false);
        LinearLayout options = new LinearLayout(a);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(0, 0, 0, a.dp(6));
        optionsScroll.addView(options, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams optionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        optionsLp.topMargin = a.dp(8);
        sheet.addView(optionsScroll, optionsLp);

        options.addView(sectionTitle("Категория"));
        categoriesBox = new LinearLayout(a);
        categoriesBox.setOrientation(LinearLayout.VERTICAL);
        options.addView(categoriesBox, matchWrap());

        options.addView(sectionTitle("Стиль"));
        stylesBox = new LinearLayout(a);
        stylesBox.setOrientation(LinearLayout.VERTICAL);
        options.addView(stylesBox, matchWrap());

        options.addView(sectionTitle("Сезон"));
        seasonsBox = new LinearLayout(a);
        seasonsBox.setOrientation(LinearLayout.VERTICAL);
        options.addView(seasonsBox, matchWrap());

        options.addView(sectionTitle("Кому"));
        gendersBox = new LinearLayout(a);
        gendersBox.setOrientation(LinearLayout.VERTICAL);
        options.addView(gendersBox, matchWrap());

        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerLp.topMargin = a.dp(10);
        sheet.addView(footer, footerLp);

        TextView reset = a.label("Сбросить", 11.5f, MainActivity.MUTED);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(a.dp(12), a.dp(13), a.dp(12), a.dp(13));
        reset.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(99)));
        footer.addView(reset, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        reset.setOnClickListener(v -> {
            this.category = "all";
            this.style = "all";
            this.season = "all";
            this.gender = "any";
            if (searchInput.length() > 0) searchInput.setText("");
            else renderOptions();
        });
        a.addPressEffect(reset);

        applyButton = actionButton("Показать", true);
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        applyLp.leftMargin = a.dp(9);
        footer.addView(applyButton, applyLp);
        applyButton.setOnClickListener(v -> {
            if (listener != null) listener.onApply(
                    this.query, this.category, this.style, this.season, this.gender);
            a.dismissModalOverlay(overlay);
        });

        searchInput.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                CatalogFilterSheet.this.query = s.toString().trim().toLowerCase(Locale.ROOT);
                renderOptions();
            }
            public void afterTextChanged(android.text.Editable s) {}
        });

        renderOptions();
    }

    private void show() {
        ViewGroup host = (ViewGroup) a.getWindow().getDecorView().findViewById(android.R.id.content);
        if (host == null) return;
        int height = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.82f);
        height = Math.min(height, a.dp(720));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM);
        params.setMargins(a.dp(9), 0, a.dp(9), a.dp(5));
        overlay.addView(sheet, params);
        overlay.setAlpha(0f);
        sheet.setTranslationY(a.dp(26));
        host.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        a.registerModalOverlay(overlay);
        overlay.requestFocus();
        overlay.animate().alpha(1f).setDuration(190).start();
        sheet.animate().translationY(0f).setDuration(270)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
    }

    private void renderOptions() {
        renderCategories();
        renderStyles();
        renderSeasons();
        renderGenders();
        updateSummary();
    }

    private void renderCategories() {
        categoriesBox.removeAllViews();
        Map<String, Integer> counts = categoryCounts();
        addCategoryRow("all", "Все категории", counts.get("all"), categoriesBox);
        for (String code : categories) {
            String name = OutfitEngine.CAT_NAME.get(code);
            if (name == null) name = code;
            Integer count = counts.get(code);
            addCategoryRow(code, name, count == null ? 0 : count, categoriesBox);
        }
    }

    private void renderStyles() {
        stylesBox.removeAllViews();
        Map<String, Integer> counts = styleCounts();
        addStyleRow("all", "Все стили", counts.get("all"), stylesBox);
        for (String styleId : StyleCatalog.orderedIds()) {
            Integer count = counts.get(styleId);
            addStyleRow(styleId, StyleCatalog.canonicalName(styleId), count, stylesBox);
        }
    }

    private void addCategoryRow(String code, String name, Integer countValue, LinearLayout parent) {
        addFilterRow(name, countValue, parent, code.equals(category), v -> {
            category = code;
            renderOptions();
        });
    }

    private void addStyleRow(String styleId, String name, Integer countValue, LinearLayout parent) {
        addFilterRow(name, countValue, parent, styleId.equals(style), v -> {
            style = styleId;
            renderOptions();
        });
    }

    private void addFilterRow(String name, Integer countValue, LinearLayout parent,
                              boolean selected, View.OnClickListener listener) {
        int count = countValue == null ? 0 : countValue;
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(13), a.dp(10), a.dp(13), a.dp(10));
        row.setBackground(selected
                ? a.rounded(MainActivity.ACCENT, a.dp(14))
                : a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(14)));

        TextView label = a.label(a.t(name), 12.5f,
                selected ? MainActivity.ACCENT_INK : MainActivity.INK);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String countText = (selected ? "✓  " : "") + count;
        TextView quantity = a.label(countText, 11.5f,
                selected ? MainActivity.ACCENT_INK : MainActivity.MUTED);
        quantity.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(quantity);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = a.dp(5);
        parent.addView(row, lp);
        row.setClickable(true);
        row.setOnClickListener(listener);
        a.addPressEffect(row);
    }

    private Map<String, Integer> categoryCounts() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("all", 0);
        for (String code : categories) counts.put(code, 0);
        for (OutfitEngine.Item item : items) {
            if (!matchesSearchAndOtherFilters(item)) continue;
            counts.put("all", counts.get("all") + 1);
            String code = OutfitEngine.filterCategoryCode(item.cat);
            Integer current = counts.get(code);
            counts.put(code, current == null ? 1 : current + 1);
        }
        return counts;
    }

    private Map<String, Integer> styleCounts() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("all", 0);
        for (String styleId : StyleCatalog.orderedIds()) counts.put(styleId, 0);
        for (OutfitEngine.Item item : items) {
            if (!matchesSearchAndBaseFilters(item)) continue;
            if (!"all".equals(category)
                    && !category.equals(OutfitEngine.filterCategoryCode(item.cat))) continue;
            counts.put("all", counts.get("all") + 1);
            for (String styleId : StyleCatalog.orderedIds()) {
                if (StyleCatalog.hasStyleTag(item.tags, styleId)) {
                    counts.put(styleId, counts.get(styleId) + 1);
                }
            }
        }
        return counts;
    }

    private void renderSeasons() {
        seasonsBox.removeAllViews();
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[][] values = {
                {"all", "Любой"}, {"summer", "Лето"}, {"winter", "Зима"}, {"demi", "Демисезон"}
        };
        for (String[] value : values) {
            TextView chip = chip(value[1], value[0].equals(season));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = a.dp(7);
            row.addView(chip, lp);
            chip.setOnClickListener(v -> {
                season = value[0];
                renderOptions();
            });
        }
        scroll.addView(row);
        seasonsBox.addView(scroll, matchWrap());
    }

    private void renderGenders() {
        gendersBox.removeAllViews();
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[][] values = {{"any", "Любой"}, {"f", "Женский"}, {"m", "Мужской"}};
        for (String[] value : values) {
            TextView chip = chip(value[1], value[0].equals(gender));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = a.dp(6);
            row.addView(chip, lp);
            chip.setOnClickListener(v -> {
                gender = value[0];
                renderOptions();
            });
        }
        gendersBox.addView(row, matchWrap());
    }

    private void updateSummary() {
        int count = resultCount();
        String queryLabel = query.isEmpty() ? "" : " · «" + query + "»";
        summary.setText(a.t("Найдено " + countText(count) + queryLabel));
        applyButton.setText(a.t("Показать " + countText(count)));
    }

    private int resultCount() {
        int count = 0;
        for (OutfitEngine.Item item : items) {
            if (!matchesSearchAndOtherFilters(item)) continue;
            if (!"all".equals(category)
                    && !category.equals(OutfitEngine.filterCategoryCode(item.cat))) continue;
            count++;
        }
        return count;
    }

    private boolean matchesSearchAndOtherFilters(OutfitEngine.Item item) {
        if (!matchesSearchAndBaseFilters(item)) return false;
        return "all".equals(style) || StyleCatalog.hasStyleTag(item.tags, style);
    }

    private boolean matchesSearchAndBaseFilters(OutfitEngine.Item item) {
        if (!matchesSeason(item.season, season)) return false;
        if (!"any".equals(gender) && !"u".equals(item.gender) && !gender.equals(item.gender)) return false;
        if (!query.isEmpty()) {
            String haystack = (item.name + " " + item.brand).toLowerCase(Locale.ROOT);
            if (!haystack.contains(query)) return false;
        }
        return true;
    }

    private boolean matchesSeason(String itemSeason, String wanted) {
        if ("all".equals(itemSeason) || "all".equals(wanted)) return true;
        if (itemSeason.equals(wanted)) return true;
        if ("demi".equals(itemSeason)) return "winter".equals(wanted);
        if ("demi".equals(wanted)) return "summer".equals(itemSeason) || "winter".equals(itemSeason);
        return false;
    }

    private String countText(int count) {
        int lastTwo = count % 100;
        int last = count % 10;
        String noun = lastTwo >= 11 && lastTwo <= 14 ? "позиций"
                : last == 1 ? "позиция" : last >= 2 && last <= 4 ? "позиции" : "позиций";
        return count + " " + noun;
    }

    private View sectionTitle(String text) {
        TextView title = a.label(a.t(text).toUpperCase(Locale.ROOT), 10, MainActivity.MUTED2);
        title.setLetterSpacing(0.18f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(16);
        lp.bottomMargin = a.dp(7);
        title.setLayoutParams(lp);
        return title;
    }

    private TextView chip(String text, boolean active) {
        TextView button = a.label(text, 11.5f, active ? MainActivity.ACCENT_INK : MainActivity.MUTED);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setGravity(Gravity.CENTER);
        button.setPadding(a.dp(12), a.dp(9), a.dp(12), a.dp(9));
        button.setBackground(active
                ? a.rounded(MainActivity.ACCENT, a.dp(99))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        button.setClickable(true);
        a.addPressEffect(button);
        return button;
    }

    private TextView actionButton(String text, boolean primary) {
        TextView button = a.label(text, 11.5f, primary ? MainActivity.ACCENT_INK : MainActivity.INK);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setGravity(Gravity.CENTER);
        button.setPadding(a.dp(14), a.dp(13), a.dp(14), a.dp(13));
        button.setBackground(primary
                ? a.rounded(MainActivity.ACCENT, a.dp(15))
                : a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(15)));
        button.setClickable(true);
        a.addPressEffect(button);
        return button;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
