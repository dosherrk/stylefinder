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

import java.util.List;

/** Карточка вещи: фото, название и поисковые ссылки в магазинах без цен. */
final class ItemSheet {

    private ItemSheet() {}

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

    static void show(MainActivity a, OutfitEngine.Item item) {
        ViewGroup host = (ViewGroup) a.getWindow().getDecorView().findViewById(android.R.id.content);
        if (host == null) return;

        FrameLayout overlay = new FrameLayout(a);
        overlay.setBackgroundColor(MainActivity.DIM);
        overlay.setClickable(true);
        overlay.setFocusableInTouchMode(true);
        overlay.setOnClickListener(v -> a.dismissModalOverlay(overlay));

        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(false);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(22)));
        box.setPadding(a.dp(17), a.dp(17), a.dp(17), a.dp(20));
        box.setOnClickListener(v -> {});

        FrameLayout imageFrame = new FrameLayout(a);
        imageFrame.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(18)));
        imageFrame.setClipToOutline(true);
        imageFrame.setClipChildren(true);

        ImageView image = new ImageView(a);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imageFrame.addView(image, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Photos.load(image, item.pid);

        TextView closeButton = a.label("×", 25, 0xFFFFFFFF);
        closeButton.setGravity(Gravity.CENTER);
        closeButton.setIncludeFontPadding(false);
        closeButton.setContentDescription(a.t("Закрыть"));
        closeButton.setBackground(a.outlined(0xC9000000, 0x80FFFFFF, a.dp(99)));
        closeButton.setElevation(a.dp(2));
        closeButton.setClickable(true);
        closeButton.setFocusable(true);
        closeButton.setOnClickListener(v -> a.dismissModalOverlay(overlay));
        a.addPressEffect(closeButton);
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(
                a.dp(42), a.dp(42), Gravity.TOP | Gravity.RIGHT);
        closeLp.topMargin = a.dp(9);
        closeLp.rightMargin = a.dp(9);
        imageFrame.addView(closeButton, closeLp);

        box.addView(imageFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(280)));

        TextView category = a.label(item.catName().toUpperCase(), 9.5f, MainActivity.MUTED2);
        category.setLetterSpacing(0.18f);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = a.dp(14);
        box.addView(category, clp);

        TextView name = a.label(item.name, 20, MainActivity.INK);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = a.dp(4);
        box.addView(name, nlp);

        TextView brand = a.label(item.brand, 13, MainActivity.MUTED);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = a.dp(5);
        box.addView(brand, blp);

        String styleLabels = styleLabelText(item.tags);
        if (!styleLabels.isEmpty()) {
            TextView styles = a.label(styleLabels, 11.5f, MainActivity.ACCENT_INK);
            LinearLayout.LayoutParams stylesLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stylesLp.topMargin = a.dp(6);
            box.addView(styles, stylesLp);
        }

        TextView favorite = a.label("", 12.5f, MainActivity.INK);
        favorite.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        favorite.setGravity(Gravity.CENTER);
        favorite.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        favorite.setBackground(a.outlined(MainActivity.SOFT_FILL,
                MainActivity.STROKE_SOFT, a.dp(99)));
        favorite.setClickable(true);
        Runnable updateFavorite = () -> {
            boolean saved = LocalData.isFavoriteItem(a, item.pid);
            favorite.setText((saved ? "♥  " : "♡  ")
                    + a.t(saved ? "В избранном" : "Добавить в избранное"));
            favorite.setTextColor(saved ? MainActivity.ACCENT : MainActivity.INK);
            favorite.setContentDescription(a.t(saved ? "Удалить из избранного" : "Добавить в избранное"));
        };
        updateFavorite.run();
        favorite.setOnClickListener(v -> {
            LocalData.toggleFavoriteItem(a, item);
            updateFavorite.run();
            a.refreshFavoritesUi();
        });
        a.addPressEffect(favorite);
        LinearLayout.LayoutParams favoriteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        favoriteLp.topMargin = a.dp(13);
        box.addView(favorite, favoriteLp);

        TextView where = a.label("НАЙТИ ПО НАЗВАНИЮ", 10, MainActivity.MUTED2);
        where.setLetterSpacing(0.18f);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = a.dp(20);
        box.addView(where, wlp);

        List<StoreLinks.Link> stores = StoreLinks.forItem(item);
        for (StoreLinks.Link link : stores) {
            TextView button = a.label(link.name + "  →", 13, MainActivity.INK);
            button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            button.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
            button.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(13)));
            button.setClickable(true);
            button.setOnClickListener(v -> a.openUrl(link.url(item)));
            a.addPressEffect(button);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = a.dp(7);
            box.addView(button, lp);
        }

        scroll.addView(box);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        slp.setMargins(a.dp(12), a.dp(28), a.dp(12), a.dp(12));
        overlay.addView(scroll, slp);
        overlay.setAlpha(0f);
        scroll.setTranslationY(a.dp(18));
        host.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        a.registerModalOverlay(overlay);
        overlay.requestFocus();
        overlay.animate().alpha(1f).setDuration(190).start();
        scroll.animate().translationY(0f).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.45f)).start();
    }
}
