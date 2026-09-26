package com.dedsec.butsystem;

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

/**
 * Stores the local biometric-login token encrypted with a key held by Android Keystore.
 *
 * The biometric prompt still gates token use in MainActivity. This class adds at-rest protection
 * so the bearer token is never written to SharedPreferences in plaintext.
 */
final class SecureTokenStore {
    private static final String PREFS = "butsystem_biometric_secure";
    private static final String KEY_ALIAS = "butsystem_biometric_token_v1";
    private static final String FIELD_CIPHERTEXT = "ciphertext";
    private static final String FIELD_IV = "iv";

    private final SharedPreferences prefs;

    SecureTokenStore(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    synchronized boolean has() {
        return prefs.contains(FIELD_CIPHERTEXT) && prefs.contains(FIELD_IV);
    }

    synchronized void put(String token) throws Exception {
        if (token == null || token.length() < 20) {
            throw new IllegalArgumentException("Invalid biometric token");
        }

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());

        byte[] encrypted = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
        prefs.edit()
                .putString(FIELD_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(FIELD_IV, Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .apply();
    }

    synchronized String get() {
        try {
            String ct = prefs.getString(FIELD_CIPHERTEXT, "");
            String iv = prefs.getString(FIELD_IV, "");
            if (ct == null || iv == null || ct.isEmpty() || iv.isEmpty()) return "";

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    getOrCreateKey(),
                    new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));

            byte[] plain = cipher.doFinal(Base64.decode(ct, Base64.NO_WRAP));
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            clear();
            return "";
        }
    }

    synchronized void clear() {
        prefs.edit().remove(FIELD_CIPHERTEXT).remove(FIELD_IV).apply();
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        java.security.Key existing = ks.getKey(KEY_ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;

        KeyGenerator kg = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return kg.generateKey();
    }
}
