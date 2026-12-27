package com.example.budgetapp.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.budgetapp.ai.AiAccountingClient;
import com.example.budgetapp.ai.AiChatHistoryManager;
import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.ai.BackgroundAiScreenshotHelper;
import com.example.budgetapp.ai.LocalLedgerContextBuilder;
import com.example.budgetapp.ai.OcrExtractResult;
import com.example.budgetapp.ai.ScreenshotOcrHelper;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.aa.AaQuickRecordHelper;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.miuix.AiChatChartParser;
import com.example.budgetapp.miuix.AiChatDraftEntry;
import com.example.budgetapp.miuix.AiChatMessageEntry;
import com.example.budgetapp.miuix.AiChatMsgKind;
import com.example.budgetapp.miuix.CardSourceBounds;
import com.example.budgetapp.miuix.CardTransformController;
import com.example.budgetapp.miuix.MiuixAiChatBridge;
import com.example.budgetapp.miuix.MiuixAiChatCallbacks;
import com.example.budgetapp.miuix.MiuixAiChatHost;
import com.example.budgetapp.miuix.MiuixDialogHelper;
import com.example.budgetapp.util.AppExecutors;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.BookkeepingToastHelper;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.LedgerManager;
import com.example.budgetapp.util.ScreenshotAutoSaveManager;
import com.example.budgetapp.viewmodel.FinanceViewModel;
import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * AI 记账助手 Activity：
 * UI 层已完全迁移为纯 Jetpack Compose + Miuix（{@link MiuixAiChatHost}），
 * 本类仅负责生命周期、多媒体录制/相册启动器、AI 推理编排与数据入库。
 */
public class AiChatActivity extends AppCompatActivity {

    private static final List<String> PRESET_QUESTIONS = Arrays.asList(
            "按当前节奏月底会超支吗？",
            "本月哪些消费最容易省下来？",
            "对比上月消费变化及原因",
            "帮我找出最近的异常大额支出",
            "我的消费习惯有哪些特点？",
            "结合负债和目标给个理财建议"
    );

    private static final String WELCOME_MESSAGE =
            "可以直接记账（输入、语音或发支付截图），也可以直接向我查账、问预算和资产情况。";

    private final MiuixAiChatBridge bridge = new MiuixAiChatBridge();
    private final List<String[]> recentQaHistory = new ArrayList<>();

    private boolean isRestoringHistory = false;
    private android.media.MediaRecorder mediaRecorder;
    private File currentAudioFile;
    private long recordStartTime;

    private FinanceViewModel financeViewModel;
    private AiAccountingClient aiClient;
    private AiConfig aiConfig;
    private ScreenshotOcrHelper ocrHelper;
    private ScreenshotAutoSaveManager screenshotAutoSaveManager;
    private String currentScreenshotPath;

    private ActivityResultLauncher<Intent> imagePickerLauncher;
    private ActivityResultLauncher<Intent> speechRecognizerLauncher;
    private ActivityResultLauncher<Intent> audioRecorderLauncher;
    private CardTransformController cardTransformController;
    private boolean isCardDismissing = false;

    public static void startFromBounds(Context context, CardSourceBounds bounds) {
        Intent intent = new Intent(context, AiChatActivity.class);
        if (bounds != null) {
            bounds.writeToIntent(intent);
        }
        context.startActivity(intent);
        Context cur = context;
        while (cur instanceof android.content.ContextWrapper && !(cur instanceof android.app.Activity)) {
            cur = ((android.content.ContextWrapper) cur).getBaseContext();
        }
        if (cur instanceof android.app.Activity) {
            CardSourceBounds.disableActivityTransition((android.app.Activity) cur, true);
        }
    }

