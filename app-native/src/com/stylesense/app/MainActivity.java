package com.stylesense.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONArray;
import org.json.JSONObject;

import android.graphics.Bitmap;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** StyleSense 2.2 — нативное приложение: Фото, Образ и Каталог. */
public class MainActivity extends Activity implements Store.Ready {

    static int BG;
    static int CARD;
    static int CARD2;
    static int INK;
    static int MUTED;
    static int MUTED2;
    static int ACCENT;
    static int ACCENT_INK;
    static int STROKE;
    static int STROKE_SOFT;
    static int SOFT_FILL;
    static int IMAGE_BG;
    static int NAV_BG;
    static int NAV_LINE;
    static int DIM;
    static int ERROR;
    private static int SELECTED_TAB;

    private static void applyPalette(boolean light) {
        if (light) {
            // Neutral light mode: white glass on a soft grayscale canvas.
            BG = 0xFFF3F3F3;
            CARD = 0xE8FFFFFF;
            CARD2 = 0xDDE3E3E3;
            INK = 0xFF1B1B1B;
            MUTED = 0xFF5D5D5D;
            MUTED2 = 0xFF7A7A7A;
            ACCENT = 0xFFE2E2E2;
            ACCENT_INK = 0xFF111111;
            STROKE = 0xFFC7C7C7;
            STROKE_SOFT = 0x33000000;
            SOFT_FILL = 0x14000000;
            IMAGE_BG = 0xFFE6E6E6;
            NAV_BG = 0xF2F2F2F2;
            NAV_LINE = 0x30000000;
            DIM = 0x99000000;
            ERROR = 0xFF555555;
            SELECTED_TAB = 0x18000000;
        } else {
            // Match the website's black canvas, white type, and graphite glass panels.
            BG = 0xFF070707;
            CARD = 0xDC111111;
            CARD2 = 0xC51A1A1A;
            INK = 0xFFF6F6F6;
            MUTED = 0xFFA5A5A5;
            MUTED2 = 0xFF747474;
            ACCENT = 0xFFEDEDED;
            ACCENT_INK = 0xFF0A0A0A;
            STROKE = 0xFF393939;
            STROKE_SOFT = 0x35FFFFFF;
            SOFT_FILL = 0x10FFFFFF;
            IMAGE_BG = 0xFF0B0B0B;
            NAV_BG = 0xED0C0C0C;
            NAV_LINE = 0x30FFFFFF;
            DIM = 0xCC000000;
            ERROR = 0xFFDFDFDF;
            SELECTED_TAB = 0x25FFFFFF;
        }
    }

    private static final int REQUEST_PHOTO = 4107;
    static final int TAB_PHOTO = 0;
    static final int TAB_STYLE = 1;
    static final int TAB_CATALOG = 2;
    static final int TAB_TRYON = 3;
    static final int TAB_PROFILE = 4;
    static final int TAB_COUNT = TAB_PROFILE + 1;

    static boolean isValidTab(int index) {
        return index >= TAB_PHOTO && index < TAB_COUNT;
    }

    private FrameLayout content;
    private LinearLayout tabBar;
    private int tab = -1;
    private View activeContent;
    private final List<NavButton> tabButtons = new ArrayList<>();
    private final List<View> modalOverlays = new ArrayList<>();
    private final List<Dialog> modalDialogs = new ArrayList<>();
    private Object backCallback;
    private UpdateChecker updateChecker;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService photoWorker = Executors.newFixedThreadPool(2);
    final ExecutorService authWorker = Executors.newSingleThreadExecutor();

    SupabaseAuth auth;
    UserDataSync userDataSync;
    Bitmap selectedPhoto;
    JSONObject analysisResult;
    String selectedPhotoName = "";
    String photoError = "";
    String photoGender = "any";
    boolean photoLoading;
    boolean photoAnalyzing;
    private int photoGeneration = 0;

