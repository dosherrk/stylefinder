package com.stylesense.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores only the Supabase session, encrypted with a device-bound Android Keystore key. */
final class SecureSessionStore {
    private static final String PREFS = "sf_auth_session";
    private static final String VALUE = "session_v1";
    private static final String KEY_ALIAS = "stylesense.auth.session.aes-gcm.v1";
    private static final byte[] AAD = "StyleSense-auth-session-v1".getBytes(StandardCharsets.UTF_8);

    private SecureSessionStore() {}

    static synchronized String read(Context context) {
        SharedPreferences prefs = prefs(context);
        String stored = prefs.getString(VALUE, "");
        if (stored == null || stored.isEmpty()) return "";
        int split = stored.indexOf('.');
        if (split <= 0 || split >= stored.length() - 1) {
            clear(context);
            return "";
        }
        try {
            byte[] iv = Base64.decode(stored.substring(0, split), Base64.NO_WRAP);
            byte[] ciphertext = Base64.decode(stored.substring(split + 1), Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
            cipher.updateAAD(AAD);
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (Exception e) {
            // A restored preference without its original device-bound key is unusable.
            clear(context);
            return "";
        }
    }

    static synchronized void write(Context context, String plaintext) throws Exception {
        if (plaintext == null || plaintext.isEmpty()) {
            clear(context);
            return;
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        cipher.updateAAD(AAD);
        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        String stored = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + "."
                + Base64.encodeToString(ciphertext, Base64.NO_WRAP);
        if (!prefs(context).edit().putString(VALUE, stored).commit()) {
            throw new IllegalStateException("Could not persist the encrypted session.");
        }
    }

    static synchronized void clear(Context context) {
        prefs(context).edit().remove(VALUE).commit();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static SecretKey getOrCreateKey() throws Exception {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            throw new IllegalStateException("Android Keystore session encryption requires Android 6.0 or newer.");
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
}
