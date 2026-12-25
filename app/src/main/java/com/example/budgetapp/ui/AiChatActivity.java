package com.example.budgetapp.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.example.budgetapp.R;
import com.example.budgetapp.ai.AiAccountingClient;
import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.ai.OcrExtractResult;
import com.example.budgetapp.ai.ScreenshotOcrHelper;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.ScreenshotAutoSaveManager;
import com.example.budgetapp.viewmodel.FinanceViewModel;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AiChatActivity extends AppCompatActivity {
    private static final int TYPE_AI_TEXT = 0;
    private static final int TYPE_MINE = 1;
    private static final int TYPE_AI_DRAFTS = 2;
    private static final int TYPE_AI_PRESETS = 3;

    private static final List<String> PRESET_QUESTIONS = java.util.Arrays.asList(
            "按当前节奏月底会超支吗？",
            "本月哪些消费最容易省下来？",
            "对比上月消费变化及原因",
            "帮我找出最近的异常大额支出",
            "我的消费习惯有哪些特点？",
            "结合负债和目标给个理财建议"
    );

    private static final String WELCOME_MESSAGE = "可以直接记账（输入、语音或发支付截图），也可以直接向我查账、问预算和资产情况。";

    private RecyclerView rvChat;
    private EditText etInput;
    private ImageButton btnVoice;
    private ImageButton btnImage;
    private ImageButton btnSend;
    private ImageButton btnClearHistory;
    private LinearLayout layoutTopNav;
    private LinearLayout layoutBottomInput;
    private boolean isRestoringHistory = false;
    
    // 语音录制遮罩层
    private FrameLayout voiceRecordingOverlay;
    private TextView tvRecordingHint;
    private TextView tvCancelHint;

    // --- 内部录音专用的变量 ---
    private android.media.MediaRecorder mediaRecorder;
    private java.io.File currentAudioFile;
    private long recordStartTime;

    private final List<ChatMessage> chatMessages = new ArrayList<>();
    private final List<String[]> recentQaHistory = new ArrayList<>();
    private ChatAdapter chatAdapter;
    private FinanceViewModel financeViewModel;
    private AiAccountingClient aiClient;
    private AiConfig aiConfig;
    private ScreenshotOcrHelper ocrHelper;
    private ScreenshotAutoSaveManager screenshotAutoSaveManager;
    private String currentScreenshotPath;
    // 刷新按钮状态：true 表示正在识别中，按钮应被禁用
    private volatile boolean isRefreshing = false;

    private ActivityResultLauncher<Intent> imagePickerLauncher;
    private ActivityResultLauncher<Intent> speechRecognizerLauncher;
    private ActivityResultLauncher<Intent> audioRecorderLauncher;
    private com.example.budgetapp.miuix.CardTransformController cardTransformController;
    private boolean isCardDismissing = false;

    public static void startFromBounds(Context context, com.example.budgetapp.miuix.CardSourceBounds bounds) {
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
            com.example.budgetapp.miuix.CardSourceBounds.disableActivityTransition((android.app.Activity) cur, true);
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
        super.onCreate(savedInstanceState);
        setupStatusBarImmersion();
        setContentView(R.layout.activity_ai_chat);

        aiClient = new AiAccountingClient();
        aiConfig = AiConfig.load(this);
        aiClient.setConfig(aiConfig);
        ocrHelper = new ScreenshotOcrHelper();
        screenshotAutoSaveManager = new ScreenshotAutoSaveManager(this);
        if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
            com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
        }

        layoutTopNav = findViewById(R.id.layout_top_nav);
        layoutBottomInput = findViewById(R.id.layout_bottom_input);
        rvChat = findViewById(R.id.rv_chat);
        etInput = findViewById(R.id.et_chat_input);
        btnVoice = findViewById(R.id.btn_voice_input);
        btnImage = findViewById(R.id.btn_image_input);
        btnSend = findViewById(R.id.btn_send);

        btnClearHistory = findViewById(R.id.btn_clear_history);
        if (btnClearHistory != null) {
            btnClearHistory.setOnClickListener(v -> confirmClearChatHistory());
        }
        findViewById(R.id.btn_ai_settings).setOnClickListener(v ->
                startActivity(new Intent(this, AiSettingActivity.class)));
        
        voiceRecordingOverlay = findViewById(R.id.voice_recording_overlay);
        tvRecordingHint = findViewById(R.id.tv_recording_hint);
        tvCancelHint = findViewById(R.id.tv_cancel_hint);

        setupWindowInsets();
        setupInputElevationEffect();
        setupLaunchers();
        com.example.budgetapp.miuix.MiuixViewStyler.applyToAiChatActivity(this);
        updateClearHistoryButtonVisibility();

        financeViewModel = new ViewModelProvider(this).get(FinanceViewModel.class);
        chatAdapter = new ChatAdapter();
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(false);
        rvChat.setLayoutManager(layoutManager);
        rvChat.setAdapter(chatAdapter);

        initInitialMessages();

        btnSend.setOnClickListener(v -> {
            String text = etInput.getText().toString().trim();
            if (text.isEmpty()) {
                return;
            }
            removePresetQuestionsIfPresent();
            addMessage(ChatMessage.mine(text, null));
            etInput.setText("");
            processTextAccounting(text);
        });

        btnImage.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            imagePickerLauncher.launch(intent);
        });

        btnVoice.setOnTouchListener(new View.OnTouchListener() {
            private float startY;

            @Override
            public boolean onTouch(View v, android.view.MotionEvent event) {
                switch (event.getAction()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        com.example.budgetapp.util.HapticUtils.tap(v);
                        startY = event.getY();
                        // 显示遮罩层
                        voiceRecordingOverlay.setVisibility(View.VISIBLE);
                        tvRecordingHint.setVisibility(View.VISIBLE);
                        tvCancelHint.setVisibility(View.GONE);
                        startInternalRecording(); // 开始应用内录音
                        return true;

                    case android.view.MotionEvent.ACTION_MOVE:
                        // 如果手指向上滑动超过 200 像素，显示取消提示
                        if (startY - event.getY() > 200) {
                            tvRecordingHint.setVisibility(View.GONE);
                            tvCancelHint.setVisibility(View.VISIBLE);
                        } else {
                            tvRecordingHint.setVisibility(View.VISIBLE);
                            tvCancelHint.setVisibility(View.GONE);
                        }
                        return true;

                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        // 隐藏遮罩层
                        voiceRecordingOverlay.setVisibility(View.GONE);
                        // 判断是否是上滑取消，或者异常中断
                        boolean isCancel = event.getAction() == android.view.MotionEvent.ACTION_CANCEL || (startY - event.getY() > 200);
                        if (isCancel && event.getAction() == android.view.MotionEvent.ACTION_UP) {
                            Toast.makeText(AiChatActivity.this, "已取消发送", Toast.LENGTH_SHORT).show();
                        }
                        stopInternalRecording(isCancel); // 停止录音
                        return true;
                }
                return false;
            }
        });
        handleIncomingIntent(getIntent());
        com.example.budgetapp.miuix.MiuixCardViewTransformHelper.wrapActivityContent(
                this,
                controller -> cardTransformController = controller,
                () -> {
                    isCardDismissing = true;
                    AiChatActivity.super.finish();
                    com.example.budgetapp.miuix.CardSourceBounds.disableActivityTransition(AiChatActivity.this, false);
                }
        );
    }

    private void startInternalRecording() {
        if (!ensureTextReady()) return;
        
        // 【修改】：如果没有配置音频大模型，直接使用系统语音识别
        if (!aiConfig.isAudioReady()) {
            voiceRecordingOverlay.setVisibility(View.GONE);
            startSystemSpeechRecognition();
            return;
        }
        
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(this, new String[]{android.Manifest.permission.RECORD_AUDIO}, 101);
            return;
        }

        try {
            // 在应用的缓存目录创建一个临时音频文件 (无需存储权限)
            // 使用 M4A 格式 (AAC 编码)，API 支持且质量好
            currentAudioFile = new java.io.File(getCacheDir(), "voice_record.m4a");
            mediaRecorder = new android.media.MediaRecorder();
            mediaRecorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setAudioEncodingBitRate(128000); // 128 kbps
            mediaRecorder.setAudioSamplingRate(44100); // 44.1 kHz
            mediaRecorder.setOutputFile(currentAudioFile.getAbsolutePath());
            mediaRecorder.prepare();
            mediaRecorder.start();
            recordStartTime = System.currentTimeMillis();
            android.util.Log.d("AiChatActivity", "Recording started, file: " + currentAudioFile.getAbsolutePath());
        } catch (Exception e) {
            android.util.Log.e("AiChatActivity", "Failed to start recording", e);
            Toast.makeText(this, "麦克风被占用或无法录音", Toast.LENGTH_SHORT).show();
            stopInternalRecording(true);
        }
    }

    private void stopInternalRecording(boolean isCancel) {
        if (mediaRecorder != null) {
            try {
                mediaRecorder.stop();
            } catch (RuntimeException e) {
                // 如果用户长按时间极短（如零点几秒），stop() 会抛出异常，这里捕获并当做取消处理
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
                    // 开始调用 AI 大模型进行转写
                    transcribeInternalAudio(currentAudioFile);
                }
            } else if (currentAudioFile != null && currentAudioFile.exists()) {
                currentAudioFile.delete(); // 用户取消或太短，直接删除临时文件
            }
        }
    }

    private void startSystemSpeechRecognition() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出记账内容");
        speechRecognizerLauncher.launch(intent);
    }

    private void transcribeInternalAudio(java.io.File file) {
        int statusIndex = addMessage(ChatMessage.aiText("正在转写语音..."));

        new Thread(() -> {
            try {
                // 读取录好的音频文件转化为字节
                java.io.FileInputStream fis = new java.io.FileInputStream(file);
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[1024];
                int len;
                while ((len = fis.read(b)) != -1) {
                    bos.write(b, 0, len);
                }
                byte[] audioBytes = bos.toByteArray();
                fis.close();

                // 添加日志：打印音频文件大小
                android.util.Log.d("AiChatActivity", "Audio file size: " + audioBytes.length + " bytes");

                file.delete(); // 内存读取完毕，清理磁盘临时文件

                // 提交给 AI 接口，使用 audio/m4a (M4A 格式，AAC 编码)
                String transcript = aiClient.transcribeAudio(audioBytes, "voice-input.m4a", "audio/m4a");
                runOnUiThread(() -> {
                    updateMessage(statusIndex, "正在为您生成账单...");
                    // 先不显示用户消息，等 AI 解析完成后再显示
                    processTextAccounting(transcript, statusIndex, true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> updateMessage(statusIndex, "语音转写失败：" + e.getMessage()));
            }
        }).start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        // 【删除旧的 mySpeechRecognizer 代码，换成释放 mediaRecorder】
        if (mediaRecorder != null) {
            try {
                // 如果页面意外销毁时还在录音，先停止它
                mediaRecorder.stop();
            } catch (RuntimeException e) {
                // 忽略未处于录制状态的报错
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
                                addMessage(ChatMessage.mine(text, null));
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
        if (intent == null) {
            return;
        }
        
        // 处理语音触发
        if (intent.getBooleanExtra("trigger_voice", false)) {
            // 延迟触发语音输入，等待界面完全加载
            btnVoice.postDelayed(() -> {
                if (!isFinishing()) {
                    btnVoice.performClick();
                }
            }, 300);
            return;
        }

        // 处理澎湃 OS 小爱未触发记账时的截图重定向
        String fallbackPath = intent.getStringExtra(com.example.budgetapp.xiaoai.XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH);
        if (fallbackPath != null && !fallbackPath.trim().isEmpty()) {
            java.io.File file = new java.io.File(fallbackPath);
            if (file.exists()) {
                handleImageUri(Uri.fromFile(file));
                return;
            }
        }
        
        // 处理图片分享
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
        if (!ensureTextReady()) {
            return;
        }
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
        int statusIndex = addMessage(ChatMessage.aiText("正在转写语音..."));
        new Thread(() -> {
            try {
                byte[] audioBytes = readBytes(uri);
                String mimeType = getContentResolver().getType(uri);
                if (mimeType == null || mimeType.isEmpty()) {
                    mimeType = "audio/*";
                }
                String transcript = aiClient.transcribeAudio(audioBytes, "voice-input", mimeType);
                runOnUiThread(() -> {
                    updateMessage(statusIndex, "音频模型已转成文字，正在解析账单...");
                    // 先不显示用户消息，等 AI 解析完成后再显示
                    processTextAccounting(transcript, statusIndex, true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> updateMessage(statusIndex, "语音转写失败：" + e.getMessage()));
            }
        }).start();
    }

    private void handleImageUri(Uri uri) {
        if (!ensureScreenshotReady()) {
            return;
        }
        try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(inputStream);
            if (bitmap == null) {
                Toast.makeText(this, "无法读取图片。", Toast.LENGTH_SHORT).show();
                return;
            }

            Bitmap scaledBitmap = com.example.budgetapp.ai.BackgroundAiScreenshotHelper.prepareVisionScreenshot(bitmap);
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 75, outputStream);

            addMessage(ChatMessage.mine("请识别这张截图里的账单。", scaledBitmap));
            
            // 保存截图到照片备注目录（如果功能已启用）
            currentScreenshotPath = screenshotAutoSaveManager.saveScreenshot(scaledBitmap);
            
            processImageAccounting(scaledBitmap, outputStream.toByteArray(), "image/jpeg");
        } catch (Exception e) {
            Toast.makeText(this, "图片处理失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void removePresetQuestionsIfPresent() {
        for (int i = chatMessages.size() - 1; i >= 0; i--) {
            if (chatMessages.get(i).kind == MessageKind.PRESETS) {
                chatMessages.remove(i);
                chatAdapter.notifyItemRemoved(i);
            }
        }
    }

    private void processTextAccounting(String text) {
        removePresetQuestionsIfPresent();
        if (com.example.budgetapp.ai.LocalLedgerContextBuilder.isQueryIntent(text)) {
            int statusIndex = addMessage(ChatMessage.aiText("正在查询本机账本..."));
            processLedgerQuery(text, statusIndex, false);
            return;
        }
        int statusIndex = addMessage(ChatMessage.aiText("正在解析账单..."));
        processTextAccounting(text, statusIndex, false);
    }

    private void processTextAccounting(String text, int statusIndex, boolean showUserMessage) {
        removePresetQuestionsIfPresent();
        if (com.example.budgetapp.ai.LocalLedgerContextBuilder.isQueryIntent(text)) {
            updateMessage(statusIndex, "正在查询本机账本...");
            processLedgerQuery(text, statusIndex, showUserMessage);
            return;
        }
        if (!ensureTextReady()) {
            updateMessage(statusIndex, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。");
            return;
        }
        isRefreshing = true;
        notifyRefreshStateChanged();
        new Thread(() -> {
            try {
                List<TransactionDraft> drafts = aiClient.parseText(this, text);
                List<AssetAccount> assets = loadAccountingAssets();
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    removeMessage(statusIndex);
                    // 如果需要显示用户消息，先显示用户消息
                    if (showUserMessage) {
                        addMessage(ChatMessage.mine(text, null));
                    }
                    addDraftCardsReply(drafts, assets, "我先帮你整理成卡片了。确认没问题就直接保存，要改也可以在卡片里改。");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    // 如果出错也要显示用户消息
                    if (showUserMessage) {
                        addMessage(ChatMessage.mine(text, null));
                    }
                    updateMessage(statusIndex, "文本记账失败：" + e.getMessage());
                });
            }
        }).start();
    }

    private void processLedgerQuery(String question, int statusIndex, boolean showUserMessage) {
        if (!ensureTextReady()) {
            updateMessage(statusIndex, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。");
            return;
        }
        isRefreshing = true;
        notifyRefreshStateChanged();
        List<String[]> historySnapshot = new ArrayList<>(recentQaHistory);
        new Thread(() -> {
            try {
                String ledgerContext = com.example.budgetapp.ai.LocalLedgerContextBuilder.buildContextForQuestion(this, question);
                String answer = aiClient.answerLedgerQuestion(this, question, ledgerContext, historySnapshot);
                if (answer == null || answer.trim().isEmpty()) {
                    answer = "暂时没有查询到相关结果，请换个问法试试。";
                }
                final String finalAnswer = answer.trim();
                final String historyAnswer = com.example.budgetapp.miuix.AiChatChartParser.stripChartBlocks(finalAnswer);
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    recentQaHistory.add(new String[]{question, historyAnswer});
                    while (recentQaHistory.size() > 4) {
                        recentQaHistory.remove(0);
                    }
                    if (showUserMessage) {
                        removeMessage(statusIndex);
                        addMessage(ChatMessage.mine(question, null));
                        addMessage(ChatMessage.aiText(finalAnswer));
                    } else {
                        updateMessage(statusIndex, finalAnswer);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    if (showUserMessage) {
                        addMessage(ChatMessage.mine(question, null));
                    }
                    updateMessage(statusIndex, "查账失败：" + e.getMessage());
                });
            }
        }).start();
    }

    private void processTextAccountingWithRetry(String text, ChatMessage originalMessage) {
        if (com.example.budgetapp.ai.LocalLedgerContextBuilder.isQueryIntent(text)) {
            int statusIndex = addMessage(ChatMessage.aiText("正在重新查询本机账本..."));
            processLedgerQuery(text, statusIndex, false);
            return;
        }
        isRefreshing = true;
        notifyRefreshStateChanged();

        int statusIndex = addMessage(ChatMessage.aiText("正在重新解析账单..."));

        new Thread(() -> {
            try {
                List<TransactionDraft> drafts = aiClient.parseText(this, text);
                List<AssetAccount> assets = loadAccountingAssets();
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    removeMessage(statusIndex);
                    addDraftCardsReply(drafts, assets, "重新识别完成了，这些是新的账单卡片。确认没问题就直接保存。");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    updateMessage(statusIndex, "文本记账失败：" + e.getMessage());
                });
            }
        }).start();
    }

    private void processImageAccountingWithRetry(Bitmap bitmap, ChatMessage originalMessage) {
        isRefreshing = true;
        notifyRefreshStateChanged();

        int statusIndex = addMessage(ChatMessage.aiText("正在重新识别截图..."));

        new Thread(() -> {
            try {
                // 重新处理图片数据
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                scaleBitmap(bitmap, 1200).compress(Bitmap.CompressFormat.JPEG, 85, outputStream);
                byte[] imageBytes = outputStream.toByteArray();

                // 趁视觉/OCR网络请求耗时期间并行预热本地向量模型，确保返回后即可零延迟推理
                if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
                    com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
                }

                // ================= 优先级 1：优先尝试视觉模型 =================
                if (aiConfig.isVisionReady()) {
                    runOnUiThread(() -> updateMessage(statusIndex, "正在用视觉模型重新识别..."));
                    try {
                        List<TransactionDraft> drafts = aiClient.parseVisionImage(this, "请提取截图里的记账信息。", imageBytes, "image/jpeg");
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            removeMessage(statusIndex);
                            addDraftCardsReply(drafts, assets, "重新识别完成了，这些是新的账单卡片。确认没问题就直接保存。");
                        });
                        return;
                    } catch (Exception visionError) {
                        runOnUiThread(() -> updateMessage(statusIndex, "视觉模型重新识别失败，尝试用 OCR + 文本模型兜底..."));
                    }
                }

                // ================= 优先级 2：降级尝试 OCR + 文本模型 =================
                if (aiConfig.isTextReady()) {
                    OcrExtractResult ocrResult = ocrHelper.extract(bitmap);
                    if (ocrResult.hasText()) {
                        runOnUiThread(() -> updateMessage(statusIndex, "OCR 已提取文字，正在重新生成账单..."));
                        List<TransactionDraft> drafts = aiClient.parseText(this, ocrResult.buildPrompt());
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            removeMessage(statusIndex);
                            addDraftCardsReply(drafts, assets, "重新识别完成了，这些是新的账单卡片。确认没问题就直接保存。");
                        });
                    } else {
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            updateMessage(statusIndex, "重新识别失败：未能提取到文字。");
                        });
                    }
                } else {
                    runOnUiThread(() -> {
                        isRefreshing = false;
                        notifyRefreshStateChanged();
                        updateMessage(statusIndex, "无法重新识别，视觉模型和文本模型均不可用。");
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    updateMessage(statusIndex, "重新识别失败：" + e.getMessage());
                });
            }
        }).start();
    }
    private void notifyRefreshStateChanged() {
        if (chatAdapter != null) {
            chatAdapter.notifyDataSetChanged();
        }
    }

    /**
     * 截图记账分类策略：先通过本地向量模型判断分类，
     * 仅当向量模型未开启、未就绪或置信度低于阈值（predict 返回 null）时，保留 AI 的分类判断。
     * 必须在后台线程调用。
     */
    private void applyVectorCategoryFirst(List<TransactionDraft> drafts) {
        if (drafts == null || drafts.isEmpty()) return;
        if (!com.example.budgetapp.vector.VectorConfig.isEnabled(this)) return;

        boolean subEnabled = CategoryManager.isSubCategoryEnabled(this);
        List<String> expenseCats = CategoryManager.getExpenseCategories(this);
        List<String> incomeCats = CategoryManager.getIncomeCategories(this);

        for (TransactionDraft draft : drafts) {
            if (draft == null || draft.isTransfer || (draft.type != 0 && draft.type != 1)) {
                continue;
            }
            String queryText = draft.note != null ? draft.note.trim() : "";
            if (queryText.isEmpty()) {
                continue;
            }
            try {
                com.example.budgetapp.vector.CategoryPredictor.Prediction pred =
                        com.example.budgetapp.vector.CategoryPredictor.predict(this, queryText, draft.type);
                if (pred == null || pred.source != 0 || pred.category == null || pred.category.isEmpty()) {
                    // 置信度低或未命中：回退使用 AI 给出的分类
                    android.util.Log.d("AiChatActivity",
                            "Screenshot vector low-confidence/miss for [" + queryText + "], fallback to AI: "
                                    + draft.category + "/" + draft.subCategory);
                    continue;
                }

                List<String> validParents = (draft.type == 1) ? incomeCats : expenseCats;
                if (validParents == null || !validParents.contains(pred.category)) {
                    continue;
                }

                String aiCat = draft.category;
                String aiSub = draft.subCategory;
                // 区分 Tier 1（用户本机账单/强纠正）与 Tier 2（内置通用预训练种子）：
                // Tier 1 永远优先于 AI；Tier 2 仅在 AI 未给出具体有效分类，或预训练库高置信命中（rawSim >= 0.78）时才覆盖，
                // 避免小参数向量模型用弱匹配覆盖大模型的常识判断。
                boolean aiHasConcreteCategory = aiCat != null && !aiCat.isEmpty()
                        && validParents.contains(aiCat)
                        && !"杂项".equals(aiCat) && !"其他".equals(aiCat) && !"待分类".equals(aiCat);
                if (pred.fromSeedFallback && aiHasConcreteCategory && pred.rawSim < 0.78f) {
                    // 若一级分类与 AI 一致且 AI 未细分二级，安全采用本地分类头给出的有效二级分类
                    if (subEnabled && pred.category.equals(aiCat)
                            && (aiSub == null || aiSub.isEmpty())
                            && pred.subCategory != null && !pred.subCategory.isEmpty()) {
                        List<String> validSubs = CategoryManager.getSubCategories(this, aiCat);
                        if (validSubs != null && validSubs.contains(pred.subCategory)) {
                            draft.subCategory = pred.subCategory;
                            android.util.Log.i("AiChatActivity",
                                    "Seed fallback filled subCategory for [" + queryText + "]: " + aiCat + "/" + pred.subCategory);
                            continue;
                        }
                    }
                    android.util.Log.d("AiChatActivity",
                            "Seed fallback [" + pred + "] yielded to AI [" + aiCat + "/" + aiSub + "] for [" + queryText + "]");
                    continue;
                }

                draft.category = pred.category;

                if (subEnabled) {
                    List<String> validSubs = CategoryManager.getSubCategories(this, pred.category);
                    if (pred.subCategory != null && !pred.subCategory.isEmpty()
                            && validSubs != null && validSubs.contains(pred.subCategory)) {
                        // 向量模型对二级分类也有高置信度命中
                        draft.subCategory = pred.subCategory;
                    } else if (pred.category.equals(aiCat)
                            && aiSub != null && !aiSub.isEmpty()
                            && validSubs != null && validSubs.contains(aiSub)) {
                        // 一级分类与 AI 一致且向量二级未达阈值时，保留 AI 细分的有效二级分类
                        draft.subCategory = aiSub;
                    } else {
                        draft.subCategory = "";
                    }
                } else {
                    draft.subCategory = "";
                }

                android.util.Log.i("AiChatActivity",
                        "Screenshot vector hit for [" + queryText + "]: " + pred
                                + " (AI was: " + aiCat + "/" + aiSub + ")");
            } catch (Throwable t) {
                android.util.Log.w("AiChatActivity", "Vector classify failed, keep AI category", t);
            }
        }
    }

    private void processImageAccounting(Bitmap bitmap, byte[] imageBytes, String mimeType) {
        int statusIndex = addMessage(ChatMessage.aiText("正在识别截图..."));
        isRefreshing = true;
        notifyRefreshStateChanged();
        new Thread(() -> {
            // 趁视觉/OCR网络请求耗时期间并行预热本地向量模型，确保返回后即可零延迟推理
            if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
                com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
            }

            // ================= 优先级 1：优先使用视觉模型 =================
            if (aiConfig.isVisionReady()) {
                runOnUiThread(() -> updateMessage(statusIndex, "正在用视觉模型识别截图..."));
                try {
                    List<TransactionDraft> drafts = aiClient.parseVisionImage(this, "请提取截图里的记账信息。", imageBytes, mimeType);
                    applyVectorCategoryFirst(drafts);
                    List<AssetAccount> assets = loadAccountingAssets();
                    runOnUiThread(() -> {
                        isRefreshing = false;
                        notifyRefreshStateChanged();
                        removeMessage(statusIndex);
                        addDraftCardsReply(drafts, assets, "截图我已经整理好了。下面这些卡片可以直接保存，也可以继续修改。");
                    });
                    return;
                } catch (Exception visionError) {
                    // 视觉模型调用失败，尝试降级到 OCR + 文本模型
                    runOnUiThread(() -> updateMessage(statusIndex, "视觉模型识别失败，尝试用 OCR + 文本模型降级识别..."));
                }
            }

            // ================= 优先级 2：降级使用 OCR + 文本模型 =================
            if (aiConfig.isTextReady()) {
                runOnUiThread(() -> updateMessage(statusIndex, "正在用 OCR 提取文字..."));
                try {
                    OcrExtractResult ocrResult = ocrHelper.extract(bitmap);
                    if (ocrResult.hasText()) {
                        runOnUiThread(() -> updateMessage(statusIndex, "OCR 已提取文字，正在用文本模型生成账单..."));
                        List<TransactionDraft> drafts = aiClient.parseText(this, ocrResult.buildPrompt());
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            removeMessage(statusIndex);
                            addDraftCardsReply(drafts, assets, "截图我已经整理好了。下面这些卡片可以直接保存，也可以继续修改。");
                        });
                    } else {
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            updateMessage(statusIndex, "识别失败：OCR 未提取到有效文字，且视觉模型不可用或识别失败。");
                        });
                    }
                } catch (Exception textError) {
                    runOnUiThread(() -> {
                        isRefreshing = false;
                        notifyRefreshStateChanged();
                        updateMessage(statusIndex, "识别失败：" + textError.getMessage());
                    });
                }
            } else {
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    updateMessage(statusIndex, "未配置视觉模型和文本模型，无法识别截图。请先在 AI 设置中配置。");
                });
            }
        }).start();
    }
    private void fallbackToVisionOrFail(int statusIndex, byte[] imageBytes, String mimeType, String fallbackReason) {
    }
    private boolean ensureTextReady() {
        aiConfig = AiConfig.load(this);
        aiClient.setConfig(aiConfig);
        if (aiConfig.isEnabledAndReady()) {
            return true;
        }
        Toast.makeText(this, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。", Toast.LENGTH_LONG).show();
        return false;
    }

    private boolean ensureScreenshotReady() {
        aiConfig = AiConfig.load(this);
        aiClient.setConfig(aiConfig);
        if (aiConfig.enabled && aiConfig.hasAnyScreenshotSupport()) {
            return true;
        }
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

    private void addDraftCardsReply(List<TransactionDraft> drafts, List<AssetAccount> assets, String intro) {
        // 【新增】：检查是否开启了AI静默记账 & AA 账本半静默接管（方案 2）
        boolean isSilentAiRecordingEnabled = AiConfig.isSilentAiRecordingEnabled(this);
        long aaTakeoverLedgerId = com.example.budgetapp.aa.AaQuickRecordHelper.getTakeoverLedgerId(this);
        boolean hasExpenseDraft = false;
        if (drafts != null) {
            for (TransactionDraft d : drafts) {
                if (d != null && !d.isTransfer && d.type == 0) {
                    hasExpenseDraft = true;
                    break;
                }
            }
        }
        boolean aaSemiSilentOverride = aaTakeoverLedgerId > 0L && hasExpenseDraft;

        if (isSilentAiRecordingEnabled && !aaSemiSilentOverride) {
            // 静默记账模式：直接保存所有账单，然后显示已保存的卡片
            List<DraftCardModel> savedModels = new ArrayList<>();
            int savedCount = 0;
            
            for (TransactionDraft draft : drafts) {
                // 为所有 draft 设置相同的 photoPath（如果有截图）
                if (currentScreenshotPath != null && !currentScreenshotPath.isEmpty()) {
                    draft.photoPath = currentScreenshotPath;
                }
                
                // 直接保存
                boolean saved = false;
                if (draft.isTransfer) {
                    // 转账逻辑：有优惠且无手续费走 transferAsset（含还款优惠逻辑），否则走统一双向同步入账（保留手续费/截图/时间）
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
                    // 普通记账（静默记账按规范固定写入默认账本：ledgerId=0 由 ViewModel 兜底写入默认账本）
                    draft.ledgerId = 0L;
                    financeViewModel.addTransactionWithAssetSync(draft.toTransaction());
                    saved = true;
                    savedCount++;
                }
                
                // 创建已保存状态的卡片模型
                if (saved) {
                    DraftCardModel model = new DraftCardModel(draft);
                    model.saved = true;  // 标记为已保存
                    model.editing = false;  // 不处于编辑状态
                    savedModels.add(model);
                }
            }
            
            // 清空缓存的截图路径
            currentScreenshotPath = null;
            
            // 显示保存结果和已保存的卡片
            String message = savedCount > 0 ? 
                String.format("已自动保存 %d 笔账单", savedCount) : 
                "没有可保存的账单";
            if (savedCount == 1 && !savedModels.isEmpty()) {
                TransactionDraft d = savedModels.get(0).draft;
                com.example.budgetapp.util.BookkeepingToastHelper.show(
                        this, "AI对话记账", d.type, d.amount, d.category, d.subCategory, d.note);
            } else if (savedCount > 1) {
                com.example.budgetapp.util.BookkeepingToastHelper.showMessage(
                        this, "AI对话记账：已自动保存 " + savedCount + " 笔账单");
            }
            addMessage(ChatMessage.aiDrafts(message, savedModels, new ArrayList<>(assets)));
            return;
        }
        
        // 原有逻辑：显示卡片让用户确认（预选当前浏览账本，总账本回退默认账本）
        List<com.example.budgetapp.database.LedgerEntity> currentLedgers = financeViewModel.getAllLedgers().getValue();
        long defaultTargetLedgerId = com.example.budgetapp.util.LedgerManager.resolveInAppDefaultTargetLedgerId(this, currentLedgers);
        List<DraftCardModel> models = new ArrayList<>();
        for (TransactionDraft draft : drafts) {
            // 为所有 draft 设置相同的 photoPath（如果有截图）
            if (currentScreenshotPath != null && !currentScreenshotPath.isEmpty()) {
                draft.photoPath = currentScreenshotPath;
            }
            if (draft.ledgerId <= 0L) {
                if (!draft.isTransfer && draft.type == 0 && aaTakeoverLedgerId > 0L) {
                    draft.ledgerId = aaTakeoverLedgerId;
                } else {
                    draft.ledgerId = defaultTargetLedgerId;
                }
            }
            models.add(new DraftCardModel(draft));
        }
        // 清空缓存的截图路径
        currentScreenshotPath = null;
        addMessage(ChatMessage.aiDrafts(intro, models, new ArrayList<>(assets)));
    }

    private void setupStatusBarImmersion() {
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.TRANSPARENT);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(true);
        }
    }

    private void setupWindowInsets() {
        View rootView = findViewById(R.id.ai_chat_root);
        final int padding16px = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 16, getResources().getDisplayMetrics());
        final int padding12px = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12, getResources().getDisplayMetrics());

        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());

            if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this)) {
                com.example.budgetapp.miuix.MiuixViewStyler.updateAiChatTopInset(this, systemBars.top);
            } else if (layoutTopNav != null) {
                layoutTopNav.setPadding(padding16px, systemBars.top + padding16px, padding16px, padding16px);
            }
            if (layoutBottomInput != null) {
                int bottomInset = Math.max(systemBars.bottom, ime.bottom);
                layoutBottomInput.setPadding(padding12px, padding12px, padding12px, bottomInset + padding12px);
            }
            if (ime.bottom > 0 && !chatMessages.isEmpty()) {
                rvChat.post(() -> rvChat.smoothScrollToPosition(chatMessages.size() - 1));
            }
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void setupInputElevationEffect() {
        etInput.setOnFocusChangeListener((v, hasFocus) -> {
            float dp = hasFocus ? 8 : 2;
            layoutBottomInput.setElevation(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics()));
        });
    }

    private int addMessage(ChatMessage message) {
        return addMessage(message, true);
    }

    private int addMessage(ChatMessage message, boolean autoScroll) {
        if (message.isMine) {
            removePresetQuestionsIfPresent();
        }
        chatMessages.add(message);
        int index = chatMessages.size() - 1;
        chatAdapter.notifyItemInserted(index);
        if (autoScroll) {
            rvChat.smoothScrollToPosition(index);
        }
        persistChatHistoryIfEnabled();
        return index;
    }

    private void updateMessage(int index, String newText) {
        if (index >= 0 && index < chatMessages.size()) {
            chatMessages.get(index).content = newText;
            chatAdapter.notifyItemChanged(index);
            rvChat.smoothScrollToPosition(index);
            persistChatHistoryIfEnabled();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        aiConfig = AiConfig.load(this);
        if (aiClient != null) {
            aiClient.setConfig(aiConfig);
        }
        updateClearHistoryButtonVisibility();
    }

    private void updateClearHistoryButtonVisibility() {
        if (btnClearHistory != null) {
            boolean enabled = com.example.budgetapp.ai.AiChatHistoryManager.isSaveHistoryEnabled(this);
            btnClearHistory.setVisibility(enabled ? View.VISIBLE : View.GONE);
        }
    }

    private void initInitialMessages() {
        isRestoringHistory = true;
        try {
            addMessage(ChatMessage.aiText(WELCOME_MESSAGE), false);
            List<com.example.budgetapp.ai.AiChatHistoryManager.HistoryItem> saved =
                    com.example.budgetapp.ai.AiChatHistoryManager.loadMessages(this);
            if (!saved.isEmpty()) {
                String lastUserQ = null;
                for (com.example.budgetapp.ai.AiChatHistoryManager.HistoryItem item : saved) {
                    if (item.isMine) {
                        addMessage(ChatMessage.mine(item.content, null), false);
                        lastUserQ = item.content;
                    } else {
                        addMessage(ChatMessage.aiText(item.content), false);
                        if (lastUserQ != null) {
                            recentQaHistory.add(new String[]{lastUserQ, item.content});
                            while (recentQaHistory.size() > 4) {
                                recentQaHistory.remove(0);
                            }
                            lastUserQ = null;
                        }
                    }
                }
                if (!chatMessages.isEmpty()) {
                    rvChat.scrollToPosition(chatMessages.size() - 1);
                }
            } else {
                if (AiConfig.isShowPresetQuestionsEnabled(this)) {
                    addMessage(ChatMessage.aiPresets(PRESET_QUESTIONS), false);
                }
            }
        } finally {
            isRestoringHistory = false;
        }
    }

    private void persistChatHistoryIfEnabled() {
        if (isRestoringHistory || !com.example.budgetapp.ai.AiChatHistoryManager.isSaveHistoryEnabled(this)) {
            return;
        }
        List<com.example.budgetapp.ai.AiChatHistoryManager.HistoryItem> toSave = new ArrayList<>();
        for (int i = 0; i < chatMessages.size(); i++) {
            ChatMessage m = chatMessages.get(i);
            if (m.kind == MessageKind.PRESETS || m.kind == MessageKind.DRAFTS) continue;
            String text = m.content != null ? m.content.trim() : "";
            if (text.isEmpty()) continue;
            if (!m.isMine && i == 0 && WELCOME_MESSAGE.equals(text)) continue;
            if (!m.isMine && text.startsWith("正在")) continue;
            toSave.add(new com.example.budgetapp.ai.AiChatHistoryManager.HistoryItem(m.isMine, text));
        }
        com.example.budgetapp.ai.AiChatHistoryManager.saveMessagesAsync(this, toSave);
    }

    private void confirmClearChatHistory() {
        Runnable doClear = () -> {
            com.example.budgetapp.ai.AiChatHistoryManager.clearHistory(this);
            recentQaHistory.clear();
            chatMessages.clear();
            chatAdapter.notifyDataSetChanged();
            isRestoringHistory = true;
            try {
                addMessage(ChatMessage.aiText(WELCOME_MESSAGE), false);
                if (AiConfig.isShowPresetQuestionsEnabled(this)) {
                    addMessage(ChatMessage.aiPresets(PRESET_QUESTIONS), false);
                }
            } finally {
                isRestoringHistory = false;
            }
            Toast.makeText(this, "已删除对话历史记录", Toast.LENGTH_SHORT).show();
        };

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this)) {
            com.example.budgetapp.miuix.MiuixDialogHelper.showConfirmDialog(
                    this,
                    "删除历史记录",
                    "确定要清空所有已保存的 AI 对话记录吗？",
                    "删除",
                    "取消",
                    true,
                    doClear
            );
        } else {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("删除历史记录")
                    .setMessage("确定要清空所有已保存的 AI 对话记录吗？")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除", (dialog, which) -> doClear.run())
                    .show();
        }
    }

    private void removeMessage(int index) {
        if (index >= 0 && index < chatMessages.size()) {
            chatMessages.remove(index);
            chatAdapter.notifyItemRemoved(index);
        }
    }

    private byte[] readBytes(Uri uri) throws Exception {
        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            if (inputStream == null) {
                throw new IllegalArgumentException("无法读取文件。");
            }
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
        if (scale >= 1f) {
            return bitmap;
        }
        return Bitmap.createScaledBitmap(bitmap, Math.round(width * scale), Math.round(height * scale), true);
    }

    private String getTypeLabel(int type) {
        if (type == 1) return "收入";
        if (type == 2) return "转账";
        if (type == 3) return "借入";
        if (type == 4) return "借出";
        return "支出";
    }

    private String getAssetName(List<AssetAccount> assets, int assetId) {
        if (assetId == 0) {
            return "不关联资产";
        }
        if (assets != null) {
            for (AssetAccount asset : assets) {
                if (asset.id == assetId) {
                    return asset.name;
                }
            }
        }
        return "不关联资产";
    }

    private List<String> getPrimaryCategories(int type) {
        List<String> source = type == 1
                ? CategoryManager.getIncomeCategories(this)
                : CategoryManager.getExpenseCategories(this);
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

    private int resolvePreferredAssetId(List<AssetAccount> assets, int currentAssetId) {
        if (currentAssetId > 0) {
            for (AssetAccount asset : assets) {
                if (asset.id == currentAssetId) {
                    return currentAssetId;
                }
            }
        }
        int defaultAssetId = new AssistantConfig(this).getDefaultAssetId();
        if (defaultAssetId > 0) {
            for (AssetAccount asset : assets) {
                if (asset.id == defaultAssetId) {
                    return defaultAssetId;
                }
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

    private class ChatAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemViewType(int position) {
            ChatMessage message = chatMessages.get(position);
            if (message.kind == MessageKind.PRESETS) {
                return TYPE_AI_PRESETS;
            }
            if (message.kind == MessageKind.DRAFTS) {
                return TYPE_AI_DRAFTS;
            }
            return message.isMine ? TYPE_MINE : TYPE_AI_TEXT;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            if (viewType == TYPE_AI_PRESETS) {
                LinearLayout cardContainer = new LinearLayout(parent.getContext());
                cardContainer.setOrientation(LinearLayout.VERTICAL);
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
                float d = parent.getResources().getDisplayMetrics().density;
                lp.setMargins((int) (4 * d), (int) (6 * d), (int) (4 * d), (int) (12 * d));
                cardContainer.setLayoutParams(lp);
                return new PresetQuestionsViewHolder(cardContainer);
            }
            if (viewType == TYPE_MINE) {
                View v = inflater.inflate(R.layout.item_chat_message_mine, parent, false);
                com.example.budgetapp.miuix.MiuixViewStyler.styleAiChatBubble(v, true);
                return new TextMessageViewHolder(v);
            }
            if (viewType == TYPE_AI_DRAFTS) {
                View v = inflater.inflate(R.layout.item_chat_message_ai_drafts, parent, false);
                com.example.budgetapp.miuix.MiuixViewStyler.styleAiChatBubble(v, false);
                return new DraftMessageViewHolder(v);
            }
            View v = inflater.inflate(R.layout.item_chat_message_ai, parent, false);
            com.example.budgetapp.miuix.MiuixViewStyler.styleAiChatBubble(v, false);
            return new TextMessageViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ChatMessage message = chatMessages.get(position);
            if (holder instanceof PresetQuestionsViewHolder) {
                ((PresetQuestionsViewHolder) holder).bind(message.presetQuestions);
            } else if (holder instanceof DraftMessageViewHolder) {
                holder.setIsRecyclable(false);
                ((DraftMessageViewHolder) holder).bind(message);
            } else if (holder instanceof TextMessageViewHolder) {
                ((TextMessageViewHolder) holder).bind(message);
            }
        }

        @Override
        public int getItemCount() {
            return chatMessages.size();
        }
    }

    private class PresetQuestionsViewHolder extends RecyclerView.ViewHolder {
        private final LinearLayout cardContainer;

        PresetQuestionsViewHolder(@NonNull LinearLayout container) {
            super(container);
            this.cardContainer = container;
        }

        void bind(List<String> questions) {
            cardContainer.removeAllViews();
            if (questions == null || questions.isEmpty()) return;
            android.content.Context ctx = cardContainer.getContext();
            boolean isMiuix = com.example.budgetapp.util.ThemeConfig.isMiuixMode(ctx);
            float d = ctx.getResources().getDisplayMetrics().density;
            float cardRadiusPx = 18f * d;

            com.example.budgetapp.miuix.MiuixViewStyler.Palette pal = isMiuix
                    ? com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(ctx)
                    : null;
            int textColor = isMiuix
                    ? pal.getOnSurface()
                    : androidx.core.content.ContextCompat.getColor(ctx, R.color.text_primary);
            int subTextColor = isMiuix
                    ? pal.getOnSurfaceSecondary()
                    : androidx.core.content.ContextCompat.getColor(ctx, R.color.text_secondary);
            int primaryColor = isMiuix
                    ? pal.getPrimary()
                    : androidx.core.content.ContextCompat.getColor(ctx, R.color.app_blue);
            int dividerColor = isMiuix
                    ? androidx.core.graphics.ColorUtils.setAlphaComponent(pal.getOnSurface(), pal.isDark() ? 26 : 16)
                    : androidx.core.content.ContextCompat.getColor(ctx, R.color.divider);
            int rippleColor = isMiuix
                    ? androidx.core.graphics.ColorUtils.setAlphaComponent(pal.getOnSurface(), pal.isDark() ? 32 : 18)
                    : androidx.core.graphics.ColorUtils.setAlphaComponent(textColor, 18);

            // 统一 Miuix 分组圆角卡片底（自定义壁纸下自动启用磨砂毛玻璃）
            if (isMiuix && pal.isCustomBgActive()) {
                cardContainer.setBackground(com.example.budgetapp.miuix.MiuixWallpaperGlass.INSTANCE.createUniformGlassDrawable(
                        cardContainer,
                        pal,
                        18f,
                        true,
                        pal.isDark() ? 132 : 162
                ));
            } else {
                android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable();
                cardBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                cardBg.setCornerRadius(cardRadiusPx);
                cardBg.setColor(isMiuix
                        ? pal.getCardSurface()
                        : androidx.core.content.ContextCompat.getColor(ctx, R.color.white));
                cardContainer.setBackground(cardBg);
            }
            cardContainer.setClipToOutline(true);
            cardContainer.setPadding(0, Math.round(12f * d), 0, Math.round(4f * d));

            // 卡片顶部小标题行：「你可以这样问我」 + 「点击即问」
            LinearLayout headerRow = new LinearLayout(ctx);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
            headerRow.setPadding(Math.round(16f * d), 0, Math.round(16f * d), Math.round(8f * d));

            TextView tvHeader = new TextView(ctx);
            tvHeader.setText("你可以这样问我");
            tvHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tvHeader.setTextColor(subTextColor);
            tvHeader.setTypeface(null, android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams headerTitleLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            headerRow.addView(tvHeader, headerTitleLp);

            TextView tvHint = new TextView(ctx);
            tvHint.setText("点击即问");
            tvHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            tvHint.setTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(primaryColor, 210));
            headerRow.addView(tvHint);

            cardContainer.addView(headerRow);

            // 分组列表项（每行整宽可点击 + 细分割线 + 右侧轻箭头）
            int rowPadH = Math.round(16f * d);
            int rowPadV = Math.round(12.5f * d);
            int dotSize = Math.round(6f * d);

            for (int i = 0; i < questions.size(); i++) {
                final String q = questions.get(i);

                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(rowPadH, rowPadV, rowPadH, rowPadV);
                row.setClickable(true);
                row.setFocusable(true);

                android.graphics.drawable.ColorDrawable mask = new android.graphics.drawable.ColorDrawable(Color.WHITE);
                row.setBackground(new android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(rippleColor), null, mask));

                // 左侧主题蓝小圆点指示
                View dot = new View(ctx);
                android.graphics.drawable.GradientDrawable dotBg = new android.graphics.drawable.GradientDrawable();
                dotBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                dotBg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(primaryColor, 185));
                dot.setBackground(dotBg);
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);
                dotLp.setMarginEnd(Math.round(11f * d));
                row.addView(dot, dotLp);

                // 问题正文
                TextView tvQuestion = new TextView(ctx);
                tvQuestion.setText(q);
                tvQuestion.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                tvQuestion.setTextColor(textColor);
                tvQuestion.setMaxLines(1);
                tvQuestion.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                row.addView(tvQuestion, qLp);

                // 右侧轻箭头
                TextView tvArrow = new TextView(ctx);
                tvArrow.setText("›");
                tvArrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
                tvArrow.setTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(subTextColor, 145));
                LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                arrowLp.setMarginStart(Math.round(8f * d));
                row.addView(tvArrow, arrowLp);

                row.setOnClickListener(v -> {
                    com.example.budgetapp.util.HapticUtils.tap(v);
                    removePresetQuestionsIfPresent();
                    addMessage(ChatMessage.mine(q, null));
                    int statusIndex = addMessage(ChatMessage.aiText("正在查询本机账本..."));
                    processLedgerQuery(q, statusIndex, false);
                });

                cardContainer.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                if (i < questions.size() - 1) {
                    View divider = new View(ctx);
                    divider.setBackgroundColor(dividerColor);
                    LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(0.6f * d)));
                    divLp.setMarginStart(Math.round(33f * d));
                    divLp.setMarginEnd(rowPadH);
                    cardContainer.addView(divider, divLp);
                }
            }
        }
    }

    private static class TextMessageViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvContent;
        private final ImageView ivImage;
        private final ImageButton btnRefresh;
        private final ViewGroup layoutChartContainer;

        TextMessageViewHolder(@NonNull View itemView) {
            super(itemView);
            tvContent = itemView.findViewById(R.id.tv_chat_text);
            ivImage = itemView.findViewById(R.id.iv_chat_image);
            btnRefresh = itemView.findViewById(R.id.btn_refresh);
            layoutChartContainer = itemView.findViewById(R.id.layout_ai_chart_container);
        }

        void bind(ChatMessage message) {
            if (message.isMine) {
                tvContent.setVisibility(View.VISIBLE);
                tvContent.setText(message.content);
                com.example.budgetapp.miuix.AiChatChartHost.bindCharts(layoutChartContainer, null);
            } else {
                com.example.budgetapp.miuix.ParsedAiMessage parsed =
                        com.example.budgetapp.miuix.AiChatChartParser.parse(message.content);
                if (parsed.getDisplayText().isEmpty() && !parsed.getCharts().isEmpty()) {
                    tvContent.setVisibility(View.GONE);
                } else {
                    tvContent.setVisibility(View.VISIBLE);
                    tvContent.setText(com.example.budgetapp.util.MarkdownTextRenderer.render(
                            tvContent.getContext(), parsed.getDisplayText()));
                }
                com.example.budgetapp.miuix.AiChatChartHost.bindCharts(layoutChartContainer, parsed.getCharts());
            }
            if (message.image != null) {
                ivImage.setVisibility(View.VISIBLE);
                ivImage.setImageBitmap(message.image);
                ivImage.setOnClickListener(v -> {
                    ImageViewerActivity.setPendingBitmap(message.image);
                    v.getContext().startActivity(
                            new android.content.Intent(v.getContext(), ImageViewerActivity.class));
                });
            } else {
                ivImage.setVisibility(View.GONE);
                ivImage.setOnClickListener(null);
            }

            // 刷新按钮：仅用户消息时显示
            if (btnRefresh != null) {
                if (message.isMine) {
                    btnRefresh.setVisibility(View.VISIBLE);
                    AiChatActivity activity = (AiChatActivity) itemView.getContext();
                    // 识别过程中禁用按钮
                    btnRefresh.setEnabled(!activity.isRefreshing);
                    btnRefresh.setAlpha(activity.isRefreshing ? 0.3f : 1.0f);
                    btnRefresh.setOnClickListener(v -> {
                        if (!v.isEnabled()) return;
                        v.setEnabled(false);
                        v.setAlpha(0.3f);
                        AiChatActivity act = (AiChatActivity) v.getContext();
                        int position = getBindingAdapterPosition();
                        if (position != RecyclerView.NO_POSITION) {
                            ChatMessage msg = act.chatMessages.get(position);
                            if (msg.image != null) {
                                act.processImageAccountingWithRetry(msg.image, msg);
                            } else if (msg.content != null && !msg.content.trim().isEmpty()
                                    && !msg.content.contains("正在")
                                    && !msg.content.equals("请识别这张截图里的账单。")) {
                                act.processTextAccountingWithRetry(msg.content, msg);
                            }
                        }
                    });
                } else {
                    btnRefresh.setVisibility(View.GONE);
                    btnRefresh.setOnClickListener(null);
                }
            }
        }
    }

    private class DraftMessageViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvContent;
        private final LinearLayout layoutDraftCards;

        DraftMessageViewHolder(@NonNull View itemView) {
            super(itemView);
            tvContent = itemView.findViewById(R.id.tv_chat_text);
            layoutDraftCards = itemView.findViewById(R.id.layout_draft_cards);
        }

        void bind(ChatMessage message) {
            tvContent.setText(com.example.budgetapp.util.MarkdownTextRenderer.render(
                    tvContent.getContext(), message.content));
            layoutDraftCards.removeAllViews();
            for (int i = 0; i < message.draftCards.size(); i++) {
                View cardView = LayoutInflater.from(AiChatActivity.this)
                        .inflate(R.layout.item_ai_draft_card, layoutDraftCards, false);
                com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(AiChatActivity.this, cardView);
                new DraftCardController(cardView, message.draftCards.get(i), message.assets, i + 1).bind();
                layoutDraftCards.addView(cardView);
            }
        }
    }

    private class DraftCardController {
        private final View root;
        private final DraftCardModel model;
        private final List<AssetAccount> assets;
        private final int index;

        private final TextView tvIndex;
        private final TextView tvStatus;
        private final TextView tvTransactionTime;
        private final ImageButton btnRemove;

        private final LinearLayout layoutSummary;
        private final TextView tvTitle;
        private final TextView tvDetail;

        private final LinearLayout layoutEditor;
        private final RadioGroup rgType;
        private final RecyclerView rvCategory;
        private final EditText etAmount;
        private final Spinner spAsset;
        private final View layoutAiTransfer;
        private final Spinner spTransferFrom;
        private final Spinner spTransferTo;
        private final EditText etTransferFee;
        private final EditText etNote;
        private final CheckBox cbExcludeBudget;

        private final TextView btnEdit;
        private final TextView btnSave;

        private final List<AssetAccount> selectableAssets = new ArrayList<>();
        private CategoryAdapter categoryAdapter;
        private com.example.budgetapp.util.LedgerSpinnerHelper.Binding ledgerBinding;

        private String currentSelectedCategory = "其他";
        private String currentSelectedSubCategory = "";

        DraftCardController(View root, DraftCardModel model, List<AssetAccount> assets, int index) {
            this.root = root;
            this.model = model;
            this.assets = assets == null ? new ArrayList<>() : assets;
            this.index = index;

            tvIndex = root.findViewById(R.id.tv_draft_index);
            tvStatus = root.findViewById(R.id.tv_draft_status);
            tvTransactionTime = root.findViewById(R.id.tv_transaction_time);
            btnRemove = root.findViewById(R.id.btn_remove);

            layoutSummary = root.findViewById(R.id.layout_summary);
            tvTitle = root.findViewById(R.id.tv_draft_title);
            tvDetail = root.findViewById(R.id.tv_draft_detail);

            layoutEditor = root.findViewById(R.id.layout_editor);
            rgType = root.findViewById(R.id.rg_type);
            rvCategory = root.findViewById(R.id.rv_category);
            etAmount = root.findViewById(R.id.et_amount);
            spAsset = root.findViewById(R.id.sp_asset);
            layoutAiTransfer = root.findViewById(R.id.layout_ai_transfer);
            spTransferFrom = root.findViewById(R.id.sp_transfer_from);
            spTransferTo = root.findViewById(R.id.sp_transfer_to);
            etTransferFee = root.findViewById(R.id.et_transfer_fee);
            etNote = root.findViewById(R.id.et_note);
            cbExcludeBudget = root.findViewById(R.id.cb_exclude_budget);

            btnEdit = root.findViewById(R.id.btn_edit);
            btnSave = root.findViewById(R.id.btn_save);
        }

        void bind() {
            tvIndex.setText("账单 " + index);
            setupForm();
            fillForm(model.draft);
            bindSummary();
            updateEditorState();
            updateTransactionTime(model.draft.date);

            btnEdit.setOnClickListener(v -> {
                if (model.saved) return;
                model.editing = !model.editing;
                updateEditorState();
            });

            btnSave.setOnClickListener(v -> saveDraft());

            btnRemove.setOnClickListener(v -> {
                root.setVisibility(View.GONE);
            });
        }

        private void setupForm() {
            // 1. 设置类型单选栏
            if (rgType != null) {
                rgType.setOnCheckedChangeListener((group, checkedId) -> {
                    boolean isTransfer = (checkedId == R.id.rb_transfer);
                    if (rvCategory != null) rvCategory.setVisibility(isTransfer ? View.GONE : View.VISIBLE);
                    if (spAsset != null) spAsset.setVisibility(isTransfer ? View.GONE : View.VISIBLE);
                    if (cbExcludeBudget != null) cbExcludeBudget.setVisibility(isTransfer ? View.GONE : View.VISIBLE);
                    if (layoutAiTransfer != null) layoutAiTransfer.setVisibility(isTransfer ? View.VISIBLE : View.GONE);
                    if (etNote != null) etNote.setHint(isTransfer ? "转账备注（可选）" : "添加备注");
                    if (isTransfer) return;

                    int type = 0; // 默认支出
                    if (checkedId == R.id.rb_income) type = 1;
                    else if (checkedId == R.id.rb_liability) type = 3;
                    else if (checkedId == R.id.rb_lend) type = 4;
                    updateCategoryAdapter(type, currentSelectedCategory, "");
                });
            }

            // 2. 直接复用你原版“记一笔”的 CategoryAdapter
            if (rvCategory != null) {
                // 如果开启了“详细分类”，建议使用 StaggeredGridLayoutManager 或 FlexboxLayoutManager
                // 根据是否开启详细分类，动态选择布局管理器
                boolean isDetailed = com.example.budgetapp.util.CategoryManager.isDetailedCategoryEnabled(AiChatActivity.this);
                if (isDetailed) {
                    // 详细分类：使用 FlexboxLayoutManager 实现横向自适应换行
                    com.google.android.flexbox.FlexboxLayoutManager flexboxLayoutManager = new com.google.android.flexbox.FlexboxLayoutManager(AiChatActivity.this);
                    flexboxLayoutManager.setFlexWrap(com.google.android.flexbox.FlexWrap.WRAP);
                    flexboxLayoutManager.setFlexDirection(com.google.android.flexbox.FlexDirection.ROW);
                    flexboxLayoutManager.setJustifyContent(com.google.android.flexbox.JustifyContent.FLEX_START);
                    rvCategory.setLayoutManager(flexboxLayoutManager);
                } else {
                    // 默认：5列网格布局
                    rvCategory.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(AiChatActivity.this, 5));
                }

                categoryAdapter = new CategoryAdapter(AiChatActivity.this, new ArrayList<>(), currentSelectedCategory, category -> {
                    // 点击一级分类时触发
                    currentSelectedCategory = category;
                    currentSelectedSubCategory = ""; // 清空二级分类
                });

                // 绑定长按事件
                categoryAdapter.setOnCategoryLongClickListener(category -> {
                    currentSelectedCategory = category;
                    categoryAdapter.setSelectedCategory(category);
                    showSubCategoryDialog(category);
                    return true;
                });

                rvCategory.setAdapter(categoryAdapter);
            }

            selectableAssets.clear();
            AssetAccount noAsset = new AssetAccount("不关联资产", 0, 0);
            noAsset.id = 0;
            selectableAssets.add(noAsset);
            selectableAssets.addAll(assets);
            com.example.budgetapp.util.AssetSpinnerAdapter assetAdapter = new com.example.budgetapp.util.AssetSpinnerAdapter(AiChatActivity.this);
            assetAdapter.addAll(selectableAssets);
            spAsset.setAdapter(assetAdapter);
            com.example.budgetapp.util.AssetSpinnerAdapter.limitDropDownHeight(spAsset);

            if (spTransferFrom != null && spTransferTo != null) {
                com.example.budgetapp.util.AssetSpinnerAdapter fromAdapter = new com.example.budgetapp.util.AssetSpinnerAdapter(AiChatActivity.this);
                fromAdapter.addAll(assets);
                spTransferFrom.setAdapter(fromAdapter);
                com.example.budgetapp.util.AssetSpinnerAdapter.limitDropDownHeight(spTransferFrom);

                com.example.budgetapp.util.AssetSpinnerAdapter toAdapter = new com.example.budgetapp.util.AssetSpinnerAdapter(AiChatActivity.this);
                toAdapter.addAll(assets);
                spTransferTo.setAdapter(toAdapter);
                com.example.budgetapp.util.AssetSpinnerAdapter.limitDropDownHeight(spTransferTo);
            }
            if (ledgerBinding == null && !model.draft.isTransfer) {
                ledgerBinding = com.example.budgetapp.util.LedgerSpinnerHelper.attachAboveAnchor(
                        AiChatActivity.this,
                        getApplicationContext(),
                        spAsset,
                        true,
                        model.draft.ledgerId
                );
            }
            etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        }

        private void fillForm(TransactionDraft draft) {
            rgType.setVisibility(View.VISIBLE);
            etAmount.setText(String.format(Locale.getDefault(), "%.2f", draft.amount));
            etNote.setText(draft.note == null ? "" : draft.note);
            cbExcludeBudget.setChecked(draft.excludeFromBudget);

            if (spTransferFrom != null && spTransferTo != null && !assets.isEmpty()) {
                int fIdx = 0;
                for (int i = 0; i < assets.size(); i++) {
                    if (assets.get(i).id == draft.fromAssetId) { fIdx = i; break; }
                }
                int tIdx = assets.size() > 1 ? (fIdx == 0 ? 1 : 0) : 0;
                if (draft.toAssetId > 0) {
                    for (int i = 0; i < assets.size(); i++) {
                        if (assets.get(i).id == draft.toAssetId) { tIdx = i; break; }
                    }
                }
                spTransferFrom.setSelection(fIdx, false);
                spTransferTo.setSelection(tIdx, false);
            }
            if (etTransferFee != null) {
                etTransferFee.setText(draft.transferFee > 0 ? String.format(Locale.getDefault(), "%.2f", draft.transferFee) : "");
            }

            if (draft.isTransfer || draft.type == 2) {
                rgType.check(R.id.rb_transfer);
                rvCategory.setVisibility(View.GONE);
                spAsset.setVisibility(View.GONE);
                cbExcludeBudget.setVisibility(View.GONE);
                if (layoutAiTransfer != null) layoutAiTransfer.setVisibility(View.VISIBLE);
                etNote.setHint("转账备注（可选）");
                if ((draft.note == null || draft.note.isEmpty()) && draft.fromAsset != null && draft.toAsset != null) {
                    etNote.setText(draft.fromAsset + " → " + draft.toAsset);
                }
                return;
            }

            // 普通记账逻辑
            rvCategory.setVisibility(View.VISIBLE);
            spAsset.setVisibility(View.VISIBLE);
            cbExcludeBudget.setVisibility(View.VISIBLE);
            if (layoutAiTransfer != null) layoutAiTransfer.setVisibility(View.GONE);
            etNote.setHint("添加备注");

            if (draft.type == 1) rgType.check(R.id.rb_income);
            else if (draft.type == 3) rgType.check(R.id.rb_liability);
            else if (draft.type == 4) rgType.check(R.id.rb_lend);
            else rgType.check(R.id.rb_expense);

            currentSelectedCategory = draft.category;
            currentSelectedSubCategory = draft.subCategory;
            updateCategoryAdapter(draft.type, draft.category, draft.subCategory);

            int preferredAssetId = resolvePreferredAssetId(assets, draft.assetId);
            int selectedAssetIndex = 0;
            for (int i = 0; i < selectableAssets.size(); i++) {
                if (selectableAssets.get(i).id == preferredAssetId) {
                    selectedAssetIndex = i;
                    break;
                }
            }
            spAsset.setSelection(selectedAssetIndex, false);
        }

        private void updateCategoryAdapter(int type, String selectedCategory, String selectedSubCategory) {
            List<String> categories = getPrimaryCategories(type);
            if (selectedCategory == null || !categories.contains(selectedCategory)) {
                currentSelectedCategory = "其他";
            } else {
                currentSelectedCategory = selectedCategory;
            }
            currentSelectedSubCategory = selectedSubCategory == null ? "" : selectedSubCategory;

            if (categoryAdapter != null) {
                categoryAdapter.updateData(categories);
                categoryAdapter.setSelectedCategory(currentSelectedCategory);
            }
        }

        private void showSubCategoryDialog(String primaryCategory) {
            List<String> savedSubCategories = CategoryManager.getSubCategories(AiChatActivity.this, primaryCategory);
            if (savedSubCategories == null || savedSubCategories.isEmpty()) {
                Toast.makeText(AiChatActivity.this, "【" + primaryCategory + "】无二级分类", Toast.LENGTH_SHORT).show();
                return;
            }

            // 1. 居中悬浮窗
            android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(AiChatActivity.this);
            View view = LayoutInflater.from(AiChatActivity.this).inflate(R.layout.dialog_select_sub_category, null);
            com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(AiChatActivity.this, view);
            builder.setView(view);
            android.app.AlertDialog dialog = builder.create();

            // 2. 悬浮窗透明背景（让 XML 里的圆角完美显示）
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            TextView tvTitle = view.findViewById(R.id.tv_title);
            tvTitle.setText("选择细分");

            com.google.android.material.chip.ChipGroup chipGroup = view.findViewById(R.id.cg_sub_categories);
            chipGroup.removeAllViews();

            // 3. 【核心照搬】：提取 CategoryAdapter.java 里的配色，生成状态颜色列表
            int[][] states = new int[][] {
                    new int[] { android.R.attr.state_checked }, // 选中状态
                    new int[] { -android.R.attr.state_checked } // 未选中状态
            };
            int[] bgColors = new int[] {
                    getColor(R.color.app_blue),           // 选中时的黄色背景
                    getColor(R.color.cat_unselected_bg)     // 未选中时的灰色背景
            };
            int[] textColors = new int[] {
                    getColor(R.color.cat_selected_text),    // 选中时的文字颜色
                    getColor(R.color.cat_unselected_text)   // 未选中时的文字颜色
            };
            android.content.res.ColorStateList bgColorStateList = new android.content.res.ColorStateList(states, bgColors);
            android.content.res.ColorStateList textColorStateList = new android.content.res.ColorStateList(states, textColors);

            // 4. 动态添加并极简美化 Chip
            for (String sub : savedSubCategories) {
                com.google.android.material.chip.Chip chip = new com.google.android.material.chip.Chip(AiChatActivity.this);
                chip.setText(sub);
                chip.setCheckable(true);
                chip.setClickable(true);

                // === 完美照搬 UI 样式 ===
                chip.setChipBackgroundColor(bgColorStateList); // 应用背景色状态
                chip.setTextColor(textColorStateList);         // 应用文字色状态
                chip.setCheckedIconVisible(false);             // 隐藏默认的打勾图标，保持文字居中
                chip.setChipStrokeWidth(0f);                   // 去除自带的边框
                chip.setTextSize(14f);                         // 统一字号

                // 回显之前选中的二级分类
                if (sub.equals(currentSelectedSubCategory)) {
                    chip.setChecked(true);
                }

                chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (isChecked) {
                        currentSelectedSubCategory = sub;
                        // 延迟 150 毫秒关闭，让用户能看清丝滑的颜色切换动画
                        buttonView.postDelayed(dialog::dismiss, 150);
                    }
                });
                chipGroup.addView(chip);
            }

            // 绑定取消按钮
            view.findViewById(R.id.btn_cancel).setOnClickListener(v -> dialog.dismiss());

            dialog.show();
        }

        private void bindSummary() {
            TransactionDraft draft = model.draft;
            
            // 转账类型特殊显示
            if (draft.isTransfer) {
                tvTitle.setText("⇄ 转账 " + draft.currencySymbol + String.format(Locale.getDefault(), "%.2f", draft.amount));
                
                StringBuilder detailBuilder = new StringBuilder();
                detailBuilder.append("转出: ").append(getAssetName(assets, draft.fromAssetId));
                detailBuilder.append("\n转入: ").append(getAssetName(assets, draft.toAssetId));
                if (draft.transferFee > 0) {
                    detailBuilder.append("\n手续费: ").append(draft.currencySymbol).append(String.format(Locale.getDefault(), "%.2f", draft.transferFee));
                }
                if (draft.discount > 0) {
                    detailBuilder.append("\n优惠: ").append(draft.currencySymbol).append(String.format(Locale.getDefault(), "%.2f", draft.discount));
                }
                if (draft.note != null && !draft.note.trim().isEmpty()) {
                    detailBuilder.append("\n备注: ").append(draft.note.trim());
                }
                tvDetail.setText(detailBuilder.toString());
            } else {
                // 普通记账显示
                tvTitle.setText(getTypeLabel(draft.type) + " " + draft.currencySymbol + String.format(Locale.getDefault(), "%.2f", draft.amount));

                String categoryLine = draft.category;
                if (draft.subCategory != null && !draft.subCategory.trim().isEmpty()) {
                    categoryLine += " / " + draft.subCategory.trim();
                }

                StringBuilder detailBuilder = new StringBuilder();
                detailBuilder.append("分类: ").append(categoryLine);
                if ((draft.type == 3 || draft.type == 4) && draft.targetObject != null && !draft.targetObject.trim().isEmpty()) {
                    detailBuilder.append("\n对象: ").append(draft.targetObject.trim());
                }
                detailBuilder.append("\n资产: ").append(getAssetName(assets, draft.assetId));
                if (draft.tags != null && !draft.tags.trim().isEmpty()) {
                    java.util.List<String> tagList = com.example.budgetapp.util.TagManager.parseTags(draft.tags);
                    if (!tagList.isEmpty()) {
                        StringBuilder tagSb = new StringBuilder();
                        for (int i = 0; i < tagList.size(); i++) {
                            if (i > 0) tagSb.append(" ");
                            tagSb.append("#").append(tagList.get(i));
                        }
                        detailBuilder.append("\n标签: ").append(tagSb);
                    }
                }
                if (draft.note != null && !draft.note.trim().isEmpty()) {
                    detailBuilder.append("\n备注: ").append(draft.note.trim());
                }
                detailBuilder.append("\n预算: ").append(draft.excludeFromBudget ? "不计入" : "计入");
                tvDetail.setText(detailBuilder.toString());
            }

            tvStatus.setText(model.saved ? "已入账" : "待确认");
            tvStatus.setTextColor(getColor(model.saved ? R.color.expense_green : R.color.app_blue));
        }

        private void updateTransactionTime(long timestamp) {
            if (timestamp <= 0) {
                timestamp = System.currentTimeMillis();
            }
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            String formattedTime = sdf.format(new Date(timestamp));
            tvTransactionTime.setText(formattedTime);
        }

        private void updateEditorState() {
            // 根据状态控制显示：如果是编辑中且没保存，就展示你的漂亮布局
            boolean showEditor = model.editing && !model.saved;
            layoutEditor.setVisibility(showEditor ? View.VISIBLE : View.GONE);
            layoutSummary.setVisibility(showEditor ? View.GONE : View.VISIBLE);

            btnEdit.setText(model.saved ? "已保存" : (model.editing ? "收起" : "修改"));
            btnEdit.setEnabled(!model.saved);
            btnEdit.setAlpha(model.saved ? 0.5f : 1f);

            btnSave.setVisibility(model.saved ? View.GONE : View.VISIBLE);
            btnRemove.setVisibility(model.saved ? View.GONE : View.VISIBLE);
        }

        private void saveDraft() {
            TransactionDraft updatedDraft = collectDraft();
            if (updatedDraft == null) return;

            model.draft = updatedDraft;
            model.saved = true;
            model.editing = false;

            // 判断是否为转账
            if (updatedDraft.isTransfer) {
                if (updatedDraft.fromAssetId <= 0 || updatedDraft.toAssetId <= 0) {
                    Toast.makeText(AiChatActivity.this, "转账需要指定转出和转入资产。", Toast.LENGTH_SHORT).show();
                    model.saved = false;
                    return;
                }
                if (updatedDraft.fromAssetId == updatedDraft.toAssetId) {
                    Toast.makeText(AiChatActivity.this, "转出和转入账户不能相同。", Toast.LENGTH_SHORT).show();
                    model.saved = false;
                    return;
                }

                // 查找转出和转入资产对象
                AssetAccount fromAccount = null;
                AssetAccount toAccount = null;
                for (AssetAccount asset : assets) {
                    if (asset.id == updatedDraft.fromAssetId) {
                        fromAccount = asset;
                    }
                    if (asset.id == updatedDraft.toAssetId) {
                        toAccount = asset;
                    }
                }

                if (fromAccount == null || toAccount == null) {
                    Toast.makeText(AiChatActivity.this, "找不到对应的资产账户。", Toast.LENGTH_SHORT).show();
                    model.saved = false;
                    return;
                }

                if (updatedDraft.discount > 0 && updatedDraft.transferFee <= 0) {
                    financeViewModel.transferAsset(fromAccount, toAccount, updatedDraft.amount, updatedDraft.discount, updatedDraft.note);
                } else {
                    financeViewModel.addTransactionWithAssetSync(updatedDraft.toTransaction());
                }
                com.example.budgetapp.util.BookkeepingToastHelper.show(
                        AiChatActivity.this, "AI对话记账", 2, updatedDraft.amount,
                        "资产互转", "", updatedDraft.note);
            } else {
                // 普通记账逻辑：若选中 AA 账本则分流至 AA 快捷入账（默认自己买单 + 全员均摊）
                boolean isAaSelected = ledgerBinding != null && ledgerBinding.isSelectedAaLedger();
                if (isAaSelected && updatedDraft.type != 0) {
                    Toast.makeText(AiChatActivity.this, "AA 账本仅支持记录支出，请切换为支出或普通账本。", Toast.LENGTH_SHORT).show();
                    model.saved = false;
                    return;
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
                        com.example.budgetapp.aa.AaQuickRecordHelper.QuickAaInsertResult res =
                                com.example.budgetapp.aa.AaQuickRecordHelper.insertQuickAaExpenseSync(
                                        appCtx, aaLedgerId, aaAmount, aaCat, aaSub, aaNote, aaNote, aaDate
                                );
                        runOnUiThread(() -> {
                            if (res != null) {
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
                    com.example.budgetapp.util.BookkeepingToastHelper.show(
                            AiChatActivity.this, "AI对话记账", updatedDraft.type, updatedDraft.amount,
                            updatedDraft.category, updatedDraft.subCategory, updatedDraft.note);
                }
            }

            bindSummary();
            updateEditorState();
            // 【优化】：保存后不自动滚动到AI回复，让用户停留在当前卡片位置
            addMessage(ChatMessage.aiText("这笔我已经帮你入账了。"), false);
        }

        private TransactionDraft collectDraft() {
            double amount;
            try {
                amount = Double.parseDouble(etAmount.getText().toString().trim());
            } catch (Exception e) {
                Toast.makeText(AiChatActivity.this, "请输入有效金额。", Toast.LENGTH_SHORT).show();
                return null;
            }
            if (amount <= 0d) {
                Toast.makeText(AiChatActivity.this, "金额需要大于 0。", Toast.LENGTH_SHORT).show();
                return null;
            }

            TransactionDraft draft = model.draft;
            int checkedId = rgType != null ? rgType.getCheckedRadioButtonId() : -1;
            boolean isTransferChecked = (checkedId == R.id.rb_transfer);

            if (isTransferChecked) {
                draft.isTransfer = true;
                draft.type = 2;
                draft.category = "资产互转";
                draft.subCategory = "";
                draft.amount = amount;
                draft.note = etNote.getText().toString().trim();
                draft.currencySymbol = getCurrencySymbol();
                if (draft.date <= 0L) draft.date = System.currentTimeMillis();
                if (spTransferFrom != null && spTransferTo != null && !assets.isEmpty()) {
                    int fPos = spTransferFrom.getSelectedItemPosition();
                    int tPos = spTransferTo.getSelectedItemPosition();
                    if (fPos >= 0 && fPos < assets.size()) {
                        draft.fromAssetId = assets.get(fPos).id;
                        draft.fromAsset = assets.get(fPos).name;
                        draft.assetId = draft.fromAssetId;
                    }
                    if (tPos >= 0 && tPos < assets.size()) {
                        draft.toAssetId = assets.get(tPos).id;
                        draft.toAsset = assets.get(tPos).name;
                    }
                }
                if (etTransferFee != null) {
                    String feeStr = etTransferFee.getText().toString().trim();
                    if (feeStr.isEmpty()) {
                        draft.transferFee = 0d;
                    } else {
                        try {
                            draft.transferFee = Math.max(0d, Double.parseDouble(feeStr));
                        } catch (Exception e) {
                            Toast.makeText(AiChatActivity.this, "请输入有效手续费。", Toast.LENGTH_SHORT).show();
                            return null;
                        }
                    }
                }
                return draft;
            }

            draft.isTransfer = false;
            // 普通记账逻辑
            if (rgType != null) {
                if (checkedId == R.id.rb_income) draft.type = 1;
                else if (checkedId == R.id.rb_liability) draft.type = 3;
                else if (checkedId == R.id.rb_lend) draft.type = 4;
                else draft.type = 0; // 默认支出
            }

            draft.amount = amount;
            draft.category = currentSelectedCategory;
            draft.subCategory = currentSelectedSubCategory;
            draft.note = etNote.getText().toString().trim();
            draft.assetId = selectableAssets.get(spAsset.getSelectedItemPosition()).id;
            if (ledgerBinding != null) {
                long selectedLedgerId = ledgerBinding.getSelectedLedgerId();
                if (selectedLedgerId > 0L) {
                    draft.ledgerId = selectedLedgerId;
                }
            }
            draft.excludeFromBudget = cbExcludeBudget.isChecked();
            draft.currencySymbol = getCurrencySymbol();

            if (draft.date <= 0L) {
                draft.date = System.currentTimeMillis();
            }
            
            // 保留 photoPath（如果之前已设置）
            // draft.photoPath 已经在 addDraftCardsReply() 中设置，这里不需要额外处理
            
            return draft;
        }
    }

    private static class ChatMessage {
        final boolean isMine;
        final MessageKind kind;
        String content;
        final Bitmap image;
        final List<DraftCardModel> draftCards;
        final List<AssetAccount> assets;
        final List<String> presetQuestions;
        boolean canRetry;  // 是否可以重新识别

        private ChatMessage(boolean isMine, MessageKind kind, String content, Bitmap image, List<DraftCardModel> draftCards, List<AssetAccount> assets, List<String> presetQuestions) {
            this.isMine = isMine;
            this.kind = kind;
            this.content = content;
            this.image = image;
            this.draftCards = draftCards == null ? new ArrayList<>() : draftCards;
            this.assets = assets == null ? new ArrayList<>() : assets;
            this.presetQuestions = presetQuestions == null ? new ArrayList<>() : presetQuestions;
            this.canRetry = false;
        }

        static ChatMessage mine(String content, Bitmap image) {
            ChatMessage msg = new ChatMessage(true, MessageKind.TEXT, content, image, null, null, null);
            msg.canRetry = true;
            return msg;
        }

        static ChatMessage aiText(String content) {
            ChatMessage msg = new ChatMessage(false, MessageKind.TEXT, content, null, null, null, null);
            msg.canRetry = false;
            return msg;
        }

        static ChatMessage aiDrafts(String content, List<DraftCardModel> draftCards, List<AssetAccount> assets) {
            ChatMessage msg = new ChatMessage(false, MessageKind.DRAFTS, content, null, draftCards, assets, null);
            msg.canRetry = false;
            return msg;
        }

        static ChatMessage aiPresets(List<String> questions) {
            return new ChatMessage(false, MessageKind.PRESETS, "", null, null, null, questions);
        }
    }

    private static class DraftCardModel {
        TransactionDraft draft;
        boolean saved;
        boolean editing;

        DraftCardModel(TransactionDraft draft) {
            this.draft = draft;
        }
    }

    private enum MessageKind {
        TEXT,
        DRAFTS,
        PRESETS
    }

    private abstract static class SimpleItemSelectedListener implements AdapterView.OnItemSelectedListener {
        @Override
        public void onNothingSelected(AdapterView<?> parent) {
        }

        @Override
        public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
            onItemSelected(position);
        }

        public abstract void onItemSelected(int position);
    }
}
