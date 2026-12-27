package com.example.budgetapp.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Map;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.budgetapp.BackupData;
import com.example.budgetapp.BackupManager;
import com.example.budgetapp.R;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.ExternalImportHelper;
import com.example.budgetapp.viewmodel.FinanceViewModel;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class SettingsActivity extends AppCompatActivity {

    private FinanceViewModel financeViewModel;
    private List<Transaction> allTransactions = new ArrayList<>();
    private List<AssetAccount> allAssets = new ArrayList<>();
    private SwitchCompat switchMinimalist;
    private boolean attachedMiuixMode = false;

    // --- 查重辅助方法 开始 ---
    private boolean isDuplicateAsset(AssetAccount a, List<AssetAccount> existingList) {
        if (existingList == null || existingList.isEmpty()) return false;
        for (AssetAccount ext : existingList) {
            // 资产名称和类型一致即认为重复
            if (Objects.equals(ext.name, a.name) && ext.type == a.type) {
                return true;
            }
        }
        return false;
    }

    // 新增：用于选择自定义背景图片的 Launcher
    private final ActivityResultLauncher<String[]> pickCustomBgLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        // 获取持久化读取权限，保证应用重启后依然可以读取该图片
                        getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);

                        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
                        prefs.edit()
                                .putInt("theme_mode", 3) // 使用 3 代表自定义背景模式
                                .putString("custom_bg_uri", uri.toString())
                                .apply();

                        Toast.makeText(this, "自定义背景已保存，请返回主页查看", Toast.LENGTH_SHORT).show();
                    } catch (SecurityException e) {
                        e.printStackTrace();
                        Toast.makeText(this, "获取图片权限失败", Toast.LENGTH_SHORT).show();
                    }
                }
            }
    );

    // =========================================================
    // Verifin 导入 Launcher
    // =========================================================
    private final ActivityResultLauncher<String[]> importVerifinLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (financeViewModel == null) return;
                        BackupData data = BackupManager.importFromVerifin(this, uri, allAssets);
                        processImportedData(data, "Verifin");
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "Verifin 导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    // 1. 定义飞鸭记账导入的 Launcher
    private final ActivityResultLauncher<String[]> importFeiyaLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (financeViewModel == null) return;
                        BackupData data = BackupManager.importFromFeiya(this, uri, allAssets);
                        processImportedData(data, "飞鸭记账");
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "飞鸭记账导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    // 1. 定义咔皮记账导入 Launcher (与其它 Launcher 放在类的顶层)
    private final ActivityResultLauncher<String[]> importKapiLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (financeViewModel == null) return;
                        BackupData data = BackupManager.importFromKapi(this, uri, allAssets);
                        processImportedData(data, "咔皮记账");
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "咔皮记账导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private boolean isDuplicateTransaction(Transaction newTx, List<Transaction> existingList) {
        if (existingList == null || existingList.isEmpty()) return false;
        for (Transaction ext : existingList) {
            // 同一账本内时间、类型、金额、分类、备注完全一致视为重复
            if (ext.ledgerId == newTx.ledgerId &&
                    ext.date == newTx.date &&
                    ext.type == newTx.type &&
                    Math.abs(ext.amount - newTx.amount) < 0.01 &&
                    Objects.equals(ext.category, newTx.category) &&
                    Objects.equals(ext.subCategory, newTx.subCategory) &&
                    Objects.equals(ext.note, newTx.note) &&
                    Objects.equals(ext.remark, newTx.remark)) {
                return true;
            }
        }
        return false;
    }
    // --- 查重辅助方法 结束 ---

    private final ActivityResultLauncher<String> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"),
            uri -> {
                if (uri != null) {
                    // 开一个子线程来查询数据库并导出
                    com.example.budgetapp.util.AppExecutors.runOnIo(() -> {
                        try {
                            com.example.budgetapp.database.AppDatabase db = com.example.budgetapp.database.AppDatabase.getDatabase(getApplicationContext());
                            List<com.example.budgetapp.database.Transaction> fullTransactions = db.transactionDao().getAllTransactionsSync();
                            List<com.example.budgetapp.database.Goal> allGoals = db.goalDao().getAllGoalsSync();

                            // 导出全库账单与全部账本
                            BackupManager.exportToZip(SettingsActivity.this, uri, fullTransactions, allAssets, allGoals);

                            runOnUiThread(() -> Toast.makeText(SettingsActivity.this, "导出成功", Toast.LENGTH_SHORT).show());
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(SettingsActivity.this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    });
                }
            }
    );

    private final ActivityResultLauncher<String[]> importBeeCountLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (financeViewModel == null) return;
                        BackupData data = BackupManager.importFromBeeCount(this, uri, allAssets);
                        processImportedData(data, "蜜蜂记账");
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "蜜蜂记账导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private final ActivityResultLauncher<String> exportExcelLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"),
            uri -> {
                if (uri != null) {
                    try {
                        BackupManager.exportToExcel(this, uri, allTransactions, allAssets);
                        Toast.makeText(this, "Excel 导出成功", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private final ActivityResultLauncher<String> exportTemplateLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"),
            uri -> {
                if (uri != null) {
                    try {
                        BackupManager.exportBillTemplateCsv(this, uri);
                        Toast.makeText(this, "账单模板已导出，填写后可通过「导入账单 (Excel)」导入", Toast.LENGTH_LONG).show();
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "导出模板失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private final ActivityResultLauncher<String[]> importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        BackupData data = BackupManager.importFromZip(this, uri);
                        int recordCount = 0;
                        int assetCount = 0;

                        List<AssetAccount> currentAssets = new ArrayList<>(allAssets);
                        if (data.assets != null && !data.assets.isEmpty()) {
                            for (AssetAccount a : data.assets) {
                                if (!isDuplicateAsset(a, currentAssets)) {
                                    a.id = 0;
                                    financeViewModel.addAsset(a);
                                    currentAssets.add(a);
                                    assetCount++;
                                }
                            }
                        }

                        if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                            CategoryManager.saveExpenseCategories(this, data.expenseCategories);
                        }
                        if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                            CategoryManager.saveIncomeCategories(this, data.incomeCategories);
                        }

                        List<Transaction> currentTransactions = new ArrayList<>(allTransactions);
                        if (data.records != null && !data.records.isEmpty()) {
                            for (Transaction t : data.records) {
                                if (!isDuplicateTransaction(t, currentTransactions)) {
                                    t.id = 0;
                                    financeViewModel.addTransaction(t);
                                    currentTransactions.add(t);
                                    recordCount++;
                                }
                            }
                        }

                        Toast.makeText(this, String.format("成功导入: %d条账单, %d个资产 (已过滤重复)", recordCount, assetCount), Toast.LENGTH_LONG).show();
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private final ActivityResultLauncher<String[]> importExcelLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (BackupManager.isStandardBillTemplate(this, uri)) {
                            if (financeViewModel == null) return;
                            BackupData templateData = BackupManager.importFromBillTemplate(this, uri, allAssets);
                            processImportedData(templateData, "柏芸账单模板");
                            return;
                        }
                        BackupData data = BackupManager.importFromExcel(this, uri);
                        int recordCount = 0;
                        int assetCount = 0;

                        List<AssetAccount> currentAssets = new ArrayList<>(allAssets);
                        if (data.assets != null && !data.assets.isEmpty()) {
                            for (AssetAccount a : data.assets) {
                                if (!isDuplicateAsset(a, currentAssets)) {
                                    a.id = 0;
                                    financeViewModel.addAsset(a);
                                    currentAssets.add(a);
                                    assetCount++;
                                }
                            }
                        }

                        if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                            CategoryManager.saveExpenseCategories(this, data.expenseCategories);
                        }
                        if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                            CategoryManager.saveIncomeCategories(this, data.incomeCategories);
                        }

                        List<Transaction> currentTransactions = new ArrayList<>(allTransactions);
                        if (data.records != null && !data.records.isEmpty()) {
                            for (Transaction t : data.records) {
                                if (!isDuplicateTransaction(t, currentTransactions)) {
                                    t.id = 0;
                                    financeViewModel.addTransaction(t);
                                    currentTransactions.add(t);
                                    recordCount++;
                                }
                            }
                        }

                        Toast.makeText(this, String.format("Excel导入成功: %d条账单, %d个资产 (已过滤重复)", recordCount, assetCount), Toast.LENGTH_LONG).show();
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "Excel导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private final ActivityResultLauncher<String[]> importExternalJsonLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (financeViewModel == null) return;
                        BackupData data = BackupManager.importFromQianji(this, uri, allAssets);
                        processImportedData(data, "钱迹");
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "钱迹导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        financeViewModel = new ViewModelProvider(this).get(FinanceViewModel.class);
        // 延后至进场展开动画结束后再挂载全量账单/资产观察（仅供备份导入导出使用），避免打开设置首帧全表读库抢帧
        getWindow().getDecorView().postDelayed(() -> {
            if (!isFinishing() && !isDestroyed()) {
                financeViewModel.getAllTransactions().observe(this, list -> allTransactions = list);
                financeViewModel.getAllAssets().observe(this, list -> allAssets = list);
            }
        }, 500L);

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this)) {
            attachedMiuixMode = true;
            com.example.budgetapp.miuix.MiuixSettingsEntry.attach(this, new com.example.budgetapp.miuix.MiuixSettingsCallbacks() {
                @Override
                public void onBackupAction(String actionKey) {
                    handleMiuixBackupAction(actionKey);
                }
            });
            return;
        }
        attachedMiuixMode = false;

        setContentView(R.layout.activity_settings);

        View rootView = findViewById(R.id.settings_root);
        final int originalPaddingLeft = rootView.getPaddingLeft();
        final int originalPaddingTop = rootView.getPaddingTop();
        final int originalPaddingRight = rootView.getPaddingRight();
        final int originalPaddingBottom = rootView.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, windowInsets) -> {
            androidx.core.graphics.Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(originalPaddingLeft + insets.left, originalPaddingTop + insets.top, originalPaddingRight + insets.right, originalPaddingBottom + insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        findViewById(R.id.btn_category_setting).setOnClickListener(v -> startActivity(new Intent(this, CategorySettingsActivity.class)));

        // 新增：跳转到预算管理页面
        findViewById(R.id.btn_budget_management).setOnClickListener(v -> startActivity(new Intent(this, BudgetManagementActivity.class)));

        findViewById(R.id.btn_backup_restore).setOnClickListener(v -> showBackupOptions());

        findViewById(R.id.btn_webdav_backup).setOnClickListener(v -> startActivity(new Intent(this, WebdavSettingsActivity.class)));

        findViewById(R.id.btn_ai_setting).setOnClickListener(v -> startActivity(new Intent(this, AiSettingActivity.class)));

        findViewById(R.id.btn_auto_asset).setOnClickListener(v -> startActivity(new Intent(this, AutoAssetActivity.class)));
        findViewById(R.id.btn_default_page).setOnClickListener(v -> startActivity(new Intent(this, DefaultPageActivity.class)));
        findViewById(R.id.btn_toggle_night_mode).setOnClickListener(v -> startActivity(new Intent(this, ThemeSettingsActivity.class)));
        findViewById(R.id.btn_assistant_setting).setOnClickListener(v -> startActivity(new Intent(this, AssistantManagerActivity.class)));
        findViewById(R.id.btn_overtime_setting).setOnClickListener(v -> showSetOvertimeRateDialog());
        findViewById(R.id.btn_default_record_display).setOnClickListener(v -> showDefaultRecordDisplayDialog());

        findViewById(R.id.btn_auto_track_log).setOnClickListener(v -> {
            startActivity(new Intent(this, AutoTrackLogActivity.class));
        });

        View btnPhotoBackup = findViewById(R.id.btn_photo_backup_setting);
        if (btnPhotoBackup != null) {
            btnPhotoBackup.setOnClickListener(v -> startActivity(new Intent(this, PhotoBackupSettingsActivity.class)));
        }

        findViewById(R.id.btn_currency_setting).setOnClickListener(v -> {
            startActivity(new Intent(this, CurrencySettingsActivity.class));
        });

        findViewById(R.id.btn_auto_renewal_setting).setOnClickListener(v -> {
            startActivity(new Intent(this, AutoRenewalActivity.class));
        });

        // 周期记账设置
        findViewById(R.id.btn_recurring_transaction).setOnClickListener(v -> {
            startActivity(new Intent(this, RecurringTransactionActivity.class));
        });

        // 新增：快捷按钮设置
        findViewById(R.id.btn_quick_record_setting).setOnClickListener(v -> showQuickRecordSettingDialog());

        // 新增：点击进入密码与生物识别页面
        findViewById(R.id.btn_security_settings).setOnClickListener(v -> {
            startActivity(new Intent(this, SecuritySettingsActivity.class));
        });

        // 演示数据开关逻辑
        SwitchCompat switchDemoMode = findViewById(R.id.switch_demo_mode);
        if (switchDemoMode != null) {
            switchDemoMode.setChecked(com.example.budgetapp.util.DemoModeManager.isDemoMode(this));
            switchDemoMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
                buttonView.setEnabled(false);
                com.example.budgetapp.util.HapticUtils.toggle(buttonView, isChecked);
                if (isChecked) {
                    com.example.budgetapp.util.DemoModeManager.enableDemoMode(this, () -> {
                        Toast.makeText(this, "已切换至演示数据", Toast.LENGTH_SHORT).show();
                        com.example.budgetapp.util.DemoModeManager.restartToMain(this);
                    });
                } else {
                    com.example.budgetapp.util.DemoModeManager.disableDemoMode(this, () -> {
                        Toast.makeText(this, "已恢复原有数据", Toast.LENGTH_SHORT).show();
                        com.example.budgetapp.util.DemoModeManager.restartToMain(this);
                    });
                }
            });
        }

        // 新增：点击进入关于页面
        findViewById(R.id.btn_about).setOnClickListener(v -> {
            startActivity(new Intent(this, AboutActivity.class));
        });

        // 振动开关逻辑（点击整行可细分控制各类控件振动）
        SwitchCompat switchHaptic = findViewById(R.id.switch_haptic);
        if (switchHaptic != null) {
            switchHaptic.setChecked(com.example.budgetapp.util.HapticUtils.isEnabled(this));
            switchHaptic.setOnCheckedChangeListener((buttonView, isChecked) -> {
                com.example.budgetapp.util.HapticUtils.setEnabled(this, isChecked);
                if (isChecked) {
                    com.example.budgetapp.util.HapticUtils.toggle(buttonView, true);
                }
            });
            if (switchHaptic.getParent() instanceof View) {
                ((View) switchHaptic.getParent()).setOnClickListener(v -> showHapticScopeDialog(v));
            }
        }

        // 隐藏加班逻辑
        View btnOvertimeSetting = findViewById(R.id.btn_overtime_setting);
        View dividerOvertimeSetting = findViewById(R.id.divider_overtime_setting);
        // 多账本开关（默认关闭；首次开启弹轻量提示，关闭时自动回退总账本且不删数据）
        SwitchCompat switchMultiLedger = findViewById(R.id.switch_multi_ledger);
        if (switchMultiLedger != null) {
            switchMultiLedger.setChecked(com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(this));
            switchMultiLedger.setOnCheckedChangeListener((buttonView, isChecked) -> {
                com.example.budgetapp.util.HapticUtils.toggle(buttonView, isChecked);
                com.example.budgetapp.util.LedgerManager.setMultiLedgerEnabled(this, isChecked);
                if (isChecked) {
                    if (!com.example.budgetapp.util.LedgerManager.hasShownFirstEnableHint(this)) {
                        com.example.budgetapp.util.LedgerManager.markFirstEnableHintShown(this);
                        Toast.makeText(this, "已开启多账本：长按底部「记账」图标即可切换或管理账本", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, "多账本已开启", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    Toast.makeText(this, "多账本已关闭（数据已保留并汇总展示）", Toast.LENGTH_SHORT).show();
                }
            });
        }

        boolean isHideOvertime = com.example.budgetapp.util.ThemeConfig.isHideOvertimeEnabled(this);
        if (btnOvertimeSetting != null) {
            btnOvertimeSetting.setVisibility(isHideOvertime ? View.GONE : View.VISIBLE);
        }
        if (dividerOvertimeSetting != null) {
            dividerOvertimeSetting.setVisibility(isHideOvertime ? View.GONE : View.VISIBLE);
        }
        SwitchCompat switchHideOvertime = findViewById(R.id.switch_hide_overtime);
        if (switchHideOvertime != null) {
            switchHideOvertime.setChecked(isHideOvertime);
            switchHideOvertime.setOnCheckedChangeListener((buttonView, isChecked) -> {
                com.example.budgetapp.util.HapticUtils.toggle(buttonView, isChecked);
                com.example.budgetapp.util.ThemeConfig.setHideOvertimeEnabled(this, isChecked);
                if (btnOvertimeSetting != null) {
                    btnOvertimeSetting.setVisibility(isChecked ? View.GONE : View.VISIBLE);
                }
                if (dividerOvertimeSetting != null) {
                    dividerOvertimeSetting.setVisibility(isChecked ? View.GONE : View.VISIBLE);
                }
                Toast.makeText(this, isChecked ? "已隐藏加班元素" : "已显示加班元素", Toast.LENGTH_SHORT).show();
            });
        }

        // 极简模式逻辑
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        switchMinimalist = findViewById(R.id.switch_minimalist);
        boolean isMinimalist = prefs.getBoolean("minimalist_mode", false);
        switchMinimalist.setChecked(isMinimalist);
        switchMinimalist.setOnCheckedChangeListener((buttonView, isChecked) -> {
            com.example.budgetapp.util.HapticUtils.toggle(buttonView, isChecked);
            prefs.edit().putBoolean("minimalist_mode", isChecked).apply();
            Toast.makeText(this, isChecked ? "极简模式已开启" : "极简模式已关闭", Toast.LENGTH_SHORT).show();
        });

        // 统一备注与资产原色（传统模式开关）
        SwitchCompat switchUnifiedRemark = findViewById(R.id.switch_unified_remark);
        if (switchUnifiedRemark != null) {
            switchUnifiedRemark.setChecked(com.example.budgetapp.util.ThemeConfig.isUnifiedRemarkPrefEnabled(this));
            switchUnifiedRemark.setOnCheckedChangeListener((buttonView, isChecked) -> {
                com.example.budgetapp.util.HapticUtils.toggle(buttonView, isChecked);
                com.example.budgetapp.util.ThemeConfig.setUnifiedRemarkPrefEnabled(this, isChecked);
            });
        }

        // 账单备注单行显示开关
        SwitchCompat switchSingleLineRemark = findViewById(R.id.switch_single_line_remark);
        if (switchSingleLineRemark != null) {
            switchSingleLineRemark.setChecked(com.example.budgetapp.util.ThemeConfig.isSingleLineRemarkEnabled(this));
            switchSingleLineRemark.setOnCheckedChangeListener((buttonView, isChecked) -> {
                com.example.budgetapp.util.HapticUtils.toggle(buttonView, isChecked);
                com.example.budgetapp.util.ThemeConfig.setSingleLineRemarkEnabled(this, isChecked);
            });
        }

        // 检查是否已激活
        boolean isActivated = prefs.getBoolean("is_premium_activated", false);
        if (!isActivated) {
            showActivationDialog(prefs);
        }
    }

    private void showHapticScopeDialog(View anchor) {
        if (!com.example.budgetapp.util.HapticUtils.isEnabled(this)) {
            Toast.makeText(this, "请先开启总振动开关", Toast.LENGTH_SHORT).show();
            return;
        }
        com.example.budgetapp.util.HapticUtils.Scope[] scopes = com.example.budgetapp.util.HapticUtils.Scope.values();
        String[] labels = new String[scopes.length];
        boolean[] checked = new boolean[scopes.length];
        for (int i = 0; i < scopes.length; i++) {
            labels[i] = scopes[i].getTitle();
            checked[i] = com.example.budgetapp.util.HapticUtils.isScopeFlagEnabled(this, scopes[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle("振动控件细分")
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> {
                    com.example.budgetapp.util.HapticUtils.setScopeEnabled(this, scopes[which], isChecked);
                    if (isChecked) {
                        com.example.budgetapp.util.HapticUtils.preview(anchor, scopes[which]);
                    }
                })
                .setPositiveButton("完成", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this) != attachedMiuixMode) {
            recreate();
        }
    }

    private final ActivityResultLauncher<String[]> importYimuLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (financeViewModel == null) return;
                        BackupData data = BackupManager.importFromYimu(this, uri, allAssets);
                        processImportedData(data, "一木记账");
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "一木记账导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private void showSaveQrConfirmDialog(int resId, String fileName) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_save_qr, null);
        builder.setView(view);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        View btnCancel = view.findViewById(R.id.btn_dialog_cancel);
        if (btnCancel == null) btnCancel = view.findViewById(R.id.btn_cancel);

        View btnConfirm = view.findViewById(R.id.btn_dialog_confirm);
        if (btnConfirm == null) btnConfirm = view.findViewById(R.id.btn_confirm);

        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        if (btnConfirm != null) {
            btnConfirm.setOnClickListener(v -> {
                saveImageToGallery(resId, fileName);
                dialog.dismiss();
            });
        }

        dialog.show();
    }

    // 1. 注册小青账导入 Launcher
    private final ActivityResultLauncher<String[]> importXiaoqingLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (financeViewModel == null) return;
                        BackupData data = BackupManager.importFromXiaoqing(this, uri, allAssets);
                        processImportedData(data, "小青账");
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "小青账导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    // 1. 定义小米钱包导入 Launcher
    private final ActivityResultLauncher<String[]> importXiaomiLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        if (financeViewModel == null) return;
                        BackupData data = BackupManager.importFromXiaomi(this, uri, allAssets);

                        // 复用现有的处理逻辑
                        processImportedData(data, "小米钱包");
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "小米钱包导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    /**
     * 统一处理第三方导入数据（支持多账本自动识别/拆分、自动匹配或新建账本，以及手动指定目标账本）
     */
    private void processImportedData(BackupData data, String sourceName) {
        if (data == null || data.records == null || data.records.isEmpty()) {
            Toast.makeText(this, "未找到有效的账单数据", Toast.LENGTH_LONG).show();
            return;
        }

        // 统计文件内是否识别出账本名称（与 records 同下标一一对应）
        java.util.LinkedHashMap<String, Integer> detectedLedgerCounts = new java.util.LinkedHashMap<>();
        if (data.recordLedgerNames != null && data.recordLedgerNames.size() == data.records.size()) {
            for (String rawName : data.recordLedgerNames) {
                String name = rawName != null ? rawName.trim() : "";
                if (!name.isEmpty()) {
                    Integer prev = detectedLedgerCounts.get(name);
                    detectedLedgerCounts.put(name, prev == null ? 1 : prev + 1);
                }
            }
        }

        com.example.budgetapp.util.AppExecutors.runOnIo(() -> {
            com.example.budgetapp.database.AppDatabase db =
                    com.example.budgetapp.database.AppDatabase.getDatabase(getApplicationContext());
            List<com.example.budgetapp.database.LedgerEntity> allLedgers = db.ledgerDao().getAllLedgersSync();
            List<com.example.budgetapp.database.LedgerEntity> normalLedgers = new ArrayList<>();
            long defaultLedgerId = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;
            if (allLedgers != null) {
                for (com.example.budgetapp.database.LedgerEntity l : allLedgers) {
                    if (com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL.equals(l.type) && !l.isArchived) {
                        normalLedgers.add(l);
                        if (l.isDefault) {
                            defaultLedgerId = l.id;
                        }
                    }
                }
            }
            final long finalDefaultLedgerId = defaultLedgerId;
            boolean multiLedgerEnabled = com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(getApplicationContext());

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;

                if (!detectedLedgerCounts.isEmpty()) {
                    StringBuilder summary = new StringBuilder();
                    summary.append("共解析到 ").append(data.records.size()).append(" 条账单，识别出以下账本：\n\n");
                    for (Map.Entry<String, Integer> entry : detectedLedgerCounts.entrySet()) {
                        summary.append("· ").append(entry.getKey())
                                .append("（").append(entry.getValue()).append(" 条）\n");
                    }
                    summary.append("\n按原账本导入会自动匹配同名账本，不存在则自动新建。");

                    new AlertDialog.Builder(this)
                            .setTitle("多账本导入 · " + sourceName)
                            .setMessage(summary.toString())
                            .setPositiveButton("按原账本导入", (d, w) ->
                                    executeImportedDataSave(data, sourceName, true, finalDefaultLedgerId, null))
                            .setNeutralButton("合并到指定账本", (d, w) ->
                                    showTargetLedgerPickerForImport(data, sourceName, normalLedgers, finalDefaultLedgerId))
                            .setNegativeButton("取消", null)
                            .show();
                } else if (multiLedgerEnabled || normalLedgers.size() > 1) {
                    showTargetLedgerPickerForImport(data, sourceName, normalLedgers, finalDefaultLedgerId);
                } else {
                    executeImportedDataSave(data, sourceName, false, finalDefaultLedgerId, null);
                }
            });
        });
    }

    private void showTargetLedgerPickerForImport(
            BackupData data,
            String sourceName,
            List<com.example.budgetapp.database.LedgerEntity> normalLedgers,
            long defaultLedgerId
    ) {
        List<String> labels = new ArrayList<>();
        for (com.example.budgetapp.database.LedgerEntity l : normalLedgers) {
            labels.add(l.isDefault ? (l.name + "（默认）") : l.name);
        }
        labels.add("＋ 新建账本并导入");

        new AlertDialog.Builder(this)
                .setTitle("选择导入目标账本 · " + sourceName)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which < normalLedgers.size()) {
                        long targetId = normalLedgers.get(which).id;
                        executeImportedDataSave(data, sourceName, false, targetId, null);
                    } else {
                        showCreateLedgerNameDialogForImport(data, sourceName, defaultLedgerId);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showCreateLedgerNameDialogForImport(BackupData data, String sourceName, long defaultLedgerId) {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("输入新账本名称（例如：" + sourceName + "）");
        input.setText(sourceName.length() > 8 ? sourceName.substring(0, 8) : sourceName);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("新建账本并导入")
                .setView(container)
                .setPositiveButton("确定导入", (d, w) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty()) {
                        Toast.makeText(this, "账本名称不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    executeImportedDataSave(data, sourceName, false, defaultLedgerId, newName);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void executeImportedDataSave(
            BackupData data,
            String sourceName,
            boolean splitBySourceLedger,
            long fallbackLedgerId,
            String createNewSingleLedgerName
    ) {
        com.example.budgetapp.util.AppExecutors.runOnIo(() -> {
            com.example.budgetapp.database.AppDatabase db =
                    com.example.budgetapp.database.AppDatabase.getDatabase(getApplicationContext());
            com.example.budgetapp.database.LedgerDao ledgerDao = db.ledgerDao();

            List<com.example.budgetapp.database.LedgerEntity> existingLedgers = ledgerDao.getAllLedgersSync();
            if (existingLedgers == null) existingLedgers = new ArrayList<>();

            long defaultLedgerId = fallbackLedgerId;
            for (com.example.budgetapp.database.LedgerEntity l : existingLedgers) {
                if (l.isDefault && com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL.equals(l.type)) {
                    defaultLedgerId = l.id;
                    break;
                }
            }

            int createdLedgerCount = 0;
            long singleTargetLedgerId = fallbackLedgerId;
            Map<String, Long> nameToLedgerId = new java.util.HashMap<>();

            if (!splitBySourceLedger && createNewSingleLedgerName != null && !createNewSingleLedgerName.trim().isEmpty()) {
                String trimmed = createNewSingleLedgerName.trim();
                com.example.budgetapp.database.LedgerEntity matched = findMatchingNormalLedger(existingLedgers, trimmed);
                if (matched != null) {
                    singleTargetLedgerId = matched.id;
                } else {
                    com.example.budgetapp.database.LedgerEntity created = new com.example.budgetapp.database.LedgerEntity(
                            trimmed, "从" + sourceName + "导入",
                            com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true
                    );
                    created.sortOrder = existingLedgers.size();
                    long newId = ledgerDao.insert(created);
                    created.id = newId;
                    existingLedgers.add(created);
                    singleTargetLedgerId = newId;
                    createdLedgerCount++;
                }
            }

            java.util.Set<Long> touchedLedgerIds = new java.util.HashSet<>();
            if (splitBySourceLedger && data.recordLedgerNames != null && data.recordLedgerNames.size() == data.records.size()) {
                for (String rawName : data.recordLedgerNames) {
                    String trimmed = rawName != null ? rawName.trim() : "";
                    if (trimmed.isEmpty() || nameToLedgerId.containsKey(trimmed)) continue;

                    if ("默认账本".equals(trimmed) || "默认".equals(trimmed)) {
                        nameToLedgerId.put(trimmed, defaultLedgerId);
                        continue;
                    }
                    com.example.budgetapp.database.LedgerEntity matched = findMatchingNormalLedger(existingLedgers, trimmed);
                    if (matched != null) {
                        nameToLedgerId.put(trimmed, matched.id);
                    } else {
                        com.example.budgetapp.database.LedgerEntity created = new com.example.budgetapp.database.LedgerEntity(
                                trimmed, "从" + sourceName + "导入",
                                com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true
                        );
                        created.sortOrder = existingLedgers.size();
                        long newId = ledgerDao.insert(created);
                        created.id = newId;
                        existingLedgers.add(created);
                        nameToLedgerId.put(trimmed, newId);
                        createdLedgerCount++;
                    }
                }
            }

            if (createdLedgerCount > 0 || nameToLedgerId.size() > 1) {
                com.example.budgetapp.util.LedgerManager.setMultiLedgerEnabled(getApplicationContext(), true);
            }

            // 1. 处理资产新增
            int newAssetCount = 0;
            List<AssetAccount> currentAssets = new ArrayList<>(db.assetAccountDao().getAllAssetsSync());
            if (data.assets != null && !data.assets.isEmpty()) {
                for (AssetAccount a : data.assets) {
                    if (!isDuplicateAsset(a, currentAssets)) {
                        a.id = 0;
                        db.assetAccountDao().insert(a);
                        currentAssets.add(a);
                        newAssetCount++;
                    }
                }
            }

            // 2. 保存分类更新
            if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                CategoryManager.saveExpenseCategories(getApplicationContext(), data.expenseCategories);
            }
            if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                CategoryManager.saveIncomeCategories(getApplicationContext(), data.incomeCategories);
            }
            if (data.subCategoryMap != null && !data.subCategoryMap.isEmpty()) {
                for (Map.Entry<String, List<String>> entry : data.subCategoryMap.entrySet()) {
                    CategoryManager.saveSubCategories(getApplicationContext(), entry.getKey(), entry.getValue());
                }
            }

            // 3. 写入账单（按解析出的目标账本分流并去重）
            int recordCount = 0;
            List<Transaction> currentTxs = new ArrayList<>(db.transactionDao().getAllTransactionsSync());
            for (int i = 0; i < data.records.size(); i++) {
                Transaction t = data.records.get(i);
                long targetLedgerId = singleTargetLedgerId;
                if (splitBySourceLedger && data.recordLedgerNames != null && i < data.recordLedgerNames.size()) {
                    String name = data.recordLedgerNames.get(i);
                    String trimmed = name != null ? name.trim() : "";
                    Long mapped = !trimmed.isEmpty() ? nameToLedgerId.get(trimmed) : null;
                    targetLedgerId = mapped != null ? mapped : defaultLedgerId;
                }
                t.ledgerId = targetLedgerId;
                if (!isDuplicateTransaction(t, currentTxs)) {
                    t.id = 0;
                    db.transactionDao().insert(t);
                    currentTxs.add(t);
                    touchedLedgerIds.add(targetLedgerId);
                    recordCount++;
                }
            }

            if (recordCount > 0 || newAssetCount > 0 || createdLedgerCount > 0) {
                BackupManager.triggerAutoUploadIfEnabled(getApplicationContext());
            }

            final int finalRecordCount = recordCount;
            final int finalNewAssetCount = newAssetCount;
            final int finalCreatedLedgerCount = createdLedgerCount;
            final int finalTouchedLedgers = touchedLedgerIds.size();

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalRecordCount > 0) {
                    StringBuilder msg = new StringBuilder();
                    msg.append("成功从").append(sourceName).append("导入 ").append(finalRecordCount).append(" 条新账单");
                    if (finalTouchedLedgers > 1) {
                        msg.append("（覆盖 ").append(finalTouchedLedgers).append(" 个账本）");
                    }
                    if (finalCreatedLedgerCount > 0) {
                        msg.append("\n自动创建了 ").append(finalCreatedLedgerCount).append(" 个新账本");
                    }
                    if (finalNewAssetCount > 0) {
                        msg.append("\n自动创建了 ").append(finalNewAssetCount).append(" 个新资产账户");
                    }
                    Toast.makeText(this, msg.toString(), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "所有账单均已存在，或未找到有效数据", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private com.example.budgetapp.database.LedgerEntity findMatchingNormalLedger(
            List<com.example.budgetapp.database.LedgerEntity> ledgers,
            String name
    ) {
        if (ledgers == null || name == null) return null;
        String target = name.trim();
        for (com.example.budgetapp.database.LedgerEntity l : ledgers) {
            if (!com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL.equals(l.type)) continue;
            if (l.name != null && l.name.trim().equalsIgnoreCase(target)) {
                return l;
            }
        }
        return null;
    }

    private final ActivityResultLauncher<String[]> importWeChatLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        BackupData data = BackupManager.importFromWeChat(this, uri, allAssets);

                        int recordCount = 0;
                        int newAssetCount = 0;

                        List<AssetAccount> currentAssets = new ArrayList<>(allAssets);
                        if (data.assets != null && !data.assets.isEmpty()) {
                            for (AssetAccount a : data.assets) {
                                if (!isDuplicateAsset(a, currentAssets)) {
                                    a.id = 0;
                                    financeViewModel.addAsset(a);
                                    currentAssets.add(a);
                                    newAssetCount++;
                                }
                            }
                        }

                        if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                            CategoryManager.saveExpenseCategories(this, data.expenseCategories);
                        }
                        if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                            CategoryManager.saveIncomeCategories(this, data.incomeCategories);
                        }

                        List<Transaction> currentTransactions = new ArrayList<>(allTransactions);
                        if (data.records != null && !data.records.isEmpty()) {
                            for (Transaction t : data.records) {
                                if (!isDuplicateTransaction(t, currentTransactions)) {
                                    t.id = 0;
                                    financeViewModel.addTransaction(t);
                                    currentTransactions.add(t);
                                    recordCount++;
                                }
                            }
                        }

                        if (recordCount > 0) {
                            String msg = "成功导入 " + recordCount + " 条账单 (已过滤重复)";
                            if (newAssetCount > 0) {
                                msg += "\n自动创建了 " + newAssetCount + " 个新资产账户";
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(this, "所有账单均已存在，或未找到有效数据", Toast.LENGTH_LONG).show();
                        }

                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "微信导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private final ActivityResultLauncher<String[]> importAlipayLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        BackupData data = BackupManager.importFromAlipay(this, uri, allAssets);

                        int recordCount = 0;
                        int newAssetCount = 0;

                        List<AssetAccount> currentAssets = new ArrayList<>(allAssets);
                        if (data.assets != null && !data.assets.isEmpty()) {
                            for (AssetAccount a : data.assets) {
                                if (!isDuplicateAsset(a, currentAssets)) {
                                    a.id = 0;
                                    financeViewModel.addAsset(a);
                                    currentAssets.add(a);
                                    newAssetCount++;
                                }
                            }
                        }

                        if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                            CategoryManager.saveExpenseCategories(this, data.expenseCategories);
                        }
                        if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                            CategoryManager.saveIncomeCategories(this, data.incomeCategories);
                        }

                        List<Transaction> currentTransactions = new ArrayList<>(allTransactions);
                        if (data.records != null && !data.records.isEmpty()) {
                            for (Transaction t : data.records) {
                                if (!isDuplicateTransaction(t, currentTransactions)) {
                                    t.id = 0;
                                    financeViewModel.addTransaction(t);
                                    currentTransactions.add(t);
                                    recordCount++;
                                }
                            }
                        }

                        if (recordCount > 0) {
                            String msg = "成功从支付宝导入 " + recordCount + " 条账单 (已过滤重复)";
                            if (newAssetCount > 0) {
                                msg += "\n自动创建了 " + newAssetCount + " 个新资产账户";
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(this, "所有账单均已存在，或未找到有效数据", Toast.LENGTH_LONG).show();
                        }

                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "支付宝导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    private void showActivationDialog(SharedPreferences prefs) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_activate_premium, null);
        builder.setView(view);

        builder.setCancelable(true);

        AlertDialog dialog = builder.create();
        dialog.setCanceledOnTouchOutside(false);

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        dialog.setOnCancelListener(dialogInterface -> {
            finish();
        });

        view.findViewById(R.id.iv_pay_alipay).setOnClickListener(v -> showSaveQrConfirmDialog(R.drawable.pay, "alipay_qr"));
        view.findViewById(R.id.iv_pay_wechat).setOnClickListener(v -> showSaveQrConfirmDialog(R.drawable.wechat, "wechat_qr"));

        view.findViewById(R.id.btn_user_notice).setOnClickListener(v -> {
            startActivity(new Intent(this, UserNoticeActivity.class));
        });

        view.findViewById(R.id.btn_already_paid).setOnClickListener(v -> {
            prefs.edit().putBoolean("is_premium_activated", true).apply();
            dialog.dismiss();
            Toast.makeText(this, "高级设置已激活，感谢支持", Toast.LENGTH_SHORT).show();
        });

        dialog.show();
    }

    private void saveImageToGallery(int resId, String fileName) {
        try {
            android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeResource(getResources(), resId);
            String savedUri = android.provider.MediaStore.Images.Media.insertImage(
                    getContentResolver(), bitmap, fileName, "Scan to pay");
            if (savedUri != null) {
                Toast.makeText(this, "二维码已保存到相册", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void handleMiuixBackupAction(String key) {
        final String[] excelTypes = {
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel", "text/csv", "text/plain", "*/*"};
        final String[] csvTypes = {"text/csv", "text/plain", "application/vnd.ms-excel", "*/*"};
        final String[] jsonTypes = {"application/json", "text/plain", "*/*"};
        switch (key) {
            case "export_zip": {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                exportLauncher.launch("柏芸记账 " + sdf.format(new Date()).replace(":", "-") + ".zip");
                break;
            }
            case "import_zip":
                importLauncher.launch(new String[]{"application/zip"});
                break;
            case "export_excel": {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
                exportExcelLauncher.launch("柏芸记账_账单_" + sdf.format(new Date()) + ".csv");
                break;
            }
            case "import_excel":
                importExcelLauncher.launch(excelTypes);
                break;
            case "export_template":
                exportTemplateLauncher.launch("柏芸记账_账单导入模板.csv");
                break;
            case "export_category": {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd", Locale.getDefault());
                exportCategoryJsonLauncher.launch("柏芸记账_分类预设_" + sdf.format(new Date()) + ".json");
                break;
            }
            case "import_category":
                importCategoryJsonLauncher.launch(jsonTypes);
                break;
            case "import_external":
                importExternalJsonLauncher.launch(new String[]{
                        "application/json", "text/csv", "text/comma-separated-values", "text/plain", "*/*"
                });
                break;
            case "import_beecount":
                importBeeCountLauncher.launch(excelTypes);
                break;
            case "import_yimu":
                importYimuLauncher.launch(excelTypes);
                break;
            case "import_kapi":
                importKapiLauncher.launch(new String[]{
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "application/vnd.ms-excel", "*/*"});
                break;
            case "import_xiaoqing":
                importXiaoqingLauncher.launch(new String[]{"text/csv", "text/plain", "*/*"});
                break;
            case "import_feiya":
                importFeiyaLauncher.launch(new String[]{"text/csv", "text/plain", "*/*"});
                break;
            case "import_verifin":
                importVerifinLauncher.launch(new String[]{
                        "application/zip", "application/x-zip-compressed",
                        "application/json", "text/plain", "*/*"});
                break;
            case "import_xiaomi":
                importXiaomiLauncher.launch(new String[]{
                        "application/vnd.ms-excel",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "*/*"});
                break;
            case "import_wechat":
                importWeChatLauncher.launch(csvTypes);
                break;
            case "import_alipay":
                importAlipayLauncher.launch(excelTypes);
                break;
            default:
                break;
        }
    }

    private void showBackupOptions() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_backup_options, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        // Verifin 导入绑定 (支持 JSON 和 ZIP)
        view.findViewById(R.id.tv_import_verifin).setOnClickListener(v -> {
            importVerifinLauncher.launch(new String[]{
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/json",
                    "text/plain",
                    "*/*"
            });
            dialog.dismiss();
        });

        // 绑定咔皮记账点击事件
        view.findViewById(R.id.tv_import_kapi).setOnClickListener(v -> {
            importKapiLauncher.launch(new String[]{
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-excel",
                    "*/*"
            });
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_export).setOnClickListener(v -> {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            String timeStr = sdf.format(new Date()).replace(":", "-");
            String fileName = "柏芸记账 " + timeStr + ".zip";
            exportLauncher.launch(fileName);
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_export_excel).setOnClickListener(v -> {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            String timeStr = sdf.format(new Date());
            String fileName = "柏芸记账_账单_" + timeStr + ".csv";
            exportExcelLauncher.launch(fileName);
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_import_xiaoqing).setOnClickListener(v -> {
            importXiaoqingLauncher.launch(new String[]{"text/csv", "text/plain", "*/*"});
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_import_feiya).setOnClickListener(v -> {
            importFeiyaLauncher.launch(new String[]{"text/csv", "text/plain", "*/*"});
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_import).setOnClickListener(v -> {
            importLauncher.launch(new String[]{"application/zip"});
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_import_excel).setOnClickListener(v -> {
            importExcelLauncher.launch(new String[]{
                    "text/csv",
                    "text/plain",
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "*/*"
            });
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_import_yimu).setOnClickListener(v -> {
            importYimuLauncher.launch(new String[]{
                    "text/csv",
                    "text/plain",
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "*/*"
            });
            dialog.dismiss();
        });

        View tvImportXiaomi = view.findViewById(R.id.tv_import_xiaomi);
        if (tvImportXiaomi != null) {
            tvImportXiaomi.setOnClickListener(v -> {
                importXiaomiLauncher.launch(new String[]{
                        "application/vnd.ms-excel",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "*/*"
                });
                dialog.dismiss();
            });
        }

        view.findViewById(R.id.tv_import_external).setOnClickListener(v -> {
            importExternalJsonLauncher.launch(new String[]{"application/json", "text/plain", "*/*"});
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_import_wechat).setOnClickListener(v -> {
            importWeChatLauncher.launch(new String[]{
                    "text/csv",
                    "text/plain",
                    "application/vnd.ms-excel",
                    "*/*"
            });
            dialog.dismiss();
        });

        view.findViewById(R.id.tv_import_alipay).setOnClickListener(v -> {
            importAlipayLauncher.launch(new String[]{
                    "text/csv",
                    "text/plain",
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "*/*"
            });
            dialog.dismiss();
        });

        // ============ 新增 ============
        view.findViewById(R.id.tv_import_beecount).setOnClickListener(v -> {
            importBeeCountLauncher.launch(new String[]{
                    "text/csv",
                    "text/plain",
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "*/*"
            });
            dialog.dismiss();
        });
        // ==============================

        // --- 新增：导出分类预设 JSON ---
        View tvExportCategory = view.findViewById(R.id.tv_export_category_json);
        if (tvExportCategory != null) {
            tvExportCategory.setOnClickListener(v -> {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd", Locale.getDefault());
                String fileName = "柏芸记账_分类预设_" + sdf.format(new Date()) + ".json";
                exportCategoryJsonLauncher.launch(fileName);
                dialog.dismiss();
            });
        }

        // --- 新增：导入分类预设 JSON ---
        View tvImportCategory = view.findViewById(R.id.tv_import_category_json);
        if (tvImportCategory != null) {
            tvImportCategory.setOnClickListener(v -> {
                importCategoryJsonLauncher.launch(new String[]{"application/json", "text/plain", "*/*"});
                dialog.dismiss();
            });
        }

        view.findViewById(R.id.btn_cancel_backup).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void showThemeSettingDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_theme_settings, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        android.widget.RadioGroup rgTheme = view.findViewById(R.id.rg_theme);
        int currentMode = com.example.budgetapp.util.ThemeConfig.getThemeMode(this);

        // 新增对 mode == 3 (自定义背景) 与 mode == 4 (Miuix) 的判断
        if (currentMode == AppCompatDelegate.MODE_NIGHT_NO) {
            rgTheme.check(R.id.rb_day_mode);
        } else if (currentMode == AppCompatDelegate.MODE_NIGHT_YES) {
            rgTheme.check(R.id.rb_night_mode);
        } else if (currentMode == com.example.budgetapp.util.ThemeConfig.THEME_MODE_CUSTOM_BG) {
            rgTheme.check(R.id.rb_custom_bg);
        } else if (currentMode == com.example.budgetapp.util.ThemeConfig.THEME_MODE_MIUIX) {
            rgTheme.check(R.id.rb_miuix_mode);
        } else {
            rgTheme.check(R.id.rb_follow_system);
        }

        rgTheme.setOnCheckedChangeListener((group, checkedId) -> {
            // 如果用户点击了自定义背景，触发选择图片并直接返回
            if (checkedId == R.id.rb_custom_bg) {
                pickCustomBgLauncher.launch(new String[]{"image/*"});
                view.postDelayed(dialog::dismiss, 200);
                return;
            }

            int selectedMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            if (checkedId == R.id.rb_day_mode) {
                selectedMode = AppCompatDelegate.MODE_NIGHT_NO;
            } else if (checkedId == R.id.rb_night_mode) {
                selectedMode = AppCompatDelegate.MODE_NIGHT_YES;
            } else if (checkedId == R.id.rb_miuix_mode) {
                selectedMode = com.example.budgetapp.util.ThemeConfig.THEME_MODE_MIUIX;
            }

            com.example.budgetapp.util.ThemeConfig.setThemeMode(this, selectedMode);

            final int finalSelectedMode = selectedMode;
            com.example.budgetapp.util.ThemeConfig.applyNightMode(this);
            view.postDelayed(() -> {
                dialog.dismiss();
                if (finalSelectedMode == com.example.budgetapp.util.ThemeConfig.THEME_MODE_MIUIX) {
                    recreate();
                }
            }, 200);
        });

        view.findViewById(R.id.btn_cancel_theme).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void showSetOvertimeRateDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_set_overtime_rate, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        EditText etBaseSalary = view.findViewById(R.id.et_base_salary);
        EditText etWeekday = view.findViewById(R.id.et_weekday_rate);
        EditText etHoliday = view.findViewById(R.id.et_holiday_rate);

        AssistantConfig config = new AssistantConfig(this);
        float currentBase = config.getMonthlyBaseSalary();
        float currentWeekday = config.getWeekdayOvertimeRate();
        float currentHoliday = config.getHolidayOvertimeRate();

        if (currentBase > 0) etBaseSalary.setText(String.valueOf(currentBase));
        if (currentWeekday > 0) etWeekday.setText(String.valueOf(currentWeekday));
        if (currentHoliday > 0) etHoliday.setText(String.valueOf(currentHoliday));

        view.findViewById(R.id.btn_save_overtime).setOnClickListener(v -> {
            String bStr = etBaseSalary.getText().toString();
            String wStr = etWeekday.getText().toString();
            String hStr = etHoliday.getText().toString();
            try {
                float bRate = bStr.isEmpty() ? 0f : Float.parseFloat(bStr);
                float wRate = wStr.isEmpty() ? 0f : Float.parseFloat(wStr);
                float hRate = hStr.isEmpty() ? 0f : Float.parseFloat(hStr);
                config.setMonthlyBaseSalary(bRate);
                config.setWeekdayOvertimeRate(wRate);
                config.setHolidayOvertimeRate(hRate);
                Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            } catch (NumberFormatException e) {
                Toast.makeText(this, "输入格式错误", Toast.LENGTH_SHORT).show();
            }
        });

        view.findViewById(R.id.btn_cancel_overtime).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void showDefaultRecordDisplayDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_default_display_settings, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        android.widget.RadioGroup rgDisplay = view.findViewById(R.id.rg_default_display);
        View rbOvertime = view.findViewById(R.id.rb_display_overtime);
        boolean hideOvertime = com.example.budgetapp.util.ThemeConfig.isHideOvertimeEnabled(this);
        if (rbOvertime != null) {
            rbOvertime.setVisibility(hideOvertime ? View.GONE : View.VISIBLE);
        }
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        int currentMode = prefs.getInt("default_record_mode", 0);
        if (hideOvertime && currentMode >= 3) {
            currentMode = 0;
        }

        switch (currentMode) {
            case 1: rgDisplay.check(R.id.rb_display_income); break;
            case 2: rgDisplay.check(R.id.rb_display_expense); break;
            case 3: rgDisplay.check(R.id.rb_display_overtime); break;
            default: rgDisplay.check(R.id.rb_display_balance); break;
        }

        rgDisplay.setOnCheckedChangeListener((group, checkedId) -> {
            int selectedMode = 0;
            String text = "结余";
            if (checkedId == R.id.rb_display_income) {
                selectedMode = 1;
                text = "收入";
            } else if (checkedId == R.id.rb_display_expense) {
                selectedMode = 2;
                text = "支出";
            } else if (checkedId == R.id.rb_display_overtime) {
                selectedMode = 3;
                text = "加班";
            }

            prefs.edit().putInt("default_record_mode", selectedMode).apply();
            Toast.makeText(this, "已设置为默认显示: " + text, Toast.LENGTH_SHORT).show();

            view.postDelayed(dialog::dismiss, 200);
        });

        view.findViewById(R.id.btn_cancel_display).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void showQuickRecordSettingDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_quick_record_settings, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        // 设置弹窗背景为透明，以便显示 CardView 的圆角
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        android.widget.RadioGroup rgQuickRecord = view.findViewById(R.id.rg_quick_record);
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        int currentMode = prefs.getInt("quick_record_mode", 0);

        // 初始化选中状态
        if (currentMode == 1) {
            rgQuickRecord.check(R.id.rb_quick_add);
        } else if (currentMode == 2) {
            rgQuickRecord.check(R.id.rb_quick_ai_assistant);
        } else {
            rgQuickRecord.check(R.id.rb_quick_default);
        }

        // 监听选项改变
        rgQuickRecord.setOnCheckedChangeListener((group, checkedId) -> {
            int selectedMode = 0;
            String text = "进入账单详情页";

            if (checkedId == R.id.rb_quick_add) {
                selectedMode = 1;
                text = "直接进入记一笔";
            } else if (checkedId == R.id.rb_quick_ai_assistant) {
                selectedMode = 2;
                text = "直接进入AI记账助手";
            }

            prefs.edit().putInt("quick_record_mode", selectedMode).apply();
            Toast.makeText(this, "已设置为: " + text, Toast.LENGTH_SHORT).show();

            // 延迟一点关闭,让用户能看到选中的反馈效果
            view.postDelayed(dialog::dismiss, 200);
        });

        // 取消按钮点击事件
        view.findViewById(R.id.btn_cancel_quick_record).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    // --- 新增：导出分类预设为 JSON ---
    private final ActivityResultLauncher<String> exportCategoryJsonLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"),
            uri -> {
                if (uri != null) {
                    try {
                        org.json.JSONObject root = new org.json.JSONObject();
                        root.put("version", 1);

                        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                        root.put("backup_date", sdf.format(new Date()));

                        // 获取当前的一级分类（请确保 CategoryManager 中有对应的 get 方法）
                        // 注意：如果你的获取方法名不同，请在此处修改
                        List<String> expenses = CategoryManager.getExpenseCategories(this);
                        List<String> incomes = CategoryManager.getIncomeCategories(this);

                        if (expenses == null) expenses = new ArrayList<>();
                        if (incomes == null) incomes = new ArrayList<>();

                        root.put("expenseCategories", new org.json.JSONArray(expenses));
                        root.put("incomeCategories", new org.json.JSONArray(incomes));

                        // 遍历一级分类，获取对应的二级分类并组装
                        org.json.JSONObject subCatsObj = new org.json.JSONObject();
                        for (String exp : expenses) {
                            List<String> subs = CategoryManager.getSubCategories(this, exp);
                            if (subs != null && !subs.isEmpty()) {
                                subCatsObj.put(exp, new org.json.JSONArray(subs));
                            }
                        }
                        for (String inc : incomes) {
                            List<String> subs = CategoryManager.getSubCategories(this, inc);
                            if (subs != null && !subs.isEmpty()) {
                                subCatsObj.put(inc, new org.json.JSONArray(subs));
                            }
                        }
                        root.put("subCategoryMap", subCatsObj);

                        // 将 JSON 字符串写入文件
                        try (java.io.OutputStream os = getContentResolver().openOutputStream(uri)) {
                            if (os != null) {
                                // 使用 4 个空格缩进格式化 JSON 以提高可读性
                                os.write(root.toString(4).getBytes(StandardCharsets.UTF_8));
                                os.flush();
                                Toast.makeText(this, "分类预设导出成功", Toast.LENGTH_SHORT).show();
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    // --- 新增：从 JSON 导入分类预设 ---
    private final ActivityResultLauncher<String[]> importCategoryJsonLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    try {
                        // 读取文件内容
                        java.io.InputStream is = getContentResolver().openInputStream(uri);
                        BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) {
                            sb.append(line);
                        }
                        reader.close();
                        if (is != null) is.close();

                        // 解析 JSON
                        org.json.JSONObject root = new org.json.JSONObject(sb.toString());

                        // 恢复支出分类
                        if (root.has("expenseCategories")) {
                            org.json.JSONArray expArray = root.getJSONArray("expenseCategories");
                            List<String> expenses = new ArrayList<>();
                            for (int i = 0; i < expArray.length(); i++) {
                                expenses.add(expArray.getString(i));
                            }
                            CategoryManager.saveExpenseCategories(this, expenses);
                        }

                        // 恢复收入分类
                        if (root.has("incomeCategories")) {
                            org.json.JSONArray incArray = root.getJSONArray("incomeCategories");
                            List<String> incomes = new ArrayList<>();
                            for (int i = 0; i < incArray.length(); i++) {
                                incomes.add(incArray.getString(i));
                            }
                            CategoryManager.saveIncomeCategories(this, incomes);
                        }

                        // 恢复二级分类映射
                        if (root.has("subCategoryMap")) {
                            org.json.JSONObject subCatsObj = root.getJSONObject("subCategoryMap");
                            java.util.Iterator<String> keys = subCatsObj.keys();
                            while (keys.hasNext()) {
                                String parentCategory = keys.next();
                                org.json.JSONArray subArray = subCatsObj.getJSONArray(parentCategory);
                                List<String> subCategories = new ArrayList<>();
                                for (int i = 0; i < subArray.length(); i++) {
                                    subCategories.add(subArray.getString(i));
                                }
                                CategoryManager.saveSubCategories(this, parentCategory, subCategories);
                            }
                        }

                        Toast.makeText(this, "分类预设导入成功", Toast.LENGTH_SHORT).show();

                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "分类预设导入失败: 请检查文件格式", Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

}
