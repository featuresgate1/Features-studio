package com.features.courseramanager;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class SecureSession {
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "course_manager_coursera_session_v1";
    private static final String PREFS = "course_manager_secure";
    private static final String CIPHER_KEY = "coursera_session_ciphertext";
    private static final String IV_KEY = "coursera_session_iv";

    private SecureSession() {}

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
        keyStore.load(null);

        if (keyStore.containsAlias(ALIAS)) {
            return ((KeyStore.SecretKeyEntry) keyStore.getEntry(ALIAS,null)).getSecretKey();
        }

        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                KEYSTORE
        );

        generator.init(
                new KeyGenParameterSpec.Builder(
                        ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT |
                        KeyProperties.PURPOSE_DECRYPT
                )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
        );

        return generator.generateKey();
    }

    public static synchronized boolean save(Context context,String session) {
        if (session == null || session.isEmpty()) return false;

        try {
            SecretKey key = getOrCreateKey();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key);

            byte[] encrypted = cipher.doFinal(
                    session.getBytes(StandardCharsets.UTF_8)
            );

            SharedPreferences prefs = context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);

            prefs.edit()
                    .putString(CIPHER_KEY,Base64.encodeToString(encrypted,Base64.NO_WRAP))
                    .putString(IV_KEY,Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
                    .apply();

            // Remove any legacy plaintext copy after successful encryption.
            context.getSharedPreferences(LoginActivity.PREFS,Context.MODE_PRIVATE)
                    .edit()
                    .remove(LoginActivity.COOKIE_KEY)
                    .apply();

            return true;

        } catch (Exception e) {
            return false;
        }
    }

    public static synchronized String load(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
            String enc = prefs.getString(CIPHER_KEY,"");
            String iv = prefs.getString(IV_KEY,"");

            if (enc != null && !enc.isEmpty() && iv != null && !iv.isEmpty()) {
                SecretKey key = getOrCreateKey();
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");

                cipher.init(
                        Cipher.DECRYPT_MODE,
                        key,
                        new GCMParameterSpec(
                                128,
                                Base64.decode(iv,Base64.NO_WRAP)
                        )
                );

                byte[] plain = cipher.doFinal(
                        Base64.decode(enc,Base64.NO_WRAP)
                );

                return new String(plain,StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
        }

        // One-time migration from older versions which stored Netscape cookies
        // in normal SharedPreferences.
        String legacy = context
                .getSharedPreferences(LoginActivity.PREFS,Context.MODE_PRIVATE)
                .getString(LoginActivity.COOKIE_KEY,"");

        if (legacy != null && !legacy.isEmpty()) {
            save(context,legacy);
            return legacy;
        }

        return "";
    }

    public static boolean hasSession(Context context) {
        String value = load(context);
        return value != null && value.contains("\tCAUTH\t");
    }

    public static synchronized void clear(Context context) {
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply();

        context.getSharedPreferences(LoginActivity.PREFS,Context.MODE_PRIVATE)
                .edit()
                .remove(LoginActivity.COOKIE_KEY)
                .apply();
    }
}
