package com.example.budgetapp.xiaoai;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 极简只读配置 Provider：
 * 仅向 com.miui.voiceassist 的 LSPosed Hook 暴露小爱记账劫持开关状态，
 * 让用户在设置页切换开关后即时生效，无需重启超级小爱。
 */
public class XiaoAiConfigProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return true;
    }

    @Nullable
    @Override
    public Bundle call(@NonNull String method, @Nullable String arg, @Nullable Bundle extras) {
        Context ctx = getContext();
        if (ctx == null) return null;

        if (XiaoAiHookConfig.CONFIG_METHOD_GET.equals(method)) {
            Bundle result = new Bundle();
            result.putBoolean(XiaoAiHookConfig.CONFIG_KEY_ENABLED, XiaoAiHookConfig.isEnabled(ctx));
            result.putBoolean(XiaoAiHookConfig.CONFIG_KEY_AUTO_BOOKKEEPING, XiaoAiHookConfig.isAutoBookkeepingEnabled(ctx));
            result.putBoolean(XiaoAiHookConfig.CONFIG_KEY_FORCE_BOOKKEEPING, XiaoAiHookConfig.isForceBookkeeping(ctx));
            result.putBoolean(XiaoAiHookConfig.CONFIG_KEY_FALLBACK_AI, XiaoAiHookConfig.isFallbackAiEnabled(ctx));
            return result;
        }

        if (XiaoAiHookConfig.CONFIG_METHOD_SAVE_SCREENSHOT.equals(method) && extras != null) {
            byte[] jpegBytes = extras.getByteArray(XiaoAiHookConfig.EXTRA_SCREENSHOT_BYTES);
            if (jpegBytes == null || jpegBytes.length == 0) return null;
            try {
                java.io.File dir = new java.io.File(ctx.getCacheDir(), "xiaoai_fallback");
                if (!dir.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                }
                // 清理过旧缓存，最多保留最近 5 张
                java.io.File[] existing = dir.listFiles();
                if (existing != null && existing.length > 5) {
                    java.util.Arrays.sort(existing, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
                    for (int i = 0; i < existing.length - 5; i++) {
                        //noinspection ResultOfMethodCallIgnored
                        existing[i].delete();
                    }
                }
                java.io.File outFile = new java.io.File(dir, "shot_" + System.currentTimeMillis() + ".jpg");
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(outFile)) {
                    fos.write(jpegBytes);
                    fos.flush();
                }
                Bundle result = new Bundle();
                result.putString(XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH, outFile.getAbsolutePath());
                return result;
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                        @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        return null;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        return null;
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        return null;
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                      @Nullable String[] selectionArgs) {
        return 0;
    }
}
