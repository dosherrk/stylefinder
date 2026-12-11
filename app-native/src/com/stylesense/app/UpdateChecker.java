package com.stylesense.app;

import android.app.DownloadManager;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Проверка обновления, фирменный диалог и видимый прогресс скачивания. */
final class UpdateChecker {

    private static final String VERSION_URL =
            "https://stylesense-eight.vercel.app/apk/version.json";
    private static final String PREFS = "sf_app";
    private static final String KEY_SKIP = "skip_version";

    private final MainActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final DownloadManager dm;

    private volatile long downloadId = -1;
    private volatile boolean downloadActive;
    private String pendingUrl;
    private String pendingVersion;
    private Uri pendingInstallUri;

    private Dialog updateDialog;
    private View downloadButton;
    private TextView laterButton;
    private TextView skipButton;
    private LinearLayout progressPanel;
    private ProgressBar progressBar;
    private TextView progressPercent;
    private TextView progressStatus;

    UpdateChecker(MainActivity a) {
        this.a = a;
        this.dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
    }

    void check() {
        bg.execute(() -> {
            String apkUrl = null, verName = null;
            long verCode = -1;
            try {
                JSONObject j = new JSONObject(get(VERSION_URL + "?t=" + System.currentTimeMillis()));
                apkUrl = j.optString("apkUrl", null);
                verName = j.optString("versionName", null);
                verCode = j.optLong("versionCode", -1);
            } catch (Exception ignored) {
            }
            if (apkUrl == null || verCode <= installedCode()) return;

            SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String name = verName == null ? ("код " + verCode) : verName;
            if (name.equals(p.getString(KEY_SKIP, ""))) return;

            final String fUrl = apkUrl.startsWith("/")
                    ? "https://stylesense-eight.vercel.app" + apkUrl : apkUrl;
            final String fName = name;
            ui.post(() -> ask(fName, fUrl));
        });
    }

    void shutdown() {
        downloadActive = false;
        bg.shutdownNow();
        ui.removeCallbacksAndMessages(null);
    }

    void resumeInstallIfAllowed() {
        if (pendingInstallUri == null || Build.VERSION.SDK_INT < 26) return;
        try {
            if (a.getPackageManager().canRequestPackageInstalls()) {
                Uri ready = pendingInstallUri;
                pendingInstallUri = null;
                install(ready);
            }
        } catch (Exception ignored) {
        }
    }

