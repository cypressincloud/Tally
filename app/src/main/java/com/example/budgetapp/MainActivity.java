package com.example.budgetapp;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.miuix.MiuixFloatingNavController;
import com.example.budgetapp.miuix.MiuixViewStyler;
import com.example.budgetapp.util.ThemeConfig;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;
import com.example.budgetapp.ui.SettingsActivity;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.viewmodel.FinanceViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.util.ArrayList;
import java.util.List;

import androidx.activity.OnBackPressedCallback;

public class MainActivity extends AppCompatActivity {

    private FinanceViewModel financeViewModel;
    private List<AssetAccount> allAssets = new ArrayList<>();
    private List<com.example.budgetapp.database.LedgerEntity> allLedgers = new ArrayList<>();
    private boolean multiLedgerEnabled = false;
    private long activeLedgerId = com.example.budgetapp.util.LedgerManager.DEFAULT_LEDGER_ID;
    private boolean attachedMiuixMode = false;
    private int attachedMiuixColorMode = ThemeConfig.MIUIX_COLOR_SYSTEM;
    private int attachedMiuixTopBarStyle = ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR;
    private String attachedMiuixCustomBgSig = "";
    private MiuixFloatingNavController miuixFloatingNavController;
    private int currentTabId = -1;
    private boolean isSyncingBottomNav = false;
    private android.animation.ValueAnimator activeTabAnimator = null;
    private static final android.view.animation.Interpolator TAB_TRANSITION_INTERPOLATOR =
            new android.view.animation.PathInterpolator(0.20f, 0.90f, 0.22f, 1.0f);
    private static final int[] ALL_TAB_IDS = new int[]{
            R.id.nav_record, R.id.nav_budget, R.id.nav_assets, R.id.nav_details, R.id.nav_stats
    };


