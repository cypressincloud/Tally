package com.example.budgetapp.ui;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;

import java.util.Arrays;
import java.util.List;

public class OpenSourceLicenseActivity extends AppCompatActivity {

    private static final class LicenseItem {
        final String name;
        final String license;
        final String description;
        final String url;

        LicenseItem(String name, String license, String description, String url) {
            this.name = name;
            this.license = license;
            this.description = description;
            this.url = url;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this)) {
            com.example.budgetapp.miuix.MiuixOpenSourceLicenseEntry.attach(this);
            return;
        }

        setContentView(R.layout.activity_open_source_license);

        View rootView = findViewById(R.id.open_source_root);
        final int padLeft = rootView.getPaddingLeft();
        final int padTop = rootView.getPaddingTop();
        final int padRight = rootView.getPaddingRight();
        final int padBottom = rootView.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(
                    padLeft + insets.left,
                    padTop + insets.top,
                    padRight + insets.right,
                    padBottom + insets.bottom
            );
            return WindowInsetsCompat.CONSUMED;
        });

        RecyclerView rv = findViewById(R.id.rv_open_source_licenses);
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(new LicenseAdapter(buildLicenseList()));
    }

    private List<LicenseItem> buildLicenseList() {
        return Arrays.asList(
                new LicenseItem(
                        "Miuix (compose-miuix-ui)",
                        "Apache 2.0",
                        "澎湃风格 Compose UI 组件与图标库（miuix-android / miuix-icons-android）",
                        "https://github.com/compose-miuix-ui/miuix"
                ),
                new LicenseItem(
                        "Haze (chrisbanes/haze)",
                        "Apache 2.0",
                        "渐进式实时高斯模糊顶栏与毛玻璃效果引擎",
                        "https://github.com/chrisbanes/haze"
                ),
                new LicenseItem(
                        "Jetpack Compose",
                        "Apache 2.0",
                        "Android 声明式 UI 框架、三态记账日历手势、年月视图转场与 Material Icons Extended",
                        "https://developer.android.com/compose"
                ),
                new LicenseItem(
                        "Kotlin",
                        "Apache 2.0",
                        "Kotlin 编程语言与标准库支持",
                        "https://kotlinlang.org/"
                ),
                new LicenseItem(
                        "Kotlin Coroutines",
                        "Apache 2.0",
                        "异步协程、状态流与后台线程调度支持",
                        "https://github.com/Kotlin/kotlinx.coroutines"
                ),
                new LicenseItem(
                        "AndroidX & Jetpack",
                        "Apache 2.0",
                        "Room 数据库、DocumentFile、ViewPager2、CoordinatorLayout、ConstraintLayout、CardView、Lifecycle、Navigation、WorkManager、Biometric 与 Baseline Profile",
                        "https://developer.android.com/jetpack"
                ),
                new LicenseItem(
                        "Material Components for Android",
                        "Apache 2.0",
                        "Material Design 界面组件与主题样式",
                        "https://github.com/material-components/material-components-android"
                ),
                new LicenseItem(
                        "OkHttp (Square)",
                        "Apache 2.0",
                        "HTTP/2 与 WebSocket 网络客户端（AA 多人实时同步与云端接口通信）",
                        "https://github.com/square/okhttp"
                ),
                new LicenseItem(
                        "ZXing (Zebra Crossing)",
                        "Apache 2.0",
                        "AA 多人邀请二维码生成与相册图片识码解码引擎",
                        "https://github.com/zxing/zxing"
                ),
                new LicenseItem(
                        "MPAndroidChart",
                        "Apache 2.0",
                        "收支统计图表与可视化展示",
                        "https://github.com/PhilJay/MPAndroidChart"
                ),
                new LicenseItem(
                        "Gson",
                        "Apache 2.0",
                        "JSON 数据序列化与备份解析",
                        "https://github.com/google/gson"
                ),
                new LicenseItem(
                        "Apache POI",
                        "Apache 2.0",
                        "Excel 账单文件导入与导出支持",
                        "https://poi.apache.org/"
                ),
                new LicenseItem(
                        "FlexboxLayout",
                        "Apache 2.0",
                        "分类与标签流式弹性布局",
                        "https://github.com/google/flexbox-layout"
                ),
                new LicenseItem(
                        "lunar-java (6tail)",
                        "MIT",
                        "农历、干支纪年与节假日日期计算",
                        "https://github.com/6tail/lunar-java"
                ),
                new LicenseItem(
                        "AndroidSVG",
                        "Apache 2.0",
                        "资产自定义 SVG 矢量图标渲染支持",
                        "https://github.com/BigBadaboom/androidsvg"
                ),
                new LicenseItem(
                        "Shizuku API",
                        "Apache 2.0",
                        "无障碍自动保活与免权限激活支持",
                        "https://github.com/RikkaApps/Shizuku-API"
                ),
                new LicenseItem(
                        "ONNX Runtime",
                        "MIT",
                        "本地离线文本向量推理引擎",
                        "https://github.com/microsoft/onnxruntime"
                ),
                new LicenseItem(
                        "BAAI/bge-small-zh-v1.5",
                        "MIT",
                        "本地离线中文文本向量嵌入模型（无障碍智能分类）",
                        "https://huggingface.co/BAAI/bge-small-zh-v1.5"
                ),
                new LicenseItem(
                        "ML Kit Text Recognition",
                        "Apache 2.0",
                        "本地中文 OCR 文字识别支持",
                        "https://developers.google.com/ml-kit/vision/text-recognition"
                ),
                new LicenseItem(
                        "Xposed Framework API",
                        "Apache 2.0",
                        "澎湃 OS 小爱自动记账接管与 AI 记账劫持模块编译期接口",
                        "https://github.com/rovo89/XposedBridge"
                ),
                new LicenseItem(
                        "Cloudflare Workers & Wrangler",
                        "Apache 2.0",
                        "AA 多人同步边缘计算服务端模板与 SQLite Durable Objects 运行时支持",
                        "https://github.com/cloudflare/workers-sdk"
                )
        );
    }

    private void openUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开链接：" + url, Toast.LENGTH_SHORT).show();
        }
    }

    private class LicenseAdapter extends RecyclerView.Adapter<LicenseAdapter.VH> {
        private final List<LicenseItem> items;

        LicenseAdapter(List<LicenseItem> items) {
            this.items = items;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_open_source_license, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            LicenseItem item = items.get(position);
            holder.tvName.setText(item.name);
            holder.tvLicense.setText(item.license);
            holder.tvDesc.setText(item.description);
            holder.tvUrl.setText(item.url);
            holder.itemView.setOnClickListener(v -> openUrl(item.url));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView tvName;
            final TextView tvLicense;
            final TextView tvDesc;
            final TextView tvUrl;

            VH(View itemView) {
                super(itemView);
                tvName = itemView.findViewById(R.id.tv_lib_name);
                tvLicense = itemView.findViewById(R.id.tv_lib_license);
                tvDesc = itemView.findViewById(R.id.tv_lib_desc);
                tvUrl = itemView.findViewById(R.id.tv_lib_url);
            }
        }
    }
}
