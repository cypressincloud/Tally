# ============================================================
# BudgetApp (柏芸记账) R8 / ProGuard 规则
# ============================================================

-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keepattributes SourceFile,LineNumberTable

# -------------------- Gson 序列化模型 --------------------
-keep class com.google.gson.** { *; }
-keep class * extends com.google.gson.TypeAdapter
-keep class * extends com.google.gson.TypeAdapterFactory
-keep class * extends com.google.gson.JsonSerializer
-keep class * extends com.google.gson.JsonDeserializer
-keep class * extends com.google.gson.reflect.TypeToken

# 保留数据库实体、备份 DTO、AI/无障碍/AA 同步数据模型字段名（防止 Gson 反射失效）
-keep class com.example.budgetapp.database.** { *; }
-keep class com.example.budgetapp.BackupData { *; }
-keep class com.example.budgetapp.BackupData$** { *; }
-keep class com.example.budgetapp.BackupManager$** { *; }
-keep class com.example.budgetapp.util.ExternalImportHelper$** { *; }
-keep class com.example.budgetapp.ai.** { *; }
-keep class com.example.budgetapp.a11y.** { *; }
-keep class com.example.budgetapp.aa.** { *; }
-keep class com.example.budgetapp.vector.** { *; }
-keep class com.example.budgetapp.util.AutoAssetManager$** { *; }
-keep class com.example.budgetapp.util.KeywordManager$** { *; }
-keep class com.example.budgetapp.util.LedgerManager$** { *; }
-keep class com.example.budgetapp.util.AutoRenewalManager$** { *; }
-keep class com.example.budgetapp.util.CustomThemeManager$** { *; }
-keep class com.example.budgetapp.util.VibrationConfig$** { *; }

# -------------------- Room --------------------
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# -------------------- ONNX Runtime (本地向量模型) --------------------
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# -------------------- Google ML Kit (中文 OCR) --------------------
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# -------------------- Shizuku --------------------
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# -------------------- LSPosed / Xposed Hook 入口 --------------------
-keep class com.example.budgetapp.xposed.** { *; }
-dontwarn de.robv.android.xposed.**

# -------------------- JXL (.xls 轻量读取) --------------------
-keep class jxl.** { *; }
-dontwarn jxl.**
-dontwarn org.apache.log4j.**

# -------------------- OkHttp / Kotlin / 图表 / SVG / ZXing --------------------
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.github.mikephil.charting.**
-dontwarn com.caverock.androidsvg.**
-keep class com.caverock.androidsvg.** { *; }
-keep class com.google.zxing.** { *; }
-keep class com.nlf.calendar.** { *; }
