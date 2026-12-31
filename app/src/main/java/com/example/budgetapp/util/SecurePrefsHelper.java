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
 * - 对历史明文值完全向后兼容：首次读取时自动静默迁移为密文（{@code ENC_V1:} 前缀）；
 * - 针对国产 ROM 后台唤醒/锁屏后 Keystore 句柄失效场景：
 *   1) 解密路径严禁生成新密钥覆盖旧别名；
 *   2) 遇异常自动清缓存句柄并重试一次；
 *   3) 暴露 {@link SecretReadResult#decryptFailed} 供上层避免将临时解密失败的空串写回覆盖原密文。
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

    public static final class SecretReadResult {
        public final String value;
        public final boolean decryptFailed;

        public SecretReadResult(String value, boolean decryptFailed) {
            this.value = value == null ? "" : value;
            this.decryptFailed = decryptFailed;
        }
    }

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
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                SecretKey key = getOrCreateKeyForEncrypt();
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
                Log.w(TAG, "encrypt failed on attempt " + (attempt + 1), t);
                invalidateCachedKey();
            }
        }
        Log.w(TAG, "encrypt failed after retry, falling back to plaintext");
        return plaintext;
    }

    public static String decrypt(String stored) {
        String plain = decryptOrNull(stored);
        return plain == null ? "" : plain;
    }

    /**
     * 解密密文；若输入为空返回 ""，若为非密文原样返回，若密文解密失败返回 null（供上层区分「真为空」与「临时解密失败」）。
     */
    private static String decryptOrNull(String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        if (!isEncryptedValue(stored)) {
            return stored;
        }
        byte[] combined;
        try {
            combined = Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP);
        } catch (Throwable t) {
            Log.w(TAG, "base64 decode failed", t);
            return null;
        }
        if (combined == null || combined.length <= IV_LENGTH_BYTES) {
            return null;
        }
        byte[] iv = new byte[IV_LENGTH_BYTES];
        byte[] cipherBytes = new byte[combined.length - IV_LENGTH_BYTES];
        System.arraycopy(combined, 0, iv, 0, IV_LENGTH_BYTES);
        System.arraycopy(combined, IV_LENGTH_BYTES, cipherBytes, 0, cipherBytes.length);

        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                // 解密路径绝不调用 generateKey()，防止 Keystore 临时抖动时覆盖原密钥导致全部密文永久损坏
                SecretKey key = getExistingKeyOnly();
                if (key == null) {
                    invalidateCachedKey();
                    continue;
                }
                Cipher cipher = Cipher.getInstance(TRANSFORMATION);
                cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
                byte[] plainBytes = cipher.doFinal(cipherBytes);
                return new String(plainBytes, StandardCharsets.UTF_8);
            } catch (Throwable t) {
                Log.w(TAG, "decrypt failed on attempt " + (attempt + 1), t);
                invalidateCachedKey();
            }
        }
        return null;
    }

    /**
     * 读取敏感配置并返回是否发生解密失败；若检测到旧版明文，自动静默回写加密密文完成无感迁移。
     */
    public static SecretReadResult readSecret(SharedPreferences prefs, String key) {
        if (prefs == null || key == null) return new SecretReadResult("", false);
        String raw = prefs.getString(key, "");
        if (raw == null || raw.isEmpty()) return new SecretReadResult("", false);
        if (!isEncryptedValue(raw)) {
            String encrypted = encrypt(raw);
            if (isEncryptedValue(encrypted)) {
                prefs.edit().putString(key, encrypted).apply();
            }
            return new SecretReadResult(raw, false);
        }
        String decrypted = decryptOrNull(raw);
        if (decrypted == null) {
            return new SecretReadResult("", true);
        }
        return new SecretReadResult(decrypted, false);
    }

    /**
     * 读取敏感配置：若检测到旧版明文，自动静默回写加密密文完成无感迁移。
     */
    public static String getSecret(SharedPreferences prefs, String key) {
        return readSecret(prefs, key).value;
    }

    public static SharedPreferences.Editor putSecret(
            SharedPreferences.Editor editor,
            String key,
            String plaintext
    ) {
        if (editor == null || key == null) return editor;
        String trimmed = plaintext == null ? "" : plaintext.replace("\r", "").replace("\n", "").trim();
        return editor.putString(key, trimmed.isEmpty() ? "" : encrypt(trimmed));
    }

    private static void invalidateCachedKey() {
        cachedKey = null;
    }

    /**
     * 仅查找已有 Keystore 密钥，绝不新建或覆盖原别名。
     */
    private static SecretKey getExistingKeyOnly() {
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
            } catch (Throwable t) {
                Log.w(TAG, "getExistingKeyOnly failed", t);
            }
            return null;
        }
    }

    /**
     * 加密专用：仅在确认 Keystore 中尚无该别名时创建新密钥；若别名已存在但读取异常，绝不覆盖重建。
     */
    private static SecretKey getOrCreateKeyForEncrypt() {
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
                    // 别名已存在却未取到 SecretKeyEntry：严禁重建覆盖，直接返回 null 走明文兜底保护
                    Log.w(TAG, "Keystore alias exists but entry unavailable, refusing to overwrite");
                    return null;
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
