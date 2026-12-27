package com.example.budgetapp.util;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 基于 Android Keystore (AES-256-GCM) 的本地敏感配置加解密工具：
 * - 用于保护 WebDAV 密码、AI API Key 等凭据，避免明文落盘在 SharedPreferences XML 中；
 * - 对历史明文值完全向后兼容：首次读取时自动静默迁移为密文（{@code ENC_V1:} 前缀）。
 */
public final class SecurePrefsHelper {
    private static final String TAG = "SecurePrefsHelper";
    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String KEY_ALIAS = "tally_prefs_aes_key_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String PREFIX = "ENC_V1:";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private static volatile SecretKey cachedKey;

    private SecurePrefsHelper() {}

    public static boolean isEncryptedValue(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public static String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return "";
        }
        if (isEncryptedValue(plaintext)) {
            return plaintext;
        }
        try {
            SecretKey key = getOrCreateKey();
            if (key == null) return plaintext;
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            byte[] cipherBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + cipherBytes.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(cipherBytes, 0, combined, iv.length, cipherBytes.length);
            return PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP);
        } catch (Throwable t) {
            Log.w(TAG, "encrypt failed, falling back to plaintext", t);
            return plaintext;
        }
    }

    public static String decrypt(String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        if (!isEncryptedValue(stored)) {
            return stored;
        }
        try {
            SecretKey key = getOrCreateKey();
            if (key == null) return "";
            byte[] combined = Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP);
            if (combined.length <= IV_LENGTH_BYTES) return "";
            byte[] iv = new byte[IV_LENGTH_BYTES];
            byte[] cipherBytes = new byte[combined.length - IV_LENGTH_BYTES];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH_BYTES);
            System.arraycopy(combined, IV_LENGTH_BYTES, cipherBytes, 0, cipherBytes.length);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] plainBytes = cipher.doFinal(cipherBytes);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            Log.w(TAG, "decrypt failed", t);
            return "";
        }
    }

    /**
     * 读取敏感配置：若检测到旧版明文，自动静默回写加密密文完成无感迁移。
     */
    public static String getSecret(SharedPreferences prefs, String key) {
        if (prefs == null || key == null) return "";
        String raw = prefs.getString(key, "");
        if (raw == null || raw.isEmpty()) return "";
        if (!isEncryptedValue(raw)) {
            String encrypted = encrypt(raw);
            if (isEncryptedValue(encrypted)) {
                prefs.edit().putString(key, encrypted).apply();
            }
            return raw;
        }
        return decrypt(raw);
    }

    public static SharedPreferences.Editor putSecret(
            SharedPreferences.Editor editor,
            String key,
            String plaintext
    ) {
        if (editor == null || key == null) return editor;
        String trimmed = plaintext == null ? "" : plaintext.trim();
        return editor.putString(key, trimmed.isEmpty() ? "" : encrypt(trimmed));
    }

    private static SecretKey getOrCreateKey() {
        SecretKey existing = cachedKey;
        if (existing != null) return existing;
        synchronized (SecurePrefsHelper.class) {
            if (cachedKey != null) return cachedKey;
            try {
                KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
                ks.load(null);
                if (ks.containsAlias(KEY_ALIAS)) {
                    KeyStore.Entry entry = ks.getEntry(KEY_ALIAS, null);
                    if (entry instanceof KeyStore.SecretKeyEntry) {
                        cachedKey = ((KeyStore.SecretKeyEntry) entry).getSecretKey();
                        return cachedKey;
                    }
                }
                KeyGenerator generator = KeyGenerator.getInstance(
                        KeyProperties.KEY_ALGORITHM_AES,
                        KEYSTORE_PROVIDER
                );
                KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
                )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build();
                generator.init(spec);
                cachedKey = generator.generateKey();
                return cachedKey;
            } catch (Throwable t) {
                Log.w(TAG, "Keystore unavailable", t);
                return null;
            }
        }
    }
}
