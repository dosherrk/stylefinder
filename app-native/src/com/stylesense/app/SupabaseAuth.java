package com.stylesense.app;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

/** Email/password Supabase Auth shared with the StyleSense website. */
final class SupabaseAuth {
    private static final int CONNECT_TIMEOUT_MS = 12000;
    private static final int READ_TIMEOUT_MS = 18000;
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    private final Context app;
    private volatile Session session;

    SupabaseAuth(Context context) {
        app = context.getApplicationContext();
        session = decodeStoredSession(SecureSessionStore.read(app));
    }

    boolean isSignedIn() {
        Session current = session;
        return current != null && !current.accessToken.isEmpty() && !current.email.isEmpty();
    }

    String email() {
        Session current = session;
        return current == null ? "" : current.email;
    }

    String userId() {
        Session current = session;
        return current == null ? "" : current.userId;
    }

    /** Passwords are used only for this request and are never persisted. */
    synchronized void signIn(String email, String password) throws AuthException {
        JSONObject body = new JSONObject();
        try {
            body.put("email", normalizeEmail(email));
            body.put("password", password);
        } catch (Exception e) {
            throw new AuthException("invalid_request", 0);
        }
        JSONObject result = request("/auth/v1/token?grant_type=password", "POST", body, null);
        Session next = sessionFrom(result, null);
        if (next == null) throw new AuthException("session_missing", 0);
        if (!next.emailConfirmed) throw new AuthException("email_not_confirmed", 401);
        store(next);
    }

    /** Returns true when email confirmation is still required. */
    synchronized boolean signUp(String email, String password) throws AuthException {
        JSONObject body = new JSONObject();
        try {
            body.put("email", normalizeEmail(email));
            body.put("password", password);
        } catch (Exception e) {
            throw new AuthException("invalid_request", 0);
        }
        String redirect = encode(SupabaseConfig.WEBSITE_AUTH_REDIRECT);
        JSONObject result = request("/auth/v1/signup?redirect_to=" + redirect, "POST", body, null);
        Session next = sessionFrom(result, null);
        if (next != null && next.emailConfirmed) {
            store(next);
            return false;
        }
        return true;
    }

    synchronized void requestPasswordReset(String email) throws AuthException {
        JSONObject body = new JSONObject();
        try { body.put("email", normalizeEmail(email)); }
        catch (Exception e) { throw new AuthException("invalid_request", 0); }
        String redirect = encode(SupabaseConfig.WEBSITE_AUTH_REDIRECT);
        request("/auth/v1/recover?redirect_to=" + redirect, "POST", body, null);
    }

    /** Removes the local credential immediately; the caller may revoke it in the background. */
    synchronized String clearLocalSession() {
        Session previous = session;
        session = null;
        SecureSessionStore.clear(app);
        return previous == null ? "" : previous.accessToken;
    }

    void revokeLocalSession(String accessToken) {
        if (accessToken == null || accessToken.isEmpty()) return;
        try {
            request("/auth/v1/logout?scope=local", "POST", new JSONObject(), accessToken);
        } catch (AuthException ignored) {
            // Local sign-out is already complete; remote revocation is best-effort.
        }
    }

    /** Returns an access token, refreshing and rotating the encrypted refresh token if needed. */
    synchronized String accessToken() throws AuthException {
        Session current = session;
        if (current == null || current.refreshToken.isEmpty()) throw new AuthException("auth_required", 401);
        long now = System.currentTimeMillis() / 1000L;
        if (current.expiresAtSeconds > now + 120) return current.accessToken;
        JSONObject body = new JSONObject();
        try { body.put("refresh_token", current.refreshToken); }
        catch (Exception e) { throw new AuthException("invalid_session", 0); }
        JSONObject result;
        try {
            result = request("/auth/v1/token?grant_type=refresh_token", "POST", body, null);
        } catch (AuthException e) {
            if (e.status == 400 || e.status == 401 || "invalid_grant".equals(e.code)) {
                session = null;
                SecureSessionStore.clear(app);
                throw new AuthException("session_expired", e.status);
            }
            throw e;
        }
        Session refreshed = sessionFrom(result, current);
        if (refreshed == null || !refreshed.emailConfirmed) {
            session = null;
            SecureSessionStore.clear(app);
            throw new AuthException("session_expired", 401);
        }
        store(refreshed);
        return refreshed.accessToken;
    }

    /** Revalidates a restored access token against Supabase Auth without logging it. */
    synchronized void validateSession() throws AuthException {
        String token = accessToken();
        JSONObject user = request("/auth/v1/user", "GET", null, token);
        String id = user.optString("id", "");
        String email = normalizeEmail(user.optString("email", ""));
        boolean confirmed = hasConfirmedEmail(user);
        if (id.isEmpty() || email.isEmpty() || !confirmed) {
            session = null;
            SecureSessionStore.clear(app);
            throw new AuthException("session_expired", 401);
        }
        Session current = session;
        if (current != null && (!id.equals(current.userId) || !email.equals(current.email))) {
            session = null;
            SecureSessionStore.clear(app);
            throw new AuthException("session_mismatch", 401);
        }
        if (current != null && !current.emailConfirmed) store(new Session(current.accessToken,
                current.refreshToken, current.expiresAtSeconds, id, email, true));
    }

