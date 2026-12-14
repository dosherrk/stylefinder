package com.stylesense.app;

import android.app.Dialog;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/** Isolated WebView wrapper for Cloudflare Turnstile; never loads arbitrary pages. */
final class TurnstileSheet {
    interface Callback { void onToken(String token); }

    private TurnstileSheet() {}

    static void show(MainActivity activity, Callback callback) {
        if (activity == null || callback == null || activity.isFinishing()) return;
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(activity.dp(18), activity.dp(18), activity.dp(18), activity.dp(15));
        card.setBackground(activity.outlined(MainActivity.CARD, MainActivity.STROKE_SOFT, activity.dp(22)));

        LinearLayout heading = new LinearLayout(activity);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = activity.label("Проверка безопасности", 17, MainActivity.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = activity.label("×", 25, MainActivity.MUTED);
        close.setGravity(Gravity.CENTER);
        close.setClickable(true);
        close.setOnClickListener(v -> dialog.dismiss());
        heading.addView(close, new LinearLayout.LayoutParams(activity.dp(38), activity.dp(38)));
        card.addView(heading);

        TextView message = activity.label("Пройдите проверку, чтобы подготовить запуск примерки.",
                11.5f, MainActivity.MUTED);
        message.setLineSpacing(activity.dp(2), 1f);
        LinearLayout.LayoutParams messageLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        messageLp.topMargin = activity.dp(7);
        card.addView(message, messageLp);

        WebView web = new WebView(activity);
        web.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new TokenBridge(activity, dialog, callback), "StyleSenseTurnstile");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri uri = request.getUrl();
                String host = uri == null ? "" : String.valueOf(uri.getHost());
                boolean trusted = "stylesense-eight.vercel.app".equalsIgnoreCase(host)
                        || "challenges.cloudflare.com".equalsIgnoreCase(host);
                return !trusted;
            }
        });
        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(108));
        webLp.topMargin = activity.dp(9);
        card.addView(web, webLp);

        TextView cancel = activity.label("Отмена", 12, MainActivity.MUTED);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(activity.dp(10), activity.dp(10), activity.dp(10), activity.dp(8));
        cancel.setClickable(true);
        cancel.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cancelLp.topMargin = activity.dp(4);
        card.addView(cancel, cancelLp);

        dialog.setContentView(card);
        dialog.setOnDismissListener(d -> {
            activity.unregisterModalDialog(dialog);
            web.removeJavascriptInterface("StyleSenseTurnstile");
            web.stopLoading();
            web.loadUrl("about:blank");
            web.destroy();
        });
        Window window = dialog.getWindow();
        int width = Math.min(activity.getResources().getDisplayMetrics().widthPixels - activity.dp(28), activity.dp(420));
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = new WindowManager.LayoutParams();
            params.copyFrom(window.getAttributes());
            params.width = width;
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.CENTER;
            params.dimAmount = 0.74f;
            window.setAttributes(params);
        }
        activity.registerModalDialog(dialog);
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        web.loadDataWithBaseURL(SupabaseConfig.TURNSTILE_BASE_URL,
                html(SupabaseConfig.TURNSTILE_SITE_KEY), "text/html", "UTF-8", null);
    }

    private static String html(String siteKey) {
        return "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<style>html,body{margin:0;padding:0;background:transparent;color:#ddd;font:13px sans-serif;overflow:hidden}"
                + "#widget{min-height:72px;display:flex;justify-content:center;align-items:center}"
                + "#msg{text-align:center;color:#aaa;font-size:12px;padding:10px}</style></head><body>"
                + "<div id=\"widget\"></div><div id=\"msg\">Загружаем проверку…</div>"
                + "<script src=\"https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit\" async defer></script>"
                + "<script>(function(){var ready=false;function render(){if(ready||!window.turnstile)return;ready=true;"
                + "document.getElementById('widget').innerHTML='';try{window.turnstile.render('#widget',{sitekey:'"
                + siteKey + "',action:'tryon_start',theme:'dark',callback:function(token){"
                + "if(typeof token==='string'&&token.length>0&&token.length<4096){StyleSenseTurnstile.onToken(token);}},"
                + "'expired-callback':function(){document.getElementById('msg').textContent='Проверка истекла. Пройдите её ещё раз.';},"
                + "'error-callback':function(){document.getElementById('msg').textContent='Не удалось пройти проверку. Попробуйте позже.';}});"
                + "}catch(e){document.getElementById('msg').textContent='Проверка временно недоступна.';}}"
                + "var timer=setInterval(function(){if(window.turnstile){clearInterval(timer);render();}},250);"
                + "setTimeout(function(){clearInterval(timer);if(!ready)document.getElementById('msg').textContent='Проверка не загрузилась.';},15000);})();</script>"
                + "</body></html>";
    }

    private static final class TokenBridge {
        private final WeakReference<MainActivity> activity;
        private final WeakReference<Dialog> dialog;
        private final Callback callback;

        TokenBridge(MainActivity activity, Dialog dialog, Callback callback) {
            this.activity = new WeakReference<>(activity);
            this.dialog = new WeakReference<>(dialog);
            this.callback = callback;
        }

        @JavascriptInterface public void onToken(String token) {
            if (token == null || token.isEmpty() || token.length() > 4096) return;
            for (int i = 0; i < token.length(); i++) if (Character.isWhitespace(token.charAt(i))) return;
            MainActivity owner = activity.get();
            if (owner == null || owner.isFinishing()) return;
            owner.runOnUiThread(() -> {
                Dialog current = dialog.get();
                if (current == null || !current.isShowing()) return;
                callback.onToken(token);
                current.dismiss();
            });
        }
    }
}
