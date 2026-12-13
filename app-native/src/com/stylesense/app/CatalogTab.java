package com.stylesense.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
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
    private EditText searchInput;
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
        scroll.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        scroll.setClipToPadding(false);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(28));
        root.setClipToPadding(false);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    View view() { return scroll; }

    static final class State {
        final String query, category, season, gender;
        State(String query, String category, String season, String gender) {
            this.query = query;
            this.category = category;
            this.season = season;
            this.gender = gender;
        }
    }

    State saveState() { return new State(query, cat, seasonFilter, genderFilter); }

    void restoreState(State state) {
        if (state == null) return;
        query = state.query == null ? "" : state.query;
        cat = state.category == null ? "all" : state.category;
        seasonFilter = state.season == null ? "all" : state.season;
        genderFilter = state.gender == null ? "any" : state.gender;
    }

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

        TextView estimateNote = a.label(
                "Цены оценены по диапазонам прежнего каталога (валюта ₽ предположительна); бренд, пол, сезон и цвет оценены по фото/имени файлов. Подсказки стилевого соответствия также эвристические; сведения не проверены по объявлениям продавцов.",
                11.5f, MainActivity.MUTED2);
        estimateNote.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams estimateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        estimateLp.topMargin = a.dp(7);
        root.addView(estimateNote, estimateLp);

        LinearLayout searchRow = new LinearLayout(a);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams searchRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchRowLp.topMargin = a.dp(13);
        root.addView(searchRow, searchRowLp);

        searchInput = new EditText(a);
        searchInput.setHint(a.t("Поиск по названию или бренду"));
        searchInput.setHintTextColor(MainActivity.MUTED2);
        searchInput.setTextColor(MainActivity.INK);
        searchInput.setTextSize(14);
        searchInput.setSingleLine(true);
        searchInput.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        searchInput.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(17)));
        searchInput.setPadding(a.dp(15), a.dp(11), a.dp(15), a.dp(11));
        searchInput.setText(query);
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        searchInput.addTextChangedListener(new android.text.TextWatcher() {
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
        filterButton.setCompoundDrawablesWithIntrinsicBounds(
                new FilterIconDrawable(a.getResources().getDisplayMetrics().density, MainActivity.INK),
                null, null, null);
        filterButton.setCompoundDrawablePadding(a.dp(7));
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
            counter.setText(a.t(caption));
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
        filterButton.setText(a.t(active == 0 ? "Фильтры" : "Фильтры · " + active));
    }

    private void openFilterSheet() {
        CatalogFilterSheet.show(a, all, query, cat, seasonFilter, genderFilter,
                (nextQuery, nextCategory, nextSeason, nextGender) -> {
                    query = nextQuery == null ? ""
                            : nextQuery.trim().toLowerCase(java.util.Locale.ROOT);
                    cat = nextCategory;
                    seasonFilter = nextSeason;
                    genderFilter = nextGender;
                    if (searchInput != null && !searchInput.getText().toString().trim()
                            .equalsIgnoreCase(query)) {
                        searchInput.setText(query);
                    } else {
                        applyFilters();
                    }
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
        if (more) moreButton.setText(a.t("Показать ещё  " + Math.min(PAGE, shown.size() - loaded)));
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

        FrameLayout imageFrame = new FrameLayout(a);
        imageFrame.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(14)));
        imageFrame.setClipToOutline(true);
        ImageView image = new ImageView(a);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(14)));
        image.setClipToOutline(true);
        Photos.load(image, item.pid);
        imageFrame.addView(image, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView favorite = a.label("♡", 23, 0xFFFFFFFF);
        favorite.setGravity(Gravity.CENTER);
        favorite.setIncludeFontPadding(false);
        favorite.setBackground(a.outlined(0xC9000000, 0x80FFFFFF, a.dp(99)));
        favorite.setElevation(a.dp(2));
        favorite.setContentDescription(a.t("Добавить в избранное"));
        favorite.setFocusable(true);
        FrameLayout.LayoutParams favoriteLp = new FrameLayout.LayoutParams(a.dp(40), a.dp(40),
                Gravity.TOP | Gravity.RIGHT);
        favoriteLp.topMargin = a.dp(7);
        favoriteLp.rightMargin = a.dp(7);
        imageFrame.addView(favorite, favoriteLp);
        updateFavoriteHeart(favorite, item);
        favorite.setClickable(true);
        favorite.setOnClickListener(v -> {
            LocalData.toggleFavoriteItem(a, item);
            updateFavoriteHeart(favorite, item);
            animateFavoriteHeart(favorite);
            a.refreshFavoritesUi();
        });
        card.addView(imageFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(imageHeightDp())));
        card.setTag(item);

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
        name.setMinLines(2);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setLineSpacing(0, 1f);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = a.dp(2);
        card.addView(name, nlp);

        String styleLabels = styleLabelText(item.tags);
        if (!styleLabels.isEmpty()) {
            TextView styleText = a.label(styleLabels, 9.5f, MainActivity.ACCENT_INK);
            styleText.setSingleLine(true);
            styleText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams styleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            styleLp.topMargin = a.dp(4);
            card.addView(styleText, styleLp);
        }

        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> ItemSheet.show(a, item));
        a.addPressEffect(card);
        return card;
    }

    private static String styleLabelText(String tags) {
        if (tags == null || tags.isEmpty()) return "";
        StringBuilder labels = new StringBuilder();
        for (int i = 0; i + 1 < tags.length(); i += 2) {
            String tag = tags.substring(i, i + 2);
            String label = "ar".equals(tag) ? "Archive" : "in".equals(tag) ? "Indie Sleaze" : null;
            if (label != null) {
                if (labels.length() > 0) labels.append(" · ");
                labels.append(label);
            }
        }
        return labels.toString();
    }

    void refreshFavoriteStates() {
        if (grid == null) return;
        for (int i = 0; i < grid.getChildCount(); i++) {
            View card = grid.getChildAt(i);
            Object tag = card.getTag();
            if (!(tag instanceof OutfitEngine.Item) || !(card instanceof ViewGroup)) continue;
            View imageFrame = ((ViewGroup) card).getChildAt(0);
            if (!(imageFrame instanceof ViewGroup)) continue;
            ViewGroup frame = (ViewGroup) imageFrame;
            if (frame.getChildCount() < 2 || !(frame.getChildAt(1) instanceof TextView)) continue;
            updateFavoriteHeart((TextView) frame.getChildAt(1), (OutfitEngine.Item) tag);
        }
    }

    private void updateFavoriteHeart(TextView button, OutfitEngine.Item item) {
        boolean saved = LocalData.isFavoriteItem(a, item.pid);
        button.setText(saved ? "♥" : "♡");
        button.setTextColor(0xFFFFFFFF);
        button.setContentDescription(a.t(saved ? "Удалить из избранного" : "Добавить в избранное"));
    }

    private void animateFavoriteHeart(View button) {
        button.animate().cancel();
        button.setScaleX(0.76f);
        button.setScaleY(0.76f);
        button.animate().scaleX(1.22f).scaleY(1.22f).setDuration(160)
                .setInterpolator(new OvershootInterpolator(2.1f))
                .withEndAction(() -> button.animate().scaleX(1f).scaleY(1f)
                        .setDuration(100).start())
                .start();
    }

    private static final class FilterIconDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private final int color;

        FilterIconDrawable(float density, int color) {
            this.density = density;
            this.color = color;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float left = b.left + 2.5f * density;
            float right = b.right - 2.5f * density;
            float[] ys = {b.top + 4f * density, b.centerY(), b.bottom - 4f * density};
            float[] knobs = {left + 4f * density, left + 9f * density, left + 6f * density};
            paint.setColor(color);
            paint.setStrokeWidth(1.7f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < ys.length; i++) {
                canvas.drawLine(left, ys[i], right, ys[i], paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(knobs[i], ys[i], 2f * density, paint);
                paint.setStyle(Paint.Style.STROKE);
            }
        }

        @Override public int getIntrinsicWidth() { return Math.round(18f * density); }
        @Override public int getIntrinsicHeight() { return Math.round(18f * density); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private void showItem(OutfitEngine.Item item) {
        ItemSheet.show(a, item);
    }
}
