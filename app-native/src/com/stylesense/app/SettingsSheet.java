package com.stylesense.app;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.Map;

/** Settings bottom sheet. Preferences stay local; provider keys are separately Keystore-encrypted. */
final class SettingsSheet {
    private final MainActivity a;
    private final FrameLayout overlay;
    private final LinearLayout sheet;
    private final Map<String, ProviderDraft> providerDrafts = new HashMap<>();

    private String selectedProvider;
    private LinearLayout providerOptions;
    private LinearLayout providerFields;
    private EditText keyInput;
    private EditText modelInput;
    private EditText endpointInput;
    private TextView keyStatus;
    private TextView configError;
    private TextView clearKeyAction;
    private ProviderDraft activeDraft;

    static void show(MainActivity a) {
        new SettingsSheet(a).show();
    }

    private SettingsSheet(MainActivity a) {
        this.a = a;
        selectedProvider = ProviderConfig.provider(a);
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

        addProviderSection(content);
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

    private void addProviderSection(LinearLayout parent) {
        TextView section = a.label("AI-ПРОВАЙДЕР", 10.5f, MainActivity.MUTED2);
        section.setLetterSpacing(0.16f);
        section.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams sectionLp = matchWrap();
        sectionLp.topMargin = a.dp(15);
        parent.addView(section, sectionLp);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(13), a.dp(13), a.dp(13), a.dp(13));
        card.setBackground(a.outlined(MainActivity.CARD2, MainActivity.STROKE_SOFT, a.dp(18)));
        LinearLayout.LayoutParams cardLp = matchWrap();
        cardLp.topMargin = a.dp(8);
        parent.addView(card, cardLp);

        TextView title = a.label("Выбери, чем анализировать фото", 13, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(title);
        TextView intro = a.label("По умолчанию используется встроенный анализ StyleSense.",
                10.5f, MainActivity.MUTED2);
        intro.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams introLp = matchWrap();
        introLp.topMargin = a.dp(4);
        card.addView(intro, introLp);

        providerOptions = new LinearLayout(a);
        providerOptions.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams choicesLp = matchWrap();
        choicesLp.topMargin = a.dp(11);
        card.addView(providerOptions, choicesLp);
        renderProviderOptions();

        providerFields = new LinearLayout(a);
        providerFields.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams fieldsLp = matchWrap();
        fieldsLp.topMargin = a.dp(9);
        card.addView(providerFields, fieldsLp);
        renderProviderFields();
    }

    private void renderProviderOptions() {
        if (providerOptions == null) return;
        providerOptions.removeAllViews();
        providerOptions.addView(providerOption(ProviderConfig.BUILTIN, "StyleSense · встроенный"), matchWrap());
        addOptionPair(ProviderConfig.GEMINI, "Gemini", ProviderConfig.OPENAI, "OpenAI");
        addOptionPair(ProviderConfig.CLAUDE, "Claude", ProviderConfig.CUSTOM, "Совместимый API");
    }

    private void addOptionPair(String firstId, String firstTitle, String secondId, String secondTitle) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = matchWrap();
        rowLp.topMargin = a.dp(7);
        providerOptions.addView(row, rowLp);
        row.addView(providerOption(firstId, firstTitle), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView second = providerOption(secondId, secondTitle);
        LinearLayout.LayoutParams secondLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        secondLp.leftMargin = a.dp(7);
        row.addView(second, secondLp);
    }

    private TextView providerOption(String provider, String title) {
        boolean active = provider.equals(selectedProvider);
        TextView option = a.label("", 11.5f, active ? MainActivity.ACCENT_INK : MainActivity.MUTED);
        option.setText((active ? "✓  " : "") + a.t(title));
        option.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        option.setGravity(Gravity.CENTER_VERTICAL);
        option.setMinHeight(a.dp(43));
        option.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));
        option.setMaxLines(2);
        option.setBackground(active
                ? a.outlined(MainActivity.ACCENT, MainActivity.STROKE, a.dp(13))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(13)));
        option.setClickable(true);
        option.setOnClickListener(v -> {
            if (provider.equals(selectedProvider)) return;
            captureProviderDraft();
            selectedProvider = provider;
            renderProviderOptions();
            renderProviderFields();
        });
        a.addPressEffect(option);
        return option;
    }

    private void renderProviderFields() {
        if (providerFields == null) return;
        providerFields.removeAllViews();
        keyInput = null;
        modelInput = null;
        endpointInput = null;
        keyStatus = null;
        configError = null;
        clearKeyAction = null;
        activeDraft = null;

        if (ProviderConfig.BUILTIN.equals(selectedProvider)) {
            TextView info = a.label("Запрос идёт через встроенный анализ StyleSense. Личный API-ключ не нужен.",
                    10.5f, MainActivity.MUTED);
            info.setLineSpacing(a.dp(2), 1f);
            providerFields.addView(info, matchWrap());
            addProviderSaveButton();
            return;
        }

        activeDraft = draftFor(selectedProvider);
        TextView privacy = a.label("Фото отправляется напрямую выбранному API. API-ключ шифруется Android Keystore и не передаётся через Supabase.",
                10.5f, MainActivity.MUTED);
        privacy.setLineSpacing(a.dp(2), 1f);
        providerFields.addView(privacy, matchWrap());

        if (ProviderConfig.CUSTOM.equals(selectedProvider)) {
            addFieldLabel("Адрес API (HTTPS)");
            endpointInput = inputField("Например, https://example.com/v1", false);
            endpointInput.setText(activeDraft.endpoint);
            providerFields.addView(endpointInput, fieldLp());
        }

        addFieldLabel("Модель");
        modelInput = inputField("ID модели с поддержкой изображений", false);
        modelInput.setText(activeDraft.model);
        providerFields.addView(modelInput, fieldLp());

        addFieldLabel("API-ключ");
        keyInput = inputField("Вставь ключ; пустое поле оставит текущий", true);
        if (ProviderConfig.hasApiKey(a, selectedProvider)) {
            keyInput.setHint(a.t("Ключ сохранён. Введи новый, чтобы заменить его."));
        }
        if (activeDraft.keyDraft != null && !activeDraft.keyDraft.isEmpty()) {
            keyInput.setText(activeDraft.keyDraft);
        }
        providerFields.addView(keyInput, fieldLp());

        keyStatus = a.label("", 10, MainActivity.MUTED2);
        LinearLayout.LayoutParams statusLp = matchWrap();
        statusLp.topMargin = a.dp(5);
        providerFields.addView(keyStatus, statusLp);
        keyInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (activeDraft != null) activeDraft.keyDraft = s == null ? "" : s.toString();
                updateKeyStatus();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        updateKeyStatus();

        clearKeyAction = a.label("Удалить сохранённый ключ", 10.5f, MainActivity.ERROR);
        LinearLayout.LayoutParams clearLp = matchWrap();
        clearLp.topMargin = a.dp(5);
        providerFields.addView(clearKeyAction, clearLp);
        if (!ProviderConfig.hasApiKey(a, selectedProvider)) clearKeyAction.setVisibility(View.GONE);
        clearKeyAction.setClickable(true);
        clearKeyAction.setOnClickListener(v -> {
            if (activeDraft == null) return;
            activeDraft.clearSavedKey = true;
            if (keyInput != null) keyInput.setText("");
            clearKeyAction.setVisibility(View.GONE);
            updateKeyStatus();
        });

        configError = a.label("", 10.5f, MainActivity.ERROR);
        configError.setVisibility(View.GONE);
        LinearLayout.LayoutParams errorLp = matchWrap();
        errorLp.topMargin = a.dp(7);
        providerFields.addView(configError, errorLp);

        if (ProviderConfig.GEMINI.equals(selectedProvider)) {
            addModelNote("Ключ Gemini создаётся в Google AI Studio.");
        } else if (ProviderConfig.OPENAI.equals(selectedProvider)) {
            addModelNote("Нужен API-ключ OpenAI с доступом к выбранной модели.");
        } else if (ProviderConfig.CLAUDE.equals(selectedProvider)) {
            addModelNote("Нужен API-ключ Anthropic с доступом к выбранной модели.");
        } else {
            addModelNote("Укажи HTTPS base URL и модель OpenAI Chat Completions-совместимого API.");
        }
        addProviderSaveButton();
    }

    private ProviderDraft draftFor(String provider) {
        ProviderDraft draft = providerDrafts.get(provider);
        if (draft != null) return draft;
        draft = new ProviderDraft();
        draft.model = ProviderConfig.model(a, provider);
        draft.endpoint = ProviderConfig.endpoint(a, provider);
        providerDrafts.put(provider, draft);
        return draft;
    }

    private void captureProviderDraft() {
        if (activeDraft == null) return;
        if (modelInput != null) activeDraft.model = modelInput.getText().toString().trim();
        if (endpointInput != null) activeDraft.endpoint = endpointInput.getText().toString().trim();
        if (keyInput != null) activeDraft.keyDraft = keyInput.getText().toString();
    }

    private void addFieldLabel(String value) {
        TextView label = a.label(value, 10.5f, MainActivity.MUTED2);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = a.dp(10);
        providerFields.addView(label, lp);
    }

    private void addModelNote(String value) {
        TextView hint = a.label(value, 9.5f, MainActivity.MUTED2);
        hint.setLineSpacing(a.dp(1), 1f);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = a.dp(6);
        providerFields.addView(hint, lp);
    }

    private EditText inputField(String hint, boolean secret) {
        EditText input = new EditText(a);
        input.setSingleLine(true);
        input.setTextSize(12.5f);
        input.setTextColor(MainActivity.INK);
        input.setHintTextColor(MainActivity.MUTED2);
        input.setPadding(a.dp(11), a.dp(9), a.dp(11), a.dp(9));
        input.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(12)));
        input.setHint(a.t(hint));
        if (secret) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            input.setTransformationMethod(PasswordTransformationMethod.getInstance());
            input.setHorizontallyScrolling(true);
            if (Build.VERSION.SDK_INT >= 26) input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        } else {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        }
        return input;
    }

    private void updateKeyStatus() {
        if (keyStatus == null || activeDraft == null) return;
        String entered = keyInput == null ? activeDraft.keyDraft : keyInput.getText().toString();
        String status;
        if (entered != null && !entered.trim().isEmpty()) {
            status = "Новый ключ будет зашифрован и сохранён на устройстве.";
        } else if (activeDraft.clearSavedKey) {
            status = "Сохранённый ключ будет удалён при нажатии «Сохранить».";
        } else if (ProviderConfig.hasApiKey(a, selectedProvider)) {
            status = "Ключ сохранён локально в зашифрованном виде.";
        } else {
            status = "Ключ ещё не добавлен. Без него анализ не запустится.";
        }
        keyStatus.setText(a.t(status));
    }

    private void addProviderSaveButton() {
        TextView save = a.label("Сохранить настройки AI", 12, MainActivity.ACCENT_INK);
        save.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        save.setGravity(Gravity.CENTER);
        save.setPadding(a.dp(13), a.dp(11), a.dp(13), a.dp(11));
        save.setBackground(a.rounded(MainActivity.ACCENT, a.dp(99)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(11);
        providerFields.addView(save, lp);
        save.setClickable(true);
        save.setOnClickListener(v -> saveProviderSettings());
        a.addPressEffect(save);
    }

    private void saveProviderSettings() {
        if (ProviderConfig.BUILTIN.equals(selectedProvider)) {
            ProviderConfig.saveSettings(a, ProviderConfig.BUILTIN, "", "");
            a.refreshPhotoViews();
            Toast.makeText(a, a.t("Настройки AI сохранены."), Toast.LENGTH_SHORT).show();
            renderProviderOptions();
            return;
        }

        captureProviderDraft();
        String model = modelInput == null ? "" : modelInput.getText().toString().trim();
        if (model.isEmpty()) model = ProviderConfig.defaultModel(selectedProvider);
        String endpoint = endpointInput == null ? "" : endpointInput.getText().toString().trim();
        if (ProviderConfig.CUSTOM.equals(selectedProvider)) {
            try {
                endpoint = ProviderConfig.normalizeCustomBaseUrl(endpoint);
                if (model.isEmpty()) {
                    showConfigError("Укажи ID модели OpenAI-совместимого API.");
                    return;
                }
            } catch (IllegalArgumentException e) {
                showConfigError(e.getMessage());
                return;
            }
        }

        String newKey = keyInput == null ? "" : keyInput.getText().toString().trim();
        try {
            if (!newKey.isEmpty()) {
                ProviderConfig.saveApiKey(a, selectedProvider, newKey);
            } else if (activeDraft != null && activeDraft.clearSavedKey) {
                ProviderConfig.clearApiKey(a, selectedProvider);
            }
            ProviderConfig.saveSettings(a, selectedProvider, model, endpoint);
            if (activeDraft != null) {
                activeDraft.model = model;
                activeDraft.endpoint = endpoint;
                activeDraft.keyDraft = "";
                activeDraft.clearSavedKey = false;
            }
            if (keyInput != null) keyInput.setText("");
            if (clearKeyAction != null && ProviderConfig.hasApiKey(a, selectedProvider)) {
                clearKeyAction.setVisibility(View.VISIBLE);
            } else if (clearKeyAction != null) {
                clearKeyAction.setVisibility(View.GONE);
            }
            if (configError != null) configError.setVisibility(View.GONE);
            updateKeyStatus();
            renderProviderOptions();
            a.refreshPhotoViews();
            Toast.makeText(a, a.t("Настройки AI сохранены."), Toast.LENGTH_SHORT).show();
        } catch (ProviderConfig.KeyStorageException e) {
            showConfigError(e.getMessage());
        }
    }

    private void showConfigError(String message) {
        if (configError == null) return;
        configError.setText(a.t(message == null ? "Не удалось сохранить настройки AI." : message));
        configError.setVisibility(View.VISIBLE);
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
        int height = Math.min((int) (a.getResources().getDisplayMetrics().heightPixels * 0.84f), a.dp(740));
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

    private LinearLayout.LayoutParams fieldLp() {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = a.dp(5);
        return lp;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static final class ProviderDraft {
        String model = "";
        String endpoint = "";
        String keyDraft = "";
        boolean clearSavedKey;
    }

    private interface ToggleListener { void onChanged(boolean checked); }
}
