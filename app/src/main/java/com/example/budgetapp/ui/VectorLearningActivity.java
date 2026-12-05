package com.example.budgetapp.ui;

import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.budgetapp.R;
import com.example.budgetapp.vector.BgeEmbedder;
import com.example.budgetapp.vector.CategoryVectorStore;
import com.example.budgetapp.vector.SampleFilter;
import com.example.budgetapp.vector.VectorConfig;
import com.example.budgetapp.vector.VectorLearningPipeline;

import java.util.Map;

/**
 * 向量模型学习页（需求文档 FR-8）。
 */
public class VectorLearningActivity extends AppCompatActivity implements VectorLearningPipeline.Listener {

    private TextView tvModelStatus;
    private TextView tvSourceHint;
    private TextView tvStage;
    private TextView tvPercent;
    private TextView tvProgressDetail;
    private TextView tvResultTitle;
    private TextView tvResultSummary;
    private TextView tvResultDetail;
    private TextView tvStoreInfo;
    private TextView btnCancel;
    private ProgressBar progressBar;
    private View cardProgress;
    private View cardResult;
    private Button btnStart;
    private RadioButton rbLocal;
    private RadioButton rbCsv;
    private SwitchCompat switchPredictSub;

    private Uri pendingCsvUri;
    private final Handler main = new Handler(Looper.getMainLooper());
    private com.example.budgetapp.miuix.MiuixVectorLearningBridge miuixBridge;

