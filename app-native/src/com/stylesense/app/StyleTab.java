package com.stylesense.app;

import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Вкладка «Образ»: загрузка фото, параметры стиля и сборка аутфита. */
final class StyleTab {

    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout root;

    private String styleId = "casual";
    private String season = "all";
    private String gender = "any";
    private int variation = 0;

    private LinearLayout chipsRow;
    private LinearLayout outfitBox;
    private LinearLayout photoSlot;
    private OutfitEngine.Outfit currentOutfit;
    private TextView outfitFavoriteButton;
    private List<OutfitEngine.Item> catalog = new ArrayList<>();

    StyleTab(MainActivity a) {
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
        final String styleId, season, gender;
        State(String styleId, String season, String gender) {
            this.styleId = styleId;
            this.season = season;
            this.gender = gender;
        }
    }

    State saveState() { return new State(styleId, season, gender); }

    void restoreState(State state) {
        if (state == null) return;
        if (state.styleId != null && OutfitEngine.STYLE_TAGS.containsKey(state.styleId)) {
            styleId = state.styleId;
        } else {
            styleId = "casual";
        }
        if (state.season != null && !state.season.isEmpty()) season = state.season;
        if (state.gender != null && !state.gender.isEmpty()) gender = state.gender;
    }

    void bind(List<OutfitEngine.Item> items) {
        catalog = items == null ? new ArrayList<>() : items;
        build();
    }

    private void build() {
        final int oldY = scroll.getScrollY();
        boolean animate = root.getChildCount() > 0;
        root.removeAllViews();

        TextView title = a.label("Собери образ", 29, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setLetterSpacing(-0.025f);
        root.addView(title);

        TextView sub = a.label(catalogCount(Store.get().items.size()), 12.5f, MainActivity.MUTED);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = a.dp(4);
        root.addView(sub, slp);

        photoSlot = new LinearLayout(a);
        photoSlot.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams phlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phlp.topMargin = a.dp(18);
        root.addView(photoSlot, phlp);
        refreshPhotoPanel();

        // ---- стиль ----
        root.addView(section("Стиль"));
        HorizontalScrollView styleScroll = horizontalScroller();
        chipsRow = new LinearLayout(a);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(0, a.dp(5), a.dp(8), a.dp(5));
        styleScroll.addView(chipsRow);
        root.addView(styleScroll, wrapMatch());
        renderStyleChips();

        // ---- сезон ----
        root.addView(section("Сезон"));
        LinearLayout seasons = new LinearLayout(a);
        seasons.setOrientation(LinearLayout.HORIZONTAL);
        String[][] ss = {{"all", "Круглый год"}, {"summer", "Лето"},
                {"winter", "Зима"}, {"demi", "Демисезон"}};
        for (String[] s : ss) {
            TextView c = chip(s[1], s[0].equals(season));
            c.setOnClickListener(v -> { season = s[0]; variation = 0; build(); });
            seasons.addView(c, chipMargin());
        }
        root.addView(seasons);

        // ---- пол ----
        root.addView(section("Кому"));
        LinearLayout genders = new LinearLayout(a);
        genders.setOrientation(LinearLayout.HORIZONTAL);
        String[][] gg = {{"any", "Любой"}, {"f", "Женский"}, {"m", "Мужской"}};
        for (String[] g : gg) {
            TextView c = chip(g[1], g[0].equals(gender));
            c.setOnClickListener(v -> { gender = g[0]; variation = 0; build(); });
            genders.addView(c, chipMargin());
        }
        root.addView(genders);

        TextView go = new TextView(a);
        go.setText(a.t("Собрать образ  →"));
        go.setTextSize(15);
        go.setTextColor(MainActivity.ACCENT_INK);
        go.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        go.setGravity(Gravity.CENTER);
        go.setBackground(a.rounded(MainActivity.ACCENT, a.dp(18)));
        go.setPadding(a.dp(18), a.dp(15), a.dp(18), a.dp(15));
        go.setClickable(true);
        go.setOnClickListener(v -> { variation = 0; buildOutfit(false); });
        a.addPressEffect(go);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = a.dp(18);
        root.addView(go, glp);

        outfitBox = new LinearLayout(a);
        outfitBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.topMargin = a.dp(22);
        root.addView(outfitBox, olp);
        buildOutfit(false);

        if (animate) {
            root.setAlpha(0.9f);
            root.animate().cancel();
            root.animate().alpha(1f).setDuration(190).start();
            scroll.post(() -> scroll.scrollTo(0, Math.min(oldY, Math.max(0, root.getHeight() - scroll.getHeight()))));
        }
    }

    private void renderStyleChips() {
        chipsRow.removeAllViews();
        for (Store.Style s : Store.get().styles) {
            TextView c = chip(stripName(s.name), s.id.equals(styleId));
            final String id = s.id;
            c.setOnClickListener(v -> {
                styleId = id;
                variation = 0;
                renderStyleChips();
                buildOutfit(false);
            });
            chipsRow.addView(c, chipMargin());
        }
    }

    void applyDetectedStyle(String name, String resultGender) {
        String match = matchStyle(name);
        if (match != null) styleId = match;
        if ("m".equals(resultGender) || "f".equals(resultGender)) gender = resultGender;
        variation = 0;
        if (root.getChildCount() == 0) build();
        else {
            int y = scroll.getScrollY();
            build();
            scroll.post(() -> scroll.scrollTo(0, 0));
        }
    }

    private String matchStyle(String name) {
        String id = StyleCatalog.canonicalId(name);
        if (id.isEmpty()) return null;
        for (Store.Style style : Store.get().styles) {
            if (id.equals(style.id)) return style.id;
        }
        return null;
    }

    private static String stripName(String n) {
        int i = n.indexOf('/');
        return i > 0 ? n.substring(0, i).trim() : n;
    }

    private static String catalogCount(int count) {
        int lastTwo = count % 100;
        int last = count % 10;
        String word = lastTwo >= 11 && lastTwo <= 14 ? "вещей"
                : last == 1 ? "вещь" : last >= 2 && last <= 4 ? "вещи" : "вещей";
        return count + " " + word + " в каталоге";
    }

    private HorizontalScrollView horizontalScroller() {
        HorizontalScrollView hsv = new HorizontalScrollView(a);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        return hsv;
    }

    private LinearLayout.LayoutParams wrapMatch() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams chipMargin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = a.dp(7);
        return lp;
    }

