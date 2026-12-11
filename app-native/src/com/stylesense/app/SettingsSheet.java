package com.stylesense.app;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Settings bottom sheet. Preference values are persisted locally. */
final class SettingsSheet {
    private final MainActivity a;
    private final FrameLayout overlay;
    private final LinearLayout sheet;

    static void show(MainActivity a) {
        new SettingsSheet(a).show();
    }

    private SettingsSheet(MainActivity a) {
        this.a = a;
        overlay = new FrameLayout(a);
        overlay.setBackgroundColor(MainActivity.DIM);
        overlay.setClickable(true);
        overlay.setFocusableInTouchMode(true);
        overlay.setOnClickListener(v -> a.dismissModalOverlay(overlay));

        sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(24)));
        sheet.setPadding(a.dp(18), a.dp(17), a.dp(18), a.dp(18));
        sheet.setOnClickListener(v -> {});

        buildContent();
    }

    private void buildContent() {
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.label("Настройки", 23, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = a.iconButton("×", "Закрыть", () -> a.dismissModalOverlay(overlay));
        header.addView(close, new LinearLayout.LayoutParams(a.dp(38), a.dp(38)));
        sheet.addView(header);

        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = a.dp(10);
        sheet.addView(scroll, scrollLp);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(toggleRow("Светлая тема", "Светлая палитра интерфейса",
                LocalData.isLightTheme(a), checked -> {
                    LocalData.setLightTheme(a, checked);
                    a.refreshAppearance(true);
                }));

        content.addView(toggleRow("Автоматически проверять обновления",
                "При включении приложение проверяет новые версии при запуске.",
                LocalData.areAutomaticUpdatesEnabled(a), checked -> {
                    LocalData.setAutomaticUpdatesEnabled(a, checked);
                    a.onAutoUpdatesChanged();
                }));

        addLanguageRow(content);
        addVersionRow(content);
    }

    private View toggleRow(String title, String description, boolean checked,
                           ToggleListener listener) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(13), a.dp(13), a.dp(12), a.dp(13));
        row.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(17)));
        LinearLayout.LayoutParams rowLp = matchWrap();
        rowLp.topMargin = a.dp(8);
        row.setLayoutParams(rowLp);

        LinearLayout copy = new LinearLayout(a);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView label = a.label(title, 13, MainActivity.INK);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        copy.addView(label);
        TextView hint = a.label(description, 10.5f, MainActivity.MUTED2);
        hint.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams hintLp = matchWrap();
        hintLp.topMargin = a.dp(4);
        copy.addView(hint, hintLp);
        row.addView(copy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch toggle = new Switch(a);
        toggle.setTextOn("");
        toggle.setTextOff("");
        toggle.setChecked(checked);
        if (Build.VERSION.SDK_INT >= 21) {
            int[][] states = new int[][]{
                    new int[]{android.R.attr.state_checked},
                    new int[]{}
            };
            int[] thumb = new int[]{MainActivity.ACCENT, MainActivity.MUTED2};
            int[] track = new int[]{MainActivity.ACCENT, MainActivity.STROKE};
            toggle.setThumbTintList(new ColorStateList(states, thumb));
            toggle.setTrackTintList(new ColorStateList(states, track));
        }
        LinearLayout.LayoutParams switchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        switchLp.leftMargin = a.dp(8);
        row.addView(toggle, switchLp);
        toggle.setOnCheckedChangeListener((button, value) -> listener.onChanged(value));
        row.setClickable(true);
        row.setOnClickListener(v -> toggle.setChecked(!toggle.isChecked()));
        return row;
    }

    private void addLanguageRow(LinearLayout parent) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(13), a.dp(13), a.dp(13), a.dp(13));
        card.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(17)));
        LinearLayout.LayoutParams cardLp = matchWrap();
        cardLp.topMargin = a.dp(8);
        parent.addView(card, cardLp);

        TextView title = a.label("Язык интерфейса", 13, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(title);
        LinearLayout choices = new LinearLayout(a);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams choicesLp = matchWrap();
        choicesLp.topMargin = a.dp(10);
        card.addView(choices, choicesLp);
        addLanguageChoice(choices, "Русский", "ru");
        addLanguageChoice(choices, "English", "en");
    }

    private void addLanguageChoice(LinearLayout parent, String label, String value) {
        boolean active = value.equals(LocalData.language(a));
        TextView choice = a.label(label, 12, active ? MainActivity.ACCENT_INK : MainActivity.MUTED);
        choice.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        choice.setGravity(Gravity.CENTER);
        choice.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10));
        choice.setBackground(active
                ? a.rounded(MainActivity.ACCENT, a.dp(99))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        choice.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (parent.getChildCount() > 0) lp.leftMargin = a.dp(8);
        parent.addView(choice, lp);
        choice.setOnClickListener(v -> {
            if (value.equals(LocalData.language(a))) return;
            LocalData.setLanguage(a, value);
            a.refreshAppearance(true);
        });
        a.addPressEffect(choice);
    }

    private void addVersionRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(13), a.dp(13), a.dp(13), a.dp(13));
        row.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(17)));
        LinearLayout.LayoutParams rowLp = matchWrap();
        rowLp.topMargin = a.dp(8);
        parent.addView(row, rowLp);

        LinearLayout copy = new LinearLayout(a);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView title = a.label("Версия приложения", 12.5f, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        copy.addView(title);
        TextView hint = a.label("Нажми, чтобы проверить обновления", 10.5f, MainActivity.MUTED2);
        LinearLayout.LayoutParams hintLp = matchWrap();
        hintLp.topMargin = a.dp(3);
        copy.addView(hint, hintLp);
        row.addView(copy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView version = a.label(a.installedVersionName(), 12, MainActivity.ACCENT);
        version.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(version);
        row.setClickable(true);
        row.setOnClickListener(v -> a.manualUpdateCheck());
        a.addPressEffect(row);
    }

    private void show() {
        ViewGroup host = (ViewGroup) a.getWindow().getDecorView().findViewById(android.R.id.content);
        if (host == null) return;
        int height = Math.min((int) (a.getResources().getDisplayMetrics().heightPixels * 0.78f), a.dp(670));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM);
        params.setMargins(a.dp(9), 0, a.dp(9), a.dp(5));
        overlay.addView(sheet, params);
        overlay.setAlpha(0f);
        sheet.setTranslationY(a.dp(24));
        host.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        a.registerModalOverlay(overlay);
        overlay.requestFocus();
        overlay.animate().alpha(1f).setDuration(190).start();
        sheet.animate().translationY(0f).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private interface ToggleListener { void onChanged(boolean checked); }
}
