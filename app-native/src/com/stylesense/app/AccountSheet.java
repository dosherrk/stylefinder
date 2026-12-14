package com.stylesense.app;

import android.app.Dialog;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.Patterns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Native email/password account screen backed by the same Supabase Auth project as the site. */
final class AccountSheet {
    private static final int LOGIN = 0;
    private static final int SIGNUP = 1;
    private static final int FORGOT = 2;

    private final MainActivity a;
    private final Dialog dialog;
    private final LinearLayout card;
    private int mode = LOGIN;
    private boolean busy;
    private EditText emailInput;
    private EditText passwordInput;
    private TextView status;
    private TextView submit;
    private TextView loginTab;
    private TextView signupTab;
    private TextView forgot;

    private AccountSheet(MainActivity activity) {
        a = activity;
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(22), a.dp(20), a.dp(22), a.dp(20));
        card.setBackground(a.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, a.dp(24)));
    }

    static void show(MainActivity activity) {
        if (activity == null || activity.isFinishing() || activity.auth == null) return;
        AccountSheet sheet = new AccountSheet(activity);
        sheet.build();
    }

    private void build() {
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, a.dp(2));
        scroll.addView(card, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout heading = new LinearLayout(a);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.label("Аккаунт StyleSense", 20, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = a.label("×", 25, MainActivity.MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(a.rounded(MainActivity.SOFT_FILL, a.dp(99)));
        close.setClickable(true);
        close.setOnClickListener(v -> dialog.dismiss());
        heading.addView(close, new LinearLayout.LayoutParams(a.dp(38), a.dp(38)));
        card.addView(heading);

        if (a.auth.isSignedIn()) {
            addSignedInContent();
        } else {
            addAuthContent();
        }

        dialog.setContentView(scroll);
        dialog.setOnDismissListener(d -> a.unregisterModalDialog(dialog));
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = new WindowManager.LayoutParams();
            params.copyFrom(window.getAttributes());
            params.width = Math.min(a.getResources().getDisplayMetrics().widthPixels - a.dp(32), a.dp(420));
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.CENTER;
            params.dimAmount = 0.72f;
            window.setAttributes(params);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.setCanceledOnTouchOutside(true);
        a.registerModalDialog(dialog);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels - a.dp(32), a.dp(420)),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void addSignedInContent() {
        TextView intro = a.label("Вы вошли в общий аккаунт StyleSense. Его можно использовать и на сайте.",
                12.5f, MainActivity.MUTED);
        intro.setLineSpacing(a.dp(3), 1f);
        LinearLayout.LayoutParams introLp = matchWrap();
        introLp.topMargin = a.dp(12);
        card.addView(intro, introLp);

        TextView account = a.label(a.auth.email(), 14, MainActivity.INK);
        account.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        account.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
        account.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(14)));
        LinearLayout.LayoutParams accountLp = matchWrap();
        accountLp.topMargin = a.dp(15);
        card.addView(account, accountLp);

        TextView signOut = button("Выйти", false);
        LinearLayout.LayoutParams outLp = matchWrap();
        outLp.topMargin = a.dp(14);
        card.addView(signOut, outLp);
        signOut.setOnClickListener(v -> signOut());
    }

    private void addAuthContent() {
        TextView intro = a.label("Используйте те же email и пароль, что и на сайте. Для нового аккаунта потребуется подтвердить email.",
                12.5f, MainActivity.MUTED);
        intro.setLineSpacing(a.dp(3), 1f);
        LinearLayout.LayoutParams introLp = matchWrap();
        introLp.topMargin = a.dp(10);
        card.addView(intro, introLp);

        LinearLayout tabs = new LinearLayout(a);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
        tabs.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        loginTab = tab("Войти", LOGIN);
        signupTab = tab("Регистрация", SIGNUP);
        tabs.addView(loginTab, new LinearLayout.LayoutParams(0, a.dp(38), 1f));
        tabs.addView(signupTab, new LinearLayout.LayoutParams(0, a.dp(38), 1f));
        LinearLayout.LayoutParams tabsLp = matchWrap();
        tabsLp.topMargin = a.dp(15);
        card.addView(tabs, tabsLp);

        emailInput = input("Email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailInput.setSingleLine(true);
        emailInput.setMaxLines(1);
        emailInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(254)});
        emailInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        LinearLayout.LayoutParams emailLp = matchWrap();
        emailLp.topMargin = a.dp(14);
        card.addView(emailInput, emailLp);

        passwordInput = input("Пароль · не менее 8 символов", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setSingleLine(true);
        passwordInput.setMaxLines(1);
        passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        LinearLayout.LayoutParams passwordLp = matchWrap();
        passwordLp.topMargin = a.dp(9);
        card.addView(passwordInput, passwordLp);

        forgot = link("Забыли пароль?", this::setForgotMode);
        LinearLayout.LayoutParams forgotLp = wrapWrap();
        forgotLp.gravity = Gravity.CENTER_HORIZONTAL;
        forgotLp.topMargin = a.dp(6);
        card.addView(forgot, forgotLp);

        submit = button("Войти", true);
        LinearLayout.LayoutParams submitLp = matchWrap();
        submitLp.topMargin = a.dp(11);
        card.addView(submit, submitLp);
        submit.setOnClickListener(v -> submit());

        status = a.label("", 11.5f, MainActivity.MUTED);
        status.setGravity(Gravity.CENTER);
        status.setMinHeight(a.dp(24));
        status.setLineSpacing(a.dp(2), 1f);
        LinearLayout.LayoutParams statusLp = matchWrap();
        statusLp.topMargin = a.dp(9);
        card.addView(status, statusLp);
        renderMode();
    }

    private TextView tab(String text, int targetMode) {
        TextView view = a.label(text, 11.5f, MainActivity.MUTED);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setClickable(true);
        view.setOnClickListener(v -> setMode(targetMode));
        return view;
    }

    private EditText input(String hint, int type) {
        EditText edit = new EditText(a);
        edit.setTextColor(MainActivity.INK);
        edit.setHintTextColor(MainActivity.MUTED2);
        edit.setHint(hint);
        edit.setTextSize(14);
        edit.setPadding(a.dp(13), a.dp(11), a.dp(13), a.dp(11));
        edit.setBackground(a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(13)));
        edit.setInputType(type);
        edit.setSelectAllOnFocus(false);
        return edit;
    }

    private void setMode(int next) {
        mode = next;
        if (status != null) status.setText("");
        renderMode();
    }

    private void setForgotMode() {
        mode = FORGOT;
        if (status != null) status.setText("");
        renderMode();
    }

    private void renderMode() {
        if (emailInput == null || passwordInput == null || submit == null) return;
        boolean forgotMode = mode == FORGOT;
        boolean signupMode = mode == SIGNUP;
        if (loginTab != null) {
            loginTab.setTextColor(mode == LOGIN ? MainActivity.ACCENT_INK : MainActivity.MUTED);
            loginTab.setBackground(mode == LOGIN ? a.rounded(MainActivity.ACCENT, a.dp(99)) : null);
        }
        if (signupTab != null) {
            signupTab.setTextColor(mode == SIGNUP ? MainActivity.ACCENT_INK : MainActivity.MUTED);
            signupTab.setBackground(mode == SIGNUP ? a.rounded(MainActivity.ACCENT, a.dp(99)) : null);
        }
        passwordInput.setVisibility(forgotMode ? View.GONE : View.VISIBLE);
        if (forgot != null) forgot.setVisibility(mode == LOGIN ? View.VISIBLE : View.GONE);
        submit.setText(a.t(forgotMode ? "Отправить ссылку" : signupMode ? "Создать аккаунт" : "Войти"));
        if (status != null) status.setTextColor(MainActivity.MUTED);
    }

    private void submit() {
        if (busy || emailInput == null) return;
        String email = emailInput.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        String password = passwordInput == null ? "" : passwordInput.getText().toString();
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches() || email.length() > 254) {
            showStatus("Введите корректный email.", true);
            return;
        }
        final int requestMode = mode;
        if (requestMode != FORGOT && (password.length() < 8 || password.length() > 128)) {
            showStatus("Пароль должен содержать от 8 до 128 символов.", true);
            return;
        }
        setBusy(true);
        showStatus(requestMode == FORGOT ? "Отправляем ссылку…" : "Связываемся с аккаунтом…", false);
        a.authWorker.execute(() -> {
            try {
                if (requestMode == LOGIN) {
                    a.auth.signIn(email, password);
                    a.runOnUiThread(() -> finishSignedIn());
                } else if (requestMode == SIGNUP) {
                    boolean confirmationRequired = a.auth.signUp(email, password);
                    if (!confirmationRequired && a.auth.isSignedIn()) {
                        a.runOnUiThread(() -> finishSignedIn());
                    } else {
                        a.runOnUiThread(() -> {
                            passwordInput.setText("");
                            setBusy(false);
                            showStatus("Если адрес новый, письмо с подтверждением отправлено. Подтвердите email, затем войдите в приложение.", false);
                        });
                    }
                } else {
                    a.auth.requestPasswordReset(email);
                    a.runOnUiThread(() -> {
                        setBusy(false);
                        showStatus("Если аккаунт с этим адресом существует, письмо со ссылкой уже отправлено.", false);
                    });
                }
            } catch (SupabaseAuth.AuthException e) {
                a.runOnUiThread(() -> {
                    setBusy(false);
                    showStatus(friendlyError(e), true);
                    if (passwordInput != null) passwordInput.setText("");
                });
            }
        });
    }

    private void signOut() {
        if (busy) return;
        String token = a.auth.clearLocalSession();
        a.onAuthStateChanged();
        setBusy(true);
        showStatus("Выходим из аккаунта…", false);
        a.authWorker.execute(() -> {
            a.auth.revokeLocalSession(token);
            a.runOnUiThread(() -> {
                if (dialog.isShowing()) dialog.dismiss();
            });
        });
    }

    private void finishSignedIn() {
        a.onAuthStateChanged();
        if (!dialog.isShowing()) return;
        setBusy(false);
        passwordInput.setText("");
        dialog.dismiss();
    }

    private String friendlyError(SupabaseAuth.AuthException error) {
        String code = error == null ? "" : error.code.toLowerCase(java.util.Locale.ROOT);
        if (code.contains("invalid_credentials") || code.contains("invalid_login")
                || code.contains("invalid_grant")) return a.t("Неверный email или пароль.");
        if (code.contains("email_not_confirmed") || code.contains("email not confirmed")) {
            return a.t("Сначала подтвердите email по ссылке из письма.");
        }
        if (code.contains("already_registered") || code.contains("user_already_exists")
                || code.contains("email_exists") || code.contains("email_already_exists")) {
            return a.t("Аккаунт с таким email уже существует. Войдите или восстановите пароль.");
        }
        if (code.contains("weak_password") || code.contains("password_should_be_at_least")) {
            return a.t("Пароль должен содержать не менее 8 символов.");
        }
        if (code.contains("rate_limit") || code.contains("too_many_requests")
                || code.contains("over_email_send_rate_limit")) {
            return a.t("Слишком много попыток. Подождите и попробуйте снова.");
        }
        if (code.contains("redirect_url_not_allowed") || code.contains("redirect_to_not_allowed")) {
            return a.t("Регистрация и сброс пароля пока не настроены на сервере. Попробуйте позже.");
        }
        if (code.equals("secure_storage_error")) {
            return a.t("Не удалось безопасно сохранить сессию на этом устройстве.");
        }
        if (code.equals("session_expired")) return a.t("Сессия истекла. Войдите снова.");
        return a.t("Не удалось связаться с сервисом входа. Проверьте интернет и попробуйте позже.");
    }

    private void setBusy(boolean value) {
        busy = value;
        if (submit != null) submit.setEnabled(!value);
        if (emailInput != null) emailInput.setEnabled(!value);
        if (passwordInput != null) passwordInput.setEnabled(!value && mode != FORGOT);
        if (loginTab != null) loginTab.setEnabled(!value);
        if (signupTab != null) signupTab.setEnabled(!value);
        if (forgot != null) forgot.setEnabled(!value);
    }

    private void showStatus(String message, boolean error) {
        if (status == null) return;
        status.setText(a.t(message));
        status.setTextColor(error ? MainActivity.ERROR : MainActivity.MUTED);
    }

    private TextView button(String text, boolean primary) {
        TextView view = a.label(text, 12.5f, primary ? MainActivity.ACCENT_INK : MainActivity.INK);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setGravity(Gravity.CENTER);
        view.setPadding(a.dp(13), a.dp(12), a.dp(13), a.dp(12));
        view.setBackground(primary ? a.rounded(MainActivity.ACCENT, a.dp(99))
                : a.outlined(MainActivity.SOFT_FILL, MainActivity.STROKE_SOFT, a.dp(99)));
        view.setClickable(true);
        a.addPressEffect(view);
        return view;
    }

    private TextView link(String text, Runnable action) {
        TextView view = a.label(text, 11.5f, MainActivity.MUTED);
        view.setPadding(a.dp(9), a.dp(7), a.dp(9), a.dp(7));
        view.setClickable(true);
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