    // 导出功能保留在此处作为备份逻辑
    private final ActivityResultLauncher<String> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"),
            uri -> {
                if (uri != null) {
                    // 复用共享数据库线程池，避免零散 new Thread 与 Activity 泄漏
                    final android.content.Context appCtx = getApplicationContext();
                    final List<AssetAccount> assetsSnapshot = allAssets != null ? new ArrayList<>(allAssets) : new ArrayList<>();
                    com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
                        try {
                            // 查询出全量账单、存钱目标（避免多账本单账本视图下漏导出）
                            com.example.budgetapp.database.AppDatabase db = com.example.budgetapp.database.AppDatabase.getDatabase(appCtx);
                            List<Transaction> fullTransactions = db.transactionDao().getAllTransactionsSync();
                            List<com.example.budgetapp.database.Goal> allGoals = db.goalDao().getAllGoalsSync();

                            // 导出时加上 allGoals 参数
                            BackupManager.exportToZip(appCtx, uri, fullTransactions, assetsSnapshot, allGoals);

                            runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    Toast.makeText(MainActivity.this, "导出成功", Toast.LENGTH_SHORT).show();
                                }
                            });
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    Toast.makeText(MainActivity.this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            });
                        }
                    });
                }
            }
    );

    // 导入功能保留在此处作为备份逻辑
    private final ActivityResultLauncher<String[]> importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        BackupData data = BackupManager.importFromZip(this, uri);
                        
                        int recordCount = 0;
                        int assetCount = 0;

                        if (data.records != null && !data.records.isEmpty()) {
                            for (Transaction t : data.records) {
                                Transaction newT = t; 
                                newT.id = 0; 
                                financeViewModel.addTransaction(newT);
                            }
                            recordCount = data.records.size();
                        }

                        if (data.assets != null && !data.assets.isEmpty()) {
                            for (AssetAccount a : data.assets) {
                                AssetAccount newA = a;
                                newA.id = 0; 
                                financeViewModel.addAsset(newA);
                            }
                            assetCount = data.assets.size();
                        }

                        if (recordCount > 0 || assetCount > 0) {
                            Toast.makeText(this, 
                                String.format("成功导入: %d条账单, %d个资产", recordCount, assetCount), 
                                Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(this, "备份文件中未发现数据", Toast.LENGTH_SHORT).show();
                        }

                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 统一通过 ThemeConfig 应用深浅色 / 自定义背景 / Miuix 模式
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        ThemeConfig.applyNightMode(this);

        super.onCreate(savedInstanceState);

        // 【关键新增】允许内容延伸到状态栏和导航栏区域
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        // 【关键新增】：强制状态栏颜色为透明，确保自定义图片能完美沉浸到状态栏区域
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);

        financeViewModel = new ViewModelProvider(this).get(FinanceViewModel.class);

        attachedMiuixMode = ThemeConfig.isMiuixMode(this);
        attachedMiuixColorMode = ThemeConfig.getMiuixColorMode(this);
        attachedMiuixTopBarStyle = ThemeConfig.getMiuixTopBarStyle(this);
        attachedMiuixCustomBgSig = ThemeConfig.getMiuixCustomBgStateSignature(this);

        Intent launchIntent = getIntent();
        String widgetAction = launchIntent != null
                ? launchIntent.getStringExtra(com.example.budgetapp.widget.MiuixWidgetEngine.EXTRA_WIDGET_ACTION)
                : null;
        boolean isQuickWidgetLaunch = widgetAction != null && !widgetAction.isEmpty();
        com.example.budgetapp.miuix.MiuixLaunchMaskHelper.installOnColdStart(
                this,
                savedInstanceState == null,
                isQuickWidgetLaunch
        );

        setContentView(R.layout.activity_main);

        if (attachedMiuixMode) {
            MiuixViewStyler.applySystemBars(this);
        }
        
        financeViewModel.getAllAssets().observe(this, assets -> {
            this.allAssets = assets;
        });

        financeViewModel.getAllLedgers().observe(this, ledgers -> {
            this.allLedgers = ledgers != null ? ledgers : new ArrayList<>();
            updateRecordTabLedgerLabel();
        });

        financeViewModel.getMultiLedgerEnabled().observe(this, enabled -> {
            this.multiLedgerEnabled = Boolean.TRUE.equals(enabled);
            updateRecordTabLedgerLabel();
        });

        financeViewModel.getActiveLedgerId().observe(this, ledgerId -> {
            this.activeLedgerId = ledgerId != null ? ledgerId : com.example.budgetapp.util.LedgerManager.DEFAULT_LEDGER_ID;
            updateRecordTabLedgerLabel();
        });

        LinearLayout rootLayout = findViewById(R.id.root_layout);
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);

        // 初始化时应用背景
        applyCustomBackground();

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (attachedMiuixMode) {
                v.setPadding(0, 0, 0, 0);
            } else {
                v.setPadding(0, insets.top, 0, 0);
            }
            updateMiuixStatusBarBlur(rootLayout, insets.top);
            return windowInsets;
        });

        ViewCompat.setOnApplyWindowInsetsListener(bottomNav, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        AssistantConfig config = new AssistantConfig(this);
        boolean showAssets = config.isAssetsEnabled();
        boolean showDetails = config.isDetailsEnabled(); // 新增

        bottomNav.getMenu().findItem(R.id.nav_assets).setVisible(showAssets);
        bottomNav.getMenu().findItem(R.id.nav_details).setVisible(showDetails); // 新增

        // 在 Miuix 模式下，自动对原 Fragment 根布局应用 Miuix 视觉风格与底部留白（每个 Tab 仅执行一次）
        if (attachedMiuixMode) {
            getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                    new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                        @Override
                        public void onFragmentViewCreated(
                                @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                                @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                                @androidx.annotation.NonNull View v,
                                @androidx.annotation.Nullable Bundle savedInstanceState) {
                            if (isMainTabFragment(f)
                                    && !(v instanceof androidx.compose.ui.platform.ComposeView)
                                    && v.getId() != R.id.miuix_record_page
                                    && !"miuix_compose_module_page".equals(v.getTag())) {
                                MiuixViewStyler.applyToFragmentRoot(MainActivity.this, v);
                            }
                        }
                    }, false
            );
        }

        // 【新增】读取默认页面设置并跳转（旋转/重建时优先恢复原 Tab）
        int defaultPage = prefs.getInt("default_page", 0); // 0 = 记账
        int targetNavId = R.id.nav_record; // 默认记账页面

        switch (defaultPage) {
            case 0: // 记账
                targetNavId = R.id.nav_record;
                break;
            case 1: // 明细
                targetNavId = R.id.nav_details;
                break;
            case 2: // 预算
                targetNavId = R.id.nav_budget;
                break;
            case 3: // 资产
                targetNavId = R.id.nav_assets;
                break;
            case 4: // 统计
                targetNavId = R.id.nav_stats;
                break;
        }
        if (savedInstanceState != null) {
            targetNavId = savedInstanceState.getInt("current_tab_id", targetNavId);
        }

        initMainTabs(targetNavId);
        rootLayout.postDelayed(this::prewarmMainTabs, 260L);

        // Miuix 模式：隐藏传统底栏，启用澎湃悬浮导航栏 (FloatingNavigationBar)
        androidx.compose.ui.platform.ComposeView miuixNavView = findViewById(R.id.miuix_floating_nav);
        if (attachedMiuixMode && miuixNavView != null) {
            bottomNav.setVisibility(View.GONE);
            miuixNavView.setVisibility(View.VISIBLE);
            boolean isBudgetEnabled = getSafeBoolean(prefs, "is_budget_enabled", false);
            miuixFloatingNavController = MiuixFloatingNavController.attach(
                    miuixNavView,
                    rootLayout,
                    targetNavId,
                    attachedMiuixColorMode,
                    isBudgetEnabled,
                    showAssets,
                    showDetails,
                    destId -> switchToTab(destId, true)
            );
            miuixFloatingNavController.setOnSelectLedgerListener(ledgerId -> {
                if (financeViewModel != null) {
                    financeViewModel.selectLedger(ledgerId);
                }
            });
            miuixFloatingNavController.updateLedgerState(multiLedgerEnabled, activeLedgerId, allLedgers);
        }

        isSyncingBottomNav = true;
        bottomNav.setSelectedItemId(targetNavId);
        isSyncingBottomNav = false;

        bottomNav.setOnItemSelectedListener(item -> {
            if (isSyncingBottomNav) return true;
            // 添加触摸振动反馈
            com.example.budgetapp.util.HapticUtils.tap(bottomNav);

            if (item.getItemId() != currentTabId) {
                switchToTab(item.getItemId(), true);
                return true;
            }
            return false;
        });

        bottomNav.post(() -> {
            // 1. 记账: 开启多账本时，跨 Tab 长按进入多账本管理页（复用 Miuix 管理页）
            View recordTab = bottomNav.findViewById(R.id.nav_record);
            if (recordTab != null) {
                recordTab.setOnLongClickListener(v -> {
                    if (com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(MainActivity.this)) {
                        com.example.budgetapp.util.HapticUtils.longPress(v);
                        com.example.budgetapp.miuix.CardSourceBounds bounds =
                                com.example.budgetapp.miuix.CardSourceBounds.fromView(v, 24f);
                        com.example.budgetapp.miuix.MiuixLedgerManagerActivity.startFromBounds(MainActivity.this, bounds);
                    }
                    return true;
                });
            }

            // 2. 统计: 极简模式跳转设置，否则仅屏蔽默认提示
            View statsTab = bottomNav.findViewById(R.id.nav_stats);
            if (statsTab != null) {
                statsTab.setOnLongClickListener(v -> {
                    boolean isMinimalist = getSafeBoolean(prefs, "minimalist_mode", false);

                    if (isMinimalist) {
                        com.example.budgetapp.miuix.CardSourceBounds bounds =
                                com.example.budgetapp.miuix.CardSourceBounds.fromView(v, 24f);
                        Intent intent = new Intent(MainActivity.this, SettingsActivity.class);
                        if (bounds != null) {
                            bounds.writeToIntent(intent);
                        }
                        startActivity(intent);
                        if (bounds != null) {
                            com.example.budgetapp.miuix.CardSourceBounds.disableActivityTransition(MainActivity.this, true);
                        }
                    }
                    return true;
                });
            }

            // 3. 资产: 屏蔽默认长按提示
            View assetsTab = bottomNav.findViewById(R.id.nav_assets);
            if (assetsTab != null) {
                assetsTab.setOnLongClickListener(v -> true);
            }

            // 4. 明细: 屏蔽默认长按提示
            View detailsTab = bottomNav.findViewById(R.id.nav_details);
            if (detailsTab != null) {
                detailsTab.setOnLongClickListener(v -> true);
            }
        });

        // 【新增】拦截返回手势逻辑
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (currentTabId == R.id.nav_budget) {
                    switchToTab(R.id.nav_record, true);
                } else {
                    finish();
                }
            }
        });

        checkPermissions();
        updateRecordTabLedgerLabel();
        maybeLaunchOnboarding();
        handleWidgetTargetTabIntent(getIntent());
        scheduleIdleTabWarmup();
    }

    /**
     * 首页首帧绘制完毕后，趁主线程空闲静默预热明细与统计模块的当前周期缓存，
     * 让用户首次点击底部「明细 / 统计」Tab 直接命中内存缓存秒出数据。
     */
    private void scheduleIdleTabWarmup() {
        final android.content.Context appCtx = getApplicationContext();
        android.os.Looper.myQueue().addIdleHandler(() -> {
            com.example.budgetapp.ui.DetailsPeriodPagerAdapter.warmCurrentPeriodAsync(appCtx);
            com.example.budgetapp.ui.StatsFragment.warmCurrentPeriodAsync(appCtx);
            return false; // 仅执行一次
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleWidgetTargetTabIntent(intent);
    }

    private void handleWidgetTargetTabIntent(Intent intent) {
        if (intent == null) return;
        final String action = intent.getStringExtra(com.example.budgetapp.widget.MiuixWidgetEngine.EXTRA_WIDGET_ACTION);
        final int targetTab = intent.getIntExtra(com.example.budgetapp.widget.MiuixWidgetEngine.EXTRA_WIDGET_TARGET_TAB, 0);
        if (action == null && targetTab == 0) return;

        intent.removeExtra(com.example.budgetapp.widget.MiuixWidgetEngine.EXTRA_WIDGET_ACTION);
        intent.removeExtra(com.example.budgetapp.widget.MiuixWidgetEngine.EXTRA_WIDGET_TARGET_TAB);

        View decor = getWindow() != null ? getWindow().getDecorView() : null;
        Runnable dispatch = () -> {
            if (isFinishing() || isDestroyed()) return;
            if (com.example.budgetapp.widget.MiuixWidgetEngine.ACTION_QUICK_RECORD.equals(action)) {
                com.example.budgetapp.miuix.MiuixRecordEditorActivity.startForNew(
                        MainActivity.this, java.time.LocalDate.now());
                return;
            }
            if (com.example.budgetapp.widget.MiuixWidgetEngine.ACTION_AI_CHAT.equals(action)) {
                if (com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(this)) {
                    android.widget.Toast.makeText(this, "当前为纯本地模式，已隐藏 AI 记账功能", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                startActivity(new Intent(MainActivity.this, com.example.budgetapp.ui.AiChatActivity.class));
                return;
            }
            if (com.example.budgetapp.widget.MiuixWidgetEngine.ACTION_REIMBURSE.equals(action)) {
                startActivity(new Intent(MainActivity.this, com.example.budgetapp.miuix.MiuixReimburseActivity.class));
                return;
            }
            if (com.example.budgetapp.widget.MiuixWidgetEngine.ACTION_AUTO_RENEWAL.equals(action)) {
                startActivity(new Intent(MainActivity.this, com.example.budgetapp.ui.AutoRenewalActivity.class));
                return;
            }
            if (com.example.budgetapp.widget.MiuixWidgetEngine.ACTION_FINANCIAL_REPORT.equals(action)) {
                startActivity(new Intent(MainActivity.this, com.example.budgetapp.miuix.MiuixFinancialReportActivity.class));
                return;
            }
            if (targetTab == R.id.nav_record
                    || targetTab == R.id.nav_budget
                    || targetTab == R.id.nav_assets
                    || targetTab == R.id.nav_details
                    || targetTab == R.id.nav_stats) {
                switchToTab(targetTab, false);
            }
        };
        if (decor != null) {
            decor.post(dispatch);
        } else {
            dispatch.run();
        }
    }

    private void maybeLaunchOnboarding() {
        if (com.example.budgetapp.miuix.MiuixOnboardingActivity.isCompleted(this)) {
            return;
        }
        final android.content.Context appCtx = getApplicationContext();
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                int count = com.example.budgetapp.database.AppDatabase
                        .getDatabase(appCtx)
                        .transactionDao()
                        .getTotalCountSync();
                if (count > 0) {
                    // 老用户升级已有历史数据，静默标记已完成引导，不打扰
                    com.example.budgetapp.miuix.MiuixOnboardingActivity.markCompleted(appCtx);
                } else {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            com.example.budgetapp.miuix.MiuixOnboardingActivity.start(MainActivity.this, false);
                        }
                    });
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    private void scheduleCoachMarkCheck() {
        if (!com.example.budgetapp.miuix.MiuixOnboardingActivity.isCompleted(this)) return;
        View root = findViewById(R.id.root_layout);
        if (root == null) return;
        final int targetTab = currentTabId;
        root.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed() && currentTabId == targetTab) {
                com.example.budgetapp.miuix.MiuixCoachMarkHelper.maybeShowForTab(MainActivity.this, currentTabId);
            }
        }, 420L);
    }

    private void updateRecordTabLedgerLabel() {
        String label = com.example.budgetapp.util.LedgerManager.resolveRecordTabLabel(
                multiLedgerEnabled, activeLedgerId, allLedgers
        );
        if (miuixFloatingNavController != null) {
            miuixFloatingNavController.setRecordTabLabel(label);
            miuixFloatingNavController.updateLedgerState(multiLedgerEnabled, activeLedgerId, allLedgers);
        }
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        if (bottomNav != null && bottomNav.getMenu() != null) {
            android.view.MenuItem recordItem = bottomNav.getMenu().findItem(R.id.nav_record);
            if (recordItem != null && !TextUtils.equals(recordItem.getTitle(), label)) {
                recordItem.setTitle(label);
            }
        }
    }

    // 【修改】应用自定义背景（完美保留原有透明度适配逻辑，仅新增日/夜双图片判断）
    private void applyCustomBackground() {
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        int themeMode = ThemeConfig.getThemeMode(this);
        View rootLayout = findViewById(R.id.root_layout);
        View navHostFragment = findViewById(R.id.nav_host_fragment); // 获取碎片容器

        // 🌟 获取底栏
        com.google.android.material.bottomnavigation.BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);

        if (rootLayout == null) return;

        if (attachedMiuixMode) {
            MiuixViewStyler.Palette palette = MiuixViewStyler.resolvePalette(this);
            String targetUriStr = ThemeConfig.resolveActiveMiuixCustomBgUri(this);
            if (targetUriStr != null) {
                try {
                    android.net.Uri uri = android.net.Uri.parse(targetUriStr);
                    java.io.InputStream inputStream = getContentResolver().openInputStream(uri);
                    android.graphics.drawable.Drawable drawable =
                            android.graphics.drawable.Drawable.createFromStream(inputStream, uri.toString());
                    if (inputStream != null) inputStream.close();
                    if (drawable != null) {
                        rootLayout.setBackground(drawable);
                        com.example.budgetapp.miuix.MiuixWallpaperGlass.getBlurredWallpaper(this);
                        if (navHostFragment != null) {
                            navHostFragment.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                        }
                        return;
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            rootLayout.setBackgroundColor(palette.getBackground());
            if (navHostFragment != null) {
                navHostFragment.setBackgroundColor(palette.getBackground());
            }
            return;
        }

        if (themeMode == 3) { // 3 代表开启了自定义背景
            // 🌟 【修改部分开始】：智能获取应该加载日间还是夜间的图片
            String dayUriStr = prefs.getString("custom_bg_day_uri", null);
            String nightUriStr = prefs.getString("custom_bg_night_uri", null);
            String targetUriStr = null;

            if (dayUriStr != null && nightUriStr == null) {
                targetUriStr = dayUriStr; // 只有日间
            } else if (nightUriStr != null && dayUriStr == null) {
                targetUriStr = nightUriStr; // 只有夜间
            } else if (dayUriStr != null && nightUriStr != null) {
                // 两个都有，判断当前系统是否为暗黑模式
                int currentNightMode = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
                if (currentNightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES) {
                    targetUriStr = nightUriStr;
                } else {
                    targetUriStr = dayUriStr;
                }
            }
            // 🌟 【修改部分结束】

            if (targetUriStr != null) {
                try {
                    android.net.Uri uri = android.net.Uri.parse(targetUriStr);
                    java.io.InputStream inputStream = getContentResolver().openInputStream(uri);
                    android.graphics.drawable.Drawable drawable =
                            android.graphics.drawable.Drawable.createFromStream(inputStream, uri.toString());

                    // 设置为根布局背景
                    rootLayout.setBackground(drawable);

                    // 【动态透明】：保留你原本的逻辑，把顶层容器的透明度调成 100% (完全透明)
                    if (navHostFragment != null) {
                        navHostFragment.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                    }

                    // 🌟 【保留原有】：底栏设置透明度 (Alpha: 230)
                    if (bottomNav != null && bottomNav.getBackground() != null) {
                        bottomNav.getBackground().mutate().setAlpha(230);
                    }

                    if (inputStream != null) inputStream.close();
                } catch (Exception e) {
                    e.printStackTrace();
                    rootLayout.setBackgroundResource(R.color.bar_background);
                    if (navHostFragment != null) navHostFragment.setBackgroundResource(R.color.white);
                    // 异常时恢复底栏透明度
                    if (bottomNav != null && bottomNav.getBackground() != null) bottomNav.getBackground().mutate().setAlpha(255);
                }
            } else {
                // 如果开启了自定义背景，但用户把两张图都"清除"了，则恢复系统默认
                rootLayout.setBackgroundResource(R.color.bar_background);
                if (navHostFragment != null) navHostFragment.setBackgroundResource(R.color.white);
                if (bottomNav != null && bottomNav.getBackground() != null) bottomNav.getBackground().mutate().setAlpha(255);
            }
        } else {
            // 如果不是自定义背景模式，恢复系统默认颜色
            rootLayout.setBackgroundResource(R.color.bar_background);
            if (navHostFragment != null) {
                navHostFragment.setBackgroundResource(R.color.white);
            }

            // 🌟 【保留原有】：恢复底栏 100% 不透明度
            if (bottomNav != null && bottomNav.getBackground() != null) {
                bottomNav.getBackground().mutate().setAlpha(255);
            }
        }
    }

    private void checkPermissions() {
        AssistantConfig config = new AssistantConfig(this);

        if (config.isEnabled() && !isAccessibilitySettingsOn()) {
            showPermissionDialog("开启屏幕同步助手",
                    "为了提取屏幕上的支付金额，请开启‘记账屏幕同步助手’。",
                    Settings.ACTION_ACCESSIBILITY_SETTINGS);
        }
//        else if (config.isRefundEnabled() && !isNotificationListenerEnabled()) {
//            showPermissionDialog("开启退款监听",
//                    "为了监听微信/支付宝的退款通知，请授予‘通知使用权’。",
//                    Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
//        }
        else if (config.isEnabled() && !Settings.canDrawOverlays(this)) {
            showPermissionDialog("开启悬浮窗权限",
                    "为了在记账时显示确认弹窗，请授予‘显示在其他应用上层’权限。",
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
        }
    }

    private void showPermissionDialog(String title, String message, String action) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_permission_request, null);
        builder.setView(view);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            // 背景透明以显示圆角
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        // 绑定数据
        TextView tvTitle = view.findViewById(R.id.tv_permission_title);
        TextView tvMessage = view.findViewById(R.id.tv_permission_message);
        tvTitle.setText(title);
        tvMessage.setText(message);

        // 取消按钮
        view.findViewById(R.id.btn_cancel_permission).setOnClickListener(v -> dialog.dismiss());

        // 去授权按钮
        view.findViewById(R.id.btn_grant_permission).setOnClickListener(v -> {
            try {
                Intent intent = new Intent(action);
                if (Settings.ACTION_MANAGE_OVERLAY_PERMISSION.equals(action)) {
                    intent.setData(Uri.parse("package:" + getPackageName()));
                }
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "无法打开设置页，请手动前往设置", Toast.LENGTH_LONG).show();
            }
            dialog.dismiss();
        });

        dialog.show();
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

    private boolean isNotificationListenerEnabled() {
        String pkgName = getPackageName();
        final String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (!TextUtils.isEmpty(flat)) {
            final String[] names = flat.split(":");
            for (String name : names) {
                final ComponentName cn = ComponentName.unflattenFromString(name);
                if (cn != null) {
                    if (TextUtils.equals(pkgName, cn.getPackageName())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // 已移除旧的 toggleNightMode 方法，因为现在由 SettingsActivity 统一管理

    private void showBackupOptions() {
        String[] options = {"导出数据", "导入数据"};
        new AlertDialog.Builder(this)
                .setTitle("数据备份与恢复")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                        String timeStr = sdf.format(new Date()).replace(":", "-"); 
                        String fileName = "柏芸记账 " + timeStr + ".zip";
                        exportLauncher.launch(fileName);
                    }
                    else {
                        importLauncher.launch(new String[]{"application/zip"});
                    }
                })
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();

        // 若主题模式在 Miuix 与传统 XML 之间切换，或 Miuix 配色/标题栏样式变化，立即重建 MainActivity
        boolean nowMiuix = ThemeConfig.isMiuixMode(this);
        int nowColorMode = ThemeConfig.getMiuixColorMode(this);
        int nowTopBarStyle = ThemeConfig.getMiuixTopBarStyle(this);
        String nowCustomBgSig = ThemeConfig.getMiuixCustomBgStateSignature(this);
        if (nowMiuix != attachedMiuixMode
                || (nowMiuix && (nowColorMode != attachedMiuixColorMode
                || nowTopBarStyle != attachedMiuixTopBarStyle
                || !nowCustomBgSig.equals(attachedMiuixCustomBgSig)))) {
            recreate();
            return;
        }

        // 若上次自动同步因断网或后台被杀未完成，回到前台后自动补传
        BackupManager.flushPendingAutoUploadIfNeeded(this);

        // 【周期记账】检查并激活到期的周期账单（复用共享后台线程池，避免每次 onResume 新建 OS 线程）
        final android.content.Context appCtx = getApplicationContext();
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                com.example.budgetapp.util.RecurringTransactionManager.activatePendingTransactions(appCtx);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        if (attachedMiuixMode) {
            applyCustomBackground();
            if (miuixFloatingNavController != null) {
                SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
                AssistantConfig config = new AssistantConfig(this);
                boolean isBudgetEnabled = getSafeBoolean(prefs, "is_budget_enabled", false);
                miuixFloatingNavController.updateState(
                        nowColorMode,
                        isBudgetEnabled,
                        config.isAssetsEnabled(),
                        config.isDetailsEnabled()
                );
            }
            scheduleCoachMarkCheck();
            return;
        }

        // 【新增】每次回到主界面时，检查并刷新背景
        applyCustomBackground();

        // 动态控制"预算"菜单栏是否显示
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        if (bottomNav != null) {
            SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
            boolean isBudgetEnabled = getSafeBoolean(prefs, "is_budget_enabled", false);

            // 如果菜单里找到了 nav_budget，就根据开关状态决定它的隐藏/显示
            if (bottomNav.getMenu().findItem(R.id.nav_budget) != null) {
                bottomNav.getMenu().findItem(R.id.nav_budget).setVisible(isBudgetEnabled);
            }
        }
        scheduleCoachMarkCheck();
    }

    // ================== 新增：安全读取 SharedPreferences 的兼容方法 ==================
    private int getSafeInt(SharedPreferences prefs, String key, int defValue) {
        try {
            return prefs.getInt(key, defValue);
        } catch (ClassCastException e) {
            // 如果遇到了 String 类型的老数据，尝试强转并自动修复为 Int
            try {
                int val = Integer.parseInt(prefs.getString(key, String.valueOf(defValue)));
                prefs.edit().putInt(key, val).apply(); // 自动修复本地数据
                return val;
            } catch (Exception ex) {
                return defValue;
            }
        }
    }

    private boolean getSafeBoolean(SharedPreferences prefs, String key, boolean defValue) {
        try {
            return prefs.getBoolean(key, defValue);
        } catch (ClassCastException e) {
            // 如果遇到了 String 类型的老数据，尝试强转并自动修复为 Boolean
            try {
                boolean val = Boolean.parseBoolean(prefs.getString(key, String.valueOf(defValue)));
                prefs.edit().putBoolean(key, val).apply(); // 自动修复本地数据
                return val;
            } catch (Exception ex) {
                return defValue;
            }
        }
    }
    // ==============================================================================

    /**
     * 切换到记账页面（供其他 Fragment 调用）
     */
    public void switchToRecordPage() {
        switchToTab(R.id.nav_record, true);
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("current_tab_id", currentTabId);
    }

    private boolean isMainTabFragment(androidx.fragment.app.Fragment f) {
        return f instanceof com.example.budgetapp.ui.RecordFragment
                || f instanceof com.example.budgetapp.ui.BudgetFragment
                || f instanceof com.example.budgetapp.ui.AssetsFragment
                || f instanceof com.example.budgetapp.ui.DetailsFragment
                || f instanceof com.example.budgetapp.ui.StatsFragment;
    }

    private String getTabTag(int tabId) {
        if (tabId == R.id.nav_record) return "main_tab_record";
        if (tabId == R.id.nav_budget) return "main_tab_budget";
        if (tabId == R.id.nav_assets) return "main_tab_assets";
        if (tabId == R.id.nav_details) return "main_tab_details";
        if (tabId == R.id.nav_stats) return "main_tab_stats";
        return "main_tab_record";
    }

    private androidx.fragment.app.Fragment createTabFragment(int tabId) {
        if (tabId == R.id.nav_budget) return new com.example.budgetapp.ui.BudgetFragment();
        if (tabId == R.id.nav_assets) return new com.example.budgetapp.ui.AssetsFragment();
        if (tabId == R.id.nav_details) return new com.example.budgetapp.ui.DetailsFragment();
        if (tabId == R.id.nav_stats) return new com.example.budgetapp.ui.StatsFragment();
        return new com.example.budgetapp.ui.RecordFragment();
    }

    private void initMainTabs(int initialTabId) {
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        androidx.fragment.app.FragmentTransaction tx = fm.beginTransaction();
        for (int tabId : ALL_TAB_IDS) {
            androidx.fragment.app.Fragment existing = fm.findFragmentByTag(getTabTag(tabId));
            if (existing != null && tabId != initialTabId) {
                tx.hide(existing);
                tx.setMaxLifecycle(existing, androidx.lifecycle.Lifecycle.State.STARTED);
            }
        }
        androidx.fragment.app.Fragment target = fm.findFragmentByTag(getTabTag(initialTabId));
        if (target == null) {
            target = createTabFragment(initialTabId);
            tx.add(R.id.nav_host_fragment, target, getTabTag(initialTabId));
        } else {
            tx.show(target);
        }
        tx.setMaxLifecycle(target, androidx.lifecycle.Lifecycle.State.RESUMED);
        tx.commitNowAllowingStateLoss();
        currentTabId = initialTabId;
    }

    private void prewarmMainTabs() {
        if (isFinishing() || isDestroyed()) return;
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) return;

        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        AssistantConfig config = new AssistantConfig(this);
        boolean isBudgetEnabled = getSafeBoolean(prefs, "is_budget_enabled", false);
        boolean showAssets = config.isAssetsEnabled();
        boolean showDetails = config.isDetailsEnabled();

        androidx.fragment.app.FragmentTransaction tx = fm.beginTransaction();
        boolean addedAny = false;
        for (int tabId : ALL_TAB_IDS) {
            if (tabId == currentTabId) continue;
            if (tabId == R.id.nav_budget && !isBudgetEnabled) continue;
            if (tabId == R.id.nav_assets && !showAssets) continue;
            if (tabId == R.id.nav_details && !showDetails) continue;
            if (fm.findFragmentByTag(getTabTag(tabId)) == null) {
                androidx.fragment.app.Fragment frag = createTabFragment(tabId);
                tx.add(R.id.nav_host_fragment, frag, getTabTag(tabId));
                tx.hide(frag);
                tx.setMaxLifecycle(frag, androidx.lifecycle.Lifecycle.State.STARTED);
                addedAny = true;
            }
        }
        if (addedAny) {
            tx.commitAllowingStateLoss();
        }
    }

    private void switchToTab(int destId, boolean animate) {
        if (destId == currentTabId) return;
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) return;

        if (activeTabAnimator != null) {
            activeTabAnimator.cancel();
            activeTabAnimator = null;
        }

        final int outgoingId = currentTabId;
        final androidx.fragment.app.Fragment outgoingFrag =
                outgoingId != -1 ? fm.findFragmentByTag(getTabTag(outgoingId)) : null;

        // 清理所有非当前参与动画的残留 Tab，防止快速连续切换导致视图叠加
        androidx.fragment.app.FragmentTransaction cleanupTx = fm.beginTransaction();
        boolean needCleanup = false;
        for (int tabId : ALL_TAB_IDS) {
            androidx.fragment.app.Fragment f = fm.findFragmentByTag(getTabTag(tabId));
            if (f != null) {
                View v = f.getView();
                if (v != null) {
                    v.animate().cancel();
                }
                if (tabId != outgoingId && tabId != destId && !f.isHidden()) {
                    if (v != null) {
                        v.setVisibility(View.GONE);
                        v.setAlpha(1f);
                        v.setTranslationX(0f);
                        v.setScaleX(1f);
                        v.setScaleY(1f);
                        resetTabHeaderViews(v, tabId);
                    }
                    cleanupTx.hide(f);
                    cleanupTx.setMaxLifecycle(f, androidx.lifecycle.Lifecycle.State.STARTED);
                    needCleanup = true;
                }
            }
        }
        if (needCleanup) {
            cleanupTx.commitNowAllowingStateLoss();
        }

        View container = findViewById(R.id.nav_host_fragment);
        final float width = container != null && container.getWidth() > 0
                ? container.getWidth()
                : getResources().getDisplayMetrics().widthPixels;
        final boolean forward = getMiuixTabOrderIndex(destId) >= getMiuixTabOrderIndex(outgoingId);

        androidx.fragment.app.Fragment incomingFrag = fm.findFragmentByTag(getTabTag(destId));
        // 在 show 之前先把 incomingView 放到屏幕外侧、标题就位在屏幕原地，杜绝首帧闪烁与空白标题
        if (incomingFrag != null && incomingFrag.getView() != null && animate) {
            View preView = incomingFrag.getView();
            preView.setAlpha(1f);
            preView.setScaleX(1f);
            preView.setScaleY(1f);
            float preX = forward ? (width - 1f) : -(width - 1f);
            preView.setTranslationX(preX);
            java.util.List<View> preHeaders = collectTabHeaderViews(preView, destId);
            disableClippingForHeaders(preHeaders, preView);
            for (View h : preHeaders) {
                h.setAlpha(1f);
                h.setTranslationX(-preX);
            }
        }
        androidx.fragment.app.FragmentTransaction tx = fm.beginTransaction();
        if (incomingFrag == null) {
            incomingFrag = createTabFragment(destId);
            tx.add(R.id.nav_host_fragment, incomingFrag, getTabTag(destId));
        } else {
            tx.show(incomingFrag);
        }
        tx.setMaxLifecycle(incomingFrag, androidx.lifecycle.Lifecycle.State.RESUMED);
        if (outgoingFrag != null && outgoingFrag != incomingFrag) {
            tx.setMaxLifecycle(outgoingFrag, androidx.lifecycle.Lifecycle.State.STARTED);
            if (!animate) {
                tx.hide(outgoingFrag);
            }
        }
        tx.commitNowAllowingStateLoss();

        currentTabId = destId;

        if (miuixFloatingNavController != null) {
            miuixFloatingNavController.setSelectedDestination(destId);
        }
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        if (bottomNav != null && bottomNav.getSelectedItemId() != destId) {
            isSyncingBottomNav = true;
            bottomNav.setSelectedItemId(destId);
            isSyncingBottomNav = false;
        }

        if (!animate) {
            View iv = incomingFrag.getView();
            if (iv != null) {
                iv.setVisibility(View.VISIBLE);
                iv.setAlpha(1f);
                iv.setTranslationX(0f);
                iv.setScaleX(1f);
                iv.setScaleY(1f);
                resetTabHeaderViews(iv, destId);
            }
            scheduleCoachMarkCheck();
            return;
        }

        final View incomingView = incomingFrag.getView();
        final View outgoingView = (outgoingFrag != null && outgoingFrag != incomingFrag)
                ? outgoingFrag.getView() : null;
        if (incomingView == null) return;

        if (container instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) container).setClipChildren(false);
        }

        final java.util.List<View> incomingHeaders = collectTabHeaderViews(incomingView, destId);
        final java.util.List<View> outgoingHeaders = outgoingView != null
                ? collectTabHeaderViews(outgoingView, outgoingId)
                : java.util.Collections.emptyList();

        // 关闭标题祖先容器的 clipChildren，保证原地固定的目标标题从第 0 帧起完整绘制不裁切
        disableClippingForHeaders(incomingHeaders, incomingView);
        if (outgoingView != null) {
            disableClippingForHeaders(outgoingHeaders, outgoingView);
        }

        incomingView.animate().cancel();
        incomingView.setVisibility(View.VISIBLE);
        incomingView.setAlpha(1f);
        incomingView.setScaleX(1f);
        incomingView.setScaleY(1f);
        incomingView.bringToFront();
        float initInX = forward ? (width - 1f) : -(width - 1f);
        incomingView.setTranslationX(initInX);
        // 第 0 帧直接切换为目的页标题并原地固定（同步澎湃时钟），下方内容整屏横滑
        for (View h : incomingHeaders) {
            h.setAlpha(1f);
            h.setTranslationX(-initInX);
        }

        if (outgoingView != null) {
            outgoingView.animate().cancel();
            outgoingView.setVisibility(View.VISIBLE);
            outgoingView.setAlpha(1f);
            outgoingView.setScaleX(1f);
            outgoingView.setScaleY(1f);
            outgoingView.setTranslationX(0f);
            for (View h : outgoingHeaders) {
                h.setAlpha(0f);
                h.setTranslationX(0f);
            }
        }

        final boolean liveGlassActive = attachedMiuixMode && ThemeConfig.isMiuixCustomBgActive(MainActivity.this);
        if (liveGlassActive) {
            com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(incomingView);
            if (outgoingView != null) {
                com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(outgoingView);
            }
        }

        // 单一 ValueAnimator 驱动大画布整屏无缝平移（260ms）
        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(260L);
        animator.setInterpolator(TAB_TRANSITION_INTERPOLATOR);
        animator.addUpdateListener(anim -> {
            float progress = (float) anim.getAnimatedValue();
            float outX = forward ? (-width * progress) : (width * progress);
            float inX = forward ? ((width - 1f) * (1f - progress)) : (-(width - 1f) * (1f - progress));
            incomingView.setTranslationX(inX);
            if (outgoingView != null) {
                outgoingView.setTranslationX(outX);
            }
            for (View h : incomingHeaders) {
                h.setTranslationX(-inX);
            }
            if (liveGlassActive) {
                com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(incomingView);
                if (outgoingView != null) {
                    com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(outgoingView);
                }
            }
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            private void finishTransition() {
                if (activeTabAnimator == animator) {
                    activeTabAnimator = null;
                }
                incomingView.setTranslationX(0f);
                incomingView.setAlpha(1f);
                for (View h : incomingHeaders) {
                    h.setTranslationX(0f);
                    h.setAlpha(1f);
                }
                restoreClippingForHeaders(incomingHeaders, incomingView);
                if (container instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) container).setClipChildren(true);
                }
                if (liveGlassActive) {
                    com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(incomingView);
                }
                scheduleCoachMarkCheck();
                if (outgoingView != null && outgoingFrag != null) {
                    for (View h : outgoingHeaders) {
                        h.setTranslationX(0f);
                        h.setAlpha(1f);
                    }
                    restoreClippingForHeaders(outgoingHeaders, outgoingView);
                    if (outgoingId != currentTabId && !isFinishing() && !isDestroyed()) {
                        outgoingView.setVisibility(View.GONE);
                        outgoingView.setTranslationX(0f);
                        outgoingView.setAlpha(1f);
                        androidx.fragment.app.FragmentManager endFm = getSupportFragmentManager();
                        if (!endFm.isStateSaved() && outgoingFrag.isAdded() && !outgoingFrag.isHidden()) {
                            endFm.beginTransaction()
                                    .hide(outgoingFrag)
                                    .commitNowAllowingStateLoss();
                        }
                    } else {
                        outgoingView.setTranslationX(0f);
                        outgoingView.setAlpha(1f);
                    }
                }
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                finishTransition();
            }

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                finishTransition();
            }
        });
        activeTabAnimator = animator;
        animator.start();
    }

    private java.util.List<View> collectTabHeaderViews(View root, int tabId) {
        java.util.List<View> headers = new java.util.ArrayList<>();
        if (root == null) return headers;
        if (tabId == R.id.nav_record) {
            View topBar = root.findViewById(R.id.layout_top_bar);
            View monthLabel = root.findViewById(R.id.tv_month_label);
            if (topBar != null) headers.add(topBar);
            if (monthLabel != null) headers.add(monthLabel);
            return headers;
        }
        View titleView = root.findViewById(R.id.tv_top_title);
        if (titleView == null) return headers;
        Object tag = titleView.getTag();
        if ("miuix_header_actions_applied".equals(tag) && titleView.getParent() instanceof android.view.ViewGroup) {
            headers.add((View) titleView.getParent());
        } else if (titleView.getParent() instanceof android.widget.FrameLayout
                && titleView.getParent() != root) {
            android.widget.FrameLayout overlay = (android.widget.FrameLayout) titleView.getParent();
            for (int i = 0; i < overlay.getChildCount(); i++) {
                View child = overlay.getChildAt(i);
                int cid = child.getId();
                if (cid == R.id.scroll_view_details || cid == R.id.scroll_view_stats) continue;
                if (child.findViewById(R.id.scroll_view_details) != null
                        || child.findViewById(R.id.scroll_view_stats) != null) continue;
                if (child instanceof androidx.compose.ui.platform.ComposeView) continue;
                headers.add(child);
            }
        } else {
            headers.add(titleView);
        }
        return headers;
    }

    private void disableClippingForHeaders(java.util.List<View> headers, View fragmentRoot) {
        for (View h : headers) {
            android.view.ViewParent p = h.getParent();
            while (p instanceof android.view.ViewGroup) {
                android.view.ViewGroup vg = (android.view.ViewGroup) p;
                vg.setClipChildren(false);
                vg.setClipToPadding(false);
                if (vg == fragmentRoot) break;
                p = vg.getParent();
            }
        }
    }

    private void restoreClippingForHeaders(java.util.List<View> headers, View fragmentRoot) {
        for (View h : headers) {
            android.view.ViewParent p = h.getParent();
            while (p instanceof android.view.ViewGroup) {
                android.view.ViewGroup vg = (android.view.ViewGroup) p;
                vg.setClipChildren(true);
                if (vg == fragmentRoot) break;
                p = vg.getParent();
            }
        }
    }

    private void resetTabHeaderViews(View root, int tabId) {
        java.util.List<View> headers = collectTabHeaderViews(root, tabId);
        for (View h : headers) {
            h.setTranslationX(0f);
            h.setAlpha(1f);
        }
        restoreClippingForHeaders(headers, root);
    }

    private void updateMiuixStatusBarBlur(LinearLayout rootLayout, int statusBarTop) {
        if (rootLayout == null || !(rootLayout.getParent() instanceof android.widget.FrameLayout)) return;
        android.widget.FrameLayout outer = (android.widget.FrameLayout) rootLayout.getParent();
        View existing = outer.findViewWithTag("miuix_status_bar_blur");
        if (existing != null) {
            outer.removeView(existing);
        }
    }

    private int getMiuixTabOrderIndex(int destId) {
        if (destId == R.id.nav_record) return 0;
        if (destId == R.id.nav_budget) return 1;
        if (destId == R.id.nav_assets) return 2;
        if (destId == R.id.nav_details) return 3;
        if (destId == R.id.nav_stats) return 4;
        return 0;
    }

}