    private final ActivityResultLauncher<String[]> csvPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                pendingCsvUri = uri;
                if (miuixBridge != null) {
                    miuixBridge.getCsvPicked().setValue(true);
                } else if (tvSourceHint != null) {
                    tvSourceHint.setText("已选择文件，点击「开始学习」导入");
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this)) {
            miuixBridge = new com.example.budgetapp.miuix.MiuixVectorLearningBridge();
            com.example.budgetapp.miuix.MiuixVectorLearningEntry.attach(this, miuixBridge,
                    new com.example.budgetapp.miuix.MiuixVectorLearningCallbacks() {
                        @Override
                        public void onStartLearning(boolean useCsv) {
                            if (VectorLearningPipeline.isRunning()) {
                                Toast.makeText(VectorLearningActivity.this, "已有学习任务在进行中", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (useCsv && pendingCsvUri == null) {
                                csvPicker.launch(new String[]{"text/*", "application/csv", "application/vnd.ms-excel", "*/*"});
                                return;
                            }
                            miuixBridge.getResultTitle().setValue(null);
                            miuixBridge.isRunning().setValue(true);
                            miuixBridge.getProgressPercent().setIntValue(0);
                            miuixBridge.getStageLabel().setValue("准备中");
                            miuixBridge.getProgressDetail().setValue("");
                            if (useCsv) {
                                VectorLearningPipeline.startCsv(VectorLearningActivity.this, pendingCsvUri, VectorLearningActivity.this);
                            } else {
                                VectorLearningPipeline.startLocal(VectorLearningActivity.this, VectorLearningActivity.this);
                            }
                        }

                        @Override
                        public void onCancelLearning() {
                            VectorLearningPipeline.cancel();
                            Toast.makeText(VectorLearningActivity.this, "已取消，已学部分保留", Toast.LENGTH_SHORT).show();
                        }
                    });
            return;
        }

        setContentView(R.layout.activity_vector_learning);

        View root = findViewById(R.id.root_layout);
        if (root != null) {
            final int pt = root.getPaddingTop();
            final int pb = root.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets in = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(v.getPaddingLeft(), pt + in.top, v.getPaddingRight(), pb + in.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }

        tvModelStatus = findViewById(R.id.tvModelStatus);
        tvSourceHint = findViewById(R.id.tvSourceHint);
        tvStage = findViewById(R.id.tvStage);
        tvPercent = findViewById(R.id.tvPercent);
        tvProgressDetail = findViewById(R.id.tvProgressDetail);
        tvResultTitle = findViewById(R.id.tvResultTitle);
        tvResultSummary = findViewById(R.id.tvResultSummary);
        tvResultDetail = findViewById(R.id.tvResultDetail);
        tvStoreInfo = findViewById(R.id.tvStoreInfo);
        btnCancel = findViewById(R.id.btnCancel);
        progressBar = findViewById(R.id.progressBar);
        cardProgress = findViewById(R.id.cardProgress);
        cardResult = findViewById(R.id.cardResult);
        btnStart = findViewById(R.id.btnStart);
        rbLocal = findViewById(R.id.rbLocal);
        rbCsv = findViewById(R.id.rbCsv);
        switchPredictSub = findViewById(R.id.switchPredictSub);

        switchPredictSub.setChecked(VectorConfig.predictSubEnabled(this));
        switchPredictSub.setOnCheckedChangeListener((b, checked) ->
                VectorConfig.setPredictSubEnabled(this, checked));

        // 只监听两个单选项的选中变化；不给 RadioGroup 设点击监听，
        // 避免它变成可点击容器后在空白处产生触摸反馈
        rbLocal.setOnCheckedChangeListener((b, c) -> updateSourceHint());
        rbCsv.setOnCheckedChangeListener((b, c) -> updateSourceHint());

        btnStart.setOnClickListener(v -> startLearning());
        btnCancel.setOnClickListener(v -> {
            VectorLearningPipeline.cancel();
            Toast.makeText(this, "已取消，已学部分保留", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.btnRebuildAnchor).setOnClickListener(v -> rebuildAnchors());
        findViewById(R.id.btnClear).setOnClickListener(v -> confirmClear());

        updateSourceHint();
        refreshModelStatus();
        refreshStoreInfo();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (miuixBridge != null) {
            miuixBridge.getStoreRefreshTick().setIntValue(miuixBridge.getStoreRefreshTick().getIntValue() + 1);
            miuixBridge.isRunning().setValue(VectorLearningPipeline.isRunning());
            return;
        }
        refreshStoreInfo();
        if (VectorLearningPipeline.isRunning()) {
            cardProgress.setVisibility(View.VISIBLE);
            btnStart.setEnabled(false);
            btnStart.setText("学习中…");
        }
    }

    private void updateSourceHint() {
        if (rbCsv.isChecked()) {
            tvSourceHint.setText(pendingCsvUri == null
                    ? "点击「开始学习」选择本应用导出的 CSV 文件"
                    : "已选择文件，点击「开始学习」导入");
        } else {
            tvSourceHint.setText("将扫描本机全部账单，剔除无商户信息的记录后学习");
        }
    }

    private void refreshModelStatus() {
        BgeEmbedder embedder = BgeEmbedder.get(this);
        if (embedder.isReady()) {
            tvModelStatus.setText("已就绪 · " + VectorConfig.modelVersion(this));
            return;
        }
        tvModelStatus.setText("正在加载模型...");
        embedder.warmUpAsync();
        main.postDelayed(() -> {
            if (isFinishing()) return;
            if (embedder.isReady()) {
                tvModelStatus.setText("已就绪 · " + VectorConfig.modelVersion(this));
            } else {
                tvModelStatus.setText("模型加载中，首次使用需解压约 23MB");
                main.postDelayed(this::refreshModelStatus, 2000);
            }
        }, 1500);
    }

    private void refreshStoreInfo() {
        final Context app = getApplicationContext();
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                CategoryVectorStore store = CategoryVectorStore.get(app);
                int count = store.count();
                int pairs = store.countDistinctPairs();
                int cats = store.countDistinctCategories();
                long bytes = store.totalBytes();
                String size = bytes > 1024 * 1024
                        ? String.format("%.1f MB", bytes / 1024.0 / 1024.0)
                        : String.format("%.0f KB", Math.max(1, bytes / 1024.0));
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    tvStoreInfo.setText("向量库：" + count + " 条 · " + cats + " 个分类 · "
                            + pairs + " 个细分类 · 占用 " + size);
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (!isFinishing()) tvStoreInfo.setText("向量库不可用");
                });
            }
        });
    }

    private void startLearning() {
        if (VectorLearningPipeline.isRunning()) {
            Toast.makeText(this, "已有学习任务在进行中", Toast.LENGTH_SHORT).show();
            return;
        }
        if (rbCsv.isChecked() && pendingCsvUri == null) {
            csvPicker.launch(new String[]{"text/*", "application/csv", "application/vnd.ms-excel", "*/*"});
            return;
        }

        cardResult.setVisibility(View.GONE);
        cardProgress.setVisibility(View.VISIBLE);
        progressBar.setProgress(0);
        tvPercent.setText("0%");
        tvStage.setText("准备中");
        tvProgressDetail.setText("");
        btnStart.setEnabled(false);
        btnStart.setText("学习中…");

        if (rbCsv.isChecked()) {
            VectorLearningPipeline.startCsv(this, pendingCsvUri, this);
        } else {
            VectorLearningPipeline.startLocal(this, this);
        }
    }

    private void rebuildAnchors() {
        Toast.makeText(this, "正在重建锚点…", Toast.LENGTH_SHORT).show();
        BgeEmbedder.get(this).executor().execute(() -> {
            CategoryVectorStore.get(this).rebuildAnchors(this);
            main.post(() -> {
                if (isFinishing()) return;
                refreshStoreInfo();
                Toast.makeText(this, "锚点已重建", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void confirmClear() {
        com.example.budgetapp.util.CustomDialogHelper.builder(this)
                .title("清空向量库")
                .message("将删除全部已学习的样本与锚点，此操作不可撤销。")
                .extra("清空后悬浮窗不再自动选择分类，\n需要重新学习才能恢复。")
                .cancelText("取消")
                .confirmText("清空")
                .confirmColorRes(R.color.income_red)
                .onConfirm(this::clearVectorStore)
                .show();
    }

    private void clearVectorStore() {
        final Context app = getApplicationContext();
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                CategoryVectorStore.get(app).clearAll();
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    refreshStoreInfo();
                    cardResult.setVisibility(View.GONE);
                    Toast.makeText(this, "向量库已清空", Toast.LENGTH_SHORT).show();
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        Toast.makeText(this, "清空失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    // ==================== 学习回调 ====================

    @Override
    public void onStage(int stage, String label) {
        if (miuixBridge != null) {
            miuixBridge.getStageLabel().setValue(label);
            return;
        }
        tvStage.setText(label);
    }

    @Override
    public void onProgress(int done, int total) {
        int pct;
        if (total <= 0) {
            pct = 0;
        } else {
            pct = (int) (done * 100L / total);
        }
        if (miuixBridge != null) {
            miuixBridge.getProgressPercent().setIntValue(pct);
            miuixBridge.getProgressDetail().setValue(done + " / " + total);
            return;
        }
        progressBar.setProgress(pct);
        tvPercent.setText(pct + "%");
        tvProgressDetail.setText(done + " / " + total);
    }

    @Override
    public void onFinished(VectorLearningPipeline.LearnResult r) {
        StringBuilder sb = new StringBuilder();
        sb.append("解析 ").append(r.parsed).append(" 条 → 可学习 ")
                .append(r.kept + r.deduped).append(" 条\n");
        for (Map.Entry<SampleFilter.Reason, Integer> e : r.skipped.entrySet()) {
            sb.append("· 跳过（").append(SampleFilter.describe(e.getKey())).append("）：")
                    .append(e.getValue()).append(" 条\n");
        }
        if (r.kept == 0 && r.deduped == 0) {
            sb.append("\n没有可学习的数据。若账单备注多为「日期 + auto/manual」这类占位内容，属于正常现象。");
        }
        String detailText = sb.toString().trim();

        if (miuixBridge != null) {
            miuixBridge.isRunning().setValue(false);
            miuixBridge.getResultTitle().setValue("学习完成");
            miuixBridge.getResultSummary().setValue(r.summary());
            miuixBridge.getResultDetail().setValue(detailText);
            miuixBridge.getStoreRefreshTick().setIntValue(miuixBridge.getStoreRefreshTick().getIntValue() + 1);
            return;
        }

        btnStart.setEnabled(true);
        btnStart.setText("开始学习");
        cardProgress.setVisibility(View.GONE);
        cardResult.setVisibility(View.VISIBLE);

        tvResultTitle.setText("学习完成");
        tvResultSummary.setText(r.summary());
        tvResultDetail.setText(detailText);

        refreshStoreInfo();
    }

    @Override
    public void onError(String msg) {
        if (miuixBridge != null) {
            miuixBridge.isRunning().setValue(false);
            miuixBridge.getResultTitle().setValue("学习失败");
            miuixBridge.getResultSummary().setValue(msg == null ? "未知错误" : msg);
            miuixBridge.getResultDetail().setValue("");
            return;
        }
        btnStart.setEnabled(true);
        btnStart.setText("开始学习");
        cardProgress.setVisibility(View.GONE);
        cardResult.setVisibility(View.VISIBLE);
        tvResultTitle.setText("学习失败");
        tvResultSummary.setText(msg == null ? "未知错误" : msg);
        tvResultDetail.setText("");
    }
}