    StyleTab styleTab;
    CatalogTab catalogTab;
    PhotoTab photoTab;
    ProfileTab profileTab;
    TryOnTab tryOnTab;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyPalette(LocalData.isLightTheme(this));
        auth = new SupabaseAuth(this);
        userDataSync = new UserDataSync(this, auth);
        analysisResult = PhotoAnalyzer.sanitizeStoredAnalysis(this, LocalData.latestAnalysis(this));
        buildInterface(TAB_PHOTO);

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            backCallback = Api33Back.register(this);
        }

        Store.get().load(this, this);
        if (userDataSync != null) userDataSync.onAuthStateChanged();
        updateChecker = new UpdateChecker(this);
        if (savedInstanceState == null && LocalData.areAutomaticUpdatesEnabled(this)) {
            ui.postDelayed(() -> {
                if (updateChecker != null && !isFinishing()) updateChecker.check();
            }, 3000);
        }
    }

    private void buildInterface(int selectedTab) {
        buildInterface(selectedTab, null, null);
    }

    private void buildInterface(int selectedTab, StyleTab.State styleState,
                                CatalogTab.State catalogState) {
        tabButtons.clear();
        tab = -1;
        activeContent = null;

        Window w = getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(LocalData.isLightTheme(this)
                && android.os.Build.VERSION.SDK_INT < 26 ? 0xFF161616 : NAV_BG);
        if (android.os.Build.VERSION.SDK_INT >= 28) w.setNavigationBarDividerColor(NAV_LINE);
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            int flags = LocalData.isLightTheme(this) ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0;
            if (android.os.Build.VERSION.SDK_INT >= 26 && LocalData.isLightTheme(this)) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(flags);
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        AuroraBackdrop aurora = new AuroraBackdrop(this, LocalData.isLightTheme(this));
        root.addView(aurora, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout appColumn = new LinearLayout(this);
        appColumn.setOrientation(LinearLayout.VERTICAL);
        appColumn.setBackgroundColor(Color.TRANSPARENT);
        root.addView(appColumn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        content = new FrameLayout(this);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        appColumn.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout navWrap = new LinearLayout(this);
        navWrap.setOrientation(LinearLayout.VERTICAL);
        navWrap.setBackgroundColor(NAV_BG);
        View line = new View(this);
        line.setBackgroundColor(NAV_LINE);
        navWrap.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setPadding(dp(4), dp(3), dp(4), dp(3));
        navWrap.addView(tabBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));
        appColumn.addView(navWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);

        styleTab = new StyleTab(this);
        styleTab.restoreState(styleState);
        catalogTab = new CatalogTab(this);
        catalogTab.restoreState(catalogState);
        photoTab = new PhotoTab(this);
        profileTab = new ProfileTab(this);
        if (tryOnTab == null) tryOnTab = new TryOnTab(this);
        else tryOnTab.refresh();

        addTab(t("Фото"), NavIconView.PHOTO, TAB_PHOTO);
        addTab(t("Образ"), NavIconView.LOOK, TAB_STYLE);
        addTab(t("Каталог"), NavIconView.GRID, TAB_CATALOG);
        addTab(t("Примерка"), NavIconView.TRYON, TAB_TRYON);
        addTab(t("Профиль"), NavIconView.PROFILE, TAB_PROFILE);

        List<OutfitEngine.Item> currentItems = new ArrayList<>(Store.get().items);
        styleTab.bind(currentItems);
        catalogTab.bind(currentItems);
        photoTab.bind();
        profileTab.refresh();
        selectTab(isValidTab(selectedTab) ? selectedTab : TAB_PHOTO);
    }

    // ---- нижняя навигация ------------------------------------------------

    private static final class NavButton {
        final LinearLayout box;
        final NavIconView icon;
        final TextView label;
        NavButton(LinearLayout box, NavIconView icon, TextView label) {
            this.box = box; this.icon = icon; this.label = label;
        }
    }

    private void addTab(String label, int iconType, int index) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(4), dp(4), dp(4), dp(3));
        box.setBackground(rounded(0x00000000, dp(14)));

        NavIconView icon = new NavIconView(this, iconType);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(23), dp(23));
        ilp.bottomMargin = dp(2);
        box.addView(icon, ilp);

        TextView text = label(label, 11.5f, MUTED2);
        text.setGravity(Gravity.CENTER);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setIncludeFontPadding(false);
        box.addView(text, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final int idx = index;
        box.setClickable(true);
        box.setFocusable(true);
        box.setOnClickListener(v -> selectTab(idx));
        addPressEffect(box);
        tabBar.addView(box, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        tabButtons.add(new NavButton(box, icon, text));
    }

    void selectTab(int index) {
        if (!isValidTab(index)) return;
        boolean alreadyVisible = index == tab && activeContent != null;
        tab = index;
        updateTabButtons();
        if (index == TAB_TRYON && tryOnTab != null) tryOnTab.refresh();
        if (index == TAB_PROFILE && profileTab != null) profileTab.refresh();
        if (alreadyVisible) return;

        View next = index == TAB_PHOTO ? photoTab.view()
                : index == TAB_STYLE ? styleTab.view()
                : index == TAB_CATALOG ? catalogTab.view()
                : index == TAB_PROFILE ? profileTab.view() : tryOnTab.view();
        ViewGroup parent = (ViewGroup) next.getParent();
        if (parent != null) parent.removeView(next);

        List<View> oldViews = new ArrayList<>();
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child != next) oldViews.add(child);
        }

        activeContent = next;
        next.animate().cancel();
        next.setAlpha(0f);
        next.setTranslationY(dp(9));
        content.addView(next, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        next.animate().alpha(1f).translationY(0f)
                .setDuration(260).setInterpolator(new DecelerateInterpolator(1.5f))
                .withEndAction(() -> {
                    if (next == activeContent) next.setTranslationY(0f);
                }).start();

        for (View old : oldViews) {
            old.animate().cancel();
            old.animate().alpha(0f).translationY(-dp(5)).setDuration(155)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        if (old != activeContent && old.getParent() == content) {
                            content.removeView(old);
                        }
                    }).start();
        }
    }

    private void updateTabButtons() {
        for (int i = 0; i < tabButtons.size(); i++) {
            NavButton b = tabButtons.get(i);
            boolean selected = i == tab;
            b.icon.setSelectedState(selected);
            b.label.setTextColor(selected ? INK : MUTED2);
            b.box.setBackground(rounded(selected ? SELECTED_TAB : 0x00000000, dp(14)));
            b.box.animate().cancel();
            b.box.setScaleX(selected ? 1f : 0.98f);
            b.box.setScaleY(selected ? 1f : 0.98f);
            if (selected) b.box.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
        }
    }

    /** Лаконичные линейные иконки, нарисованные локально — без внешних ресурсов. */
    private static final class NavIconView extends View {
        static final int LOOK = 0, GRID = 1, PHOTO = 2, UPLOAD = 3, PROFILE = 4, TRYON = 5;
        private final int type;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean selected;

        NavIconView(MainActivity context, int type) {
            super(context);
            this.type = type;
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        void setSelectedState(boolean selected) {
            this.selected = selected;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float s = 10.5f * d;
            paint.setColor(selected ? ACCENT : MUTED2);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setAlpha(255);

            if (type == LOOK) {
                // Вешалка — собранный образ.
                Path p = new Path();
                p.moveTo(cx, cy - 6.8f * d);
                p.cubicTo(cx - 1.5f * d, cy - 9.7f * d, cx + 3.8f * d, cy - 10.4f * d,
                        cx + 3.3f * d, cy - 6.7f * d);
                p.lineTo(cx - 10.4f * d, cy + 2.2f * d);
                p.quadTo(cx - 11.5f * d, cy + 3.4f * d, cx - 9.6f * d, cy + 3.4f * d);
                p.lineTo(cx + 9.6f * d, cy + 3.4f * d);
                p.quadTo(cx + 11.5f * d, cy + 3.4f * d, cx + 10.4f * d, cy + 2.2f * d);
                canvas.drawPath(p, paint);
            } else if (type == GRID) {
                float r = 2.1f * d, gap = 3.4f * d, w = 6.2f * d;
                for (int row = 0; row < 2; row++) for (int col = 0; col < 2; col++) {
                    float x = cx - gap / 2f - w + col * (w + gap);
                    float y = cy - gap / 2f - w + row * (w + gap);
                    canvas.drawRoundRect(x, y, x + w, y + w, r, r, paint);
                }
            } else if (type == PHOTO) {
                RectF body = new RectF(cx - 10.2f * d, cy - 7.2f * d,
                        cx + 10.2f * d, cy + 7.6f * d);
                canvas.drawRoundRect(body, 3f * d, 3f * d, paint);
                Path top = new Path();
                top.moveTo(cx - 5.2f * d, cy - 7.2f * d);
                top.lineTo(cx - 3.4f * d, cy - 10f * d);
                top.lineTo(cx + 3.2f * d, cy - 10f * d);
                top.lineTo(cx + 5f * d, cy - 7.2f * d);
                canvas.drawPath(top, paint);
                canvas.drawCircle(cx, cy + 0.2f * d, 4.2f * d, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx + 6.3f * d, cy - 3.5f * d, 1f * d, paint);
            } else if (type == TRYON) {
                canvas.drawCircle(cx - 2f * d, cy - 5.7f * d, 3.2f * d, paint);
                Path body = new Path();
                body.moveTo(cx - 8.6f * d, cy + 9f * d);
                body.lineTo(cx - 7.2f * d, cy + 2f * d);
                body.quadTo(cx - 5.8f * d, cy - 0.5f * d, cx - 2f * d, cy - 0.5f * d);
                body.lineTo(cx + 3.5f * d, cy - 0.5f * d);
                body.quadTo(cx + 6.2f * d, cy - 0.5f * d, cx + 7.5f * d, cy + 2.2f * d);
                body.lineTo(cx + 8.7f * d, cy + 9f * d);
                canvas.drawPath(body, paint);
                Path sparkle = new Path();
                sparkle.moveTo(cx + 8.2f * d, cy - 9.7f * d);
                sparkle.lineTo(cx + 9.3f * d, cy - 7.4f * d);
                sparkle.lineTo(cx + 11.6f * d, cy - 6.5f * d);
                sparkle.lineTo(cx + 9.3f * d, cy - 5.6f * d);
                sparkle.lineTo(cx + 8.2f * d, cy - 3.3f * d);
                sparkle.lineTo(cx + 7.2f * d, cy - 5.6f * d);
                sparkle.lineTo(cx + 4.9f * d, cy - 6.5f * d);
                sparkle.lineTo(cx + 7.2f * d, cy - 7.4f * d);
                sparkle.close();
                canvas.drawPath(sparkle, paint);
            } else if (type == PROFILE) {
                canvas.drawCircle(cx, cy - 4.5f * d, 3.6f * d, paint);
                RectF shoulders = new RectF(cx - 8.8f * d, cy + 1f * d,
                        cx + 8.8f * d, cy + 10.5f * d);
                canvas.drawArc(shoulders, 195f, 150f, false, paint);
            } else {
                Path p = new Path();
                p.moveTo(cx, cy + 7f * d); p.lineTo(cx, cy - 7f * d);
                p.moveTo(cx - 5f * d, cy - 2f * d); p.lineTo(cx, cy - 7f * d);
                p.lineTo(cx + 5f * d, cy - 2f * d);
                canvas.drawPath(p, paint);
                canvas.drawLine(cx - 8f * d, cy + 7f * d, cx + 8f * d, cy + 7f * d, paint);
            }
        }
    }

    // ---- фото: встроенный выбор и анализ ---------------------------------

    void choosePhoto() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            startActivityForResult(pick, REQUEST_PHOTO);
        } catch (Exception e) {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            startActivityForResult(Intent.createChooser(pick, t("Выбери фото")), REQUEST_PHOTO);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PHOTO || resultCode != RESULT_OK || data == null
                || data.getData() == null) return;
        Uri uri = data.getData();
        int generation = ++photoGeneration;
        selectedPhoto = null;
        analysisResult = null;
        photoError = "";
        photoLoading = true;
        photoAnalyzing = false;
        selectedPhotoName = displayName(uri);
        refreshPhotoViews();

        photoWorker.execute(() -> {
            try {
                Bitmap bitmap = PhotoAnalyzer.readBitmap(this, uri);
                ui.post(() -> {
                    if (generation != photoGeneration) return;
                    selectedPhoto = bitmap;
                    photoLoading = false;
                    photoError = "";
                    refreshPhotoViews();
                });
            } catch (Exception e) {
                ui.post(() -> {
                    if (generation != photoGeneration) return;
                    photoLoading = false;
                    photoError = "Не удалось прочитать фото. Попробуй JPG, PNG или WebP.";
                    refreshPhotoViews();
                });
            }
        });
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) {}
        return "Фото образа";
    }

    void analyzePhoto() {
        if (selectedPhoto == null || photoAnalyzing || photoLoading) return;
        final int generation = ++photoGeneration;
        final Bitmap image = selectedPhoto;
        final String gender = photoGender;
        photoError = "";
        analysisResult = null;
        photoAnalyzing = true;
        refreshPhotoViews();

        photoWorker.execute(() -> {
            try {
                JSONObject result = PhotoAnalyzer.analyze(this, image, gender, new JSONArray());
                ui.post(() -> {
                    if (generation != photoGeneration) return;
                    analysisResult = result;
                    photoAnalyzing = false;
                    photoError = "";
                    if (result != null && !result.optString("style", "").trim().isEmpty()) {
                        LocalData.saveLatestAnalysis(this, result);
                    }
                    refreshPhotoViews();
                    if (profileTab != null) profileTab.refresh();
                });
            } catch (PhotoAnalyzer.ApiException e) {
                ui.post(() -> {
                    if (generation != photoGeneration) return;
                    photoAnalyzing = false;
                    photoError = readableError(e);
                    refreshPhotoViews();
                });
            } catch (Exception e) {
                ui.post(() -> {
                    if (generation != photoGeneration) return;
                    photoAnalyzing = false;
                    photoError = t("Не удалось подключиться к нейросети. Проверь интернет и попробуй ещё раз.");
                    refreshPhotoViews();
                });
            }
        });
    }

    private String readableError(PhotoAnalyzer.ApiException error) {
        int status = error == null ? -1 : error.status;
        if (status == 0 && error.getMessage() != null) return t(error.getMessage());
        if (status == 401 || status == 403) return t("API-ключ отклонён или у него нет доступа к этой модели.");
        if (status == 400) return t("Провайдер отклонил запрос. Проверь модель и поддержку анализа изображений.");
        if (status == 404) return t("Модель или endpoint не найдены. Проверь параметры AI-провайдера.");
        if (status == 429) return t("Лимит запросов API исчерпан или слишком много запросов. Проверь тариф и попробуй позже.");
        if (status == 413) return t("Фото слишком большое. Выбери другое изображение.");
        if (status == 422) return t("Нейросеть вернула стиль, которого нет в каталоге. Повтори анализ.");
        if (status == 503) return t("Нейросеть временно занята. Подожди немного и повтори.");
        return t("Не удалось получить ответ от нейросети. Проверь интернет и попробуй ещё раз.");
    }

    void refreshPhotoViews() {
        if (styleTab != null) styleTab.refreshPhotoPanel();
        if (photoTab != null) photoTab.refresh();
        if (tryOnTab != null) tryOnTab.refresh();
    }

    void executePhotoTask(Runnable task) {
        if (task != null && !photoWorker.isShutdown()) photoWorker.execute(task);
    }

    void onOutfitChanged() {
        if (tryOnTab != null) tryOnTab.onOutfitChanged();
    }

    void onAuthStateChanged() {
        if (userDataSync != null) userDataSync.onAuthStateChanged();
        analysisResult = PhotoAnalyzer.sanitizeStoredAnalysis(this, LocalData.latestAnalysis(this));
        if (styleTab != null) styleTab.reloadPreferencesFromData();
        if (catalogTab != null) catalogTab.refreshFavoriteStates();
        if (profileTab != null) profileTab.refresh();
        refreshPhotoViews();
    }

    void scheduleUserDataSync() {
        if (userDataSync != null) userDataSync.requestSync();
    }

    void onUserDataSyncStateChanged() {
        if (profileTab != null) profileTab.refresh();
    }

    void onUserDataSyncApplied() {
        analysisResult = PhotoAnalyzer.sanitizeStoredAnalysis(this, LocalData.latestAnalysis(this));
        if (styleTab != null) styleTab.reloadPreferencesFromData();
        if (profileTab != null) profileTab.refresh();
        if (catalogTab != null) catalogTab.refreshFavoriteStates();
        if (styleTab != null) styleTab.refreshFavoriteButton();
        refreshPhotoViews();
    }

    void applyDetectedStyle(String styleName, String resultGender) {
        if (styleTab != null) styleTab.applyDetectedStyle(styleName, resultGender);
        selectTab(TAB_STYLE);
    }

    void openPhotoDetails() {
        selectTab(TAB_PHOTO);
    }

    // ---- загрузка данных -------------------------------------------------

    @Override public void onStoreReady() {
        ui.post(() -> {
            styleTab.bind(new ArrayList<>(Store.get().items));
            catalogTab.bind(new ArrayList<>(Store.get().items));
            photoTab.bind();
            refreshPhotoViews();
            if (profileTab != null) profileTab.refresh();
            if (tryOnTab != null) tryOnTab.refresh();
        });
    }

    String t(String text) {
        return LocaleText.translate(text, LocalData.isEnglish(this));
    }

    TextView iconButton(String glyph, String description, Runnable action) {
        TextView button = label(glyph, 19, INK);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(t(description));
        button.setBackground(outlined(CARD2, STROKE_SOFT, dp(15)));
        button.setClickable(true);
        button.setFocusable(true);
        button.setOnClickListener(v -> { if (action != null) action.run(); });
        addPressEffect(button);
        return button;
    }

    void manualUpdateCheck() {
        if (updateChecker != null) updateChecker.checkManual();
    }

    String installedVersionName() {
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName == null ? "—" : info.versionName;
        } catch (Exception ignored) {
            return "—";
        }
    }

    void onAutoUpdatesChanged() {
        if (photoTab != null) photoTab.refresh();
        if (profileTab != null) profileTab.refresh();
    }

    void refreshAppearance(boolean reopenSettings) {
        int selected = isValidTab(tab) ? tab : TAB_PHOTO;
        StyleTab.State styleState = styleTab == null ? null : styleTab.saveState();
        CatalogTab.State catalogState = catalogTab == null ? null : catalogTab.saveState();
        for (View overlay : new ArrayList<>(modalOverlays)) {
            if (overlay != null && overlay.getParent() instanceof ViewGroup) {
                ((ViewGroup) overlay.getParent()).removeView(overlay);
            }
        }
        modalOverlays.clear();
        applyPalette(LocalData.isLightTheme(this));
        buildInterface(selected, styleState, catalogState);
        if (updateChecker != null) updateChecker.onAppearanceChanged();
        if (reopenSettings) SettingsSheet.show(this);
    }

    void refreshFavoritesUi() {
        if (profileTab != null) profileTab.refresh();
        if (catalogTab != null) catalogTab.refreshFavoriteStates();
        if (styleTab != null) styleTab.refreshFavoriteButton();
    }

    void openLatestAnalysis() {
        JSONObject latest = LocalData.latestAnalysis(this);
        if (latest == null) return;
        photoGeneration++;
        selectedPhoto = null;
        selectedPhotoName = "";
        photoLoading = false;
        photoAnalyzing = false;
        photoError = "";
        analysisResult = latest;
        selectTab(TAB_PHOTO);
        refreshPhotoViews();
    }

    // ---- окна, системная кнопка «назад» и анимации -----------------------

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleBack();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (updateChecker != null) updateChecker.resumeInstallIfAllowed();
        if (userDataSync != null) userDataSync.onAppResumed();
    }

    private boolean handleBack() {
        if (dismissTopModal()) return true;
        if (tab != TAB_PHOTO) {
            selectTab(TAB_PHOTO);
            return true;
        }
        finish();
        return true;
    }

    private boolean dismissTopModal() {
        for (int i = modalDialogs.size() - 1; i >= 0; i--) {
            Dialog dialog = modalDialogs.get(i);
            if (dialog != null && dialog.isShowing()) {
                dialog.dismiss();
                return true;
            }
            modalDialogs.remove(i);
        }
        for (int i = modalOverlays.size() - 1; i >= 0; i--) {
            View overlay = modalOverlays.get(i);
            if (overlay != null && overlay.getParent() != null) {
                dismissModalOverlay(overlay);
                return true;
            }
            modalOverlays.remove(i);
        }
        return false;
    }

    void registerModalDialog(Dialog dialog) {
        if (dialog != null && !modalDialogs.contains(dialog)) modalDialogs.add(dialog);
    }

    void unregisterModalDialog(Dialog dialog) {
        modalDialogs.remove(dialog);
    }

    void registerModalOverlay(View overlay) {
        if (overlay != null && !modalOverlays.contains(overlay)) modalOverlays.add(overlay);
    }

    void dismissModalOverlay(View overlay) {
        if (overlay == null) return;
        if (Boolean.TRUE.equals(overlay.getTag())) return;
        ViewGroup parent = overlay.getParent() instanceof ViewGroup
                ? (ViewGroup) overlay.getParent() : null;
        if (parent == null) {
            modalOverlays.remove(overlay);
            return;
        }
        overlay.setTag(Boolean.TRUE);
        overlay.animate().cancel();
        overlay.animate().alpha(0f).translationY(dp(8)).setDuration(160)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .withEndAction(() -> {
                    if (overlay.getParent() == parent) parent.removeView(overlay);
                    modalOverlays.remove(overlay);
                    overlay.setTag(null);
                }).start();
    }

    void animateIn(View view, long delayMs) {
        if (view == null) return;
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(dp(10));
        view.setScaleX(0.985f);
        view.setScaleY(0.985f);
        view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(Math.max(0, delayMs)).setDuration(270)
                .setInterpolator(new DecelerateInterpolator(1.55f)).start();
    }

    void addPressEffect(View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            if (!v.isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.975f).scaleY(0.975f).setDuration(100)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(190)
                        .setInterpolator(new OvershootInterpolator(1.15f)).start();
            }
            return false;
        });
    }

    @Override
    protected void onDestroy() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            Api33Back.unregister(this, backCallback);
            backCallback = null;
        }
        if (updateChecker != null) updateChecker.shutdown();
        if (userDataSync != null) userDataSync.shutdown();
        photoWorker.shutdownNow();
        authWorker.shutdownNow();
        if (tryOnTab != null) tryOnTab.shutdown();
        super.onDestroy();
    }

    /** API 33+ callback изолирован во вложенном классе, чтобы сохранить minSdk 23. */
    private static final class Api33Back {
        static Object register(MainActivity activity) {
            OnBackInvokedCallback callback = activity::handleBack;
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return callback;
        }

        static void unregister(MainActivity activity, Object callback) {
            activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                    (OnBackInvokedCallback) callback);
        }
    }

    // ---- утилиты --------------------------------------------------------

    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(CARD, dp(20)));
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        return c;
    }

    GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    GradientDrawable outlined(int color, int stroke, int radius) {
        GradientDrawable d = rounded(color, radius);
        d.setStroke(dp(1), stroke);
        return d;
    }

    TextView label(String s, float size, int color) {
        TextView tv = new TextView(this);
        tv.setText(t(s));
        tv.setTextSize(size);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return tv;
    }

    void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) {}
    }
}
