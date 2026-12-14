package com.stylesense.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** Local profile page: latest successful analysis and saved favorites. */
final class ProfileTab {
    private static final int FAVORITE_OUTFITS = 0;
    private static final int FAVORITE_ITEMS = 1;

    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout root;

    ProfileTab(MainActivity a) {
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
        refresh();
    }

    View view() { return scroll; }

    void refresh() {
        root.removeAllViews();
        addHeader();
        addAccountCard();
        addDataSyncStatus();
        addLatestAnalysisCard();
        addFavoritesCards();

        TextView privacy = a.label(a.t("Сессия аккаунта хранится на устройстве в зашифрованном виде."),
                10.5f, MainActivity.MUTED2);
        LinearLayout.LayoutParams privacyLp = matchWrap();
        privacyLp.topMargin = a.dp(16);
        root.addView(privacy, privacyLp);
    }

    private void addHeader() {
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = a.label("Профиль", 29, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setLetterSpacing(-0.025f);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!LocalData.areAutomaticUpdatesEnabled(a)) {
            TextView manual = a.iconButton("↻", "Проверить обновления", a::manualUpdateCheck);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(a.dp(42), a.dp(42));
            mlp.rightMargin = a.dp(8);
            header.addView(manual, mlp);
        }
        TextView settings = a.iconButton("⚙", "Настройки", () -> SettingsSheet.show(a));
        header.addView(settings, new LinearLayout.LayoutParams(a.dp(42), a.dp(42)));
        root.addView(header);
    }

