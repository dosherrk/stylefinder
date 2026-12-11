package com.stylesense.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Provider preferences and API keys protected with an Android Keystore AES-GCM key. */
final class ProviderConfig {
    static final String BUILTIN = "builtin";
    static final String GEMINI = "gemini";
    static final String OPENAI = "openai";
    static final String CLAUDE = "claude";
    static final String CUSTOM = "custom";

    private static final String SETTINGS = "sf_provider_settings";
    private static final String SECRETS = "sf_provider_secrets";
    private static final String KEY_PROVIDER = "selected_provider";
    private static final String KEY_ALIAS = "stylesense.provider.api-key.aes-gcm.v1";
    private static final String KEY_PREFIX = "encrypted_api_key_";

    private ProviderConfig() {}

    private static SharedPreferences settings(Context context) {
        return context.getApplicationContext().getSharedPreferences(SETTINGS, Context.MODE_PRIVATE);
    }

    private static SharedPreferences secrets(Context context) {
        return context.getApplicationContext().getSharedPreferences(SECRETS, Context.MODE_PRIVATE);
    }

    static String provider(Context context) {
        String value = settings(context).getString(KEY_PROVIDER, BUILTIN);
        return isValidProvider(value) ? value : BUILTIN;
    }

    static boolean isValidProvider(String value) {
        return BUILTIN.equals(value) || GEMINI.equals(value) || OPENAI.equals(value)
                || CLAUDE.equals(value) || CUSTOM.equals(value);
    }

    static boolean isExternal(String provider) {
        return !BUILTIN.equals(provider) && isValidProvider(provider);
    }

    static String defaultModel(String provider) {
        if (GEMINI.equals(provider)) return "gemini-3.8-flash";
        if (OPENAI.equals(provider)) return "gpt-6-luna";
        if (CLAUDE.equals(provider)) return "claude-haiku-5-5";
        if (CUSTOM.equals(provider)) return "gpt-6-luna";
        return "";
    }

    static String model(Context context, String provider) {
        String configured = settings(context).getString("model_" + provider, "");
        return configured == null || configured.trim().isEmpty()
                ? defaultModel(provider) : configured.trim();
    }

    static String endpoint(Context context, String provider) {
        String fallback = CUSTOM.equals(provider) ? "https://api.openai.com/v1" : "";
        String value = settings(context).getString("endpoint_" + provider, fallback);
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    static void saveSettings(Context context, String provider, String model, String endpoint) {
        if (!isValidProvider(provider)) throw new IllegalArgumentException("Unknown provider.");
        SharedPreferences.Editor editor = settings(context).edit().putString(KEY_PROVIDER, provider);
        if (isExternal(provider)) {
            if (model != null) editor.putString("model_" + provider, model.trim());
            if (CUSTOM.equals(provider) && endpoint != null) {
                editor.putString("endpoint_" + provider, endpoint.trim());
            }
        }
        editor.apply();
    }

    static boolean hasApiKey(Context context, String provider) {
        String value = secrets(context).getString(KEY_PREFIX + provider, "");
        return value != null && !value.isEmpty();
    }

    static void saveApiKey(Context context, String provider, String plainText) throws KeyStorageException {
        if (!isExternal(provider)) throw new IllegalArgumentException("API keys are only used by external providers.");
        if (plainText == null || plainText.trim().isEmpty()) throw new IllegalArgumentException("API key is empty.");
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] encrypted = cipher.doFinal(plainText.trim().getBytes(StandardCharsets.UTF_8));
            String stored = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + "."
                    + Base64.encodeToString(encrypted, Base64.NO_WRAP);
            boolean saved = secrets(context).edit().putString(KEY_PREFIX + provider, stored).commit();
            if (!saved) throw new Exception("Could not persist the encrypted key.");
        } catch (Exception e) {
            throw new KeyStorageException("Не удалось зашифровать API-ключ в Android Keystore.", e);
        }
    }

    static String apiKey(Context context, String provider) throws KeyStorageException {
        String stored = secrets(context).getString(KEY_PREFIX + provider, "");
        if (stored == null || stored.isEmpty()) return "";
        int split = stored.indexOf('.');
        if (split <= 0 || split == stored.length() - 1) {
            secrets(context).edit().remove(KEY_PREFIX + provider).apply();
            throw new KeyStorageException("Сохранённый API-ключ повреждён. Добавь его ещё раз.", null);
        }
        try {
            byte[] iv = Base64.decode(stored.substring(0, split), Base64.NO_WRAP);
            byte[] ciphertext = Base64.decode(stored.substring(split + 1), Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (Exception e) {
            secrets(context).edit().remove(KEY_PREFIX + provider).apply();
            throw new KeyStorageException("Сохранённый API-ключ недоступен. Добавь его ещё раз.", e);
        }
    }

    static void clearApiKey(Context context, String provider) {
        if (!isExternal(provider)) return;
        secrets(context).edit().remove(KEY_PREFIX + provider).apply();
    }

    private static SecretKey getOrCreateKey() throws Exception {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            throw new IllegalStateException("Android Keystore AES-GCM requires Android 6.0 or newer.");
        }
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            Key existing = keyStore.getKey(KEY_ALIAS, null);
            if (existing instanceof SecretKey) return (SecretKey) existing;
            keyStore.deleteEntry(KEY_ALIAS);
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }

    /** Validates an HTTPS OpenAI-compatible base URL before it is saved. */
    static String normalizeCustomBaseUrl(String value) throws IllegalArgumentException {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("Укажи адрес API.");
        String raw = value.trim();
        try {
            URL url = new URL(raw);
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()
                    || url.getUserInfo() != null || url.getQuery() != null || url.getRef() != null) {
                throw new IllegalArgumentException("Нужен HTTPS-адрес без логина, пароля и параметров URL.");
            }
            String path = url.getPath() == null ? "" : url.getPath();
            while (path.endsWith("/") && !path.isEmpty()) path = path.substring(0, path.length() - 1);
            String base = "https://" + url.getAuthority() + path;
            if (base.length() > 500) throw new IllegalArgumentException("Адрес API слишком длинный.");
            return base;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Проверь формат HTTPS-адреса API.");
        }
    }

    static String customChatCompletionsUrl(String baseUrl) throws IllegalArgumentException {
        String base = normalizeCustomBaseUrl(baseUrl);
        String lower = base.toLowerCase(Locale.ROOT);
        if (lower.endsWith("/chat/completions")) return base;
        if (lower.endsWith("/v1")) return base + "/chat/completions";
        return base + "/v1/chat/completions";
    }

    static final class KeyStorageException extends Exception {
        KeyStorageException(String message, Throwable cause) { super(message, cause); }
    }
}