    private JSONObject request(String path, String method, JSONObject body, String bearer) throws AuthException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(SupabaseConfig.URL + path).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY);
            connection.setRequestProperty("Accept", "application/json");
            if (bearer != null && !bearer.isEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer " + bearer);
            }
            if (body != null) {
                byte[] payload = body.toString().getBytes("UTF-8");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(payload.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(payload); }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 400
                    ? connection.getInputStream() : connection.getErrorStream();
            String text = readLimited(stream, MAX_RESPONSE_BYTES);
            JSONObject json;
            try { json = text.trim().isEmpty() ? new JSONObject() : new JSONObject(text); }
            catch (Exception e) { throw new AuthException("invalid_response", status); }
            if (status < 200 || status >= 300) {
                throw new AuthException(errorCode(json), status);
            }
            return json;
        } catch (AuthException e) {
            throw e;
        } catch (Exception e) {
            throw new AuthException("network_error", 0);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readLimited(InputStream stream, int maxBytes) throws Exception {
        if (stream == null) return "";
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = in.read(buffer)) != -1) {
                total += count;
                if (total > maxBytes) throw new IllegalStateException("response_too_large");
                out.write(buffer, 0, count);
            }
            return out.toString("UTF-8");
        }
    }

    private Session sessionFrom(JSONObject response, Session fallback) throws AuthException {
        JSONObject user = response.optJSONObject("user");
        String access = response.optString("access_token", "");
        String refresh = response.optString("refresh_token", "");
        if (user == null && fallback != null) user = new JSONObject();
        if (user == null) return null;
        String id = user.optString("id", fallback == null ? "" : fallback.userId);
        String email = normalizeEmail(user.optString("email", fallback == null ? "" : fallback.email));
        boolean confirmed = hasConfirmedEmail(user) || (fallback != null && fallback.emailConfirmed);
        if (access.isEmpty() && fallback != null) access = fallback.accessToken;
        if (refresh.isEmpty() && fallback != null) refresh = fallback.refreshToken;
        if (access.isEmpty() || refresh.isEmpty() || email.isEmpty()) return null;
        long now = System.currentTimeMillis() / 1000L;
        long expiresAt = response.optLong("expires_at", 0);
        if (expiresAt <= now) {
            long expiresIn = Math.max(60L, response.optLong("expires_in", 3600L));
            expiresAt = now + Math.min(expiresIn, 60L * 60L * 24L * 365L);
        }
        return new Session(access, refresh, expiresAt, id, email, confirmed);
    }

    private void store(Session value) throws AuthException {
        try {
            SecureSessionStore.write(app, value.toJson().toString());
            session = value;
        } catch (Exception e) {
            session = null;
            SecureSessionStore.clear(app);
            throw new AuthException("secure_storage_error", 0);
        }
    }

    private static Session decodeStoredSession(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            JSONObject value = new JSONObject(raw);
            String access = value.optString("access", "");
            String refresh = value.optString("refresh", "");
            String email = normalizeEmail(value.optString("email", ""));
            if (access.isEmpty() || refresh.isEmpty() || email.isEmpty()) return null;
            return new Session(access, refresh, value.optLong("expiresAt", 0),
                    value.optString("userId", ""), email, value.optBoolean("confirmed", false));
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean hasConfirmedEmail(JSONObject user) {
        return !user.optString("email_confirmed_at", "").trim().isEmpty()
                || !user.optString("confirmed_at", "").trim().isEmpty();
    }

    private static String errorCode(JSONObject json) {
        String[] candidates = {"code", "error_code", "error", "msg", "message", "error_description"};
        for (String key : candidates) {
            String value = json.optString(key, "").trim().toLowerCase(Locale.ROOT);
            if (value.isEmpty()) continue;
            String normalized = value.replaceAll("[^a-z0-9_ -]", "").replace(' ', '_');
            if (normalized.length() > 96) normalized = normalized.substring(0, 96);
            return normalized;
        }
        return "auth_request_failed";
    }

    private static String normalizeEmail(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String encode(String value) throws AuthException {
        try { return URLEncoder.encode(value, "UTF-8"); }
        catch (Exception e) { throw new AuthException("invalid_redirect", 0); }
    }

    static final class Session {
        final String accessToken;
        final String refreshToken;
        final long expiresAtSeconds;
        final String userId;
        final String email;
        final boolean emailConfirmed;

        Session(String accessToken, String refreshToken, long expiresAtSeconds,
                String userId, String email, boolean emailConfirmed) {
            this.accessToken = accessToken;
            this.refreshToken = refreshToken;
            this.expiresAtSeconds = expiresAtSeconds;
            this.userId = userId == null ? "" : userId;
            this.email = email == null ? "" : email;
            this.emailConfirmed = emailConfirmed;
        }

        JSONObject toJson() throws Exception {
            return new JSONObject().put("access", accessToken).put("refresh", refreshToken)
                    .put("expiresAt", expiresAtSeconds).put("userId", userId)
                    .put("email", email).put("confirmed", emailConfirmed);
        }
    }

    static final class AuthException extends Exception {
        final String code;
        final int status;
        AuthException(String code, int status) {
            super(code);
            this.code = code == null ? "auth_request_failed" : code;
            this.status = status;
        }
    }
}
