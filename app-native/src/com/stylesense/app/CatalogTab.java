package com.stylesense.app;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Вкладка «Каталог»: поиск, категории и ровная двухколоночная сетка. */
final class CatalogTab {

    private final MainActivity a;
    private final LinearLayout root;
    private final ScrollView scroll;

    private List<OutfitEngine.Item> all = new ArrayList<>();
    private final List<OutfitEngine.Item> shown = new ArrayList<>();
    private GridLayout grid;
    private TextView counter;
    private TextView filterButton;
    private TextView moreButton;

    private String query = "";
    private String cat = "all";
    private String seasonFilter = "all";
    private String genderFilter = "any";
    private static final int PAGE = 36;
    private int loaded = 0;

    CatalogTab(MainActivity a) {
        this.a = a;
        scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(MainActivity.BG);
        scroll.setClipToPadding(false);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(28));
        root.setClipToPadding(false);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    View view() { return scroll; }

    void bind(List<OutfitEngine.Item> items) {
        all = items == null ? new ArrayList<>() : items;
        buildShell();
        applyFilters();
    }

    private void buildShell() {
        root.removeAllViews();

        TextView title = a.label("Каталог", 29, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setLetterSpacing(-0.025f);
        root.addView(title);

        counter = a.label("", 12, MainActivity.MUTED);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = a.dp(4);
        root.addView(counter, clp);

        LinearLayout searchRow = new LinearLayout(a);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams searchRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchRowLp.topMargin = a.dp(13);
        root.addView(searchRow, searchRowLp);

        EditText search = new EditText(a);
        search.setHint("Поиск по названию или бренду");
        search.setHintTextColor(MainActivity.MUTED2);
        search.setTextColor(MainActivity.INK);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        search.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(17)));
        search.setPadding(a.dp(15), a.dp(11), a.dp(15), a.dp(11));
        search.setText(query);
        searchRow.addView(search, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                applyFilters();
            }
            public void afterTextChanged(android.text.Editable s) {}
        });

        filterButton = a.label("Фильтры", 11.5f, MainActivity.INK);
        filterButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        filterButton.setGravity(Gravity.CENTER);
        filterButton.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
        filterButton.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(17)));
        filterButton.setClickable(true);
        LinearLayout.LayoutParams filterLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        filterLp.leftMargin = a.dp(8);
        searchRow.addView(filterButton, filterLp);
        filterButton.setOnClickListener(v -> openFilterSheet());
        a.addPressEffect(filterButton);

        grid = new GridLayout(a);
        grid.setColumnCount(2);
        grid.setUseDefaultMargins(false);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = a.dp(12);
        root.addView(grid, glp);

        moreButton = new TextView(a);
        moreButton.setTextSize(12.5f);
        moreButton.setTextColor(MainActivity.INK);
        moreButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        moreButton.setGravity(Gravity.CENTER);
        moreButton.setPadding(a.dp(12), a.dp(14), a.dp(12), a.dp(14));
        moreButton.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(99)));
        moreButton.setClickable(true);
        moreButton.setOnClickListener(v -> appendPage());
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = a.dp(12);
        root.addView(moreButton, mlp);
    }

    private void applyFilters() {
        shown.clear();
        for (OutfitEngine.Item item : all) {
            if (!"all".equals(cat) && !cat.equals(item.cat)) continue;
            if (!matchesSeason(item.season, seasonFilter)) continue;
            if (!"any".equals(genderFilter) && !"u".equals(item.gender)
                    && !genderFilter.equals(item.gender)) continue;
            if (!query.isEmpty()) {
                String haystack = (item.name + " " + item.brand).toLowerCase(java.util.Locale.ROOT);
                if (!haystack.contains(query)) continue;
            }
            shown.add(item);
        }
        if (counter != null) {
            String caption = positionCount(shown.size());
            if (!query.isEmpty()) caption += " по запросу";
            counter.setText(caption);
        }
        updateFilterButton();
        renderGrid();
    }

    private boolean matchesSeason(String itemSeason, String wanted) {
        if ("all".equals(itemSeason) || "all".equals(wanted)) return true;
        if (itemSeason.equals(wanted)) return true;
        if ("demi".equals(itemSeason)) return "winter".equals(wanted);
        if ("demi".equals(wanted)) return "summer".equals(itemSeason) || "winter".equals(itemSeason);
        return false;
    }

    private String positionCount(int count) {
        int lastTwo = count % 100;
        int last = count % 10;
        String noun = lastTwo >= 11 && lastTwo <= 14 ? "позиций"
                : last == 1 ? "позиция" : last >= 2 && last <= 4 ? "позиции" : "позиций";
        return count + " " + noun;
    }

    private void updateFilterButton() {
        if (filterButton == null) return;
        int active = 0;
        if (!"all".equals(cat)) active++;
        if (!"all".equals(seasonFilter)) active++;
        if (!"any".equals(genderFilter)) active++;
        filterButton.setText(active == 0 ? "Фильтры" : "Фильтры · " + active);
    }

    private void openFilterSheet() {
        CatalogFilterSheet.show(a, all, query, cat, seasonFilter, genderFilter,
                (nextCategory, nextSeason, nextGender) -> {
                    cat = nextCategory;
                    seasonFilter = nextSeason;
                    genderFilter = nextGender;
                    applyFilters();
                });
    }

    private void renderGrid() {
        if (grid == null) return;
        grid.removeAllViews();
        loaded = Math.min(PAGE, shown.size());
        for (int i = 0; i < loaded; i++) {
            View card = cardView(shown.get(i));
            grid.addView(card, gridParams());
            a.animateIn(card, Math.min(420, i * 12L));
        }
        updateMoreButton();
    }

    private void appendPage() {
        int start = loaded;
        loaded = Math.min(loaded + PAGE, shown.size());
        for (int i = start; i < loaded; i++) {
            View card = cardView(shown.get(i));
            grid.addView(card, gridParams());
            a.animateIn(card, Math.min(420, (i - start) * 12L));
        }
        updateMoreButton();
    }

    private void updateMoreButton() {
        if (moreButton == null) return;
        boolean more = shown.size() > loaded;
        moreButton.setVisibility(more ? View.VISIBLE : View.GONE);
        if (more) moreButton.setText("Показать ещё  " + Math.min(PAGE, shown.size() - loaded));
    }

    private GridLayout.LayoutParams gridParams() {
        GridLayout.LayoutParams p = new GridLayout.LayoutParams();
        p.width = 0;
        p.height = GridLayout.LayoutParams.WRAP_CONTENT;
        p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        p.setMargins(a.dp(3), a.dp(3), a.dp(3), a.dp(3));
        return p;
    }

    private int imageHeightDp() {
        float density = a.getResources().getDisplayMetrics().density;
        int screenWidthDp = Math.round(a.getResources().getDisplayMetrics().widthPixels / density);
        return Math.min(176, Math.max(132, (screenWidthDp - 50) / 2));
    }

    private View cardView(OutfitEngine.Item item) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(17)));
        card.setPadding(a.dp(7), a.dp(7), a.dp(7), a.dp(7));

        ImageView image = new ImageView(a);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(a.rounded(0xFF0B0B0E, a.dp(14)));
        image.setClipToOutline(true);
        Photos.load(image, item.pid);
        card.addView(image, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(imageHeightDp())));

        TextView brand = a.label(item.brand, 9.5f, MainActivity.MUTED2);
        brand.setLetterSpacing(0.1f);
        brand.setSingleLine(true);
        brand.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = a.dp(7);
        card.addView(brand, blp);

        TextView name = a.label(item.name, 12.5f, MainActivity.INK);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setLineSpacing(0, 1f);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = a.dp(2);
        card.addView(name, nlp);

        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> ItemSheet.show(a, item));
        a.addPressEffect(card);
        return card;
    }

    private void showItem(OutfitEngine.Item item) {
        ItemSheet.show(a, item);
    }
}
