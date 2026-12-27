package com.example.budgetapp.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.KeywordSettingActivity;
import com.example.budgetapp.R;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.KeywordManager;
import com.example.budgetapp.util.ShizukuManager;
import com.example.budgetapp.vector.BgeEmbedder;
import com.example.budgetapp.vector.CategoryVectorStore;
import com.example.budgetapp.vector.VectorConfig;
import com.example.budgetapp.xiaoai.XiaoAiHookConfig;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import rikka.shizuku.Shizuku;

public class AssistantManagerActivity extends AppCompatActivity {

    private AssistantConfig config;

    // 使用 SwitchCompat
    private SwitchCompat switchAutoTrack;

    //    private SwitchCompat switchRefundMonitor;
    private SwitchCompat switchAssets;

    private RecyclerView rvKeywords;
    private KeywordAdapter adapter;

    // 声明变量
    private SwitchCompat switchDetails;
    private List<KeywordItem> dataList = new ArrayList<>();

    // ===== 新增 Shizuku 相关常量与视图变量 =====
    private static final int REQUEST_CODE_SHIZUKU = 1001;
    private static final String PREF_NAME = "assistant_settings";
    private static final String KEY_SHIZUKU_ENABLED = "shizuku_keep_alive_enabled";

    private SwitchCompat switchShizukuKeepAlive;
    private TextView tvShizukuStatus;
    private SharedPreferences sp;

    // ===== 向量模型智能分类 =====
    private SwitchCompat switchVectorCategory;
    private TextView tvVectorStatus;
    /** 本次页面生命周期内是否已检查过"空库自动学习"，避免反复触发 */
    private boolean autoLearnChecked = false;

    // ===== 澎湃 OS 4 小爱 AI 记账劫持 =====
    private SwitchCompat switchXiaoAiHijack;
    private SwitchCompat switchXiaoAiAutoBk;
    private View layoutXiaoAiAutoBk;
    private TextView tvXiaoAiHijackStatus;
    private boolean attachedMiuixMode = false;

