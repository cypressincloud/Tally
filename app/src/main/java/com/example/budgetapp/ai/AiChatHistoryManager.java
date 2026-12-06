package com.example.budgetapp.ai;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AI 记账助手对话历史记录持久化管理（默认关闭，开启后保存在应用私有目录）。
 */
public final class AiChatHistoryManager {

    public static final String KEY_SAVE_CHAT_HISTORY = "ai_save_chat_history";
    private static final String HISTORY_FILE_NAME = "ai_chat_history.json";
    private static final int MAX_SAVED_MESSAGES = 80;
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor();

    public static final class HistoryItem {
        public final boolean isMine;
        public final String content;

        public HistoryItem(boolean isMine, String content) {
            this.isMine = isMine;
            this.content = content != null ? content : "";
        }
    }

    private AiChatHistoryManager() {}

    public static boolean isSaveHistoryEnabled(Context context) {
        return context.getSharedPreferences(AiConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SAVE_CHAT_HISTORY, false);
    }

    public static void setSaveHistoryEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(AiConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SAVE_CHAT_HISTORY, enabled)
                .apply();
    }

    public static List<HistoryItem> loadMessages(Context context) {
        List<HistoryItem> result = new ArrayList<>();
        if (!isSaveHistoryEnabled(context)) {
            return result;
        }
        File file = new File(context.getFilesDir(), HISTORY_FILE_NAME);
        if (!file.exists()) {
            return result;
        }
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            String json = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                boolean isMine = obj.optBoolean("isMine", false);
                String content = obj.optString("content", "").trim();
                if (!content.isEmpty()) {
                    result.add(new HistoryItem(isMine, content));
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public static void saveMessagesAsync(Context context, List<HistoryItem> items) {
        final Context appCtx = context.getApplicationContext();
        if (!isSaveHistoryEnabled(appCtx)) {
            return;
        }
        final List<HistoryItem> snapshot = new ArrayList<>();
        if (items != null) {
            int start = Math.max(0, items.size() - MAX_SAVED_MESSAGES);
            for (int i = start; i < items.size(); i++) {
                HistoryItem item = items.get(i);
                if (item != null && item.content != null && !item.content.trim().isEmpty()) {
                    snapshot.add(item);
                }
            }
        }
        IO_EXECUTOR.execute(() -> {
            try {
                JSONArray arr = new JSONArray();
                for (HistoryItem item : snapshot) {
                    JSONObject obj = new JSONObject();
                    obj.put("isMine", item.isMine);
                    obj.put("content", item.content);
                    arr.put(obj);
                }
                File file = new File(appCtx.getFilesDir(), HISTORY_FILE_NAME);
                try (FileOutputStream fos = new FileOutputStream(file)) {
                    fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {
            }
        });
    }

    public static void clearHistory(Context context) {
        final Context appCtx = context.getApplicationContext();
        IO_EXECUTOR.execute(() -> {
            File file = new File(appCtx.getFilesDir(), HISTORY_FILE_NAME);
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        });
    }
}
