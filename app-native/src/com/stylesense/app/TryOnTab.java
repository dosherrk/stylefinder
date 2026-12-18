package com.stylesense.app;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native try-on screen. The server independently enforces the tester allowlist and quota. */
final class TryOnTab {
    private static final String[] SEASONS = {"", "spring", "summer", "autumn", "winter"};
    private static final String[] SEASON_LABELS = {
            "Не выбран", "Весна", "Лето", "Осень", "Зима"
    };
    private static final String[] BACKGROUNDS = {"studio", "moscow_city", "park", "japanese_school"};
    private static final String[] BACKGROUND_LABELS = {
            "Студия", "Город — Москва-Сити", "Парк", "Японская школа"
    };
    private static final String[] SCENE_TIME_VALUES = {
            TryOnClient.SCENE_TIME_DAY, TryOnClient.SCENE_TIME_EVENING
    };
    private static final String[] SCENE_TIME_LABELS = {"День", "Вечер"};

    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout root;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<String> selectedPhotoIds = new HashSet<>();
    private String outfitSignature = "";
    private String sceneSeason = "";
    private String sceneBackground = "studio";
    private String sceneTime = TryOnClient.SCENE_TIME_DAY;
    private Bitmap sourcePhoto;
    private Bitmap resultBitmap;
    private String resultUrl = "";
    private String statusMessage = "";
    private boolean statusError;
    private boolean consented;
    private boolean busy;
    private boolean shuttingDown;
    private String turnstileToken = "";

