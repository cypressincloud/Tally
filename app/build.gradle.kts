import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val aaSyncLocalProps = Properties().apply {
    val f = rootProject.file("aa_sync.local.properties")
    if (f.exists()) {
        f.inputStream().use { load(it) }
    }
}
val defaultAaSyncHost = (aaSyncLocalProps.getProperty("AA_SYNC_HOST") ?: "")
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.example.budgetapp"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.budgetapp"
        minSdk = 26
        targetSdk = 36
        versionCode = 119
        versionName = "3.9.8"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "DEFAULT_AA_SYNC_HOST", "\"$defaultAaSyncHost\"")
    }

    // 按 ABI 分包输出 arm64-v8a / armeabi-v7a 独立 APK，单包立省约 18MB
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    // .onnx 不能被 aapt 压缩，否则 ORT 需要先解压，启动更慢且占双份空间
    androidResources {
        noCompress += listOf("onnx")
    }

    // 导出 Room schema，用于核对迁移 SQL 是否与实体定义一致
    defaultConfig {
        javaCompileOptions {
            annotationProcessorOptions {
                arguments += mapOf("room.schemaLocation" to "$projectDir/schemas")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // 跳过 Release 打包时的全量 Lint 静态检查，大幅缩短正式包构建耗时
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    buildFeatures {
        viewBinding = true
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        }
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_stability.conf"))
}

dependencies {
    // Shizuku 核心依赖
    val shizukuVersion = "13.1.5"
    implementation("dev.rikka.shizuku:api:$shizukuVersion")
    implementation("dev.rikka.shizuku:provider:$shizukuVersion")

    // WorkManager (用于定期静默保活自愈检测)
    implementation("androidx.work:work-runtime:2.9.0")

    // --- 默认生成的依赖 (不要删，如果报错就保留你原来的) ---
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)

    // --- 下面是手动添加的库 (直接用字符串，不要用 libs.xxx) ---

    // 1. Navigation (导航)
    implementation("androidx.navigation:navigation-fragment:2.7.7")
    implementation("androidx.navigation:navigation-ui:2.7.7")

    // 2. Room Database (数据库)
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    annotationProcessor("androidx.room:room-compiler:$roomVersion") // Java 项目使用 annotationProcessor

    // 3. ViewModel & LiveData
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.7.0")
    implementation("androidx.lifecycle:lifecycle-livedata:2.7.0")

    // 4. MPAndroidChart (图表库)
    implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
    implementation("com.google.code.gson:gson:2.10.1")

    implementation("androidx.cardview:cardview:1.0.0")

    implementation("com.google.android.material:material:1.12.0")

    implementation("androidx.documentfile:documentfile:1.0.1")

    // 轻量 .xls 解析器 (~700 KB)；.xlsx 由项目内 SimpleExcelReader 零依赖解析
    implementation("net.sourceforge.jexcelapi:jxl:2.6.12") {
        exclude(group = "log4j", module = "log4j")
    }

    implementation("androidx.biometric:biometric:1.1.0")

    implementation("cn.6tail:lunar:1.3.15")

    implementation("com.google.android.flexbox:flexbox:3.0.0")

    implementation("com.google.mlkit:text-recognition-chinese:16.0.0")

    implementation("com.caverock:androidsvg-aar:1.4")

    // 9. 本地文本向量推理（无障碍智能分类）
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")

    // 10. LSPosed / Xposed Hook API（仅编译期依赖，零体积开销）
    compileOnly("de.robv.android.xposed:api:82")

    // 11. Jetpack Compose & Miuix UI
    implementation(libs.activity.compose)
    implementation("androidx.compose.runtime:runtime-livedata:1.7.8")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation(libs.miuix)
    implementation(libs.miuix.icons)
    implementation("dev.chrisbanes.haze:haze:1.5.2")

    // 12. AA 多人同步（HTTP / WebSocket 与二维码生成/相册解码）
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
}