    private void addAccountCard() {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(16), a.dp(15), a.dp(16), a.dp(15));
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(21)));
        LinearLayout.LayoutParams cardLp = matchWrap();
        cardLp.topMargin = a.dp(15);
        root.addView(card, cardLp);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.label(a.t("Общий аккаунт StyleSense"), 15, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView accountIcon = a.label(a.auth != null && a.auth.isSignedIn() ? "●" : "○",
                17, a.auth != null && a.auth.isSignedIn() ? MainActivity.ACCENT : MainActivity.MUTED2);
        row.addView(accountIcon);
        card.addView(row);

        boolean signedIn = a.auth != null && a.auth.isSignedIn();
        TextView detail = a.label(signedIn ? a.auth.email()
                : a.t("Войдите или создайте аккаунт, чтобы синхронизировать данные и пользоваться примеркой."),
                11.5f, MainActivity.MUTED);
        detail.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams detailLp = matchWrap();
        detailLp.topMargin = a.dp(7);
        card.addView(detail, detailLp);

        TextView action = actionButton(a.t(signedIn ? "Управлять аккаунтом" : "Войти или зарегистрироваться"), true);
        LinearLayout.LayoutParams actionLp = matchWrap();
        actionLp.topMargin = a.dp(12);
        card.addView(action, actionLp);
        action.setOnClickListener(v -> AccountSheet.show(a));
    }

    private void addDataSyncStatus() {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(16)));
        LinearLayout.LayoutParams cardLp = matchWrap();
        cardLp.topMargin = a.dp(9);
        root.addView(card, cardLp);

        TextView status = a.label(a.userDataSync == null
                        ? a.t("Данные хранятся на устройстве до входа в аккаунт.")
                        : a.userDataSync.statusMessage(),
                11.5f, MainActivity.MUTED);
        status.setLineSpacing(a.dp(2), 1f);
        card.addView(status, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private void addLatestAnalysisCard() {
        JSONObject result = LocalData.latestAnalysis(a);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(18));
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(24)));
        LinearLayout.LayoutParams cardLp = matchWrap();
        cardLp.topMargin = a.dp(17);
        root.addView(card, cardLp);
        a.animateIn(card, 20);

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView eyebrow = a.label("ПОСЛЕДНИЙ УСПЕШНЫЙ АНАЛИЗ", 9.5f, MainActivity.MUTED2);
        eyebrow.setLetterSpacing(0.16f);
        eyebrow.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        top.addView(eyebrow, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView sparkle = a.label("✦", 20, MainActivity.ACCENT);
        top.addView(sparkle);
        card.addView(top);

        if (result == null || result.optString("style", "").trim().isEmpty()) {
            TextView empty = a.label("После успешного анализа здесь появится твой стиль.",
                    14, MainActivity.MUTED);
            empty.setLineSpacing(a.dp(3), 1f);
            LinearLayout.LayoutParams elp = matchWrap();
            elp.topMargin = a.dp(16);
            card.addView(empty, elp);
            TextView choose = actionButton("Определи стиль по фото  →", true);
            LinearLayout.LayoutParams clp = matchWrap();
            clp.topMargin = a.dp(16);
            card.addView(choose, clp);
            choose.setOnClickListener(v -> a.selectTab(MainActivity.TAB_PHOTO));
            return;
        }

        String style = result.optString("style", "Стиль определён");
        LinearLayout nameRow = new LinearLayout(a);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView styleName = a.label(style, 28, MainActivity.INK);
        styleName.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        styleName.setMaxLines(2);
        styleName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameRow.addView(styleName, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        int confidence = confidence(result.optDouble("confidence", 0));
        if (confidence > 0) {
            TextView score = a.label(confidence + "%", 14, MainActivity.ACCENT_INK);
            score.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            score.setGravity(Gravity.CENTER);
            score.setPadding(a.dp(12), a.dp(9), a.dp(12), a.dp(9));
            score.setBackground(a.rounded(MainActivity.ACCENT, a.dp(99)));
            LinearLayout.LayoutParams scoreLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, a.dp(38));
            scoreLp.leftMargin = a.dp(8);
            nameRow.addView(score, scoreLp);
        }
        LinearLayout.LayoutParams nlp = matchWrap();
        nlp.topMargin = a.dp(15);
        card.addView(nameRow, nlp);

        JSONArray palette = result.optJSONArray("palette");
        if (palette != null && palette.length() > 0) {
            LinearLayout swatches = new LinearLayout(a);
            swatches.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < Math.min(7, palette.length()); i++) {
                String value = palette.optString(i, "");
                int color;
                try { color = android.graphics.Color.parseColor(value); }
                catch (Exception ignored) { color = MainActivity.ACCENT; }
                View dot = new View(a);
                GradientDrawable shape = a.rounded(color, a.dp(12));
                shape.setStroke(a.dp(1), MainActivity.STROKE_SOFT);
                dot.setBackground(shape);
                LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(a.dp(28), a.dp(28));
                dp.rightMargin = a.dp(7);
                swatches.addView(dot, dp);
            }
            LinearLayout.LayoutParams swp = matchWrap();
            swp.topMargin = a.dp(14);
            card.addView(swatches, swp);
        }

        TextView open = actionButton("Посмотреть результат  →", false);
        LinearLayout.LayoutParams openLp = matchWrap();
        openLp.topMargin = a.dp(16);
        card.addView(open, openLp);
        open.setOnClickListener(v -> a.openLatestAnalysis());
        card.setClickable(true);
        card.setOnClickListener(v -> a.openLatestAnalysis());
        a.addPressEffect(card);
    }

    private void addFavoritesCards() {
        List<LocalData.FavoriteOutfit> outfits = LocalData.favoriteOutfits(a);
        List<OutfitEngine.Item> items = LocalData.favoriteItems(a);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = matchWrap();
        rowLp.topMargin = a.dp(15);
        root.addView(row, rowLp);

        View outfitCard = favoriteCard(FAVORITE_OUTFITS, outfits.size());
        row.addView(outfitCard, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View itemCard = favoriteCard(FAVORITE_ITEMS, items.size());
        LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        itemLp.leftMargin = a.dp(9);
        row.addView(itemCard, itemLp);
    }

    private View favoriteCard(int type, int count) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(14), a.dp(14), a.dp(12), a.dp(13));
        card.setMinimumHeight(a.dp(145));
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(21)));

        View icon = new FavoriteIcon(a, type == FAVORITE_OUTFITS);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(a.dp(34), a.dp(34));
        iconLp.bottomMargin = a.dp(12);
        card.addView(icon, iconLp);

        TextView title = a.label(type == FAVORITE_OUTFITS ? "Любимые аутфиты" : "Любимые вещи",
                13.5f, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(title);

        TextView quantity = a.label(count + " сохранено", 10.5f, MainActivity.MUTED2);
        LinearLayout.LayoutParams qlp = matchWrap();
        qlp.topMargin = a.dp(5);
        card.addView(quantity, qlp);

        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> {
            if (type == FAVORITE_OUTFITS) FavoritesSheet.showOutfits(a);
            else FavoritesSheet.showItems(a);
        });
        a.addPressEffect(card);
        return card;
    }

    private TextView actionButton(String text, boolean primary) {
        TextView button = a.label(text, 12.5f, primary ? MainActivity.ACCENT_INK : MainActivity.INK);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setGravity(Gravity.CENTER);
        button.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        button.setBackground(primary
                ? a.rounded(MainActivity.ACCENT, a.dp(99))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        button.setClickable(true);
        a.addPressEffect(button);
        return button;
    }

    private int confidence(double value) {
        if (value <= 0) return 0;
        return value <= 1 ? (int) Math.round(value * 100) : (int) Math.round(value);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static final class FavoriteIcon extends View {
        private final boolean outfit;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        FavoriteIcon(MainActivity a, boolean outfit) {
            super(a);
            this.outfit = outfit;
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setColor(MainActivity.ACCENT);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.9f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            if (outfit) {
                Path p = new Path();
                p.moveTo(cx, cy - 7 * d);
                p.cubicTo(cx - 1 * d, cy - 11 * d, cx + 5 * d, cy - 11 * d, cx + 4 * d, cy - 6 * d);
                p.lineTo(cx - 12 * d, cy + 5 * d);
                p.quadTo(cx - 13 * d, cy + 6 * d, cx - 11 * d, cy + 6 * d);
                p.lineTo(cx + 11 * d, cy + 6 * d);
                p.quadTo(cx + 13 * d, cy + 6 * d, cx + 12 * d, cy + 5 * d);
                canvas.drawPath(p, paint);
            } else {
                Path heart = new Path();
                heart.moveTo(cx, cy + 10 * d);
                heart.cubicTo(cx - 3 * d, cy + 7 * d, cx - 11 * d, cy + 1 * d, cx - 11 * d, cy - 4 * d);
                heart.cubicTo(cx - 11 * d, cy - 10 * d, cx - 3 * d, cy - 11 * d, cx, cy - 5 * d);
                heart.cubicTo(cx + 3 * d, cy - 11 * d, cx + 11 * d, cy - 10 * d, cx + 11 * d, cy - 4 * d);
                heart.cubicTo(cx + 11 * d, cy + 1 * d, cx + 3 * d, cy + 7 * d, cx, cy + 10 * d);
                canvas.drawPath(heart, paint);
            }
        }
    }
}
