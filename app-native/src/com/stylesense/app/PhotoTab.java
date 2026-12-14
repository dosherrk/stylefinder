package com.stylesense.app;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

import org.json.JSONArray;
import org.json.JSONObject;

/** Вкладка «Фото»: выбор изображения и полноценный нативный AI-анализ. */
final class PhotoTab {

    private final MainActivity a;
    private final ScrollView scroll;
    private LinearLayout root;
    private LinearLayout uploadSlot;
    private LinearLayout resultSlot;
    private LinearLayout genderRow;
    private LinearLayout headerActions;
    private TextView privacy;

    PhotoTab(MainActivity a) {
        this.a = a;
        scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        scroll.setClipToPadding(false);
    }

    View view() { return scroll; }

    void bind() {
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(28));
        root.setClipToPadding(false);

        LinearLayout titleRow = new LinearLayout(a);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.label("Фото", 29, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setLetterSpacing(-0.025f);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        headerActions = new LinearLayout(a);
        headerActions.setOrientation(LinearLayout.HORIZONTAL);
        headerActions.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(headerActions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(titleRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        renderHeaderActions();

        TextView sub = a.label("Загрузи фото в полный рост — нейросеть прочитает силуэт, палитру и детали образа.",
                13, MainActivity.MUTED);
        sub.setLineSpacing(a.dp(3), 1f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = a.dp(7);
        root.addView(sub, slp);

        root.addView(section("Кому подобрать анализ"));
        genderRow = new LinearLayout(a);
        genderRow.setOrientation(LinearLayout.HORIZONTAL);
        String[][] genders = {{"any", "Не указывать"}, {"f", "Женский"}, {"m", "Мужской"}};
        for (String[] pair : genders) {
            TextView chip = genderChip(pair[1], pair[0]);
            genderRow.addView(chip, chipMargin());
        }
        root.addView(genderRow);

        uploadSlot = new LinearLayout(a);
        uploadSlot.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = a.dp(16);
        root.addView(uploadSlot, ulp);

        resultSlot = new LinearLayout(a);
        resultSlot.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = a.dp(14);
        root.addView(resultSlot, rlp);

        privacy = a.label(privacyCopy(), 10.5f, MainActivity.MUTED2);
        privacy.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = a.dp(14);
        root.addView(privacy, plp);

        scroll.removeAllViews();
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refresh();
    }

    void refresh() {
        if (root == null || uploadSlot == null || resultSlot == null) return;
        if (privacy != null) privacy.setText(a.t(privacyCopy()));
        renderHeaderActions();
        renderGender();
        renderUpload();
        renderResult();
    }

    private String privacyCopy() {
        return ProviderConfig.BUILTIN.equals(ProviderConfig.provider(a))
                ? "Каталог и фото вещей находятся в приложении. Фото отправляется через Supabase выбранному AI для анализа и повторно только при запуске AI-подбора вместе со списком допустимых карточек; StyleSense фото не сохраняет."
                : "Фото отправляется напрямую выбранному AI-провайдеру для анализа и повторно только при запуске AI-подбора вместе со списком допустимых карточек; API-ключ не проходит через StyleSense или Supabase.";
    }

    private void renderHeaderActions() {
        if (headerActions == null) return;
        headerActions.removeAllViews();
        if (!LocalData.areAutomaticUpdatesEnabled(a)) {
            TextView update = a.iconButton("↻", "Проверить обновления", a::manualUpdateCheck);
            headerActions.addView(update, new LinearLayout.LayoutParams(a.dp(42), a.dp(42)));
        }
    }

    private View section(String text) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = a.label(text.toUpperCase(), 10.5f, MainActivity.MUTED2);
        label.setLetterSpacing(0.18f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(label);
        View line = new View(a);
        line.setBackgroundColor(MainActivity.STROKE_SOFT);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, a.dp(1), 1f);
        llp.leftMargin = a.dp(12);
        row.addView(line, llp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(18);
        lp.bottomMargin = a.dp(6);
        row.setLayoutParams(lp);
        return row;
    }

    private LinearLayout.LayoutParams chipMargin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = a.dp(6);
        return lp;
    }

    private TextView genderChip(String label, String value) {
        TextView t = a.label(label, 11.5f, MainActivity.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(10));
        t.setTag(value);
        t.setClickable(true);
        t.setOnClickListener(v -> {
            a.photoGender = value;
            renderGender();
        });
        a.addPressEffect(t);
        return t;
    }

    private void renderGender() {
        if (genderRow == null) return;
        for (int i = 0; i < genderRow.getChildCount(); i++) {
            TextView chip = (TextView) genderRow.getChildAt(i);
            boolean selected = a.photoGender.equals(chip.getTag());
            chip.setTextColor(selected ? MainActivity.ACCENT_INK : MainActivity.MUTED);
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            chip.setBackground(selected
                    ? a.rounded(MainActivity.ACCENT, a.dp(99))
                    : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        }
    }

    private void renderUpload() {
        uploadSlot.removeAllViews();
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(21)));
        card.setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(14));
        uploadSlot.addView(card, matchWrap());
        a.animateIn(card, 20);

        if (a.photoLoading) {
            card.setGravity(Gravity.CENTER);
            ProgressBar progress = new ProgressBar(a);
            progress.setIndeterminate(true);
            card.addView(progress, new LinearLayout.LayoutParams(a.dp(34), a.dp(34)));
            TextView loading = a.label("Подготавливаем фото…", 13, MainActivity.MUTED);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = a.dp(10);
            card.addView(loading, lp);
            return;
        }

        Bitmap bitmap = a.selectedPhoto;
        if (bitmap == null) {
            card.setGravity(Gravity.CENTER);
            TextView icon = a.label("↑", 32, MainActivity.MUTED2);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(a.rounded(MainActivity.SOFT_FILL, a.dp(18)));
            card.addView(icon, new LinearLayout.LayoutParams(a.dp(56), a.dp(56)));

            TextView title = a.label("Выбери фото образа", 15, MainActivity.INK);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = a.dp(12);
            card.addView(title, tlp);

            TextView hint = a.label("JPG, PNG или WebP · анализ прямо в приложении", 11.5f, MainActivity.MUTED2);
            hint.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = a.dp(5);
            card.addView(hint, hlp);

            TextView choose = button("Выбрать фото", true, a::choosePhoto);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = a.dp(16);
            card.addView(choose, clp);
            if (!a.photoError.isEmpty()) addText(card, a.photoError, 11.5f, MainActivity.ERROR, a.dp(10));
            return;
        }

        TextView file = a.label(a.selectedPhotoName == null || a.selectedPhotoName.isEmpty()
                ? "Фото готово к анализу" : a.selectedPhotoName, 12, MainActivity.MUTED);
        file.setSingleLine(true);
        file.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        card.addView(file);

        FrameLayout frame = new FrameLayout(a);
        frame.setBackground(a.rounded(MainActivity.ACCENT_INK, a.dp(16)));
        frame.setClipToOutline(true);
        ImageView image = new ImageView(a);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImageBitmap(bitmap);
        frame.addView(image, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(238));
        flp.topMargin = a.dp(10);
        card.addView(frame, flp);

        if (a.photoAnalyzing) {
            ProgressBar progress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            progress.setIndeterminate(true);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.dp(3));
            pp.topMargin = a.dp(12);
            card.addView(progress, pp);
            TextView status = a.label("Нейросеть анализирует силуэт, палитру и детали…", 11.5f, MainActivity.MUTED2);
            LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stp.topMargin = a.dp(7);
            card.addView(status, stp);
        }

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView change = button("Другое фото", false, a::choosePhoto);
        actions.addView(change, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f));
        TextView analyze = button(a.photoAnalyzing ? "Анализ…" : "Анализировать  →",
                true, a::analyzePhoto);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f);
        alp.leftMargin = a.dp(8);
        actions.addView(analyze, alp);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        al.topMargin = a.dp(12);
        card.addView(actions, al);

        if (!a.photoError.isEmpty()) addText(card, a.photoError, 11.5f, MainActivity.ERROR, a.dp(9));
    }

    private void renderResult() {
        resultSlot.removeAllViews();
        JSONObject result = a.analysisResult;
        if (result == null) return;
        String style = PhotoAnalyzer.canonicalStyleName(a, result.optString("style", ""));
        if (style.isEmpty()) return;

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(21)));
        card.setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(16));
        resultSlot.addView(card, matchWrap());
        a.animateIn(card, 45);

        TextView eyebrow = a.label("ТВОЙ СТИЛЬ", 10, MainActivity.MUTED2);
        eyebrow.setLetterSpacing(0.22f);
        eyebrow.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(eyebrow);

        LinearLayout titleRow = new LinearLayout(a);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView styleName = a.label(style, 25, MainActivity.INK);
        styleName.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        styleName.setMaxLines(2);
        styleName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleRow.addView(styleName, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int pct = confidence(result.optDouble("confidence", 0));
        TextView score = a.label(pct + "%", 18, MainActivity.ACCENT_INK);
        score.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        score.setGravity(Gravity.CENTER);
        score.setBackground(a.rounded(MainActivity.ACCENT, a.dp(99)));
        LinearLayout.LayoutParams scoreLp = new LinearLayout.LayoutParams(a.dp(58), a.dp(42));
        scoreLp.leftMargin = a.dp(10);
        titleRow.addView(score, scoreLp);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trlp.topMargin = a.dp(4);
        card.addView(titleRow, trlp);

        String summary = result.optString("summary", "");
        if (!summary.isEmpty()) {
            TextView desc = a.label(summary, 13, MainActivity.MUTED);
            desc.setLineSpacing(a.dp(3), 1f);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = a.dp(8);
            card.addView(desc, dlp);
        }

        JSONArray alternatives = result.optJSONArray("alternatives");
        if (alternatives != null && alternatives.length() > 0) {
            addSubheading(card, "Близкие стили");
            HorizontalScrollView scroller = new HorizontalScrollView(a);
            scroller.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(a);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < alternatives.length(); i++) {
                JSONObject alt = alternatives.optJSONObject(i);
                if (alt == null) continue;
                String text = PhotoAnalyzer.canonicalStyleName(a, alt.optString("style", ""));
                if (text.isEmpty()) continue;
                int match = confidence(alt.optDouble("match", 0));
                TextView chip = a.label(text + (match > 0 ? "  " + match + "%" : ""), 11, MainActivity.MUTED);
                chip.setPadding(a.dp(11), a.dp(8), a.dp(11), a.dp(8));
                chip.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cp.rightMargin = a.dp(6);
                chips.addView(chip, cp);
            }
            scroller.addView(chips);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = a.dp(7);
            card.addView(scroller, slp);
        }

        JSONArray observed = result.optJSONArray("observed");
        if (observed != null && observed.length() > 0) addListSection(card, "Что заметила нейросеть", observed);

        JSONArray palette = result.optJSONArray("palette");
        if (palette != null && palette.length() > 0) addPalette(card, palette);

        JSONArray outfit = result.optJSONArray("outfit");
        if (outfit != null && outfit.length() > 0) addListSection(card, "Идеи для образа", outfit);

        String model = result.optString("model", "");
        long elapsed = result.optLong("elapsedMs", 0);
        String meta = (model.isEmpty() ? "AI-анализ" : model)
                + (elapsed > 0 ? " · " + String.format(java.util.Locale.US, "%.1f", elapsed / 1000f) + " с" : "");
        addText(card, meta, 10, MainActivity.MUTED2, a.dp(14));

        TextView build = button("Подобрать вещи этого стиля  →", true,
                () -> a.applyDetectedStyle(style, result.optString("gender", a.photoGender)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = a.dp(14);
        card.addView(build, blp);
    }

    private int confidence(double value) {
        return value <= 1 ? (int) Math.round(value * 100) : (int) Math.round(value);
    }

    private void addSubheading(LinearLayout parent, String text) {
        TextView h = a.label(text, 10.5f, MainActivity.MUTED2);
        h.setLetterSpacing(0.14f);
        h.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(15);
        parent.addView(h, lp);
    }

    private void addListSection(LinearLayout parent, String title, JSONArray values) {
        if (values == null || values.length() == 0) return;
        addSubheading(parent, title);
        for (int i = 0; i < values.length(); i++) {
            String value = values.optString(i, "").trim();
            if (value.isEmpty()) continue;
            TextView item = a.label("—  " + value, 12.5f, MainActivity.MUTED);
            item.setLineSpacing(a.dp(2), 1f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = a.dp(5);
            parent.addView(item, lp);
        }
    }

    private void addPalette(LinearLayout parent, JSONArray colors) {
        addSubheading(parent, "Палитра образа");
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Math.min(7, colors.length()); i++) {
            String value = colors.optString(i, "");
            int color;
            try { color = Color.parseColor(value); }
            catch (Exception e) { color = MainActivity.ACCENT; }
            LinearLayout swatch = new LinearLayout(a);
            swatch.setOrientation(LinearLayout.VERTICAL);
            View dot = new View(a);
            GradientDrawable shape = a.rounded(color, a.dp(12));
            shape.setStroke(a.dp(1), MainActivity.STROKE_SOFT);
            dot.setBackground(shape);
            swatch.addView(dot, new LinearLayout.LayoutParams(a.dp(38), a.dp(38)));
            TextView label = a.label(value, 8.5f, MainActivity.MUTED2);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(a.dp(42),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = a.dp(4);
            swatch.addView(label, llp);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.rightMargin = a.dp(8);
            row.addView(swatch, sp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(8);
        parent.addView(row, lp);
    }

    private void addText(LinearLayout parent, String text, float size, int color, int top) {
        TextView tv = a.label(text, size, color);
        tv.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        parent.addView(tv, lp);
    }

    private TextView button(String text, boolean primary, Runnable action) {
        TextView b = a.label(text, 12.5f, primary ? MainActivity.ACCENT_INK : MainActivity.INK);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        b.setPadding(a.dp(13), a.dp(12), a.dp(13), a.dp(12));
        b.setBackground(primary
                ? a.rounded(MainActivity.ACCENT, a.dp(99))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE, a.dp(99)));
        b.setClickable(true);
        b.setOnClickListener(v -> action.run());
        a.addPressEffect(b);
        return b;
    }

    private void addText(LinearLayout parent, String text, float size, int color, float topDp) {
        addText(parent, text, size, color, a.dp((int) topDp));
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