    @Override
    public void finish() {
        if (cardTransformController != null && !isCardDismissing) {
            isCardDismissing = true;
            cardTransformController.dismiss();
            return;
        }
        super.finish();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        com.example.budgetapp.util.ThemeConfig.applyNightMode(this);
        super.onCreate(savedInstanceState);
        com.example.budgetapp.miuix.MiuixViewStyler.applySystemBars(this);
        CardSourceBounds.disableActivityTransition(this, true);

        aiClient = new AiAccountingClient();
        screenshotAutoSaveManager = new ScreenshotAutoSaveManager(this);
        setupLaunchers();

        financeViewModel = new ViewModelProvider(this).get(FinanceViewModel.class);
        financeViewModel.getAllLedgers().observe(this, ledgers -> {
            boolean enabled = LedgerManager.isMultiLedgerEnabled(this);
            bridge.updateLedgers(enabled, ledgers != null ? ledgers : Collections.emptyList());
        });

        // 首帧优先：立刻挂载纯 Compose 界面以保证共享容器展开动画 0ms 起跑，
        // Keystore 解密 AiConfig、历史记录磁盘读取与 ML Kit OCR 均移出 onCreate 主线程
        MiuixAiChatHost.attach(
                this,
                bridge,
                createCallbacks(),
                controller -> cardTransformController = controller,
                () -> {
                    isCardDismissing = true;
                    AiChatActivity.super.finish();
                    CardSourceBounds.disableActivityTransition(AiChatActivity.this, false);
                }
        );

        updateClearHistoryButtonVisibility();
        initInitialMessagesAsync();

        // 后台预热 Keystore 解密后的 AiConfig（不阻塞首帧展开动画）
        final Context appCtx = getApplicationContext();
        AppExecutors.runOnIo(() -> {
            AiConfig loaded = AiConfig.load(appCtx);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                aiConfig = loaded;
                if (aiClient != null) {
                    aiClient.setConfig(loaded);
                }
            });
        });

        handleIncomingIntent(getIntent());
    }

    private ScreenshotOcrHelper getOrCreateOcrHelper() {
        if (ocrHelper == null) {
            ocrHelper = new ScreenshotOcrHelper();
        }
        return ocrHelper;
    }

    private MiuixAiChatCallbacks createCallbacks() {
        return new MiuixAiChatCallbacks() {
            @Override
            public void onBack() {
                finish();
            }

            @Override
            public void onOpenSettings() {
                startActivity(new Intent(AiChatActivity.this, AiSettingActivity.class));
            }

            @Override
            public void onClearHistory() {
                confirmClearChatHistory();
            }

            @Override
            public void onSendText(String text) {
                if (text == null || text.trim().isEmpty()) return;
                String trimmed = text.trim();
                bridge.removePresetMessages();
                addMineText(trimmed, null, true);
                processTextAccounting(trimmed);
            }

            @Override
            public void onPickImage() {
                Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                imagePickerLauncher.launch(intent);
            }

            @Override
            public void onPresetClick(String question) {
                bridge.removePresetMessages();
                addMineText(question, null, true);
                processTextAccounting(question);
            }

            @Override
            public void onRetryMessage(AiChatMessageEntry message) {
                if (bridge.isRefreshing() || message == null) return;
                if (message.getImageBitmap() != null && !message.getImageBitmap().isRecycled()) {
                    processImageAccountingWithRetry(message.getImageBitmap());
                } else if (message.getContent() != null && !message.getContent().trim().isEmpty()) {
                    processTextAccountingWithRetry(message.getContent().trim());
                }
            }

            @Override
            public boolean onSaveDraft(AiChatDraftEntry draftEntry, TransactionDraft updatedDraft, boolean isAaLedger) {
                return saveDraftToDatabase(draftEntry, updatedDraft, isAaLedger);
            }

            @Override
            public void onRemoveDraft(AiChatMessageEntry message, AiChatDraftEntry draftEntry) {
                message.getDraftEntries().remove(draftEntry);
                if (message.getDraftEntries().isEmpty()) {
                    bridge.removeMessage(message);
                }
            }

            @Override
            public void onVoiceStart() {
                startInternalRecording();
            }

            @Override
            public void onVoiceEnd(boolean isCancel) {
                if (isCancel && mediaRecorder != null) {
                    Toast.makeText(AiChatActivity.this, "已取消发送", Toast.LENGTH_SHORT).show();
                }
                stopInternalRecording(isCancel);
            }
        };
    }

    private void startInternalRecording() {
        if (!ensureTextReady()) {
            bridge.setVoiceRecording(false);
            return;
        }
        if (!aiConfig.isAudioReady()) {
            bridge.setVoiceRecording(false);
            startSystemSpeechRecognition();
            return;
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            bridge.setVoiceRecording(false);
            androidx.core.app.ActivityCompat.requestPermissions(
                    this,
                    new String[]{android.Manifest.permission.RECORD_AUDIO},
                    101
            );
            return;
        }
        try {
            currentAudioFile = new File(getCacheDir(), "voice_record.m4a");
            mediaRecorder = new android.media.MediaRecorder();
            mediaRecorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setAudioEncodingBitRate(128000);
            mediaRecorder.setAudioSamplingRate(44100);
            mediaRecorder.setOutputFile(currentAudioFile.getAbsolutePath());
            mediaRecorder.prepare();
            mediaRecorder.start();
            recordStartTime = System.currentTimeMillis();
        } catch (Exception e) {
            android.util.Log.e("AiChatActivity", "Failed to start recording", e);
            bridge.setVoiceRecording(false);
            Toast.makeText(this, "麦克风被占用或无法录音", Toast.LENGTH_SHORT).show();
            stopInternalRecording(true);
        }
    }

    private void stopInternalRecording(boolean isCancel) {
        if (mediaRecorder != null) {
            try {
                mediaRecorder.stop();
            } catch (RuntimeException e) {
                isCancel = true;
            }
            mediaRecorder.release();
            mediaRecorder = null;

            if (!isCancel && currentAudioFile != null && currentAudioFile.exists()) {
                long duration = System.currentTimeMillis() - recordStartTime;
                if (duration < 1000) {
                    Toast.makeText(this, "说话时间太短", Toast.LENGTH_SHORT).show();
                    currentAudioFile.delete();
                } else {
                    transcribeInternalAudio(currentAudioFile);
                }
            } else if (currentAudioFile != null && currentAudioFile.exists()) {
                currentAudioFile.delete();
            }
        }
    }

    private void startSystemSpeechRecognition() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出记账内容");
        try {
            speechRecognizerLauncher.launch(intent);
        } catch (Exception e) {
            Toast.makeText(this, "当前设备不支持系统语音识别", Toast.LENGTH_SHORT).show();
        }
    }

    private void transcribeInternalAudio(File file) {
        AiChatMessageEntry statusMsg = addAiText("正在转写语音...", true);
        AppExecutors.runOnNetwork(() -> {
            try (FileInputStream fis = new FileInputStream(file);
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] b = new byte[1024];
                int len;
                while ((len = fis.read(b)) != -1) {
                    bos.write(b, 0, len);
                }
                byte[] audioBytes = bos.toByteArray();
                file.delete();
                String transcript = aiClient.transcribeAudio(audioBytes, "voice-input.m4a", "audio/m4a");
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    updateAiText(statusMsg, "正在为您生成账单...", true);
                    processTextAccounting(transcript, statusMsg, true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    updateAiText(statusMsg, "语音转写失败：" + e.getMessage(), true);
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mediaRecorder != null) {
            try {
                mediaRecorder.stop();
            } catch (RuntimeException ignored) {
            }
            mediaRecorder.release();
            mediaRecorder = null;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void setupLaunchers() {
        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            handleImageUri(uri);
                        }
                    }
                }
        );

        speechRecognizerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        ArrayList<String> results = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                        if (results != null && !results.isEmpty()) {
                            String text = results.get(0).trim();
                            if (!text.isEmpty()) {
                                bridge.removePresetMessages();
                                addMineText(text, null, true);
                                processTextAccounting(text);
                                return;
                            }
                        }
                    }
                    startAudioFallback("系统语音识别失败。");
                }
        );

        audioRecorderLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            transcribeAudioUri(uri);
                        } else {
                            Toast.makeText(this, "没有拿到录音文件。", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
        );
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;

        if (intent.getBooleanExtra("trigger_voice", false)) {
            getWindow().getDecorView().postDelayed(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    startSystemSpeechRecognition();
                }
            }, 300);
            return;
        }

        String fallbackPath = intent.getStringExtra(XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH);
        if (fallbackPath != null && !fallbackPath.trim().isEmpty()) {
            File file = new File(fallbackPath);
            if (file.exists()) {
                handleImageUri(Uri.fromFile(file));
                return;
            }
        }

        String action = intent.getAction();
        String type = intent.getType();
        if (Intent.ACTION_SEND.equals(action) && type != null && type.startsWith("image/")) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri != null) {
                handleImageUri(uri);
            }
        }
    }

    private void startAudioFallback(String message) {
        if (!ensureTextReady()) return;
        if (!aiConfig.isAudioReady()) {
            Toast.makeText(this, message + " 未配置音频模型，请改用文本输入。", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, message + " 将改为录音转写。", Toast.LENGTH_SHORT).show();
        Intent intent = new Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION);
        try {
            audioRecorderLauncher.launch(intent);
        } catch (Exception e) {
            Toast.makeText(this, "当前设备无法录音，请改用文本输入。", Toast.LENGTH_LONG).show();
        }
    }

    private void transcribeAudioUri(Uri uri) {
        AiChatMessageEntry statusMsg = addAiText("正在转写语音...", true);
        AppExecutors.runOnNetwork(() -> {
            try {
                byte[] audioBytes = readBytes(uri);
                String mimeType = getContentResolver().getType(uri);
                if (mimeType == null || mimeType.isEmpty()) {
                    mimeType = "audio/*";
                }
                String transcript = aiClient.transcribeAudio(audioBytes, "voice-input", mimeType);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    updateAiText(statusMsg, "音频模型已转成文字，正在解析账单...", true);
                    processTextAccounting(transcript, statusMsg, true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    updateAiText(statusMsg, "语音转写失败：" + e.getMessage(), true);
                });
            }
        });
    }

    private void handleImageUri(Uri uri) {
        if (!ensureScreenshotReady()) return;
        try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(inputStream);
            if (bitmap == null) {
                Toast.makeText(this, "无法读取图片。", Toast.LENGTH_SHORT).show();
                return;
            }
            Bitmap scaledBitmap = BackgroundAiScreenshotHelper.prepareVisionScreenshot(bitmap);
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 75, outputStream);

            bridge.removePresetMessages();
            addMineText("请识别这张截图里的账单。", scaledBitmap, true);
            currentScreenshotPath = screenshotAutoSaveManager.saveScreenshot(scaledBitmap);
            processImageAccounting(scaledBitmap, outputStream.toByteArray(), "image/jpeg");
        } catch (Exception e) {
            Toast.makeText(this, "图片处理失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void processTextAccounting(String text) {
        bridge.removePresetMessages();
        if (LocalLedgerContextBuilder.isQueryIntent(text)) {
            AiChatMessageEntry statusMsg = addAiText("正在查询本机账本...", true);
            processLedgerQuery(text, statusMsg, false);
            return;
        }
        AiChatMessageEntry statusMsg = addAiText("正在解析账单...", true);
        processTextAccounting(text, statusMsg, false);
    }

    private void processTextAccounting(String text, AiChatMessageEntry statusMsg, boolean showUserMessage) {
        bridge.removePresetMessages();
        if (LocalLedgerContextBuilder.isQueryIntent(text)) {
            updateAiText(statusMsg, "正在查询本机账本...", true);
            processLedgerQuery(text, statusMsg, showUserMessage);
            return;
        }
        if (!ensureTextReady()) {
            updateAiText(statusMsg, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。", true);
            return;
        }
        bridge.setRefreshing(true);
        AppExecutors.runOnNetwork(() -> {
            try {
                List<TransactionDraft> drafts = aiClient.parseText(this, text);
                List<AssetAccount> assets = loadAccountingAssets();
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bridge.setRefreshing(false);
                    bridge.removeMessage(statusMsg);
                    if (showUserMessage) {
                        addMineText(text, null, true);
                    }
                    addDraftCardsReply(drafts, assets, "我先帮你整理成卡片了。确认没问题就直接保存，要改也可以在卡片里改。");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bridge.setRefreshing(false);
                    if (showUserMessage) {
                        addMineText(text, null, true);
                    }
                    updateAiText(statusMsg, "文本记账失败：" + e.getMessage(), true);
                });
            }
        });
    }

    private void processLedgerQuery(String question, AiChatMessageEntry statusMsg, boolean showUserMessage) {
        if (!ensureTextReady()) {
            updateAiText(statusMsg, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。", true);
            return;
        }
        bridge.setRefreshing(true);
        List<String[]> historySnapshot = new ArrayList<>(recentQaHistory);
        AppExecutors.runOnNetwork(() -> {
            try {
                String ledgerContext = LocalLedgerContextBuilder.buildContextForQuestion(this, question);
                String answer = aiClient.answerLedgerQuestion(this, question, ledgerContext, historySnapshot);
                if (answer == null || answer.trim().isEmpty()) {
                    answer = "暂时没有查询到相关结果，请换个问法试试。";
                }
                final String finalAnswer = answer.trim();
                final String historyAnswer = AiChatChartParser.stripChartBlocks(finalAnswer);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bridge.setRefreshing(false);
                    recentQaHistory.add(new String[]{question, historyAnswer});
                    while (recentQaHistory.size() > 4) {
                        recentQaHistory.remove(0);
                    }
                    if (showUserMessage) {
                        bridge.removeMessage(statusMsg);
                        addMineText(question, null, true);
                        addAiText(finalAnswer, true);
                    } else {
                        updateAiText(statusMsg, finalAnswer, true);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bridge.setRefreshing(false);
                    if (showUserMessage) {
                        addMineText(question, null, true);
                    }
                    updateAiText(statusMsg, "查账失败：" + e.getMessage(), true);
                });
            }
        });
    }

    private void processTextAccountingWithRetry(String text) {
        if (LocalLedgerContextBuilder.isQueryIntent(text)) {
            AiChatMessageEntry statusMsg = addAiText("正在重新查询本机账本...", true);
            processLedgerQuery(text, statusMsg, false);
            return;
        }
        if (!ensureTextReady()) return;
        bridge.setRefreshing(true);
        AiChatMessageEntry statusMsg = addAiText("正在重新解析账单...", true);
        AppExecutors.runOnNetwork(() -> {
            try {
                List<TransactionDraft> drafts = aiClient.parseText(this, text);
                List<AssetAccount> assets = loadAccountingAssets();
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bridge.setRefreshing(false);
                    bridge.removeMessage(statusMsg);
                    addDraftCardsReply(drafts, assets, "重新识别完成了，这些是新的账单卡片。确认没问题就直接保存。");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bridge.setRefreshing(false);
                    updateAiText(statusMsg, "文本记账失败：" + e.getMessage(), true);
                });
            }
        });
    }

    private void processImageAccountingWithRetry(Bitmap bitmap) {
        if (!ensureScreenshotReady()) return;
        final long startNs = System.nanoTime();
        bridge.setRefreshing(true);
        AiChatMessageEntry statusMsg = addAiText("正在用云端 AI 重新识别截图...", true);
        AppExecutors.runOnNetwork(() -> {
            try {
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                scaleBitmap(bitmap, 1200).compress(Bitmap.CompressFormat.JPEG, 85, outputStream);
                byte[] imageBytes = outputStream.toByteArray();

                if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
                    com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
                }

                if (aiConfig.isVisionReady()) {
                    runOnUiThread(() -> updateAiText(statusMsg, "正在用云端视觉模型重新识别...", true));
                    try {
                        List<TransactionDraft> drafts = aiClient.parseVisionImage(this, "请提取截图里的记账信息。", imageBytes, "image/jpeg");
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        long elapsedMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;
                            bridge.setRefreshing(false);
                            bridge.removeMessage(statusMsg);
                            addDraftCardsReply(
                                    drafts,
                                    assets,
                                    "云端视觉重新识别完成（耗时 **" + elapsedMs + " ms**），确认无误可直接保存。"
                            );
                        });
                        return;
                    } catch (Exception ignored) {
                        runOnUiThread(() -> updateAiText(statusMsg, "视觉模型重新识别失败，尝试用 OCR + 文本模型兜底...", true));
                    }
                }

                if (aiConfig.isTextReady()) {
                    OcrExtractResult ocrResult = getOrCreateOcrHelper().extract(bitmap);
                    if (ocrResult.hasText()) {
                        runOnUiThread(() -> updateAiText(statusMsg, "OCR 已提取文字，正在重新生成账单...", true));
                        List<TransactionDraft> drafts = aiClient.parseText(this, ocrResult.buildPrompt());
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        long elapsedMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;
                            bridge.setRefreshing(false);
                            bridge.removeMessage(statusMsg);
                            addDraftCardsReply(
                                    drafts,
                                    assets,
                                    "云端文本重新识别完成（耗时 **" + elapsedMs + " ms**），确认无误可直接保存。"
                            );
                        });
                    } else {
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;
                            bridge.setRefreshing(false);
                            updateAiText(statusMsg, "重新识别失败：未能提取到文字。", true);
                        });
                    }
                } else {
                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing()) return;
                        bridge.setRefreshing(false);
                        updateAiText(statusMsg, "无法重新识别，视觉模型和文本模型均不可用。", true);
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bridge.setRefreshing(false);
                    updateAiText(statusMsg, "重新识别失败：" + e.getMessage(), true);
                });
            }
        });
    }

    private void processImageAccounting(Bitmap bitmap, byte[] imageBytes, String mimeType) {
        final long startNs = System.nanoTime();
        AiChatMessageEntry statusMsg = addAiText("正在识别截图...", true);
        bridge.setRefreshing(true);
        AppExecutors.runOnNetwork(() -> {
            if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
                com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
            }

            if (aiConfig.isVisionReady()) {
                runOnUiThread(() -> updateAiText(statusMsg, "正在用视觉模型识别截图...", true));
                try {
                    List<TransactionDraft> drafts = aiClient.parseVisionImage(this, "请提取截图里的记账信息。", imageBytes, mimeType);
                    applyVectorCategoryFirst(drafts);
                    List<AssetAccount> assets = loadAccountingAssets();
                    long elapsedMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing()) return;
                        bridge.setRefreshing(false);
                        bridge.removeMessage(statusMsg);
                        addDraftCardsReply(
                                drafts,
                                assets,
                                "☁️ 云端视觉识别完成（总耗时 **" + elapsedMs + " ms**），下面这些卡片可以直接保存，也可以继续修改。"
                        );
                    });
                    return;
                } catch (Exception ignored) {
                    runOnUiThread(() -> updateAiText(statusMsg, "视觉模型识别失败，尝试用 OCR + 文本模型降级识别...", true));
                }
            }

            if (aiConfig.isTextReady()) {
                runOnUiThread(() -> updateAiText(statusMsg, "正在用 OCR 提取文字并转云端文本模型...", true));
                try {
                    OcrExtractResult ocrResult = getOrCreateOcrHelper().extract(bitmap);
                    if (ocrResult.hasText()) {
                        runOnUiThread(() -> updateAiText(statusMsg, "OCR 已提取文字，正在用文本模型生成账单...", true));
                        List<TransactionDraft> drafts = aiClient.parseText(this, ocrResult.buildPrompt());
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        long elapsedMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;
                            bridge.setRefreshing(false);
                            bridge.removeMessage(statusMsg);
                            addDraftCardsReply(
                                    drafts,
                                    assets,
                                    "☁️ 云端文本识别完成（总耗时 **" + elapsedMs + " ms**），下面这些卡片可以直接保存，也可以继续修改。"
                            );
                        });
                    } else {
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;
                            bridge.setRefreshing(false);
                            updateAiText(statusMsg, "识别失败：OCR 未提取到有效文字，且视觉模型不可用或识别失败。", true);
                        });
                    }
                } catch (Exception textError) {
                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing()) return;
                        bridge.setRefreshing(false);
                        updateAiText(statusMsg, "识别失败：" + textError.getMessage(), true);
                    });
                }
            } else {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bridge.setRefreshing(false);
                    updateAiText(statusMsg, "未配置视觉模型和文本模型，无法识别截图。请先在 AI 设置中配置。", true);
                });
            }
        });
    }

    private void applyVectorCategoryFirst(List<TransactionDraft> drafts) {
        if (drafts == null || drafts.isEmpty()) return;
        if (!com.example.budgetapp.vector.VectorConfig.isEnabled(this)) return;

        boolean subEnabled = CategoryManager.isSubCategoryEnabled(this);
        List<String> expenseCats = CategoryManager.getExpenseCategories(this);
        List<String> incomeCats = CategoryManager.getIncomeCategories(this);

        for (TransactionDraft draft : drafts) {
            if (draft == null || draft.isTransfer || (draft.type != 0 && draft.type != 1)) continue;
            String queryText = draft.note != null ? draft.note.trim() : "";
            if (queryText.isEmpty()) continue;
            try {
                com.example.budgetapp.vector.CategoryPredictor.Prediction pred =
                        com.example.budgetapp.vector.CategoryPredictor.predict(this, queryText, draft.type);
                if (pred == null || pred.source != 0 || pred.category == null || pred.category.isEmpty()) {
                    continue;
                }
                List<String> validParents = (draft.type == 1) ? incomeCats : expenseCats;
                if (validParents == null || !validParents.contains(pred.category)) continue;

                String aiCat = draft.category;
                String aiSub = draft.subCategory;
                boolean aiHasConcreteCategory = aiCat != null && !aiCat.isEmpty()
                        && validParents.contains(aiCat)
                        && !"杂项".equals(aiCat) && !"其他".equals(aiCat) && !"待分类".equals(aiCat);
                if (pred.fromSeedFallback && aiHasConcreteCategory && pred.rawSim < 0.78f) {
                    if (subEnabled && pred.category.equals(aiCat)
                            && (aiSub == null || aiSub.isEmpty())
                            && pred.subCategory != null && !pred.subCategory.isEmpty()) {
                        List<String> validSubs = CategoryManager.getSubCategories(this, aiCat);
                        if (validSubs != null && validSubs.contains(pred.subCategory)) {
                            draft.subCategory = pred.subCategory;
                        }
                    }
                    continue;
                }

                draft.category = pred.category;
                if (subEnabled) {
                    List<String> validSubs = CategoryManager.getSubCategories(this, pred.category);
                    if (pred.subCategory != null && !pred.subCategory.isEmpty()
                            && validSubs != null && validSubs.contains(pred.subCategory)) {
                        draft.subCategory = pred.subCategory;
                    } else if (pred.category.equals(aiCat)
                            && aiSub != null && !aiSub.isEmpty()
                            && validSubs != null && validSubs.contains(aiSub)) {
                        draft.subCategory = aiSub;
                    } else {
                        draft.subCategory = "";
                    }
                } else {
                    draft.subCategory = "";
                }
            } catch (Throwable t) {
                android.util.Log.w("AiChatActivity", "Vector classify failed, keep AI category", t);
            }
        }
    }

    private boolean saveDraftToDatabase(AiChatDraftEntry entry, TransactionDraft updatedDraft, boolean isAaSelected) {
        if (updatedDraft == null) return false;
        List<AssetAccount> assets = entry.getAssets();

        if (updatedDraft.isTransfer) {
            if (updatedDraft.fromAssetId <= 0 || updatedDraft.toAssetId <= 0) {
                Toast.makeText(this, "转账需要指定转出和转入资产。", Toast.LENGTH_SHORT).show();
                return false;
            }
            if (updatedDraft.fromAssetId == updatedDraft.toAssetId) {
                Toast.makeText(this, "转出和转入账户不能相同。", Toast.LENGTH_SHORT).show();
                return false;
            }
            AssetAccount fromAccount = null;
            AssetAccount toAccount = null;
            for (AssetAccount asset : assets) {
                if (asset.id == updatedDraft.fromAssetId) fromAccount = asset;
                if (asset.id == updatedDraft.toAssetId) toAccount = asset;
            }
            if (fromAccount == null || toAccount == null) {
                Toast.makeText(this, "找不到对应的资产账户。", Toast.LENGTH_SHORT).show();
                return false;
            }
            if (updatedDraft.discount > 0 && updatedDraft.transferFee <= 0) {
                financeViewModel.transferAsset(fromAccount, toAccount, updatedDraft.amount, updatedDraft.discount, updatedDraft.note);
            } else {
                financeViewModel.addTransactionWithAssetSync(updatedDraft.toTransaction());
            }
            BookkeepingToastHelper.show(this, "AI对话记账", 2, updatedDraft.amount, "资产互转", "", updatedDraft.note);
        } else {
            if (isAaSelected && updatedDraft.type != 0) {
                Toast.makeText(this, "AA 账本仅支持记录支出，请切换为支出或普通账本。", Toast.LENGTH_SHORT).show();
                return false;
            }
            if (isAaSelected) {
                final long aaLedgerId = updatedDraft.ledgerId;
                final double aaAmount = updatedDraft.amount;
                final String aaCat = updatedDraft.category;
                final String aaSub = updatedDraft.subCategory;
                final String aaNote = updatedDraft.note;
                final long aaDate = updatedDraft.date;
                final Context appCtx = getApplicationContext();
                AppDatabase.databaseWriteExecutor.execute(() -> {
                    AaQuickRecordHelper.QuickAaInsertResult res =
                            AaQuickRecordHelper.insertQuickAaExpenseSync(
                                    appCtx, aaLedgerId, aaAmount, aaCat, aaSub, aaNote, aaNote, aaDate
                            );
                    runOnUiThread(() -> {
                        if (res != null && !isDestroyed() && !isFinishing()) {
                            String tip = String.format(
                                    Locale.CHINA,
                                    "[AA·%s] 已记入 %.2f（%s买单·%d人均摊）",
                                    res.getLedgerName(), aaAmount, res.getPayerName(), res.getMemberCount()
                            );
                            Toast.makeText(AiChatActivity.this, tip, Toast.LENGTH_SHORT).show();
                        }
                    });
                });
            } else {
                financeViewModel.addTransactionWithAssetSync(updatedDraft.toTransaction());
                BookkeepingToastHelper.show(
                        this, "AI对话记账", updatedDraft.type, updatedDraft.amount,
                        updatedDraft.category, updatedDraft.subCategory, updatedDraft.note
                );
            }
        }
        addAiText("这笔我已经帮你入账了。", false);
        return true;
    }

    private void addDraftCardsReply(List<TransactionDraft> drafts, List<AssetAccount> assets, String intro) {
        if (drafts == null || drafts.isEmpty()) {
            addAiText("没有识别到可入账的账单内容。", true);
            return;
        }
        boolean isSilentAiRecordingEnabled = AiConfig.isSilentAiRecordingEnabled(this);
        long aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(this);
        boolean hasExpenseDraft = false;
        for (TransactionDraft d : drafts) {
            if (d != null && !d.isTransfer && d.type == 0) {
                hasExpenseDraft = true;
                break;
            }
        }
        boolean aaSemiSilentOverride = aaTakeoverLedgerId > 0L && hasExpenseDraft;
        String defaultSym = getCurrencySymbol();

        if (isSilentAiRecordingEnabled && !aaSemiSilentOverride) {
            List<AiChatDraftEntry> savedEntries = new ArrayList<>();
            int savedCount = 0;
            for (TransactionDraft draft : drafts) {
                if (draft == null) continue;
                if (currentScreenshotPath != null && !currentScreenshotPath.isEmpty()) {
                    draft.photoPath = currentScreenshotPath;
                }
                if (draft.currencySymbol == null || draft.currencySymbol.isEmpty()) {
                    draft.currencySymbol = defaultSym;
                }
                if (!draft.isTransfer && draft.assetId <= 0) {
                    draft.assetId = resolvePreferredAssetId(assets, draft.assetId);
                }
                boolean saved = false;
                if (draft.isTransfer) {
                    if (draft.fromAssetId > 0 && draft.toAssetId > 0 && draft.fromAssetId != draft.toAssetId) {
                        if (draft.discount > 0 && draft.transferFee <= 0) {
                            AssetAccount fromAccount = null;
                            AssetAccount toAccount = null;
                            for (AssetAccount asset : assets) {
                                if (asset.id == draft.fromAssetId) fromAccount = asset;
                                if (asset.id == draft.toAssetId) toAccount = asset;
                            }
                            if (fromAccount != null && toAccount != null) {
                                financeViewModel.transferAsset(fromAccount, toAccount, draft.amount, draft.discount, draft.note);
                                saved = true;
                                savedCount++;
                            }
                        } else {
                            draft.ledgerId = 0L;
                            financeViewModel.addTransactionWithAssetSync(draft.toTransaction());
                            saved = true;
                            savedCount++;
                        }
                    }
                } else {
                    draft.ledgerId = 0L;
                    financeViewModel.addTransactionWithAssetSync(draft.toTransaction());
                    saved = true;
                    savedCount++;
                }
                if (saved) {
                    AiChatDraftEntry entry = new AiChatDraftEntry(System.nanoTime(), draft, new ArrayList<>(assets));
                    entry.setSaved(true);
                    entry.setEditing(false);
                    savedEntries.add(entry);
                }
            }
            currentScreenshotPath = null;
            String message = savedCount > 0 ? String.format(Locale.CHINA, "已自动保存 %d 笔账单", savedCount) : "没有可保存的账单";
            if (savedCount == 1 && !savedEntries.isEmpty()) {
                TransactionDraft d = savedEntries.get(0).getDraft();
                BookkeepingToastHelper.show(this, "AI对话记账", d.type, d.amount, d.category, d.subCategory, d.note);
            } else if (savedCount > 1) {
                BookkeepingToastHelper.showMessage(this, "AI对话记账：已自动保存 " + savedCount + " 笔账单");
            }
            bridge.addMessage(new AiChatMessageEntry(
                    System.nanoTime(), false, AiChatMsgKind.DRAFTS, message, null, Collections.emptyList(), savedEntries, false
            ), true);
            return;
        }

        List<LedgerEntity> currentLedgers = financeViewModel.getAllLedgers().getValue();
        long defaultTargetLedgerId = LedgerManager.resolveInAppDefaultTargetLedgerId(this, currentLedgers);
        List<AiChatDraftEntry> entries = new ArrayList<>();
        for (TransactionDraft draft : drafts) {
            if (draft == null) continue;
            if (currentScreenshotPath != null && !currentScreenshotPath.isEmpty()) {
                draft.photoPath = currentScreenshotPath;
            }
            if (draft.currencySymbol == null || draft.currencySymbol.isEmpty()) {
                draft.currencySymbol = defaultSym;
            }
            if (!draft.isTransfer && draft.assetId <= 0) {
                draft.assetId = resolvePreferredAssetId(assets, draft.assetId);
            }
            if (draft.ledgerId <= 0L) {
                if (!draft.isTransfer && draft.type == 0 && aaTakeoverLedgerId > 0L) {
                    draft.ledgerId = aaTakeoverLedgerId;
                } else {
                    draft.ledgerId = defaultTargetLedgerId;
                }
            }
            entries.add(new AiChatDraftEntry(System.nanoTime(), draft, new ArrayList<>(assets)));
        }
        currentScreenshotPath = null;
        bridge.addMessage(new AiChatMessageEntry(
                System.nanoTime(), false, AiChatMsgKind.DRAFTS, intro, null, Collections.emptyList(), entries, false
        ), true);
    }

    private AiChatMessageEntry addAiText(String content, boolean autoScroll) {
        AiChatMessageEntry entry = new AiChatMessageEntry(
                System.nanoTime(), false, AiChatMsgKind.TEXT, content, null, Collections.emptyList(), Collections.emptyList(), false
        );
        bridge.addMessage(entry, autoScroll);
        persistChatHistoryIfEnabled();
        return entry;
    }

    private AiChatMessageEntry addMineText(String content, Bitmap bitmap, boolean autoScroll) {
        AiChatMessageEntry entry = new AiChatMessageEntry(
                System.nanoTime(), true, AiChatMsgKind.TEXT, content, bitmap, Collections.emptyList(), Collections.emptyList(), true
        );
        bridge.addMessage(entry, autoScroll);
        persistChatHistoryIfEnabled();
        return entry;
    }

    private void updateAiText(AiChatMessageEntry entry, String content, boolean autoScroll) {
        bridge.updateMessageContent(entry, content, autoScroll);
        persistChatHistoryIfEnabled();
    }

    private boolean ensureTextReady() {
        aiConfig = AiConfig.load(this);
        aiClient.setConfig(aiConfig);
        if (aiConfig.isEnabledAndReady()) return true;
        Toast.makeText(this, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。", Toast.LENGTH_LONG).show();
        return false;
    }

    private boolean ensureScreenshotReady() {
        aiConfig = AiConfig.load(this);
        aiClient.setConfig(aiConfig);
        if (aiConfig.enabled && aiConfig.hasAnyScreenshotSupport()) return true;
        Toast.makeText(this, "截图记账至少需要启用 AI，并配置 Base URL、API Key、文本模型。", Toast.LENGTH_LONG).show();
        return false;
    }

    private List<AssetAccount> loadAccountingAssets() {
        List<AssetAccount> rawAssets = AppDatabase.getDatabase(this).assetAccountDao().getAllAssetsSync();
        List<AssetAccount> assets = new ArrayList<>();
        if (rawAssets != null) {
            for (AssetAccount asset : rawAssets) {
                if (asset != null && (asset.type == 0 || asset.type == 1 || asset.type == 2)) {
                    assets.add(asset);
                }
            }
        }
        return assets;
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateClearHistoryButtonVisibility();
        // 避免 onResume 主线程同步触发 Keystore 解密影响进场/返回帧率
        final Context appCtx = getApplicationContext();
        AppExecutors.runOnIo(() -> {
            AiConfig loaded = AiConfig.load(appCtx);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                aiConfig = loaded;
                if (aiClient != null) {
                    aiClient.setConfig(loaded);
                }
            });
        });
    }

    private void updateClearHistoryButtonVisibility() {
        bridge.setShowClearHistory(AiChatHistoryManager.isSaveHistoryEnabled(this));
    }

    private void initInitialMessagesAsync() {
        // 先放一条轻量的欢迎语，保证首帧零磁盘 I/O 与零重排版
        isRestoringHistory = true;
        try {
            bridge.addMessage(new AiChatMessageEntry(
                    System.nanoTime(), false, AiChatMsgKind.TEXT, WELCOME_MESSAGE, null, Collections.emptyList(), Collections.emptyList(), false
            ), false);
        } finally {
            isRestoringHistory = false;
        }

        final Context appCtx = getApplicationContext();
        final boolean showPresets = AiConfig.isShowPresetQuestionsEnabled(appCtx);
        AppExecutors.runOnIo(() -> {
            List<AiChatHistoryManager.HistoryItem> saved = AiChatHistoryManager.loadMessages(appCtx);
            List<AiChatMessageEntry> restored = new ArrayList<>();
            List<String[]> restoredQa = new ArrayList<>();
            if (!saved.isEmpty()) {
                String lastUserQ = null;
                long baseId = System.nanoTime();
                for (int i = 0; i < saved.size(); i++) {
                    AiChatHistoryManager.HistoryItem item = saved.get(i);
                    if (item.isMine) {
                        restored.add(new AiChatMessageEntry(
                                baseId + i, true, AiChatMsgKind.TEXT, item.content, null, Collections.emptyList(), Collections.emptyList(), true
                        ));
                        lastUserQ = item.content;
                    } else {
                        restored.add(new AiChatMessageEntry(
                                baseId + i, false, AiChatMsgKind.TEXT, item.content, null, Collections.emptyList(), Collections.emptyList(), false
                        ));
                        if (lastUserQ != null) {
                            restoredQa.add(new String[]{lastUserQ, item.content});
                            while (restoredQa.size() > 4) {
                                restoredQa.remove(0);
                            }
                            lastUserQ = null;
                        }
                    }
                }
            }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                isRestoringHistory = true;
                try {
                    if (!restored.isEmpty()) {
                        recentQaHistory.clear();
                        recentQaHistory.addAll(restoredQa);
                        bridge.addMessagesBatch(restored, true);
                    } else if (showPresets && bridge.getMessages().size() <= 1) {
                        bridge.addMessage(new AiChatMessageEntry(
                                System.nanoTime(), false, AiChatMsgKind.PRESETS, "", null, PRESET_QUESTIONS, Collections.emptyList(), false
                        ), false);
                    }
                } finally {
                    isRestoringHistory = false;
                }
            });
        });
    }

    private void persistChatHistoryIfEnabled() {
        if (isRestoringHistory || !AiChatHistoryManager.isSaveHistoryEnabled(this)) return;
        List<AiChatHistoryManager.HistoryItem> toSave = new ArrayList<>();
        List<AiChatMessageEntry> list = bridge.getMessages();
        for (int i = 0; i < list.size(); i++) {
            AiChatMessageEntry m = list.get(i);
            if (m.getKind() == AiChatMsgKind.PRESETS || m.getKind() == AiChatMsgKind.DRAFTS) continue;
            String text = m.getContent() != null ? m.getContent().trim() : "";
            if (text.isEmpty()) continue;
            if (!m.isMine() && i == 0 && WELCOME_MESSAGE.equals(text)) continue;
            if (!m.isMine() && text.startsWith("正在")) continue;
            toSave.add(new AiChatHistoryManager.HistoryItem(m.isMine(), text));
        }
        AiChatHistoryManager.saveMessagesAsync(this, toSave);
    }

    private void confirmClearChatHistory() {
        MiuixDialogHelper.showConfirmDialog(
                this,
                "删除历史记录",
                "确定要清空所有已保存的 AI 对话记录吗？",
                "删除",
                "取消",
                true,
                () -> {
                    AiChatHistoryManager.clearHistory(this);
                    recentQaHistory.clear();
                    bridge.clearAllMessages();
                    isRestoringHistory = true;
                    try {
                        addAiText(WELCOME_MESSAGE, false);
                        if (AiConfig.isShowPresetQuestionsEnabled(this)) {
                            bridge.addMessage(new AiChatMessageEntry(
                                    System.nanoTime(), false, AiChatMsgKind.PRESETS, "", null, PRESET_QUESTIONS, Collections.emptyList(), false
                            ), false);
                        }
                    } finally {
                        isRestoringHistory = false;
                    }
                    Toast.makeText(this, "已删除对话历史记录", Toast.LENGTH_SHORT).show();
                }
        );
    }

    private byte[] readBytes(Uri uri) throws Exception {
        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            if (inputStream == null) throw new IllegalArgumentException("无法读取文件。");
            byte[] buffer = new byte[4096];
            int length;
            while ((length = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, length);
            }
            return outputStream.toByteArray();
        }
    }

    private Bitmap scaleBitmap(Bitmap bitmap, int maxSize) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        float scale = Math.min((float) maxSize / width, (float) maxSize / height);
        if (scale >= 1f) return bitmap;
        return Bitmap.createScaledBitmap(bitmap, Math.round(width * scale), Math.round(height * scale), true);
    }

    private int resolvePreferredAssetId(List<AssetAccount> assets, int currentAssetId) {
        if (currentAssetId > 0) {
            for (AssetAccount asset : assets) {
                if (asset.id == currentAssetId) return currentAssetId;
            }
        }
        int defaultAssetId = new AssistantConfig(this).getDefaultAssetId();
        if (defaultAssetId > 0) {
            for (AssetAccount asset : assets) {
                if (asset.id == defaultAssetId) return defaultAssetId;
            }
        }
        return 0;
    }

    private String getCurrencySymbol() {
        boolean currencyEnabled = getSharedPreferences("app_prefs", MODE_PRIVATE).getBoolean("enable_currency", false);
        return currencyEnabled
                ? getSharedPreferences("app_prefs", MODE_PRIVATE).getString("default_currency_symbol", "¥")
                : "¥";
    }
}
