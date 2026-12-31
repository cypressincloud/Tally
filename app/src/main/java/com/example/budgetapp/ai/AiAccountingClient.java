package com.example.budgetapp.ai;

import android.content.Context;
import android.util.Base64;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.PromptManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AiAccountingClient {
    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 30000;

    // 单例 OkHttpClient：HTTP/2 + 连接池复用，消除重复 DNS/TCP/TLS 握手耗时
    private static final okhttp3.OkHttpClient HTTP_CLIENT = new okhttp3.OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            .writeTimeout(CONNECT_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            .connectionPool(new okhttp3.ConnectionPool(5, 5, java.util.concurrent.TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .build();
    private static final okhttp3.MediaType MEDIA_TYPE_JSON =
            okhttp3.MediaType.get("application/json; charset=utf-8");

    // 记录不支持思考关闭参数的中转端点，首次 400/422 后自动降级并记忆，避免重复重试
    private static final java.util.Set<String> UNSUPPORTED_THINKING_ENDPOINTS =
            java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    /**
     * 异步预热视觉 API 域名的 DNS + TCP + TLS 连接（如控制中心收起动画期间调用），
     * 把握手耗时隐藏在动画窗口内。
     */
    public static void prewarmVisionConnection(Context context) {
        if (context == null) return;
        try {
            AiConfig cfg = AiConfig.load(context.getApplicationContext());
            if (!cfg.enabled) return;
            String baseUrl = cfg.isVisionReady()
                    ? cfg.getEffectiveVisionBaseUrl()
                    : (cfg.isTextReady() ? cfg.getEffectiveTextBaseUrl() : "");
            if (baseUrl == null || baseUrl.trim().isEmpty()) return;
            String raw = baseUrl.trim();
            if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
                raw = "https://" + raw;
            }
            URI uri = new URI(raw);
            String origin = uri.getScheme() + "://" + uri.getHost()
                    + (uri.getPort() > 0 ? (":" + uri.getPort()) : "") + "/";
            okhttp3.Request req = new okhttp3.Request.Builder().url(origin).head().build();
            HTTP_CLIENT.newCall(req).enqueue(new okhttp3.Callback() {
                @Override
                public void onFailure(okhttp3.Call call, IOException e) {
                    // 静默忽略预热失败
                }

                @Override
                public void onResponse(okhttp3.Call call, okhttp3.Response response) {
                    response.close();
                }
            });
        } catch (Throwable ignored) {}
    }

    private AiConfig config;

    public static class TestResult {
        public boolean textOk;
        public boolean visionOk;
        public boolean audioOk;
        public String textMessage = "";
        public String visionMessage = "";
        public String audioMessage = "";

        public String summary() {
            return "文本模型: " + textMessage
                    + "\n视觉模型: " + visionMessage
                    + "\n音频模型: " + audioMessage;
        }
    }

    public void setConfig(AiConfig config) {
        this.config = config;
    }

    public List<TransactionDraft> parseText(Context context, String text) throws Exception {
        ensureTextReady();
        String safeText = AiPrivacySanitizer.sanitizeForCloudAi(text);
        boolean isOcrPrompt = text != null && text.contains("OCR 文字如下");
        String reply = chatWithEndpoint(
                config.textModel,
                config.getEffectiveTextBaseUrl(),
                config.getEffectiveTextApiKey(),
                buildSystemPrompt(context, isOcrPrompt),
                new JSONObject().put("role", "user").put("content", safeText)
        );
        return parseDrafts(context, reply);
    }

    /**
     * 轻量纯文本补全接口（供小爱记账自定义分类对齐等场景复用用户已配置的文本模型）
     */
    public String completeText(String systemPrompt, String userContent) throws Exception {
        return completeTextFast(systemPrompt, userContent, 0);
    }

    /**
     * 低延迟纯文本补全接口：限制 max_tokens 并采用较短超时，适用于简单 JSON 分类任务
     */
    public String completeTextFast(String systemPrompt, String userContent, int maxTokens) throws Exception {
        ensureTextReady();
        String safeUserContent = AiPrivacySanitizer.sanitizeForCloudAi(userContent);
        return chatWithEndpoint(
                config.textModel,
                config.getEffectiveTextBaseUrl(),
                config.getEffectiveTextApiKey(),
                systemPrompt,
                new JSONObject().put("role", "user").put("content", safeUserContent),
                maxTokens
        );
    }

    /**
     * 基于本机账本真实数据的 AI 查账问答接口（支持最近多轮上下文）
     */
    public String answerLedgerQuestion(Context context, String question, String ledgerContext, List<String[]> recentQaHistory) throws Exception {
        ensureTextReady();
        String safeQuestion = AiPrivacySanitizer.sanitizeForCloudAi(question);
        String safeLedgerContext = AiPrivacySanitizer.sanitizeForCloudAi(ledgerContext);
        android.content.SharedPreferences appPrefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean currencyEnabled = appPrefs.getBoolean("enable_currency", false);
        String chartUnit = currencyEnabled ? appPrefs.getString("default_currency_symbol", "¥") : "";
        if (chartUnit == null) chartUnit = "";
        String currencyRule = currencyEnabled
                ? ("金额货币单位统一使用「" + chartUnit + "」。")
                : "用户已关闭货币符号显示，图表 unit 留空字符串 \"\"。";

        String systemPrompt = "你是「柏芸记账」个人财务与查账助手。严格依据下方【本机账本真实数据】回答用户问题。\n"
                + "规则：\n"
                + "1. 严禁编造数据中不存在的账单、金额、分类或日期；数据不足时直接说明。\n"
                + "2. 口径约定：资产互转/信用卡还款（type=2）属于账户内部资金流转，不计入真实消费支出。" + currencyRule + "\n"
                + "3. 输出采用清晰克制的轻量 Markdown：\n"
                + "   - 首行用 1 句话直给核心结论，关键金额、涨跌幅、占比用 **加粗** 标出。\n"
                + "   - 分点展开用「### 1. 简短标题」，每点下 1~2 条「- 」短句并尽量引用具体数字对比，不写空话或大段文字。\n"
                + "   - 如需建议，收敛在末尾「### 建议」中给出 1~2 条可执行动作。\n"
                + "4. 整体文字控制在 150~300 字，不输出宽 Markdown 表格。\n"
                + "5. 图形化可视化（自动判断）：当问题涉及占比、趋势、月度/分类对比、大额排行、预算或目标进度且真实数据 >= 2 项时，请在回答最末尾附加 **1 个** ```chart 代码块（严格合法 JSON，所有数字必须 100% 来自下方真实数据，禁止编造；若数据不足或纯文字问答则不输出）。支持以下 5 种 type：\n"
                + "   - 环形占比：{\"type\":\"donut\",\"title\":\"标题\",\"subtitle\":\"副标题\",\"unit\":\"" + chartUnit + "\",\"items\":[{\"label\":\"餐饮\",\"value\":520}]}\n"
                + "   - 趋势折线：{\"type\":\"line\",\"title\":\"标题\",\"unit\":\"" + chartUnit + "\",\"labels\":[\"1日\",\"2日\"],\"values\":[35,80],\"referenceValue\":100,\"referenceLabel\":\"日均预算\"}\n"
                + "   - 对比柱状：{\"type\":\"bar\",\"title\":\"标题\",\"unit\":\"" + chartUnit + "\",\"labels\":[\"餐饮\",\"交通\"],\"series\":[{\"name\":\"本月\",\"values\":[520,180]},{\"name\":\"上月\",\"values\":[460,210]}]}\n"
                + "   - 横向排行：{\"type\":\"rank\",\"title\":\"标题\",\"unit\":\"" + chartUnit + "\",\"items\":[{\"label\":\"名称\",\"subLabel\":\"日期/分类\",\"value\":320}]}\n"
                + "   - 进度指标：{\"type\":\"progress\",\"title\":\"标题\",\"unit\":\"" + chartUnit + "\",\"items\":[{\"label\":\"本月预算\",\"current\":1200,\"target\":2000,\"hint\":\"日均可用 53\",\"status\":\"normal\"}]}\n\n"
                + safeLedgerContext;

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        if (recentQaHistory != null) {
            int start = Math.max(0, recentQaHistory.size() - 3);
            for (int i = start; i < recentQaHistory.size(); i++) {
                String[] pair = recentQaHistory.get(i);
                if (pair != null && pair.length >= 2) {
                    messages.put(new JSONObject().put("role", "user").put("content", AiPrivacySanitizer.sanitizeForCloudAi(pair[0])));
                    messages.put(new JSONObject().put("role", "assistant").put("content", AiPrivacySanitizer.sanitizeForCloudAi(pair[1])));
                }
            }
        }
        messages.put(new JSONObject().put("role", "user").put("content", safeQuestion));

        return chatMessagesWithEndpoint(
                config.textModel,
                config.getEffectiveTextBaseUrl(),
                config.getEffectiveTextApiKey(),
                messages
        );
    }

    public List<TransactionDraft> parseVisionImage(Context context, String prompt, byte[] imageBytes, String mimeType) throws Exception {
        ensureVisionReady();
        String safePrompt = AiPrivacySanitizer.sanitizeForCloudAi(prompt);
        String base64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP);
        JSONArray content = new JSONArray();

        boolean isDeepSeekOcr = config.visionModel != null &&
                config.visionModel.toLowerCase().contains("deepseek-ocr");

        if (isDeepSeekOcr) {
            // DeepSeek-OCR: 图片在前，使用特殊 OCR 提示词
            JSONObject imageUrl = new JSONObject();
            imageUrl.put("url", "data:" + mimeType + ";base64," + base64);
            content.put(new JSONObject().put("type", "image_url").put("image_url", imageUrl));
            // 先用 OCR 提取文字，再附加用户的记账提示
            content.put(new JSONObject().put("type", "text").put("text",
                    "<image>\n<|grounding|>OCR this image.\n\n" + safePrompt));
        } else {
            content.put(new JSONObject().put("type", "text").put("text", safePrompt));
            JSONObject imageUrl = new JSONObject();
            imageUrl.put("url", "data:" + mimeType + ";base64," + base64);
            imageUrl.put("detail", "auto");
            content.put(new JSONObject().put("type", "image_url").put("image_url", imageUrl));
        }

        String reply = chatWithEndpoint(
                config.visionModel,
                config.getEffectiveVisionBaseUrl(),
                config.getEffectiveVisionApiKey(),
                buildSystemPrompt(context, true),
                new JSONObject().put("role", "user").put("content", content),
                600
        );
        return parseDrafts(context, reply);
    }

    public String transcribeAudio(byte[] audioBytes, String fileName, String mimeType) throws Exception {
        ensureAudioReady();
        String baseUrl = config.getEffectiveAudioBaseUrl();
        String apiKey = config.getEffectiveAudioApiKey();
        HttpURLConnection connection = openConnectionWithEndpoint(resolveUrlWithBase(baseUrl, "/audio/transcriptions"), apiKey, false);
        String boundary = "----BudgetAppBoundary" + System.currentTimeMillis();
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        connection.setDoOutput(true);

        try (DataOutputStream stream = new DataOutputStream(connection.getOutputStream())) {
            // SiliconFlow API 只需要 model 和 file 两个参数
            writeFormField(stream, boundary, "model", AiConfig.sanitizeSingleLine(config.audioModel));
            writeFileField(stream, boundary, "file", fileName, mimeType, audioBytes);
            stream.writeBytes("--" + boundary + "--\r\n");
            stream.flush();
        }

        int responseCode = connection.getResponseCode();
        String response = readResponse(connection, responseCode);
        
        // 添加日志：打印完整响应用于调试
        android.util.Log.d("AiAccountingClient", "Audio API Response Code: " + responseCode);
        android.util.Log.d("AiAccountingClient", "Audio API Response Body: " + response);
        
        if (responseCode < 200 || responseCode >= 300) {
            throw new IOException(buildHttpError(responseCode, response));
        }

        // 尝试解析响应
        try {
            JSONObject object = new JSONObject(response);
            String text = object.optString("text", "").trim();
            
            if (text.isEmpty()) {
                // 如果 text 字段为空，打印完整的 JSON 对象用于调试
                android.util.Log.e("AiAccountingClient", "Empty text field. Full response: " + response);
                throw new IOException("音频转写成功，但没有返回文字结果。响应内容：" + response);
            }
            
            return text;
        } catch (org.json.JSONException e) {
            // JSON 解析失败，可能响应格式不是预期的 JSON
            android.util.Log.e("AiAccountingClient", "Failed to parse JSON response: " + response, e);
            throw new IOException("无法解析音频转写响应。响应内容：" + response);
        }
    }

    public TestResult testConfiguration(Context context) {
        ensureConfig();
        TestResult result = new TestResult();

        if (!config.isTextReady()) {
            result.textMessage = "未配置文本模型";
        } else {
            try {
                chatWithEndpoint(
                        config.textModel,
                        config.getEffectiveTextBaseUrl(),
                        config.getEffectiveTextApiKey(),
                        "你是接口测试助手，只返回 ok。",
                        new JSONObject().put("role", "user").put("content", "hi")
                );
                result.textOk = true;
                result.textMessage = "可用";
            } catch (Exception e) {
                result.textMessage = e.getMessage();
            }
        }

        if (!config.isVisionReady()) {
            result.visionMessage = "未配置视觉模型";
        } else {
            try {
                // 使用 8x8 红色 PNG 作为测试图片（比 1x1 更兼容各模型）
                byte[] testPng = Base64.decode(
                        "iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAIAAABLbSncAAAADklEQVQI12P4z8BQDwAEgAF/QualzQAAAABJRU5ErkJggg==",
                        Base64.DEFAULT
                );
                probeVisionWithEndpoint("这是一张测试图片，请回复 ok。", testPng, "image/png",
                        config.getEffectiveVisionBaseUrl(), config.getEffectiveVisionApiKey());
                result.visionOk = true;
                result.visionMessage = "可用";
            } catch (Exception e) {
                String msg = e.getMessage() == null ? "" : e.getMessage();
                // 只有明确的配置错误才判定为不可用
                if (msg.contains("鉴权失败") || msg.contains("401")) {
                    result.visionMessage = "API Key 无效，请检查配置";
                } else if (msg.contains("接口地址或模型不存在") || msg.contains("404")) {
                    result.visionMessage = "模型不存在，请检查模型名称";
                } else {
                    // 其他错误（如图片太小、格式问题等）不代表模型不支持视觉
                    result.visionOk = true;
                    result.visionMessage = "可用";
                }
            }
        }

        if (!config.isAudioReady()) {
            result.audioMessage = "未配置音频模型";
        } else {
            try {
                transcribeAudio(buildSilentWav(), "sample.wav", "audio/wav");
                result.audioOk = true;
                result.audioMessage = "可用";
            } catch (Exception e) {
                if (looksLikeWorkingAudioEndpoint(e.getMessage())) {
                    result.audioOk = true;
                    result.audioMessage = "可用";
                } else {
                    result.audioMessage = classifyCapabilityFailure(e.getMessage(), "模型暂不支持音频转写");
                }
            }
        }

        config.textTestOk = result.textOk;
        config.visionTestOk = result.visionOk;
        config.audioTestOk = result.audioOk;
        config.save(context);
        return result;
    }

    private String chat(String model, String systemPrompt, JSONObject userMessage) throws Exception {
        return chatWithEndpoint(model, config.baseUrl, config.apiKey, systemPrompt, userMessage);
    }

    private String chatWithEndpoint(String model, String baseUrl, String apiKey, String systemPrompt, JSONObject userMessage) throws Exception {
        return chatWithEndpoint(model, baseUrl, apiKey, systemPrompt, userMessage, 0);
    }

    private String chatWithEndpoint(String model, String baseUrl, String apiKey, String systemPrompt, JSONObject userMessage, int maxTokens) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("model", AiConfig.sanitizeSingleLine(model));
        payload.put("temperature", 0.1);
        if (maxTokens > 0) {
            payload.put("max_tokens", maxTokens);
        }
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        messages.put(userMessage);
        payload.put("messages", messages);

        String url = resolveUrlWithBase(baseUrl, "/chat/completions");
        return executeChatJsonRequest(url, apiKey, model, payload, true, maxTokens > 0 && maxTokens <= 256);
    }

    private String chatMessagesWithEndpoint(String model, String baseUrl, String apiKey, JSONArray messages) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("model", model);
        payload.put("temperature", 0.2);
        payload.put("messages", messages);

        String url = resolveUrlWithBase(baseUrl, "/chat/completions");
        return executeChatJsonRequest(url, apiKey, model, payload, true, false);
    }

    /**
     * 通过单例 OkHttpClient 发送 Chat Completions JSON 请求：
     * - 默认注入关闭深度思考参数（Gemini: reasoning_effort="none"，Qwen/豆包/DeepSeek: enable_thinking=false）；
     * - 若中转端点返回 400/422 拒绝未知字段，自动剥离该字段即时重试并缓存该端点特征。
     */
    private String executeChatJsonRequest(
            String url,
            String apiKey,
            String model,
            JSONObject payload,
            boolean disableThinking,
            boolean shortTimeout
    ) throws Exception {
        String endpointKey = url + "|" + (model == null ? "" : model.trim().toLowerCase(Locale.ROOT));
        boolean injectedThinkingParam = false;
        if (disableThinking && !UNSUPPORTED_THINKING_ENDPOINTS.contains(endpointKey)) {
            injectedThinkingParam = applyNoThinkingParam(payload, model);
        }

        okhttp3.OkHttpClient client = shortTimeout
                ? HTTP_CLIENT.newBuilder()
                        .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
                        .build()
                : HTTP_CLIENT;

        okhttp3.Response response = postJson(client, url, apiKey, payload);
        int responseCode;
        String responseBody;
        try {
            responseCode = response.code();
            responseBody = response.body() != null ? response.body().string() : "";
        } finally {
            response.close();
        }

        if (injectedThinkingParam && (responseCode == 400 || responseCode == 422)) {
            UNSUPPORTED_THINKING_ENDPOINTS.add(endpointKey);
            payload.remove("reasoning_effort");
            payload.remove("enable_thinking");
            okhttp3.Response retryResp = postJson(client, url, apiKey, payload);
            try {
                responseCode = retryResp.code();
                responseBody = retryResp.body() != null ? retryResp.body().string() : "";
            } finally {
                retryResp.close();
            }
        }

        if (responseCode < 200 || responseCode >= 300) {
            throw new IOException(buildHttpError(responseCode, responseBody));
        }

        JSONObject root = new JSONObject(responseBody);
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new IOException("AI 接口返回成功，但没有 choices。");
        }
        JSONObject message = choices.getJSONObject(0).optJSONObject("message");
        if (message == null) {
            throw new IOException("AI 接口返回成功，但缺少 message。");
        }
        return flattenContent(message.opt("content"));
    }

    private static okhttp3.Response postJson(okhttp3.OkHttpClient client, String url, String apiKey, JSONObject payload) throws IOException {
        okhttp3.RequestBody body = okhttp3.RequestBody.create(payload.toString(), MEDIA_TYPE_JSON);
        okhttp3.Request request = new okhttp3.Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + apiKey.trim())
                .post(body)
                .build();
        return client.newCall(request).execute();
    }

    private static boolean applyNoThinkingParam(JSONObject payload, String model) {
        try {
            String m = model == null ? "" : model.trim().toLowerCase(Locale.ROOT);
            if (m.contains("qwen") || m.contains("doubao") || m.contains("deepseek") || m.contains("glm")) {
                payload.put("enable_thinking", false);
                return true;
            }
            // Gemini 2.5/3.x Flash/Flash-Lite 及 OpenAI 兼容端点默认通过 reasoning_effort="none" 关闭思考
            payload.put("reasoning_effort", "none");
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private String probeVision(String prompt, byte[] imageBytes, String mimeType) throws Exception {
        return probeVisionWithEndpoint(prompt, imageBytes, mimeType, config.baseUrl, config.apiKey);
    }

    private String probeVisionWithEndpoint(String prompt, byte[] imageBytes, String mimeType, String baseUrl, String apiKey) throws Exception {
        String base64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP);
        JSONArray content = new JSONArray();

        // DeepSeek-OCR 需要特殊的提示词格式
        boolean isDeepSeekOcr = config.visionModel != null &&
                config.visionModel.toLowerCase().contains("deepseek-ocr");

        if (isDeepSeekOcr) {
            // DeepSeek-OCR: 图片在前，特殊提示词在后
            JSONObject imageUrl = new JSONObject();
            imageUrl.put("url", "data:" + mimeType + ";base64," + base64);
            content.put(new JSONObject().put("type", "image_url").put("image_url", imageUrl));
            content.put(new JSONObject().put("type", "text").put("text", "<image>\n<|grounding|>OCR this image."));
        } else {
            content.put(new JSONObject().put("type", "text").put("text", prompt));
            JSONObject imageUrl = new JSONObject();
            imageUrl.put("url", "data:" + mimeType + ";base64," + base64);
            imageUrl.put("detail", "low");
            content.put(new JSONObject().put("type", "image_url").put("image_url", imageUrl));
        }

        String systemPrompt = isDeepSeekOcr ? "" : "你是视觉能力测试助手，读取图片后只回复 ok。";
        return chatWithEndpoint(
                config.visionModel,
                baseUrl,
                apiKey,
                systemPrompt,
                new JSONObject().put("role", "user").put("content", content)
        );
    }

    private List<TransactionDraft> parseDrafts(Context context, String responseText) throws Exception {
        String coreJson = extractJsonBlock(responseText);
        if (coreJson.isEmpty()) {
            throw new IOException("AI 没有返回可识别的账单 JSON。原始回复：" + responseText);
        }

        List<TransactionDraft> drafts = new ArrayList<>();
        if (coreJson.startsWith("[")) {
            JSONArray array = new JSONArray(coreJson);
            for (int i = 0; i < array.length(); i++) {
                Object item = array.get(i);
                if (item instanceof JSONObject) {
                    drafts.add(TransactionDraftMapper.fromJson(context, (JSONObject) item));
                }
            }
        } else {
            JSONObject object = new JSONObject(coreJson);
            JSONArray array = object.optJSONArray("transactions");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    Object item = array.get(i);
                    if (item instanceof JSONObject) {
                        drafts.add(TransactionDraftMapper.fromJson(context, (JSONObject) item));
                    }
                }
            } else {
                drafts.add(TransactionDraftMapper.fromJson(context, object));
            }
        }

        List<TransactionDraft> validDrafts = new ArrayList<>();
        for (TransactionDraft draft : drafts) {
            if (draft.amount > 0d) {
                validDrafts.add(draft);
            }
        }
        if (validDrafts.isEmpty()) {
            throw new IOException("AI 返回了结果，但没有提取到有效金额。原始回复：" + responseText);
        }
        return validDrafts;
    }

    private HttpURLConnection openConnection(String url, boolean jsonContentType) throws Exception {
        return openConnectionWithEndpoint(url, config.apiKey, jsonContentType);
    }

    private HttpURLConnection openConnectionWithEndpoint(String url, String apiKey, boolean jsonContentType) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("Authorization", "Bearer " + AiConfig.sanitizeSingleLine(apiKey));
        if (jsonContentType) {
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        }
        return connection;
    }

    private String resolveUrl(String endpoint) throws Exception {
        return resolveUrlWithBase(config.baseUrl, endpoint);
    }

    public static String resolveUrlWithBase(String baseUrl, String endpoint) throws Exception {
        String raw = AiConfig.sanitizeSingleLine(baseUrl);
        if (raw.isEmpty()) {
            throw new IOException("请先填写 Base URL。");
        }
        if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
            raw = "https://" + raw;
        }
        URI uri = new URI(raw);
        String path = uri.getPath() == null ? "" : uri.getPath().trim();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        String normalizedPath;
        if (path.endsWith("/chat/completions")) {
            normalizedPath = path.substring(0, path.length() - "/chat/completions".length()) + endpoint;
        } else if (path.endsWith("/audio/transcriptions")) {
            normalizedPath = path.substring(0, path.length() - "/audio/transcriptions".length()) + endpoint;
        } else if (path.isEmpty()) {
            normalizedPath = "/v1" + endpoint;
        } else if (hasVersionOrOpenAiSuffix(path)) {
            normalizedPath = path + endpoint;
        } else {
            normalizedPath = path + "/v1" + endpoint;
        }
        URI normalizedUri = new URI(
                uri.getScheme(),
                uri.getUserInfo(),
                uri.getHost(),
                uri.getPort(),
                normalizedPath,
                uri.getQuery(),
                uri.getFragment()
        );
        return normalizedUri.toString();
    }

    private static boolean hasVersionOrOpenAiSuffix(String normalizedPathNoTrailingSlash) {
        if (normalizedPathNoTrailingSlash == null || normalizedPathNoTrailingSlash.isEmpty()) {
            return false;
        }
        int lastSlash = normalizedPathNoTrailingSlash.lastIndexOf('/');
        String lastSeg = (lastSlash >= 0
                ? normalizedPathNoTrailingSlash.substring(lastSlash + 1)
                : normalizedPathNoTrailingSlash).toLowerCase(Locale.ROOT);
        if ("openai".equals(lastSeg)) {
            return true;
        }
        return lastSeg.matches("v\\d+[a-z0-9._-]*");
    }

    public String buildSystemPrompt(Context context) {
        return buildSystemPrompt(context, false);
    }

    public String buildSystemPrompt(Context context, boolean includeVisionRules) {
        StringBuilder builder = new StringBuilder();

        // Part 1: 静态规则（尊重用户自定义提示词；默认使用精简高信噪比模板）
        boolean hasCustom = PromptManager.hasCustomPrompt(context);
        if (hasCustom) {
            builder.append(PromptManager.getCustomPrompt(context));
        } else {
            builder.append(PromptTemplate.buildEditableTemplate());
        }
        if (includeVisionRules) {
            builder.append(PromptTemplate.buildVisionExtraRules());
        }

        // Part 2: 动态上下文（含星期几，便于相对日期推算）
        java.util.Date now = new java.util.Date();
        java.text.SimpleDateFormat sdf =
                new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        java.text.SimpleDateFormat weekFmt =
                new java.text.SimpleDateFormat("EEEE", Locale.CHINA);
        String currentTime = sdf.format(now);
        String currentWeekday = weekFmt.format(now);

        builder.append("\n\n当前系统时间：").append(currentTime).append(" ").append(currentWeekday);

        // 分类信息：视觉/OCR 识图且开启本地向量分类时，仅传一级分类紧凑列表作兜底（省 ~60% 输入 Token）
        boolean offloadCatToVector = includeVisionRules && com.example.budgetapp.vector.VectorConfig.isEnabled(context);
        if (offloadCatToVector) {
            builder.append("\n\n支出分类（仅兜底，本地向量会自动细分二级，subCategory 可留空）：")
                    .append(buildPromptCategories(context, false).toString());
            builder.append("\n收入分类：")
                    .append(buildPromptCategories(context, true).toString());
        } else {
            builder.append("\n\n支出分类：");
            appendCategories(builder, buildPromptCategories(context, false), context);

            builder.append("\n\n收入分类：");
            appendCategories(builder, buildPromptCategories(context, true), context);

            // 若启用了标准「预设分类」，附加 7 条极简消歧边界规则
            if (CategoryManager.isPresetCategoryEnabled(context)) {
                builder.append(com.example.budgetapp.util.CategoryPresetDefinitions.buildAiDisambiguationRules());
            }
        }

        // 资产账户信息
        builder.append("\n\n可用资产账户：");
        appendAssets(builder, context);

        // 常用场景标签（有数据时才注入，零多余开销）
        List<String> recentTags = com.example.budgetapp.util.TagManager.getRecentTags(context);
        if (recentTags != null && !recentTags.isEmpty()) {
            int limit = Math.min(recentTags.size(), 12);
            builder.append("\n\n常用场景标签（仅命中时填入 tags）：").append(recentTags.subList(0, limit).toString());
        }

        // Few-shot 合法 JSON 示例（覆盖支出 + 转账含手续费，无多余转义符）
        builder.append("\n\n严格只返回 JSON 数组，示例：");
        builder.append("[");
        builder.append("{\"type\":0,\"amount\":19.90,\"category\":\"餐饮\",\"subCategory\":\"快餐\",\"note\":\"麦当劳\",\"asset\":\"\",\"time\":\"")
                .append(currentTime)
                .append("\"},");
        builder.append("{\"type\":2,\"amount\":500.00,\"category\":\"资产互转\",\"subCategory\":\"\",\"note\":\"微信零钱 -> 招商银行\",\"asset\":\"\",\"time\":\"")
                .append(currentTime)
                .append("\",\"isTransfer\":true,\"fromAsset\":\"微信零钱\",\"toAsset\":\"招商银行\",\"discount\":0,\"transferFee\":0.50}");
        builder.append("]");

        return builder.toString();
    }


    private void appendCategories(StringBuilder builder, List<String> categories, Context context) {
        boolean subEnabled = CategoryManager.isSubCategoryEnabled(context);
        for (String category : categories) {
            builder.append("\n- ").append(category);
            if (subEnabled) {
                List<String> subCategories = CategoryManager.getSubCategories(context, category);
                if (subCategories != null && !subCategories.isEmpty()) {
                    builder.append(": ").append(subCategories.toString());
                }
            }
        }
    }

    private List<String> buildPromptCategories(Context context, boolean income) {
        List<String> source = income
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        List<String> categories = new ArrayList<>();
        if (source != null) {
            for (String category : source) {
                if (category != null && !category.trim().isEmpty()) {
                    categories.add(category.trim());
                }
            }
        }
        if (!categories.contains("其他")) {
            categories.add("其他");
        }
        return categories;
    }

    private void appendAssets(StringBuilder builder, Context context) {
        List<AssetAccount> allAssets = AppDatabase.getDatabase(context).assetAccountDao().getAllAssetsSync();
        int defaultAssetId = new AssistantConfig(context).getDefaultAssetId();
        boolean appended = false;
        if (allAssets != null) {
            for (AssetAccount asset : allAssets) {
                if (asset == null || asset.name == null || asset.name.trim().isEmpty()) {
                    continue;
                }
                if (asset.type != 0 && asset.type != 1 && asset.type != 2) {
                    continue;
                }
                appended = true;
                builder.append("\n- ").append(asset.name.trim())
                        .append(" (").append(getAssetTypeLabel(asset.type)).append(")");
                if (asset.id == defaultAssetId) {
                    builder.append(" [默认资产]");
                }
            }
        }
        if (!appended) {
            builder.append("\n- 无资产账户");
        }
    }

    private String getAssetTypeLabel(int type) {
        if (type == 1) {
            return "负债";
        }
        if (type == 2) {
            return "借出";
        }
        return "资产";
    }

    private String flattenContent(Object content) {
        if (content instanceof String) {
            return ((String) content).trim();
        }
        if (content instanceof JSONArray) {
            JSONArray array = (JSONArray) content;
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object != null && "text".equals(object.optString("type"))) {
                    builder.append(object.optString("text"));
                }
            }
            return builder.toString().trim();
        }
        return String.valueOf(content).trim();
    }

    private String extractJsonBlock(String content) {
        int arrayStart = content.indexOf('[');
        int arrayEnd = content.lastIndexOf(']');
        if (arrayStart >= 0 && arrayEnd > arrayStart) {
            return content.substring(arrayStart, arrayEnd + 1).trim();
        }
        int objStart = content.indexOf('{');
        int objEnd = content.lastIndexOf('}');
        if (objStart >= 0 && objEnd > objStart) {
            return content.substring(objStart, objEnd + 1).trim();
        }
        return "";
    }

    private static void writeFormField(DataOutputStream stream, String boundary, String name, String value) throws IOException {
        stream.writeBytes("--" + boundary + "\r\n");
        stream.writeBytes("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
        stream.write(value.getBytes(StandardCharsets.UTF_8));
        stream.writeBytes("\r\n");
    }

    private static void writeFileField(DataOutputStream stream, String boundary, String name, String fileName, String mimeType, byte[] bytes) throws IOException {
        stream.writeBytes("--" + boundary + "\r\n");
        stream.writeBytes("Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + fileName + "\"\r\n");
        stream.writeBytes("Content-Type: " + mimeType + "\r\n\r\n");
        stream.write(bytes);
        stream.writeBytes("\r\n");
    }

    private static byte[] buildSilentWav() {
        return Base64.decode(
                "UklGRlQAAABXQVZFZm10IBAAAAABAAEAQB8AAEAfAAABAAgAZGF0YTAAAAAA",
                Base64.DEFAULT
        );
    }

    private static String readResponse(HttpURLConnection connection, int responseCode) throws IOException {
        InputStream stream = responseCode >= 200 && responseCode < 300
                ? connection.getInputStream()
                : connection.getErrorStream();
        if (stream == null) {
            return "";
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
            return builder.toString();
        }
    }

    private static String buildHttpError(int responseCode, String response) {
        String detail = extractErrorDetail(response);
        if (responseCode == 401) {
            return "鉴权失败，请检查 API Key。";
        }
        if (responseCode == 404) {
            return "接口地址或模型不存在。";
        }
        if (responseCode == 429) {
            return "请求过于频繁或额度不足。";
        }
        return detail.isEmpty() ? ("HTTP " + responseCode) : ("HTTP " + responseCode + "：" + detail);
    }

    private static String extractErrorDetail(String response) {
        try {
            JSONObject object = new JSONObject(response);
            Object error = object.opt("error");
            if (error instanceof JSONObject) {
                JSONObject errorObject = (JSONObject) error;
                return firstNonEmpty(
                        errorObject.optString("message", ""),
                        errorObject.optString("code", ""),
                        response
                );
            }
            return firstNonEmpty(object.optString("message", ""), response);
        } catch (Exception ignored) {
            return response == null ? "" : response;
        }
    }

    private static String classifyCapabilityFailure(String message, String fallback) {
        String normalized = message == null ? "" : message.toLowerCase(Locale.ROOT);
        if (normalized.contains("image") || normalized.contains("vision")) {
            return "模型暂不支持图片识别";
        }
        if (normalized.contains("audio") || normalized.contains("transcription") || normalized.contains("speech")) {
            return "模型暂不支持音频转写";
        }
        return (message == null || message.trim().isEmpty()) ? fallback : message.trim();
    }

    private static boolean looksLikeWorkingAudioEndpoint(String message) {
        if (message == null) {
            return false;
        }
        String normalized = message.toLowerCase(Locale.ROOT);
        return normalized.contains("audio too short")
                || normalized.contains("too short")
                || normalized.contains("no speech")
                || normalized.contains("silence")
                || normalized.contains("empty audio")
                || normalized.contains("invalid audio")
                || normalized.contains("没有返回文字结果")
                || normalized.contains("empty text");
    }

    private void ensureConfig() {
        if (config == null) {
            throw new IllegalStateException("AI 配置不完整。");
        }
    }

    private void ensureTextReady() {
        ensureConfig();
        if (!config.isTextReady()) {
            throw new IllegalStateException("未配置文本模型。");
        }
    }

    private void ensureVisionReady() {
        ensureConfig();
        if (!config.isVisionReady()) {
            throw new IllegalStateException("未配置视觉模型。");
        }
    }

    private void ensureAudioReady() {
        ensureConfig();
        if (!config.isAudioReady()) {
            throw new IllegalStateException("未配置音频模型。");
        }
    }

    private static String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }
}