    private long installedCode() {
        try {
            PackageInfo pi = a.getPackageManager().getPackageInfo(a.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private String installedName() {
        try {
            PackageInfo pi = a.getPackageManager().getPackageInfo(a.getPackageName(), 0);
            return pi.versionName == null ? "0" : pi.versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    private void ask(String verName, String apkUrl) {
        if (a.isFinishing() || a.isDestroyed()) return;
        pendingVersion = verName;
        pendingUrl = apkUrl;

        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = card();

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView icon = a.label("↻", 24, 0xFF101014);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(a.rounded(MainActivity.ACCENT, a.dp(14)));
        header.addView(icon, new LinearLayout.LayoutParams(a.dp(46), a.dp(46)));

        LinearLayout headerText = new LinearLayout(a);
        headerText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = a.dp(13);
        header.addView(headerText, htlp);
        TextView eyebrow = a.label("STYLE SENSE  ·  ОБНОВЛЕНИЕ", 9.5f, MainActivity.MUTED2);
        eyebrow.setLetterSpacing(0.14f);
        eyebrow.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        headerText.addView(eyebrow);
        TextView title = a.label("Новая версия готова", 20, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = a.dp(3);
        headerText.addView(title, tlp);
        card.addView(header);

        TextView version = a.label(installedName() + "  →  " + verName, 12, MainActivity.MUTED);
        version.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        version.setGravity(Gravity.CENTER);
        version.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
        version.setBackground(a.outlined(0x0AFFFFFF, MainActivity.STROKE_SOFT, a.dp(99)));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = a.dp(18);
        card.addView(version, vlp);

        TextView message = a.label("Скачать обновление StyleSense? Установка начнётся после загрузки файла.",
                12.5f, MainActivity.MUTED);
        message.setLineSpacing(a.dp(3), 1f);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = a.dp(12);
        card.addView(message, mlp);

        TextView download = actionButton("Скачать обновление", true);
        downloadButton = download;
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = a.dp(20);
        card.addView(download, dlp);
        download.setOnClickListener(v -> download(pendingUrl));

        TextView later = actionButton("Позже", false);
        laterButton = later;
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = a.dp(8);
        card.addView(later, llp);
        later.setOnClickListener(v -> dismissUpdateDialog());

        TextView skip = a.label("Не предлагать эту версию", 10.5f, MainActivity.MUTED2);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(2));
        skip.setClickable(true);
        skip.setOnClickListener(v -> {
            a.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_SKIP, pendingVersion).apply();
            dismissUpdateDialog();
        });
        a.addPressEffect(skip);
        skipButton = skip;
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.topMargin = a.dp(2);
        card.addView(skip, klp);

        progressPanel = makeProgressPanel();
        progressPanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams pvlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pvlp.topMargin = a.dp(16);
        card.addView(progressPanel, pvlp);

        showDialog(dialog, card);
        updateDialog = dialog;
    }

    private LinearLayout makeProgressPanel() {
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(a.dp(14), a.dp(13), a.dp(14), a.dp(13));
        panel.setBackground(a.outlined(0xFF0C0C11, MainActivity.STROKE_SOFT, a.dp(16)));

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = a.label("ЗАГРУЗКА", 9.5f, MainActivity.MUTED2);
        label.setLetterSpacing(0.16f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        top.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        progressPercent = a.label("0%", 10.5f, MainActivity.ACCENT);
        progressPercent.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        top.addView(progressPercent);
        panel.addView(top);

        progressBar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setIndeterminate(true);
        if (Build.VERSION.SDK_INT >= 21) {
            progressBar.setProgressTintList(ColorStateList.valueOf(MainActivity.ACCENT));
            progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(MainActivity.STROKE));
            progressBar.setIndeterminateTintList(ColorStateList.valueOf(MainActivity.ACCENT));
        }
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(4));
        blp.topMargin = a.dp(11);
        panel.addView(progressBar, blp);

        progressStatus = a.label("Подготавливаем загрузку…", 10.5f, MainActivity.MUTED);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = a.dp(8);
        panel.addView(progressStatus, slp);
        return panel;
    }

    private void download(String url) {
        if (url == null || downloadActive) return;
        if (dm == null) {
            showDownloadFailure("Сервис загрузки недоступен. Попробуй ещё раз.");
            return;
        }
        downloadActive = true;
        showDownloadStarted();
        try {
            String safeVersion = pendingVersion == null ? "new"
                    : pendingVersion.replaceAll("[^A-Za-z0-9._-]", "_");
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setTitle("StyleSense · обновление " + pendingVersion);
            request.setDescription("Скачивание APK-файла");
            request.setMimeType("application/vnd.android.package-archive");
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS,
                    "stylesense-update-" + safeVersion + ".apk");
            downloadId = dm.enqueue(request);
            poll(downloadId, 0);
        } catch (Exception e) {
            downloadActive = false;
            showDownloadFailure("Не удалось начать загрузку. Проверь интернет и повтори.");
        }
    }

    private void showDownloadStarted() {
        if (!isUpdateDialogVisible()) return;
        if (downloadButton != null) downloadButton.setVisibility(View.GONE);
        if (laterButton != null) laterButton.setText("Свернуть окно");
        if (skipButton != null) skipButton.setVisibility(View.GONE);
        if (progressPanel != null) progressPanel.setVisibility(View.VISIBLE);
        if (progressBar != null) {
            progressBar.setIndeterminate(true);
            progressBar.setProgress(0);
        }
        if (progressPercent != null) progressPercent.setText("…");
        if (progressStatus != null) progressStatus.setText("Подготавливаем загрузку…");
        if (progressPanel != null) a.animateIn(progressPanel, 0);
    }

    private void poll(final long id, final int attempt) {
        if (!downloadActive || id < 0 || id != downloadId) return;
        if (attempt > 900) {
            downloadActive = false;
            ui.post(() -> showDownloadFailure("Загрузка занимает слишком долго. Проверь соединение и повтори."));
            return;
        }
        bg.execute(() -> {
            DownloadSnapshot snapshot = query(id);
            ui.post(() -> {
                if (!downloadActive || id != downloadId) return;
                if (snapshot != null) updateProgress(snapshot);
                if (snapshot != null && snapshot.status == DownloadManager.STATUS_SUCCESSFUL) {
                    downloadActive = false;
                    Uri uri = snapshot.uri;
                    if (uri == null) {
                        showDownloadFailure("Файл скачан, но его не удалось открыть. Попробуй ещё раз.");
                        return;
                    }
                    if (progressPercent != null) progressPercent.setText("100%");
                    if (progressBar != null) {
                        progressBar.setIndeterminate(false);
                        progressBar.setProgress(100);
                    }
                    if (progressStatus != null) progressStatus.setText("Загрузка завершена · открываем установку…");
                    ui.postDelayed(() -> install(uri), 380);
                    return;
                }
                if (snapshot != null && snapshot.status == DownloadManager.STATUS_FAILED) {
                    downloadActive = false;
                    showDownloadFailure("Загрузка не удалась. Проверь соединение и попробуй ещё раз.");
                    return;
                }
                ui.postDelayed(() -> poll(id, attempt + 1), 900);
            });
        });
    }

    private DownloadSnapshot query(long id) {
        DownloadSnapshot result = new DownloadSnapshot();
        try {
            Cursor cursor = dm.query(new DownloadManager.Query().setFilterById(id));
            if (cursor == null) return null;
            try {
                if (!cursor.moveToFirst()) return null;
                result.status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                result.bytes = cursor.getLong(cursor.getColumnIndexOrThrow(
                        DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                result.total = cursor.getLong(cursor.getColumnIndexOrThrow(
                        DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                if (result.status == DownloadManager.STATUS_SUCCESSFUL) {
                    result.uri = dm.getUriForDownloadedFile(id);
                }
            } finally {
                cursor.close();
            }
            return result;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void updateProgress(DownloadSnapshot snapshot) {
        if (!isUpdateDialogVisible() || progressBar == null) return;
        if (snapshot.total > 0) {
            int percent = (int) Math.min(100, Math.max(0, snapshot.bytes * 100L / snapshot.total));
            progressBar.setIndeterminate(false);
            progressBar.setProgress(percent);
            if (progressPercent != null) progressPercent.setText(percent + "%");
            if (progressStatus != null) {
                progressStatus.setText("Загружено " + sizeText(snapshot.bytes)
                        + " из " + sizeText(snapshot.total));
            }
        } else {
            progressBar.setIndeterminate(true);
            if (progressPercent != null) progressPercent.setText("…");
            if (progressStatus != null) progressStatus.setText("Скачиваем файл обновления…");
        }
    }

    private String sizeText(long bytes) {
        if (bytes < 0) return "—";
        if (bytes < 1024L * 1024L) return Math.max(1, bytes / 1024L) + " КБ";
        return String.format(java.util.Locale.US, "%.1f МБ", bytes / (1024f * 1024f));
    }

    private void showDownloadFailure(String message) {
        if (!isUpdateDialogVisible()) return;
        if (progressPanel != null) progressPanel.setVisibility(View.VISIBLE);
        if (progressBar != null) {
            progressBar.setIndeterminate(false);
            progressBar.setProgress(0);
        }
        if (progressPercent != null) progressPercent.setText("—");
        if (progressStatus != null) progressStatus.setText(message);
        if (downloadButton instanceof TextView) {
            TextView button = (TextView) downloadButton;
            button.setText("Попробовать ещё раз");
            button.setVisibility(View.VISIBLE);
            button.setOnClickListener(v -> download(pendingUrl));
        }
        if (laterButton != null) laterButton.setText("Позже");
        if (skipButton != null) skipButton.setVisibility(View.VISIBLE);
    }

    private void install(Uri uri) {
        if (uri == null || a.isFinishing() || a.isDestroyed()) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
                pendingInstallUri = uri;
                dismissUpdateDialog();
                showInstallPermissionDialog();
                return;
            }
            pendingInstallUri = null;
            dismissUpdateDialog();
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(intent);
        } catch (Exception e) {
            showDownloadFailure("Не удалось открыть установщик Android.");
        }
    }

    private void showInstallPermissionDialog() {
        if (a.isFinishing() || a.isDestroyed()) return;
        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = card();

        TextView eyebrow = a.label("ПОСЛЕДНИЙ ШАГ", 9.5f, MainActivity.MUTED2);
        eyebrow.setLetterSpacing(0.18f);
        eyebrow.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(eyebrow);

        TextView title = a.label("Разрешить установку", 21, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = a.dp(7);
        card.addView(title, tlp);

        TextView message = a.label("Android попросит разрешить установку обновлений StyleSense из этого приложения.",
                12.5f, MainActivity.MUTED);
        message.setLineSpacing(a.dp(3), 1f);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = a.dp(10);
        card.addView(message, mlp);

        TextView settings = actionButton("Открыть настройки", true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = a.dp(18);
        card.addView(settings, slp);
        settings.setOnClickListener(v -> {
            dialog.dismiss();
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (Exception ignored) {
            }
        });

        TextView later = actionButton("Не сейчас", false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = a.dp(8);
        card.addView(later, llp);
        later.setOnClickListener(v -> dialog.dismiss());
        showDialog(dialog, card);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(24)));
        card.setPadding(a.dp(20), a.dp(20), a.dp(20), a.dp(18));
        return card;
    }

    private TextView actionButton(String text, boolean primary) {
        TextView button = a.label(text, 13, primary ? 0xFF0A0A0D : MainActivity.INK);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setGravity(Gravity.CENTER);
        button.setPadding(a.dp(14), a.dp(13), a.dp(14), a.dp(13));
        button.setBackground(primary
                ? a.rounded(MainActivity.ACCENT, a.dp(15))
                : a.outlined(0x0AFFFFFF, MainActivity.STROKE_SOFT, a.dp(15)));
        button.setClickable(true);
        a.addPressEffect(button);
        return button;
    }

    private void showDialog(Dialog dialog, LinearLayout card) {
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setContentView(card);
        dialog.setOnDismissListener(d -> {
            a.unregisterModalDialog(dialog);
            if (updateDialog == dialog) updateDialog = null;
        });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attrs = window.getAttributes();
            attrs.width = Math.min(a.getResources().getDisplayMetrics().widthPixels - a.dp(32), a.dp(430));
            attrs.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            attrs.gravity = Gravity.CENTER;
            attrs.dimAmount = 0.76f;
            window.setAttributes(attrs);
        }
        a.registerModalDialog(dialog);
        card.setAlpha(0f);
        card.setScaleX(0.96f);
        card.setScaleY(0.96f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(230)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
    }

    private boolean isUpdateDialogVisible() {
        return updateDialog != null && updateDialog.isShowing();
    }

    private void dismissUpdateDialog() {
        if (updateDialog != null && updateDialog.isShowing()) updateDialog.dismiss();
    }

    private static final class DownloadSnapshot {
        int status = -1;
        long bytes = -1;
        long total = -1;
        Uri uri;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("Cache-Control", "no-cache");
        try {
            InputStream in = connection.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            in.close();
            return out.toString("UTF-8");
        } finally {
            connection.disconnect();
        }
    }
}