    private View section(String text) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = a.label(text.toUpperCase(), 10.5f, MainActivity.MUTED2);
        label.setLetterSpacing(0.2f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View line = new View(a);
        line.setBackgroundColor(MainActivity.STROKE_SOFT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, a.dp(1), 1f);
        lp.leftMargin = a.dp(12);
        row.addView(line, lp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = a.dp(18);
        rlp.bottomMargin = a.dp(5);
        row.setLayoutParams(rlp);
        return row;
    }

    private TextView chip(String text, boolean active) {
        TextView c = new TextView(a);
        c.setText(a.t(text));
        c.setTextSize(12.5f);
        c.setTextColor(active ? MainActivity.ACCENT_INK : MainActivity.MUTED);
        c.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        c.setPadding(a.dp(14), a.dp(9), a.dp(14), a.dp(9));
        c.setBackground(active
                ? a.rounded(MainActivity.ACCENT, a.dp(99))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        c.setClickable(true);
        a.addPressEffect(c);
        return c;
    }

    // ---- фото на главном экране -----------------------------------------

    void refreshPhotoPanel() {
        if (photoSlot == null) return;
        photoSlot.removeAllViews();
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(20)));
        panel.setPadding(a.dp(15), a.dp(14), a.dp(15), a.dp(14));
        photoSlot.addView(panel, wrapMatch());
        a.animateIn(panel, 35);

        if (a.photoLoading) {
            TextView msg = a.label("Подготавливаем фото…", 13, MainActivity.MUTED);
            msg.setGravity(Gravity.CENTER);
            panel.addView(msg);
            ProgressBar progress = new ProgressBar(a);
            progress.setIndeterminate(true);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(a.dp(28), a.dp(28));
            pp.gravity = Gravity.CENTER_HORIZONTAL;
            pp.topMargin = a.dp(10);
            panel.addView(progress, pp);
            return;
        }

        Bitmap bitmap = a.selectedPhoto;
        if (bitmap == null) {
            LinearLayout top = new LinearLayout(a);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView symbol = a.label("↑", 31, MainActivity.ACCENT);
            symbol.setGravity(Gravity.CENTER);
            symbol.setBackground(a.rounded(MainActivity.SOFT_FILL, a.dp(16)));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(a.dp(48), a.dp(48));
            slp.rightMargin = a.dp(13);
            top.addView(symbol, slp);
            LinearLayout copy = new LinearLayout(a);
            copy.setOrientation(LinearLayout.VERTICAL);
            TextView heading = a.label("Найди свой стиль по фото", 14, MainActivity.INK);
            heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            copy.addView(heading);
            TextView hint = a.label("Анализ образа прямо в приложении", 11.5f, MainActivity.MUTED2);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = a.dp(4);
            copy.addView(hint, hlp);
            top.addView(copy, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            panel.addView(top);
            TextView choose = button("Выбрать фото", true, a::choosePhoto);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = a.dp(13);
            panel.addView(choose, clp);
            if (a.photoError.length() > 0) addError(panel, a.photoError);
            return;
        }

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView preview = new ImageView(a);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setImageBitmap(bitmap);
        preview.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(14)));
        preview.setClipToOutline(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(a.dp(66), a.dp(82));
        ilp.rightMargin = a.dp(12);
        row.addView(preview, ilp);

        LinearLayout copy = new LinearLayout(a);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView heading = a.label(a.analysisResult == null ? "Фото готово к анализу" : "Результат анализа", 13.5f, MainActivity.INK);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        copy.addView(heading);
        TextView hint = a.label(a.photoAnalyzing ? "Нейросеть изучает палитру и детали…"
                : a.analysisResult == null ? "JPG, PNG или WebP · можно выбрать другое фото"
                : "Нажми ниже, чтобы открыть подробный разбор", 11, MainActivity.MUTED2);
        hint.setMaxLines(2);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = a.dp(4);
        copy.addView(hint, hlp);
        row.addView(copy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(row);

        if (a.photoAnalyzing) {
            ProgressBar progress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            progress.setIndeterminate(true);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.dp(3));
            pp.topMargin = a.dp(12);
            panel.addView(progress, pp);
        }

        if (a.analysisResult != null) {
            String style = a.analysisResult.optString("style", "Стиль определён");
            int pct = confidence(a.analysisResult);
            TextView detected = a.label(style + (pct > 0 ? " · " + pct + "%" : ""), 13, MainActivity.ACCENT);
            detected.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = a.dp(11);
            panel.addView(detected, dlp);
            TextView details = button("Подробный результат  →", false, a::openPhotoDetails);
            LinearLayout.LayoutParams dlb = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlb.topMargin = a.dp(9);
            panel.addView(details, dlb);
        } else {
            LinearLayout actions = new LinearLayout(a);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            TextView change = button("Изменить", false, a::choosePhoto);
            actions.addView(change, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView analyze = button(a.photoAnalyzing ? "Анализируем…" : "Определить стиль  →",
                    true, a::analyzePhoto);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
            alp.leftMargin = a.dp(8);
            actions.addView(analyze, alp);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            al.topMargin = a.dp(12);
            panel.addView(actions, al);
        }
        if (a.photoError.length() > 0) addError(panel, a.photoError);
    }

    private int confidence(JSONObject result) {
        double value = result.optDouble("confidence", 0);
        return value <= 1 ? (int) Math.round(value * 100) : (int) Math.round(value);
    }

    private void addError(LinearLayout parent, String message) {
        TextView error = a.label(message, 11.5f, MainActivity.ERROR);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(9);
        parent.addView(error, lp);
    }

    private TextView button(String text, boolean primary, Runnable action) {
        TextView b = a.label(text, 12.5f, primary ? MainActivity.ACCENT_INK : MainActivity.INK);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        b.setPadding(a.dp(12), a.dp(11), a.dp(12), a.dp(11));
        b.setBackground(primary
                ? a.rounded(MainActivity.ACCENT, a.dp(99))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE, a.dp(99)));
        b.setClickable(true);
        b.setOnClickListener(v -> action.run());
        a.addPressEffect(b);
        return b;
    }

