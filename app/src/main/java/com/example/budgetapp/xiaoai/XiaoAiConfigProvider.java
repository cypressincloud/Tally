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
        if (!XiaoAiHookConfig.CONFIG_METHOD_GET.equals(method)) {
            return null;
        }
        Context ctx = getContext();
        Bundle result = new Bundle();
        if (ctx != null) {
            result.putBoolean(XiaoAiHookConfig.CONFIG_KEY_ENABLED, XiaoAiHookConfig.isEnabled(ctx));
            result.putBoolean(XiaoAiHookConfig.CONFIG_KEY_FORCE_BOOKKEEPING, XiaoAiHookConfig.isForceBookkeeping(ctx));
        }
        return result;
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