    // 监听 Shizuku 权限申请结果
    private final Shizuku.OnRequestPermissionResultListener permissionListener = (requestCode, grantResult) -> {
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            runOnUiThread(() -> {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(this, "Shizuku 授权成功", Toast.LENGTH_SHORT).show();
                    enableKeepAliveAndAccessibility();
                } else {
                    if (switchShizukuKeepAlive != null) {
                        switchShizukuKeepAlive.setChecked(false);
                    }
                    sp.edit().putBoolean(KEY_SHIZUKU_ENABLED, false).apply();
                    updateShizukuStatusDisplay();
                    showShizukuPermissionDeniedDialog();
                }
            });
        }
    };

    // 监听 Shizuku 服务绑定成功
    private final Shizuku.OnBinderReceivedListener binderReceivedListener = () -> {
        ShizukuManager.setBinderReady(true);
        runOnUiThread(this::updateShizukuStatusDisplay);
    };

    // 监听 Shizuku 服务断开
    private final Shizuku.OnBinderDeadListener binderDeadListener = () -> {
        ShizukuManager.setBinderReady(false);
        runOnUiThread(this::updateShizukuStatusDisplay);
    };

    private static class KeywordItem implements Comparable<KeywordItem> {
        String packageName;
        String appName;
        String text;
        int type;

        KeywordItem(String pkg, String appName, String text, int type) {
            this.packageName = pkg;
            this.appName = appName;
            this.text = text;
            this.type = type;
        }

        @Override
        public int compareTo(KeywordItem o) {
            int appCompare = this.appName.compareTo(o.appName);
            if (appCompare != 0) return appCompare;
            if (this.type != o.type) return Integer.compare(this.type, o.type);
            return this.text.compareTo(o.text);
        }
    }

    private static class AppSpinnerItem {
        String packageName;
        String appName;
        AppSpinnerItem(String pkg, String name) { this.packageName = pkg; this.appName = name; }
        @Override public String toString() { return appName; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 1. 沉浸式设置
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        config = new AssistantConfig(this);
        KeywordManager.initDefaults(this);
        sp = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        registerShizukuListeners();

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this)) {
            attachedMiuixMode = true;
            com.example.budgetapp.miuix.MiuixAssistantManagerEntry.attach(this, isChecked -> {
                if (isChecked) {
                    if (ShizukuManager.hasShizukuPermission()) {
                        enableKeepAliveAndAccessibility();
                    } else if (ShizukuManager.isShizukuAvailable()) {
                        Shizuku.requestPermission(REQUEST_CODE_SHIZUKU);
                    } else {
                        Toast.makeText(this, "请先启动 Shizuku 服务", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            return;
        }

        setContentView(R.layout.activity_assistant_manager);

        // 2. 适配内边距
        View rootLayout = findViewById(R.id.root_layout);
        if (rootLayout != null) {
            final int originalPaddingTop = rootLayout.getPaddingTop();
            final int originalPaddingBottom = rootLayout.getPaddingBottom();

            ViewCompat.setOnApplyWindowInsetsListener(rootLayout, (v, windowInsets) -> {
                Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(
                        v.getPaddingLeft(),
                        originalPaddingTop + insets.top,
                        v.getPaddingRight(),
                        originalPaddingBottom + insets.bottom
                );
                return WindowInsetsCompat.CONSUMED;
            });
        }

        initViews();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (attachedMiuixMode) return;
        loadData();
        refreshVectorStatus();
        refreshXiaoAiHijackStatus();

        // 之前已开启开关但从没学过 → 进页面时补一次自动学习
        if (!autoLearnChecked && VectorConfig.isEnabled(this)) {
            autoLearnChecked = true;
            autoLearnIfEmpty();
        }

        // ===== 新增：页面回到前台时更新 Shizuku 状态，并在已配置时尝试自愈拉起 =====
        updateShizukuStatusDisplay();
        if (sp != null && sp.getBoolean(KEY_SHIZUKU_ENABLED, false) && ShizukuManager.hasShizukuPermission()) {
            if (!isAccessibilitySettingsOn()) {
                enableKeepAliveAndAccessibility();
            }
        }
    }

    private void initViews() {
        switchAutoTrack = findViewById(R.id.switchAutoTrack);
//        switchRefundMonitor = findViewById(R.id.switchRefundMonitor);
        switchAssets = findViewById(R.id.switchAssets);
        switchDetails = findViewById(R.id.switchDetails); // 新增

        switchDetails.setChecked(config.isDetailsEnabled()); // 新增

        switchAutoTrack.setChecked(config.isEnabled());
//        switchRefundMonitor.setChecked(config.isRefundEnabled());
        switchAssets.setChecked(config.isAssetsEnabled());

        switchAutoTrack.setOnCheckedChangeListener((buttonView, isChecked) -> {
            config.setEnabled(isChecked);
            if (isChecked) {
                boolean disabledXiaoAiAutoBk = false;
                if (XiaoAiHookConfig.isAutoBookkeepingEnabled(this)) {
                    XiaoAiHookConfig.setAutoBookkeepingEnabled(this, false);
                    if (switchXiaoAiAutoBk != null) {
                        switchXiaoAiAutoBk.setChecked(false);
                    }
                    disabledXiaoAiAutoBk = true;
                }
                // 如果开启了 Shizuku 自动保活且拥有权限，则静默拉起；否则执行原系统弹窗逻辑
                if (sp.getBoolean(KEY_SHIZUKU_ENABLED, false) && ShizukuManager.hasShizukuPermission()) {
                    enableKeepAliveAndAccessibility();
                } else {
                    checkAccessibilityPermission();
                }
                Toast.makeText(this,
                        disabledXiaoAiAutoBk ? "已开启屏幕自动记账，并自动停用小爱自动记账接管" : "已开启屏幕自动记账",
                        Toast.LENGTH_SHORT).show();
            }
        });

        // 新增开关监听
        switchDetails.setOnCheckedChangeListener((buttonView, isChecked) -> {
            config.setDetailsEnabled(isChecked);
            Toast.makeText(this, "已" + (isChecked ? "开启" : "关闭") + "明细功能，重启应用后生效", Toast.LENGTH_LONG).show();
        });

        switchAssets.setOnCheckedChangeListener((buttonView, isChecked) -> {
            config.setAssetsEnabled(isChecked);
            if (isChecked) {
                Toast.makeText(this, "已开启资产功能，重启应用后生效", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "已关闭资产功能，重启应用后生效", Toast.LENGTH_LONG).show();
            }
        });

        rvKeywords = findViewById(R.id.rvKeywords);
        rvKeywords.setLayoutManager(new LinearLayoutManager(this));
        adapter = new KeywordAdapter();
        rvKeywords.setAdapter(adapter);

        findViewById(R.id.btnAddKeyword).setOnClickListener(v -> {
            Intent intent = new Intent(AssistantManagerActivity.this, KeywordSettingActivity.class);
            startActivity(intent);
        });

        // ===== 向量模型智能分类 =====
        initVectorCard();

        // ===== 澎湃 OS 4 小爱 AI 记账劫持 =====
        initXiaoAiHijackCard();

        // ===== 新增 Shizuku 视图绑定与事件监听 =====
        switchShizukuKeepAlive = findViewById(R.id.switchShizukuKeepAlive);
        tvShizukuStatus = findViewById(R.id.tvShizukuStatus);

        if (switchShizukuKeepAlive != null) {
            boolean isConfigEnabled = sp.getBoolean(KEY_SHIZUKU_ENABLED, false);
            switchShizukuKeepAlive.setChecked(isConfigEnabled);

            switchShizukuKeepAlive.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!buttonView.isPressed()) return; // 避免代码触发引发循环

                if (isChecked) {
                    handleEnableShizukuKeepAlive();
                } else {
                    sp.edit().putBoolean(KEY_SHIZUKU_ENABLED, false).apply();
                    Toast.makeText(this, "已关闭 Shizuku 自动保活", Toast.LENGTH_SHORT).show();
                    updateShizukuStatusDisplay();
                }
            });
        }
    }

    // ===== 新增 Shizuku 业务控制逻辑 =====
    private void registerShizukuListeners() {
        // 使用 Sticky 监听，即使在页面打开前 Binder 就已经连上了也能收到回调
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
        Shizuku.addBinderDeadListener(binderDeadListener);
        Shizuku.addRequestPermissionResultListener(permissionListener);
    }

    private void updateShizukuStatusDisplay() {
        if (tvShizukuStatus == null) return;

        boolean isServiceAvailable = ShizukuManager.isShizukuAvailable();
        boolean hasPermission = ShizukuManager.hasShizukuPermission();
        boolean isAccessRunning = isAccessibilitySettingsOn();

        // 同步无障碍开关显示
        if (switchAutoTrack != null) {
            switchAutoTrack.setChecked(isAccessRunning);
        }

        if (!isServiceAvailable) {
            tvShizukuStatus.setText("Shizuku 未运行 (点击开关查看引导)");
            tvShizukuStatus.setTextColor(0xFFE53935);
            if (switchShizukuKeepAlive != null) {
                switchShizukuKeepAlive.setChecked(false);
            }
            return;
        }

        if (!hasPermission) {
            tvShizukuStatus.setText("Shizuku 运行中，尚未授予应用权限");
            tvShizukuStatus.setTextColor(0xFFFB8C00);
            if (switchShizukuKeepAlive != null) {
                switchShizukuKeepAlive.setChecked(false);
            }
            return;
        }

        if (isAccessRunning) {
            tvShizukuStatus.setText("保护已激活：后台豁免生效，无障碍运行正常");
            tvShizukuStatus.setTextColor(0xFF43A047);
        } else {
            tvShizukuStatus.setText("已获得 Shizuku 权限，无障碍待激活");
            tvShizukuStatus.setTextColor(0xFFFB8C00);
        }
    }

    private void handleEnableShizukuKeepAlive() {
        if (!ShizukuManager.isShizukuAvailable()) {
            if (switchShizukuKeepAlive != null) {
                switchShizukuKeepAlive.setChecked(false);
            }
            showShizukuNotRunningDialog();
            return;
        }

        if (!ShizukuManager.hasShizukuPermission()) {
            ShizukuManager.requestPermission(REQUEST_CODE_SHIZUKU);
            return;
        }

        enableKeepAliveAndAccessibility();
    }

    private void enableKeepAliveAndAccessibility() {
        com.example.budgetapp.util.AppExecutors.runOnIo(() -> {
            ShizukuManager.grantBackgroundKeepAlive(this);
            boolean success = ShizukuManager.enableAccessibilityService(this);

            runOnUiThread(() -> {
                if (success) {
                    sp.edit().putBoolean(KEY_SHIZUKU_ENABLED, true).apply();
                    if (switchShizukuKeepAlive != null) {
                        switchShizukuKeepAlive.setChecked(true);
                    }
                    if (switchAutoTrack != null) {
                        switchAutoTrack.setChecked(true);
                    }
                    config.setEnabled(true);
                    Toast.makeText(this, "后台保护与无障碍权限已静默激活！", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "激活失败，请检查 Shizuku 权限及 ADB 权限", Toast.LENGTH_SHORT).show();
                    if (switchShizukuKeepAlive != null) {
                        switchShizukuKeepAlive.setChecked(false);
                    }
                }
                updateShizukuStatusDisplay();
            });
        });
    }

    private void showShizukuNotRunningDialog() {
        com.example.budgetapp.util.CustomDialogHelper.builder(this)
                .title("Shizuku 未运行")
                .message("Shizuku 能通过无线调试或 Root 赋予应用系统权限。\n开启后可免跳转自动激活无障碍，并保持后台存活。")
                .extra("1. 安装并打开 Shizuku\n2. 用「无线调试」或 Root 启动服务\n3. 回到本页重新打开右侧开关")
                .cancelText("稍后再说")
                .confirmText("打开 Shizuku")
                .confirmColorRes(R.color.app_blue)
                .onConfirm(this::openShizukuOrDownload)
                .show();
    }

    /** 打开 Shizuku，未安装则跳应用市场，再兜底跳官网 */
    private void openShizukuOrDownload() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (intent != null) {
                startActivity(intent);
            } else {
                Intent marketIntent = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=moe.shizuku.privileged.api"));
                startActivity(marketIntent);
            }
        } catch (Exception e) {
            Intent webIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"));
            startActivity(webIntent);
        }
    }

    /** Shizuku 授权被拒绝时的引导弹窗 */
    private void showShizukuPermissionDeniedDialog() {
        com.example.budgetapp.util.CustomDialogHelper.builder(this)
                .title("未获得 Shizuku 授权")
                .message("需要 Shizuku 授权，才能免跳转激活无障碍服务并保持后台存活。")
                .extra("如果之前误点了「拒绝」，请打开 Shizuku → 授权管理 → 找到 柏芸记账 → 允许；\n也可以直接点下方「重新申请」。")
                .cancelText("取消")
                .confirmText("重新申请")
                .confirmColorRes(R.color.app_blue)
                .onConfirm(() -> ShizukuManager.requestPermission(REQUEST_CODE_SHIZUKU))
                .show();
    }

    // ==================== 向量模型智能分类 ====================

    private void initVectorCard() {
        switchVectorCategory = findViewById(R.id.switchVectorCategory);
        tvVectorStatus = findViewById(R.id.tvVectorStatus);

        if (switchVectorCategory != null) {
            switchVectorCategory.setChecked(VectorConfig.isEnabled(this));
            switchVectorCategory.setOnCheckedChangeListener((buttonView, isChecked) -> {
                VectorConfig.setEnabled(this, isChecked);
                if (isChecked) {
                    BgeEmbedder.get(this).warmUpAsync();
                    Toast.makeText(this, "已开启向量智能分类", Toast.LENGTH_SHORT).show();
                    autoLearnIfEmpty();
                }
                refreshVectorStatus();
            });
        }

        View card = findViewById(R.id.cardVector);
        if (card != null) {
            card.setOnClickListener(v ->
                    startActivity(new Intent(AssistantManagerActivity.this, VectorLearningActivity.class)));
        }
    }

    // ==================== 小米澎湃 OS 4 小爱 AI 记账劫持 ====================

    private void initXiaoAiHijackCard() {
        switchXiaoAiHijack = findViewById(R.id.switchXiaoAiHijack);
        switchXiaoAiAutoBk = findViewById(R.id.switchXiaoAiAutoBk);
        layoutXiaoAiAutoBk = findViewById(R.id.layoutXiaoAiAutoBk);
        tvXiaoAiHijackStatus = findViewById(R.id.tvXiaoAiHijackStatus);

        if (switchXiaoAiHijack != null) {
            boolean enabled = XiaoAiHookConfig.isEnabled(this);
            switchXiaoAiHijack.setChecked(enabled);
            if (layoutXiaoAiAutoBk != null) {
                layoutXiaoAiAutoBk.setVisibility(enabled ? View.VISIBLE : View.GONE);
            }
            switchXiaoAiHijack.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!buttonView.isPressed()) return;
                XiaoAiHookConfig.setEnabled(this, isChecked);
                if (layoutXiaoAiAutoBk != null) {
                    layoutXiaoAiAutoBk.setVisibility(isChecked ? View.VISIBLE : View.GONE);
                }
                refreshXiaoAiHijackStatus();
                if (isChecked) {
                    if (!XiaoAiHookConfig.isXiaomiHyperOs4() || !XiaoAiHookConfig.isModuleActive()) {
                        showXiaoAiGuideDialog();
                    } else {
                        Toast.makeText(this, "已开启小爱 AI 记账劫持，三指上滑即可静默同步", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    Toast.makeText(this, "已关闭小爱 AI 记账劫持", Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (switchXiaoAiAutoBk != null) {
            switchXiaoAiAutoBk.setChecked(XiaoAiHookConfig.isAutoBookkeepingEnabled(this));
            switchXiaoAiAutoBk.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!buttonView.isPressed()) return;
                XiaoAiHookConfig.setAutoBookkeepingEnabled(this, isChecked);
                if (isChecked && config.isEnabled()) {
                    config.setEnabled(false);
                    if (switchAutoTrack != null) {
                        switchAutoTrack.setChecked(false);
                    }
                    Toast.makeText(this, "已开启小爱自动记账接管，并自动停用本应用无障碍自动记账", Toast.LENGTH_SHORT).show();
                } else if (isChecked) {
                    Toast.makeText(this, "已开启小爱自动记账接管", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "已关闭小爱自动记账接管", Toast.LENGTH_SHORT).show();
                }
            });
        }

        View card = findViewById(R.id.cardXiaoAiHijack);
        if (card != null) {
            card.setOnClickListener(v -> showXiaoAiGuideDialog());
        }
    }

    private void refreshXiaoAiHijackStatus() {
        if (tvXiaoAiHijackStatus == null) return;
        boolean enabled = XiaoAiHookConfig.isEnabled(this);
        boolean isHyperOs4 = XiaoAiHookConfig.isXiaomiHyperOs4();
        boolean moduleActive = XiaoAiHookConfig.isModuleActive();

        if (!enabled) {
            tvXiaoAiHijackStatus.setText("仅小米澎湃 OS 4 可用，需 Root + LSPosed 权限");
            tvXiaoAiHijackStatus.setTextColor(0xFF888888);
            return;
        }

        if (!isHyperOs4) {
            String osVer = XiaoAiHookConfig.getHyperOsVersion();
            tvXiaoAiHijackStatus.setText("当前系统(" + (osVer.isEmpty() ? "非澎湃OS4" : osVer)
                    + ")可能不兼容，仅支持小米澎湃 OS 4 + Root");
            tvXiaoAiHijackStatus.setTextColor(0xFFE53935);
            return;
        }

        if (moduleActive) {
            tvXiaoAiHijackStatus.setText("已激活：仅小米澎湃 OS 4 + Root，三指上滑将静默入账");
            tvXiaoAiHijackStatus.setTextColor(0xFF43A047);
        } else {
            tvXiaoAiHijackStatus.setText("未检测到 LSPosed 激活（仅小米澎湃 OS 4 + Root 可用，点击查看配置）");
            tvXiaoAiHijackStatus.setTextColor(0xFFFB8C00);
        }
    }

    private void showXiaoAiGuideDialog() {
        String osVer = XiaoAiHookConfig.getHyperOsVersion();
        String statusLine = "系统检测：" + (XiaoAiHookConfig.isXiaomiHyperOs4() ? "小米澎湃 " + osVer + " (支持)" : "非澎湃 OS 4 (" + osVer + ")")
                + "\n模块状态：" + (XiaoAiHookConfig.isModuleActive() ? "LSPosed 已激活" : "未激活");

        new AlertDialog.Builder(this)
                .setTitle("小爱 AI 记账劫持说明")
                .setMessage(statusLine
                        + "\n\n使用前提：\n"
                        + "1. 仅支持小米澎湃 OS 4 系统，且手机已获取 Root 权限并安装 LSPosed 框架；\n"
                        + "2. 在 LSPosed 管理器中启用本模块，并勾选作用域：\n"
                        + "   • 超级小爱 (com.miui.voiceassist)\n"
                        + "   • 小米钱包 (com.mipay.wallet)\n"
                        + "   • 本应用 (com.example.budgetapp)\n"
                        + "3. 勾选后强行停止并重启「超级小爱」与「小米钱包」（或重启手机）；\n"
                        + "4. 若已在本应用配置 AI 文本模型，将自动按你的自定义一/二级分类进行语义对齐与备注清洗。")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void refreshVectorStatus() {
        if (tvVectorStatus == null) return;
        if (!VectorConfig.isEnabled(this)) {
            tvVectorStatus.setText("开启后按语义自动选分类");
            return;
        }
        if (!BgeEmbedder.get(this).isReady()) {
            tvVectorStatus.setText("模型加载中… 点击进入学习");
            BgeEmbedder.get(this).warmUpAsync();
            return;
        }
        // 数据库查询必须放后台线程，Room 默认禁止主线程访问
        final Context app = getApplicationContext();
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                CategoryVectorStore store = CategoryVectorStore.get(app);
                int count = store.count();
                int cats = store.countDistinctCategories();
                int pairs = store.countDistinctPairs();
                runOnUiThread(() -> {
                    if (isFinishing() || tvVectorStatus == null) return;
                    if (count == 0) {
                        tvVectorStatus.setText("尚未学习，点击进入学习");
                    } else {
                        tvVectorStatus.setText("已学习 " + count + " 条 · "
                                + cats + " 个分类 · " + pairs + " 个细分类");
                    }
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (!isFinishing() && tvVectorStatus != null) {
                        tvVectorStatus.setText("向量库不可用，点击进入学习页查看");
                    }
                });
            }
        });
    }

    /**
     * 开关打开但向量库还是空的 → 自动从本机账单学一次。
     * 否则用户会一直看到兜底分类，误以为功能没生效。
     */
    private void autoLearnIfEmpty() {
        final Context app = getApplicationContext();
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                if (CategoryVectorStore.get(app).count() > 0) return;
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        Toast.makeText(this, "正在从本机账单学习，稍后生效…", Toast.LENGTH_LONG).show();
                    }
                });
                com.example.budgetapp.vector.VectorLearningPipeline.startLocal(app,
                        new com.example.budgetapp.vector.VectorLearningPipeline.Listener() {
                            @Override
                            public void onStage(int stage, String label) {
                            }

                            @Override
                            public void onProgress(int done, int total) {
                            }

                            @Override
                            public void onFinished(com.example.budgetapp.vector.VectorLearningPipeline.LearnResult r) {
                                runOnUiThread(() -> {
                                    if (isFinishing()) return;
                                    refreshVectorStatus();
                                    Toast.makeText(AssistantManagerActivity.this,
                                            "学习完成：" + r.kept + " 条", Toast.LENGTH_SHORT).show();
                                });
                            }

                            @Override
                            public void onError(String msg) {
                                runOnUiThread(() -> {
                                    if (isFinishing()) return;
                                    refreshVectorStatus();
                                    Toast.makeText(AssistantManagerActivity.this,
                                            "自动学习失败：" + msg, Toast.LENGTH_LONG).show();
                                });
                            }
                        });
            } catch (Throwable ignored) {
            }
        });
    }

    private void checkAccessibilityPermission() {        if (!isAccessibilitySettingsOn()) {
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            View view = LayoutInflater.from(this).inflate(R.layout.dialog_permission_request, null);
            builder.setView(view);
            AlertDialog dialog = builder.create();

            if (dialog.getWindow() != null) {
                // 背景透明以显示圆角
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            // 绑定数据
            TextView tvTitle = view.findViewById(R.id.tv_permission_title);
            TextView tvMessage = view.findViewById(R.id.tv_permission_message);
            tvTitle.setText("需要开启辅助服务");
            tvMessage.setText("屏幕自动记账需要开启'记账屏幕同步助手'服务。");

            // 取消按钮：不仅关闭弹窗，还要把开关关掉
            view.findViewById(R.id.btn_cancel_permission).setOnClickListener(v -> {
                switchAutoTrack.setChecked(false);
                dialog.dismiss();
            });

            // 去授权按钮
            view.findViewById(R.id.btn_grant_permission).setOnClickListener(v -> {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                dialog.dismiss();
            });

            dialog.show();
        }
    }

    private boolean isAccessibilitySettingsOn() {
        int accessibilityEnabled = 0;
        final String service = getPackageName() + "/" + SelectToSpeakService.class.getCanonicalName();
        try {
            accessibilityEnabled = Settings.Secure.getInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED);
        } catch (Settings.SettingNotFoundException e) { }

        if (accessibilityEnabled == 1) {
            String settingValue = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (settingValue != null) {
                return settingValue.contains(service);
            }
        }
        return false;
    }

    private void loadData() {
        dataList.clear();
        // 使用 KeywordManager 的新方法
        Map<String, Set<String>> incomeMap = KeywordManager.getIncomeKeywords(this);
        Map<String, Set<String>> expenseMap = KeywordManager.getExpenseKeywords(this);
        Map<String, String> apps = KeywordManager.getSupportedApps();

        // 整理收入关键字
        for (Map.Entry<String, Set<String>> entry : incomeMap.entrySet()) {
            String pkg = entry.getKey();
            String appName = apps.getOrDefault(pkg, pkg);
            for (String kw : entry.getValue()) {
                dataList.add(new KeywordItem(pkg, appName, kw, KeywordManager.TYPE_INCOME));
            }
        }
        // 整理支出关键字
        for (Map.Entry<String, Set<String>> entry : expenseMap.entrySet()) {
            String pkg = entry.getKey();
            String appName = apps.getOrDefault(pkg, pkg);
            for (String kw : entry.getValue()) {
                dataList.add(new KeywordItem(pkg, appName, kw, KeywordManager.TYPE_EXPENSE));
            }
        }
        Collections.sort(dataList);
        adapter.notifyDataSetChanged();
    }

    private void showEditDialog(KeywordItem oldItem) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        // 加载更新后的布局
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_keyword, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        // 设置透明背景，显示圆角
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        // 获取控件
        Spinner spApp = view.findViewById(R.id.sp_app);
        RadioGroup rgType = view.findViewById(R.id.rg_type);
        EditText etKeyword = view.findViewById(R.id.et_keyword);
        Button btnCancel = view.findViewById(R.id.btn_cancel);
        Button btnSave = view.findViewById(R.id.btn_save);

        // 设置 Spinner 数据
        List<AppSpinnerItem> spinnerItems = new ArrayList<>();
        Map<String, String> apps = KeywordManager.getSupportedApps();

        int selectedIndex = 0;
        int i = 0;
        for (Map.Entry<String, String> entry : apps.entrySet()) {
            spinnerItems.add(new AppSpinnerItem(entry.getKey(), entry.getValue()));
            if (oldItem != null && entry.getKey().equals(oldItem.packageName)) {
                selectedIndex = i;
            }
            i++;
        }
        ArrayAdapter<AppSpinnerItem> spinnerAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, spinnerItems);
        spinnerAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spApp.setAdapter(spinnerAdapter);
        spApp.setSelection(selectedIndex);

        // 回显数据
        if (oldItem.type == KeywordManager.TYPE_EXPENSE) {
            rgType.check(R.id.rb_expense);
        } else {
            rgType.check(R.id.rb_income);
        }
        etKeyword.setText(oldItem.text);

        // 按钮事件
        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnSave.setOnClickListener(v -> {
            String newText = etKeyword.getText().toString().trim();
            if (newText.isEmpty()) {
                Toast.makeText(this, "请输入关键字", Toast.LENGTH_SHORT).show();
                return;
            }
            AppSpinnerItem selectedApp = (AppSpinnerItem) spApp.getSelectedItem();
            int newType = (rgType.getCheckedRadioButtonId() == R.id.rb_expense)
                    ? KeywordManager.TYPE_EXPENSE : KeywordManager.TYPE_INCOME;

            // 先移除旧的
            if (oldItem.type == KeywordManager.TYPE_INCOME) {
                KeywordManager.removeIncomeKeyword(this, oldItem.packageName, oldItem.text);
            } else {
                KeywordManager.removeExpenseKeyword(this, oldItem.packageName, oldItem.text);
            }

            // 添加新的
            KeywordManager.addKeyword(this, selectedApp.packageName, newType, newText);
            loadData();
            Toast.makeText(this, "修改成功", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

        dialog.show();
    }

    // 替换原有的 deleteItem 方法
    private void deleteItem(KeywordItem item) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_confirm_delete, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        // 设置背景透明，以便显示圆角
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        // 初始化控件
        TextView tvTitle = view.findViewById(R.id.tv_dialog_title);
        TextView tvMsg = view.findViewById(R.id.tv_dialog_message);

        tvTitle.setText("删除关键字");
        tvMsg.setText("确定删除 \"" + item.appName + "\" 的关键字 [" + item.text + "] 吗？");

        // 绑定按钮事件
        view.findViewById(R.id.btn_dialog_cancel).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btn_dialog_confirm).setOnClickListener(v -> {
            // 执行删除逻辑
            if (item.type == KeywordManager.TYPE_INCOME) {
                KeywordManager.removeIncomeKeyword(this, item.packageName, item.text);
            } else {
                KeywordManager.removeExpenseKeyword(this, item.packageName, item.text);
            }
            loadData();
            Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

        dialog.show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // ===== 新增：注销 Shizuku 监听，防止内存泄露 =====
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener);
            Shizuku.removeBinderDeadListener(binderDeadListener);
            Shizuku.removeRequestPermissionResultListener(permissionListener);
        } catch (Exception ignored) {}
    }

    class KeywordAdapter extends RecyclerView.Adapter<KeywordAdapter.VH> {
        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(android.R.layout.simple_list_item_2, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            KeywordItem item = dataList.get(position);
            holder.text1.setText(item.text);
            holder.text1.setTextSize(16);
            holder.text1.setTextColor(ContextCompat.getColor(AssistantManagerActivity.this, R.color.text_primary));
            String typeStr = (item.type == KeywordManager.TYPE_EXPENSE) ? "支出触发词" : "收入触发词";
            String info = "[" + item.appName + "]  " + typeStr;
            holder.text2.setText(info);
            if (item.type == KeywordManager.TYPE_EXPENSE) {
                holder.text2.setTextColor(ContextCompat.getColor(AssistantManagerActivity.this, R.color.expense_green));
            } else {
                holder.text2.setTextColor(ContextCompat.getColor(AssistantManagerActivity.this, R.color.income_red));
            }
            holder.itemView.setOnClickListener(v -> showEditDialog(item));
            holder.itemView.setOnLongClickListener(v -> {
                deleteItem(item);
                return true;
            });
        }
        @Override
        public int getItemCount() { return dataList.size(); }
        class VH extends RecyclerView.ViewHolder {
            TextView text1, text2;
            VH(View v) { super(v); text1 = v.findViewById(android.R.id.text1); text2 = v.findViewById(android.R.id.text2); }
        }
    }
}