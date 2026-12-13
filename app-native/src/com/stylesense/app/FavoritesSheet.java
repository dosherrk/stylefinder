package com.stylesense.app;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** On-device favorite lists for saved outfits and catalog items. */
final class FavoritesSheet {
    private static final int ITEMS = 0;
    private static final int OUTFITS = 1;

    private final MainActivity a;
    private final int type;
    private final FrameLayout overlay;
    private final LinearLayout list;

    static void showItems(MainActivity a) { new FavoritesSheet(a, ITEMS); }
    static void showOutfits(MainActivity a) { new FavoritesSheet(a, OUTFITS); }

    private FavoritesSheet(MainActivity a, int type) {
        this.a = a;
        this.type = type;
        overlay = new FrameLayout(a);
        overlay.setBackgroundColor(MainActivity.DIM);
        overlay.setClickable(true);
        overlay.setFocusableInTouchMode(true);
        overlay.setOnClickListener(v -> a.dismissModalOverlay(overlay));

        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(22)));
        sheet.setPadding(a.dp(16), a.dp(15), a.dp(16), a.dp(14));
        sheet.setOnClickListener(v -> {});

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.label(type == ITEMS ? "Любимые вещи" : "Любимые аутфиты",
                21, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = a.iconButton("×", "Закрыть", () -> a.dismissModalOverlay(overlay));
        header.addView(close, new LinearLayout.LayoutParams(a.dp(38), a.dp(38)));
        sheet.addView(header);

        ScrollView scroller = new ScrollView(a);
        scroller.setFillViewport(false);
        scroller.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = a.dp(10);
        sheet.addView(scroller, scrollLp);
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        render();

        int height = Math.min((int) (a.getResources().getDisplayMetrics().heightPixels * 0.88f), a.dp(760));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM);
        params.setMargins(a.dp(9), 0, a.dp(9), a.dp(5));
        overlay.addView(sheet, params);
        overlay.setAlpha(0f);
        sheet.setTranslationY(a.dp(24));
        ViewGroup host = (ViewGroup) a.getWindow().getDecorView().findViewById(android.R.id.content);
        if (host == null) return;
        host.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        a.registerModalOverlay(overlay);
        overlay.requestFocus();
        overlay.animate().alpha(1f).setDuration(190).start();
        sheet.animate().translationY(0f).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
    }

    private void render() {
        list.removeAllViews();
        if (type == ITEMS) renderItems(); else renderOutfits();
    }

    private void renderItems() {
        List<OutfitEngine.Item> items = LocalData.favoriteItems(a);
        if (items.isEmpty()) {
            addEmpty("Сохранённых вещей пока нет");
            return;
        }
        for (OutfitEngine.Item item : items) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
            row.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(17)));
            LinearLayout.LayoutParams rowLp = matchWrap();
            rowLp.bottomMargin = a.dp(8);
            list.addView(row, rowLp);

            ImageView image = new ImageView(a);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(12)));
            image.setClipToOutline(true);
            Photos.load(image, item.pid);
            LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(a.dp(58), a.dp(72));
            imageLp.rightMargin = a.dp(10);
            row.addView(image, imageLp);

            LinearLayout copy = new LinearLayout(a);
            copy.setOrientation(LinearLayout.VERTICAL);
            TextView brand = a.label(item.brand, 9.5f, MainActivity.MUTED2);
            brand.setSingleLine(true);
            brand.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(brand);
            TextView name = a.label(item.name, 12.5f, MainActivity.INK);
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nameLp = matchWrap();
            nameLp.topMargin = a.dp(3);
            copy.addView(name, nameLp);
            row.addView(copy, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView remove = a.label("♥", 22, MainActivity.ACCENT);
            remove.setGravity(Gravity.CENTER);
            remove.setContentDescription(a.t("Удалить из избранного"));
            LinearLayout.LayoutParams removeLp = new LinearLayout.LayoutParams(a.dp(38), a.dp(40));
            removeLp.leftMargin = a.dp(5);
            row.addView(remove, removeLp);
            remove.setOnClickListener(v -> {
                LocalData.removeFavoriteItem(a, item.pid);
                a.refreshFavoritesUi();
                render();
            });
            a.addPressEffect(remove);

            row.setClickable(true);
            row.setOnClickListener(v -> ItemSheet.show(a, item));
            a.addPressEffect(row);
        }
    }

    private void renderOutfits() {
        List<LocalData.FavoriteOutfit> outfits = LocalData.favoriteOutfits(a);
        if (outfits.isEmpty()) {
            addEmpty("Сохранённых образов пока нет");
            return;
        }
        for (LocalData.FavoriteOutfit outfit : outfits) {
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(a.dp(13), a.dp(12), a.dp(12), a.dp(12));
            card.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(18)));
            LinearLayout.LayoutParams cardLp = matchWrap();
            cardLp.bottomMargin = a.dp(9);
            list.addView(card, cardLp);

            LinearLayout header = new LinearLayout(a);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView style = a.label(canonicalStyleName(outfit), 14, MainActivity.INK);
            style.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            style.setMaxLines(2);
            style.setEllipsize(android.text.TextUtils.TruncateAt.END);
            header.addView(style, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView remove = a.label("♥", 21, MainActivity.ACCENT);
            remove.setGravity(Gravity.CENTER);
            remove.setContentDescription(a.t("Удалить образ из избранного"));
            header.addView(remove, new LinearLayout.LayoutParams(a.dp(36), a.dp(38)));
            card.addView(header);
            remove.setOnClickListener(v -> {
                LocalData.removeFavoriteOutfit(a, outfit.id);
                a.refreshFavoritesUi();
                render();
            });
            a.addPressEffect(remove);

            String date = "";
            if (outfit.savedAt > 0) {
                try { date = DateFormat.getDateInstance(DateFormat.MEDIUM,
                        LocalData.isEnglish(a) ? Locale.US : new Locale("ru", "RU"))
                        .format(new Date(outfit.savedAt)); }
                catch (Exception ignored) {}
            }
            TextView meta = a.label(outfit.items.size() + " вещей" + (date.isEmpty() ? "" : " · " + date),
                    10.5f, MainActivity.MUTED2);
            LinearLayout.LayoutParams metaLp = matchWrap();
            metaLp.topMargin = a.dp(3);
            card.addView(meta, metaLp);

            for (OutfitEngine.Item item : outfit.items) {
                LinearLayout itemRow = new LinearLayout(a);
                itemRow.setOrientation(LinearLayout.HORIZONTAL);
                itemRow.setGravity(Gravity.CENTER_VERTICAL);
                ImageView image = new ImageView(a);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(8)));
                image.setClipToOutline(true);
                Photos.load(image, item.pid);
                LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(a.dp(34), a.dp(42));
                imageLp.rightMargin = a.dp(8);
                itemRow.addView(image, imageLp);
                TextView name = a.label(item.name, 11.5f, MainActivity.MUTED);
                name.setMaxLines(2);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                itemRow.addView(name, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                LinearLayout.LayoutParams itemLp = matchWrap();
                itemLp.topMargin = a.dp(7);
                card.addView(itemRow, itemLp);
            }
        }
    }

    private String canonicalStyleName(LocalData.FavoriteOutfit outfit) {
        List<Store.Style> styles = Store.get().styles;
        if (outfit != null) {
            for (Store.Style style : styles) {
                if (style.id.equals(outfit.styleId)) return a.t(style.name);
            }
            String savedName = normalizeStyleName(outfit.styleName);
            if (!savedName.isEmpty()) {
                for (Store.Style style : styles) {
                    if (savedName.equals(normalizeStyleName(style.name))) return a.t(style.name);
                }
            }
        }
        for (Store.Style style : styles) if ("casual".equals(style.id)) return a.t(style.name);
        return a.t("Casual");
    }

    private static String normalizeStyleName(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9а-я]+", "");
    }

    private void addEmpty(String text) {
        LinearLayout empty = new LinearLayout(a);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(a.dp(16), a.dp(38), a.dp(16), a.dp(38));
        empty.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(18)));
        TextView icon = a.label(type == ITEMS ? "♡" : "⌁", 28, MainActivity.MUTED2);
        icon.setGravity(Gravity.CENTER);
        empty.addView(icon);
        TextView message = a.label(text, 13, MainActivity.MUTED);
        message.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams messageLp = matchWrap();
        messageLp.topMargin = a.dp(10);
        empty.addView(message, messageLp);
        list.addView(empty, matchWrap());
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
