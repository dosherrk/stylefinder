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

    static void show(MainActivity a, OutfitEngine.Item item) {
        ViewGroup host = (ViewGroup) a.getWindow().getDecorView().findViewById(android.R.id.content);
        if (host == null) return;

        FrameLayout overlay = new FrameLayout(a);
        overlay.setBackgroundColor(0xCC000000);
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

        ImageView image = new ImageView(a);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackground(a.rounded(0xFF0A0A0D, a.dp(16)));
        image.setClipToOutline(true);
        Photos.load(image, item.pid);
        box.addView(image, new LinearLayout.LayoutParams(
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
            button.setBackground(a.outlined(0x0AFFFFFF, MainActivity.STROKE_SOFT, a.dp(13)));
            button.setClickable(true);
            button.setOnClickListener(v -> a.openUrl(link.url(item)));
            a.addPressEffect(button);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = a.dp(7);
            box.addView(button, lp);
        }

        TextView close = a.label("Закрыть", 12.5f, MainActivity.MUTED);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, a.dp(16), 0, a.dp(3));
        close.setClickable(true);
        close.setOnClickListener(v -> a.dismissModalOverlay(overlay));
        a.addPressEffect(close);
        box.addView(close);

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