    // ---- образ из каталога ----------------------------------------------

    private void buildOutfit(boolean reroll) {
        if (outfitBox == null) return;
        outfitBox.removeAllViews();

        Set<String> excluded = null;
        if (reroll && currentOutfit != null) {
            excluded = new HashSet<>();
            for (OutfitEngine.Item item : currentOutfit.items) excluded.add(item.name);
            variation++;
        } else {
            variation = 0;
        }

        OutfitEngine.Outfit next = OutfitEngine.build(styleId, gender, season, 0,
                catalog, variation, excluded);
        if (reroll && next.items.size() < 3) {
            next = OutfitEngine.build(styleId, gender, season, 0, catalog, variation, null);
        }
        currentOutfit = next;
        a.onOutfitChanged();

        LinearLayout heading = new LinearLayout(a);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.label("Твой образ", 12, MainActivity.MUTED2);
        title.setLetterSpacing(0.18f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        outfitFavoriteButton = a.label("♡", 21, MainActivity.MUTED);
        outfitFavoriteButton.setGravity(Gravity.CENTER);
        outfitFavoriteButton.setBackground(a.outlined(MainActivity.SOFT_FILL,
                MainActivity.STROKE_SOFT, a.dp(99)));
        outfitFavoriteButton.setClickable(true);
        outfitFavoriteButton.setFocusable(true);
        outfitFavoriteButton.setOnClickListener(v -> {
            if (currentOutfit == null || currentOutfit.items.isEmpty()) return;
            LocalData.toggleFavoriteOutfit(a, styleId, currentStyleName(), currentOutfit.items);
            renderFavoriteButton();
            a.refreshFavoritesUi();
        });
        LinearLayout.LayoutParams favoriteLp = new LinearLayout.LayoutParams(a.dp(38), a.dp(38));
        favoriteLp.rightMargin = a.dp(7);
        heading.addView(outfitFavoriteButton, favoriteLp);
        a.addPressEffect(outfitFavoriteButton);

        TextView rebuild = a.label("↻  Пересобрать", 11.5f, MainActivity.ACCENT);
        rebuild.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        rebuild.setPadding(a.dp(11), a.dp(8), a.dp(11), a.dp(8));
        rebuild.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        rebuild.setClickable(true);
        rebuild.setOnClickListener(v -> buildOutfit(true));
        a.addPressEffect(rebuild);
        heading.addView(rebuild);
        renderFavoriteButton();
        outfitBox.addView(heading);

        if (next.items.isEmpty()) {
            TextView empty = a.label("Не удалось собрать образ под эти параметры. Попробуй другой стиль, сезон или пол.",
                    13, MainActivity.MUTED);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = a.dp(12);
            outfitBox.addView(empty, elp);
            return;
        }

        for (int i = 0; i < next.items.size(); i++) {
            OutfitEngine.Item item = next.items.get(i);
            String role = i < next.roles.size() ? next.roles.get(i) : item.catName();
            View row = itemRow(item, role);
            outfitBox.addView(row);
            a.animateIn(row, Math.min(280, i * 34L));
        }
        TextView tryOn = button("Примерить этот образ →", true,
                () -> a.selectTab(MainActivity.TAB_TRYON));
        LinearLayout.LayoutParams tryOnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tryOnLp.topMargin = a.dp(14);
        outfitBox.addView(tryOn, tryOnLp);
        outfitBox.setAlpha(0f);
        outfitBox.animate().cancel();
        outfitBox.animate().alpha(1f).setDuration(220).start();
    }

    void refreshFavoriteButton() {
        renderFavoriteButton();
    }

    List<OutfitEngine.Item> currentOutfitItems() {
        return currentOutfit == null ? new ArrayList<OutfitEngine.Item>()
                : new ArrayList<>(currentOutfit.items);
    }

    private void renderFavoriteButton() {
        if (outfitFavoriteButton == null) return;
        boolean available = currentOutfit != null && !currentOutfit.items.isEmpty();
        boolean saved = available && LocalData.isFavoriteOutfit(a, styleId, currentOutfit.items);
        outfitFavoriteButton.setText(saved ? "♥" : "♡");
        outfitFavoriteButton.setTextColor(saved ? MainActivity.ACCENT : MainActivity.MUTED);
        outfitFavoriteButton.setContentDescription(a.t(saved
                ? "Удалить образ из избранного" : "Сохранить образ"));
        outfitFavoriteButton.setEnabled(available);
        outfitFavoriteButton.setAlpha(available ? 1f : 0.45f);
    }

    private String currentStyleName() {
        for (Store.Style style : Store.get().styles) {
            if (styleId.equals(style.id)) return style.name;
        }
        return styleId;
    }

    private View itemRow(OutfitEngine.Item item, String role) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(18)));
        row.setPadding(a.dp(9), a.dp(9), a.dp(10), a.dp(9));

        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(14)));
        img.setClipToOutline(true);
        Photos.load(img, item.pid);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(a.dp(64), a.dp(82));
        ilp.rightMargin = a.dp(11);
        row.addView(img, ilp);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        col.setMinimumWidth(0);

        TextView cat = a.label(role, 9.5f, MainActivity.MUTED2);
        cat.setLetterSpacing(0.13f);
        col.addView(cat);

        TextView name = a.label(item.name, 13.5f, MainActivity.INK);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = a.dp(2);
        col.addView(name, nlp);

        TextView brand = a.label(item.brand, 11, MainActivity.MUTED);
        brand.setSingleLine(true);
        brand.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = a.dp(3);
        col.addView(brand, blp);

        HorizontalScrollView storeScroll = horizontalScroller();
        LinearLayout stores = new LinearLayout(a);
        stores.setOrientation(LinearLayout.HORIZONTAL);
        stores.setPadding(0, a.dp(5), a.dp(5), 0);
        for (StoreLinks.Link link : StoreLinks.forItem(item)) {
            TextView store = a.label(link.shortName, 9.5f, MainActivity.MUTED);
            store.setPadding(a.dp(8), a.dp(5), a.dp(8), a.dp(5));
            store.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
            store.setClickable(true);
            store.setOnClickListener(v -> a.openUrl(link.url(item)));
            a.addPressEffect(store);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.rightMargin = a.dp(5);
            stores.addView(store, sp);
        }
        storeScroll.addView(stores);
        col.addView(storeScroll, wrapMatch());

        row.addView(col, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setClickable(true);
        row.setOnClickListener(v -> ItemSheet.show(a, item));
        a.addPressEffect(row);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = a.dp(8);
        return rowWithParams(row, rlp);
    }

    private View rowWithParams(View row, LinearLayout.LayoutParams lp) {
        row.setLayoutParams(lp);
        return row;
    }

    static String fmt(int value) {
        String text = String.valueOf(value);
        StringBuilder out = new StringBuilder();
        int count = 0;
        for (int i = text.length() - 1; i >= 0; i--) {
            out.insert(0, text.charAt(i));
            if (++count % 3 == 0 && i > 0) out.insert(0, ' ');
        }
        return out.toString();
    }
}