    TryOnTab(MainActivity activity) {
        a = activity;
        scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        scroll.setClipToPadding(false);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(30));
        root.setClipToPadding(false);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refresh();
    }

    View view() { return scroll; }

    void refresh() {
        if (shuttingDown) return;
        syncSourceSelection();
        if (sourcePhoto != a.selectedPhoto) {
            sourcePhoto = a.selectedPhoto;
            clearResult();
        }
        int oldY = scroll.getScrollY();
        root.removeAllViews();

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.label("Визуальная примерка", 27, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setLetterSpacing(-0.025f);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView account = a.label(a.auth != null && a.auth.isSignedIn() ? "●" : "○", 18,
                a.auth != null && a.auth.isSignedIn() ? MainActivity.ACCENT : MainActivity.MUTED2);
        account.setGravity(Gravity.CENTER);
        account.setContentDescription(a.t("Аккаунт"));
        account.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        account.setClickable(true);
        account.setOnClickListener(v -> AccountSheet.show(a));
        header.addView(account, new LinearLayout.LayoutParams(a.dp(42), a.dp(42)));
        root.addView(header);

        TextView description = a.label("Примерьте собранный образ на своё фото. Нужны общий аккаунт StyleSense и интернет.",
                12.5f, MainActivity.MUTED);
        description.setLineSpacing(a.dp(3), 1f);
        LinearLayout.LayoutParams descriptionLp = matchWrap();
        descriptionLp.topMargin = a.dp(7);
        root.addView(description, descriptionLp);

        addAccountPanel();
        addPersonPhotoPanel();
        addOutfitPanel();
        addScenePanel();
        addConsentPanel();
        addGateNotice();
        addGenerateButton();
        addStatus();
        addResultPanel();
        scroll.post(() -> scroll.scrollTo(0, Math.min(oldY, Math.max(0, root.getHeight() - scroll.getHeight()))));
    }

    void onOutfitChanged() {
        syncSourceSelection();
        clearResult();
        refresh();
    }

    private void addAccountPanel() {
        LinearLayout card = card();
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean signedIn = a.auth != null && a.auth.isSignedIn();
        TextView copy = a.label(signedIn
                        ? "Аккаунт для примерки"
                        : "Войдите в аккаунт, чтобы использовать примерку",
                12, MainActivity.INK);
        copy.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(copy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView action = a.label(signedIn ? "Управлять" : "Войти", 11.5f,
                signedIn ? MainActivity.ACCENT : MainActivity.ACCENT_INK);
        action.setGravity(Gravity.CENTER);
        action.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
        action.setBackground(signedIn
                ? a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99))
                : a.rounded(MainActivity.ACCENT, a.dp(99)));
        action.setClickable(true);
        action.setOnClickListener(v -> AccountSheet.show(a));
        row.addView(action);
        card.addView(row);
        if (signedIn) {
            TextView email = a.label(a.auth.email(), 11, MainActivity.MUTED);
            LinearLayout.LayoutParams emailLp = matchWrap();
            emailLp.topMargin = a.dp(6);
            card.addView(email, emailLp);
        } else {
            TextView hint = a.label("Подойдут те же email и пароль, что используются на сайте.",
                    10.5f, MainActivity.MUTED2);
            LinearLayout.LayoutParams hintLp = matchWrap();
            hintLp.topMargin = a.dp(6);
            card.addView(hint, hintLp);
        }
        addPanel(card, 15);
    }

    private void addPersonPhotoPanel() {
        LinearLayout card = card();
        addSectionTitle(card, "Ваше фото");
        if (a.selectedPhoto == null) {
            TextView hint = a.label("Выберите фото в полный рост, чтобы подготовить примерку.",
                    11.5f, MainActivity.MUTED);
            LinearLayout.LayoutParams hintLp = matchWrap();
            hintLp.topMargin = a.dp(8);
            card.addView(hint, hintLp);
        } else {
            ImageView preview = new ImageView(a);
            preview.setImageBitmap(a.selectedPhoto);
            preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
            preview.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(16)));
            preview.setClipToOutline(true);
            LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.dp(250));
            imageLp.topMargin = a.dp(10);
            card.addView(preview, imageLp);
            TextView hint = a.label("Исходное фото остаётся в памяти приложения; при запуске оно будет передано через Supabase в GenAPI.",
                    10.5f, MainActivity.MUTED2);
            hint.setLineSpacing(a.dp(2), 1f);
            LinearLayout.LayoutParams hintLp = matchWrap();
            hintLp.topMargin = a.dp(7);
            card.addView(hint, hintLp);
        }
        TextView choose = smallAction(a.selectedPhoto == null ? "Выбрать фото" : "Изменить фото", true);
        LinearLayout.LayoutParams chooseLp = matchWrap();
        chooseLp.topMargin = a.dp(10);
        card.addView(choose, chooseLp);
        choose.setOnClickListener(v -> a.choosePhoto());
        addPanel(card, 10);
    }

    private void addOutfitPanel() {
        LinearLayout card = card();
        LinearLayout heading = new LinearLayout(a);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        addSectionTitle(heading, "Вещи из текущего образа");
        TextView openStyle = a.label("Изменить", 10.5f, MainActivity.ACCENT);
        openStyle.setPadding(a.dp(8), a.dp(5), 0, a.dp(5));
        openStyle.setClickable(true);
        openStyle.setOnClickListener(v -> a.selectTab(MainActivity.TAB_STYLE));
        heading.addView(openStyle);
        card.addView(heading);

        List<OutfitEngine.Item> items = supportedOutfitItems();
        if (items.isEmpty()) {
            TextView empty = a.label("Сначала соберите комплект во вкладке «Образ».", 11.5f, MainActivity.MUTED);
            LinearLayout.LayoutParams emptyLp = matchWrap();
            emptyLp.topMargin = a.dp(8);
            card.addView(empty, emptyLp);
        } else {
            TextView summary = a.label("Выберите вещи, которые хотите добавить в визуализацию.",
                    10.5f, MainActivity.MUTED2);
            LinearLayout.LayoutParams summaryLp = matchWrap();
            summaryLp.topMargin = a.dp(7);
            card.addView(summary, summaryLp);
            for (OutfitEngine.Item item : items) addOutfitItem(card, item);
            TextView count = a.label(a.t("Выбрано:") + " " + selectedPhotoIds.size()
                    + " " + a.t("из") + " " + items.size(), 10.5f, MainActivity.MUTED2);
            LinearLayout.LayoutParams countLp = matchWrap();
            countLp.topMargin = a.dp(7);
            card.addView(count, countLp);
        }
        addPanel(card, 10);
    }

    private void addOutfitItem(LinearLayout card, OutfitEngine.Item item) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(9), a.dp(8), a.dp(9), a.dp(8));
        row.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(15)));
        LinearLayout.LayoutParams rowLp = matchWrap();
        rowLp.topMargin = a.dp(7);
        card.addView(row, rowLp);

        ImageView image = new ImageView(a);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(12)));
        image.setClipToOutline(true);
        Photos.load(image, item.pid);
        LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(a.dp(50), a.dp(62));
        imageLp.rightMargin = a.dp(10);
        row.addView(image, imageLp);

        LinearLayout textCol = new LinearLayout(a);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView name = a.label(item.name, 11.5f, MainActivity.INK);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        textCol.addView(name);
        TextView brand = a.label(item.brand, 10, MainActivity.MUTED2);
        brand.setSingleLine(true);
        brand.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams brandLp = matchWrap();
        brandLp.topMargin = a.dp(2);
        textCol.addView(brand, brandLp);
        row.addView(textCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        CheckBox check = new CheckBox(a);
        check.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));
        check.setChecked(selectedPhotoIds.contains(item.pid));
        check.setContentDescription(a.t("Добавить вещь в примерку"));
        check.setOnCheckedChangeListener((button, checked) -> {
            if (checked) selectedPhotoIds.add(item.pid);
            else selectedPhotoIds.remove(item.pid);
            clearResult();
            refresh();
        });
        row.addView(check, new LinearLayout.LayoutParams(a.dp(40), a.dp(48)));
    }

    private void addScenePanel() {
        LinearLayout card = card();
        addSectionTitle(card, "Сцена для примерки");
        TextView note = a.label("Сезон и время суток меняют атмосферу и освещение; выбранные вещи остаются прежними.",
                10.5f, MainActivity.MUTED2);
        note.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams noteLp = matchWrap();
        noteLp.topMargin = a.dp(6);
        card.addView(note, noteLp);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = matchWrap();
        rowLp.topMargin = a.dp(11);
        card.addView(row, rowLp);
        addChoice(row, "Сезон", seasonLabel(), true,
                () -> showChoice("Сезон сцены", SEASON_LABELS, SEASONS, sceneSeason, value -> {
                    sceneSeason = value;
                    clearResult();
                    refresh();
                }));
        addChoice(row, "Фон", backgroundLabel(), false,
                () -> showChoice("Фон", BACKGROUND_LABELS, BACKGROUNDS, sceneBackground, value -> {
                    sceneBackground = value;
                    clearResult();
                    refresh();
                }));

        LinearLayout timeRow = new LinearLayout(a);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams timeRowLp = matchWrap();
        timeRowLp.topMargin = a.dp(10);
        card.addView(timeRow, timeRowLp);
        addChoice(timeRow, "Время суток", sceneTimeLabel(), true,
                () -> showChoice("Время суток", SCENE_TIME_LABELS, SCENE_TIME_VALUES, sceneTime, value -> {
                    sceneTime = value;
                    clearResult();
                    refresh();
                }));
        addPanel(card, 10);
    }

    private void addConsentPanel() {
        LinearLayout card = card();
        CheckBox consent = new CheckBox(a);
        consent.setText(a.t("Подтверждаю право использовать фото и понимаю, что исходное фото и выбранные изображения вещей будут переданы Supabase и GenAPI для генерации. Условия хранения GenAPI определяются политикой провайдера."));
        consent.setTextSize(10.5f);
        consent.setTextColor(MainActivity.MUTED);
        consent.setLineSpacing(a.dp(2), 1f);
        consent.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));
        consent.setChecked(consented);
        consent.setEnabled(true);
        consent.setOnCheckedChangeListener((button, checked) -> {
            consented = checked;
            refresh();
        });
        card.addView(consent);
        addPanel(card, 10);
    }

    private void addGateNotice() {
        LinearLayout banner = new LinearLayout(a);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setPadding(a.dp(13), a.dp(12), a.dp(13), a.dp(12));
        banner.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(16)));
        boolean enabled = TryOnConfig.FEATURE_ENABLED;
        TextView title = a.label(enabled ? "Доступ тестовый" : "Примерка пока не активирована",
                12, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        banner.addView(title);
        TextView detail = a.label(enabled
                        ? "Доступ открыт только тестовым аккаунтам; сервер разрешает один платный запуск на аккаунт за московский календарный день."
                        : "Серверная функция ещё не развёрнута. В этой версии фото не отправляется и платная генерация не запускается.",
                10.5f, MainActivity.MUTED);
        detail.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams detailLp = matchWrap();
        detailLp.topMargin = a.dp(5);
        banner.addView(detail, detailLp);
        addPanel(banner, 10);
    }

    private void addGenerateButton() {
        TextView generate = a.label("Создать примерку", 13, MainActivity.ACCENT_INK);
        generate.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        generate.setGravity(Gravity.CENTER);
        generate.setPadding(a.dp(14), a.dp(13), a.dp(14), a.dp(13));
        generate.setBackground(a.rounded(MainActivity.ACCENT, a.dp(99)));
        generate.setEnabled(TryOnConfig.FEATURE_ENABLED && !busy && a.auth != null
                && a.auth.isSignedIn() && a.selectedPhoto != null && !selectedItems().isEmpty() && consented);
        generate.setAlpha(generate.isEnabled() ? 1f : 0.42f);
        generate.setOnClickListener(v -> onGeneratePressed());
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = a.dp(14);
        root.addView(generate, lp);
    }

    private void addStatus() {
        if (statusMessage.isEmpty() && !busy) return;
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (busy) {
            ProgressBar progress = new ProgressBar(a, null, android.R.attr.progressBarStyleSmall);
            progress.setIndeterminate(true);
            progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));
            row.addView(progress, new LinearLayout.LayoutParams(a.dp(20), a.dp(20)));
        }
        TextView message = a.label(statusMessage.isEmpty() ? "Выполняем примерку…" : statusMessage,
                11.5f, statusError ? MainActivity.ERROR : MainActivity.MUTED);
        message.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams messageLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (busy) messageLp.leftMargin = a.dp(8);
        row.addView(message, messageLp);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = a.dp(10);
        root.addView(row, lp);
    }

    private void addResultPanel() {
        if (resultBitmap == null || resultBitmap.isRecycled()) return;
        LinearLayout card = card();
        addSectionTitle(card, "Результат примерки");
        ImageView image = new ImageView(a);
        image.setImageBitmap(resultBitmap);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackground(a.rounded(MainActivity.IMAGE_BG, a.dp(16)));
        image.setClipToOutline(true);
        LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(360));
        imageLp.topMargin = a.dp(10);
        card.addView(image, imageLp);
        TextView note = a.label("Визуализация иллюстративна: точная посадка и свойства товара не гарантируются. Временная ссылка действует 15 минут.",
                10.5f, MainActivity.MUTED2);
        note.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams noteLp = matchWrap();
        noteLp.topMargin = a.dp(8);
        card.addView(note, noteLp);
        TextView open = smallAction("Открыть или сохранить результат", false);
        LinearLayout.LayoutParams openLp = matchWrap();
        openLp.topMargin = a.dp(10);
        card.addView(open, openLp);
        open.setOnClickListener(v -> { if (!resultUrl.isEmpty()) a.openUrl(resultUrl); });
        addPanel(card, 10);
    }

    private void onGeneratePressed() {
        if (!TryOnConfig.FEATURE_ENABLED) {
            statusMessage = "Примерка пока отключена: фото не отправлено.";
            statusError = false;
            refresh();
            return;
        }
        if (a.auth == null || !a.auth.isSignedIn()) {
            AccountSheet.show(a);
            return;
        }
        if (a.selectedPhoto == null || selectedItems().isEmpty() || !consented || busy) return;
        if (turnstileToken.isEmpty()) {
            TurnstileSheet.show(a, token -> {
                turnstileToken = token;
                startGeneration();
            });
            return;
        }
        startGeneration();
    }

    private void startGeneration() {
        if (busy || !TryOnConfig.FEATURE_ENABLED || a.selectedPhoto == null) return;
        final String token = turnstileToken;
        turnstileToken = "";
        final Bitmap person = a.selectedPhoto;
        final List<OutfitEngine.Item> items = selectedItems();
        final String season = sceneSeason;
        final String background = sceneBackground;
        final String timeOfDay = sceneTime;
        final long runId = System.nanoTime();
        activeRunId = runId;
        busy = true;
        statusMessage = "Подготавливаем фото и проверяем сессию…";
        statusError = false;
        clearResult();
        refresh();
        worker.execute(() -> {
            String completedUrl = "";
            Bitmap completedBitmap = null;
            String failure = "";
            boolean error = true;
            try {
                TryOnClient.Job job = TryOnClient.start(a, a.auth, person, items, season, background, timeOfDay, token);
                statusOnUi(runId, "Генерация выполняется. Не закрывайте экран…", false);
                completedUrl = TryOnClient.waitForResult(a.auth, job, (state, percent) -> {
                    if (percent > 0 && percent < 100) statusOnUi(runId,
                            "Генерация выполняется: " + percent + "%", false);
                });
                completedBitmap = fetchResultBitmap(completedUrl);
                error = false;
            } catch (TryOnClient.TryOnException e) {
                failure = readableError(e);
            } catch (Exception e) {
                failure = a.t("Не удалось подготовить результат. Если запрос уже отправлен, не повторяйте запуск сегодня.");
            }
            final String resultUrl = completedUrl;
            final Bitmap result = completedBitmap;
            final String message = failure;
            final boolean failed = error;
            a.runOnUiThread(() -> {
                if (shuttingDown || !busy || runId != activeRunId) {
                    if (result != null && !result.isRecycled()) result.recycle();
                    return;
                }
                busy = false;
                if (!failed && result != null) {
                    this.resultUrl = resultUrl;
                    resultBitmap = result;
                    statusMessage = "Готово. Откройте или сохраните изображение; временная ссылка живёт 15 минут.";
                    statusError = false;
                } else {
                    statusMessage = message.isEmpty() ? a.t("Не удалось завершить примерку.") : message;
                    statusError = true;
                }
                refresh();
            });
        });
    }

    private long activeRunId;

    private void statusOnUi(long runId, String message, boolean error) {
        a.runOnUiThread(() -> {
            if (shuttingDown || !busy || runId != activeRunId) return;
            statusMessage = message;
            statusError = error;
            refresh();
        });
    }

    private String readableError(TryOnClient.TryOnException e) {
        String code = e == null ? "" : e.code;
        if ("auth_required".equals(code) || "session_expired".equals(code) || e.status == 401) {
            a.auth.clearLocalSession();
            a.runOnUiThread(a::onAuthStateChanged);
            return a.t("Сессия входа истекла. Войдите снова, затем попробуйте продолжить.");
        }
        if ("daily_limit_reached".equals(code) || e.status == 429) {
            return a.t("Лимит на сегодня уже использован. Новая попытка будет доступна после полуночи по Москве.");
        }
        if ("tester_access_required".equals(code)) {
            return a.t("Примерка доступна только аккаунтам из списка тестировщиков.");
        }
        if ("feature_disabled".equals(code) || "server_not_configured".equals(code)) {
            return a.t("Серверная примерка пока не активирована. Фото не отправлено.");
        }
        if ("human_check_failed".equals(code)) return a.t("Проверка безопасности не прошла. Пройдите её ещё раз.");
        if (e.status == 413 || "request_too_large".equals(code) || "images_too_large".equals(code)) {
            return a.t("Набор изображений слишком большой. Уберите несколько вещей; дневная попытка не должна быть использована.");
        }
        if ("bad_item_image".equals(code) || "catalog_image_unavailable".equals(code)) {
            return a.t("Не удалось подготовить изображение одной из вещей. Измените комплект и попробуйте снова.");
        }
        if ("submission_unknown".equals(code) || "generation_timeout".equals(code)
                || "network_status_unknown".equals(code) || e.retrySafe == false) {
            return a.t("Статус платного запроса неясен. Не запускайте повторно сегодня: сначала проверьте лимит и результат.");
        }
        if ("origin_not_allowed".equals(code)) return a.t("Серверная часть ещё не настроена для Android.");
        return a.t("Не удалось завершить примерку. Проверьте подключение и попробуйте позже.");
    }

    private Bitmap fetchResultBitmap(String urlValue) throws Exception {
        URL url = new URL(urlValue);
        if (!"https".equalsIgnoreCase(url.getProtocol())
                || !"sckvvierunssukuhmivv.supabase.co".equalsIgnoreCase(url.getHost())) {
            throw new IllegalArgumentException("bad_result_url");
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(30000);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IllegalStateException("result_download_failed");
            int length = connection.getContentLength();
            if (length > 8 * 1024 * 1024) throw new IllegalStateException("result_too_large");
            byte[] data;
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count, total = 0;
                while ((count = in.read(buffer)) != -1) {
                    total += count;
                    if (total > 8 * 1024 * 1024) throw new IllegalStateException("result_too_large");
                    out.write(buffer, 0, count);
                }
                data = out.toByteArray();
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IllegalStateException("bad_result_image");
            BitmapFactory.Options options = new BitmapFactory.Options();
            int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxSide / options.inSampleSize > 1400) options.inSampleSize *= 2;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap decoded = BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (decoded == null) throw new IllegalStateException("bad_result_image");
            return decoded;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void clearResult() {
        if (resultBitmap != null && !resultBitmap.isRecycled()) resultBitmap.recycle();
        resultBitmap = null;
        resultUrl = "";
    }

    private void syncSourceSelection() {
        List<OutfitEngine.Item> items = supportedOutfitItems();
        StringBuilder signature = new StringBuilder();
        Set<String> liveIds = new HashSet<>();
        for (OutfitEngine.Item item : items) {
            signature.append(item.pid).append(':').append(item.cat).append(':').append(item.name).append('|');
            liveIds.add(item.pid);
        }
        String next = signature.toString();
        if (!next.equals(outfitSignature)) {
            outfitSignature = next;
            selectedPhotoIds.clear();
            selectedPhotoIds.addAll(liveIds);
            clearResult();
        } else {
            selectedPhotoIds.retainAll(liveIds);
        }
    }

    private List<OutfitEngine.Item> supportedOutfitItems() {
        List<OutfitEngine.Item> source = a.styleTab == null
                ? new ArrayList<OutfitEngine.Item>() : a.styleTab.currentOutfitItems();
        List<OutfitEngine.Item> output = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (OutfitEngine.Item item : source) {
            if (item == null || item.pid == null || !item.pid.matches("(?i)[a-f0-9]{12}")) continue;
            if (TryOnClient.roleFor(item.cat).isEmpty() || !seen.add(item.pid.toLowerCase(java.util.Locale.ROOT))) continue;
            output.add(item);
            if (output.size() >= TryOnConfig.MAX_ITEMS) break;
        }
        return output;
    }

    private List<OutfitEngine.Item> selectedItems() {
        List<OutfitEngine.Item> selected = new ArrayList<>();
        for (OutfitEngine.Item item : supportedOutfitItems()) {
            if (selectedPhotoIds.contains(item.pid)) selected.add(item);
        }
        return selected;
    }

    private String seasonLabel() {
        for (int i = 0; i < SEASONS.length; i++) if (SEASONS[i].equals(sceneSeason)) return a.t(SEASON_LABELS[i]);
        return a.t(SEASON_LABELS[0]);
    }

    private String backgroundLabel() {
        for (int i = 0; i < BACKGROUNDS.length; i++) if (BACKGROUNDS[i].equals(sceneBackground)) return a.t(BACKGROUND_LABELS[i]);
        return a.t(BACKGROUND_LABELS[0]);
    }

    private String sceneTimeLabel() {
        for (int i = 0; i < SCENE_TIME_VALUES.length; i++) {
            if (SCENE_TIME_VALUES[i].equals(sceneTime)) return a.t(SCENE_TIME_LABELS[i]);
        }
        return a.t(SCENE_TIME_LABELS[0]);
    }

    private void showChoice(String title, String[] labels, String[] values, String current,
                            ChoiceCallback callback) {
        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(12));
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(22)));
        TextView heading = a.label(title, 17, MainActivity.INK);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(heading);
        for (int i = 0; i < labels.length; i++) {
            final String value = values[i];
            TextView option = a.label((value.equals(current) ? "✓  " : "") + labels[i],
                    13, value.equals(current) ? MainActivity.ACCENT : MainActivity.INK);
            option.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
            option.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(13)));
            LinearLayout.LayoutParams optionLp = matchWrap();
            optionLp.topMargin = a.dp(7);
            card.addView(option, optionLp);
            option.setClickable(true);
            option.setOnClickListener(v -> {
                dialog.dismiss();
                callback.onChoice(value);
            });
        }
        TextView close = a.label("Закрыть", 12, MainActivity.MUTED);
        close.setGravity(Gravity.CENTER);
        close.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(8));
        LinearLayout.LayoutParams closeLp = matchWrap();
        closeLp.topMargin = a.dp(4);
        card.addView(close, closeLp);
        close.setClickable(true);
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(card);
        dialog.setOnDismissListener(d -> a.unregisterModalDialog(dialog));
        Window window = dialog.getWindow();
        int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - a.dp(36), a.dp(400));
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams params = new WindowManager.LayoutParams();
            params.copyFrom(window.getAttributes());
            params.width = width;
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.CENTER;
            params.dimAmount = 0.7f;
            window.setAttributes(params);
        }
        a.registerModalDialog(dialog);
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private void addChoice(LinearLayout row, String label, String value, boolean left, Runnable action) {
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        TextView title = a.label(label, 10, MainActivity.MUTED2);
        column.addView(title);
        TextView trigger = a.label(value, 11, MainActivity.INK);
        trigger.setMaxLines(1);
        trigger.setEllipsize(android.text.TextUtils.TruncateAt.END);
        trigger.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
        trigger.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(12)));
        LinearLayout.LayoutParams triggerLp = matchWrap();
        triggerLp.topMargin = a.dp(5);
        column.addView(trigger, triggerLp);
        trigger.setClickable(true);
        trigger.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams columnLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (left) columnLp.rightMargin = a.dp(7); else columnLp.leftMargin = a.dp(7);
        row.addView(column, columnLp);
    }

    private void addSectionTitle(LinearLayout parent, String text) {
        TextView title = a.label(text, 12, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (parent.getOrientation() == LinearLayout.HORIZONTAL) {
            parent.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            parent.addView(title, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(13), a.dp(13), a.dp(13), a.dp(13));
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(20)));
        return card;
    }

    private void addPanel(View view, int topMargin) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = a.dp(topMargin);
        root.addView(view, lp);
    }

    private TextView smallAction(String text, boolean primary) {
        TextView view = a.label(text, 11.5f, primary ? MainActivity.ACCENT_INK : MainActivity.INK);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setGravity(Gravity.CENTER);
        view.setPadding(a.dp(11), a.dp(10), a.dp(11), a.dp(10));
        view.setBackground(primary ? a.rounded(MainActivity.ACCENT, a.dp(99))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        view.setClickable(true);
        a.addPressEffect(view);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    interface ChoiceCallback { void onChoice(String value); }

    void shutdown() {
        shuttingDown = true;
        worker.shutdownNow();
        clearResult();
    }
}
