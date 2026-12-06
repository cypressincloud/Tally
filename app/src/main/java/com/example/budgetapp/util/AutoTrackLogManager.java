package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 统一应用日志中心：
 * - 捕获本应用进程自身的 Logcat 日志（D/I/W/E）与未捕获崩溃堆栈；
 * - 向下兼容原有的无障碍界面文本抓取日志（归类为「无障碍」模块）；
 * - 使用独立日志文件循环保存，支持按级别、模块、应用包名、关键词多维筛选。
 */
public class AutoTrackLogManager {

    public static final String LEVEL_ALL = "ALL";
    public static final String LEVEL_ERROR = "E";
    public static final String LEVEL_WARN_PLUS = "W+";
    public static final String LEVEL_WARN = "W";
    public static final String LEVEL_INFO = "I";
    public static final String LEVEL_DEBUG = "D";

    public static final String MODULE_ALL = "全部";
    public static final String MODULE_CRASH = "崩溃异常";
    public static final String MODULE_AI = "AI记账";
    public static final String MODULE_VECTOR = "向量分类";
    public static final String MODULE_BACKUP = "备份同步";
    public static final String MODULE_A11Y = "无障碍";
    public static final String MODULE_XIAOAI = "小爱记账";
    public static final String MODULE_OTHER = "其他";

    public static final List<String> ALL_MODULES = Arrays.asList(
            MODULE_ALL,
            MODULE_CRASH,
            MODULE_AI,
            MODULE_VECTOR,
            MODULE_BACKUP,
            MODULE_A11Y,
            MODULE_XIAOAI,
            MODULE_OTHER
    );

    public static class LogEntry {
        public String time;
        public String packageName;
        public String message;
        public String level;
        public String module;
        public String tag;

        public LogEntry(String packageName, String message) {
            this(
                    new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(new Date()),
                    packageName,
                    message,
                    inferLevelFromMessage(message),
                    inferModuleFromPackageOrTag(packageName, "", message),
                    packageName != null ? packageName : ""
            );
        }

        public LogEntry(String time, String packageName, String message) {
            this(
                    time,
                    packageName,
                    message,
                    inferLevelFromMessage(message),
                    inferModuleFromPackageOrTag(packageName, "", message),
                    packageName != null ? packageName : ""
            );
        }

        public LogEntry(String time, String packageName, String message, String level, String module, String tag) {
            this.time = time != null ? time : "";
            this.packageName = packageName != null ? packageName : "";
            this.message = message != null ? message : "";
            this.level = (level != null && !level.isEmpty()) ? level : LEVEL_INFO;
            this.module = (module != null && !module.isEmpty()) ? module : MODULE_OTHER;
            this.tag = tag != null ? tag : "";
        }

        public boolean isError() {
            return LEVEL_ERROR.equals(level)
                    || "A".equals(level)
                    || "F".equals(level)
                    || MODULE_CRASH.equals(module);
        }

        public boolean isWarn() {
            return LEVEL_WARN.equals(level);
        }
    }

    private static final String PREFS_NAME = "TallySettings";
    private static final String KEY_A11Y_LOG_ENABLED = "enable_auto_track_log";
    private static final String KEY_APP_LOG_ENABLED = "enable_app_log_capture";
    private static final String LEGACY_LOGS_KEY = "saved_auto_track_logs";
    private static final String LOG_FILE_NAME = "app_logs.jsonl";
    private static final int MAX_LOGS = 2500;

    private static final List<LogEntry> logs = new ArrayList<>();
    private static final LinkedHashSet<String> packages = new LinkedHashSet<>();
    private static volatile Runnable observer;
    private static boolean isLoaded = false;
    private static volatile Context appContext;
    private static volatile boolean captureStarted = false;
    private static volatile boolean crashHandlerInstalled = false;
    private static volatile java.lang.Process logcatProcess;

    private static final ScheduledExecutorService saveExecutor = Executors.newSingleThreadScheduledExecutor();
    private static ScheduledFuture<?> pendingSaveTask;

    // 匹配 `logcat -v time` 行：05-12 18:20:01.123 E/TagName(12345): message
    private static final Pattern LOGCAT_TIME_PATTERN = Pattern.compile(
            "^(\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+([VDIWEAF])/([^:(]+?)\\s*\\(\\s*\\d+\\):\\s*(.*)$"
    );

    // 过滤高噪音的 Android 系统框架 D/I 日志（W/E 仍全部保留）
    private static final Set<String> NOISY_SYSTEM_TAGS = new HashSet<>(Arrays.asList(
            "ViewRootImpl", "InputMethodManager", "InsetsController", "InsetsSourceConsumer",
            "Choreographer", "OpenGLRenderer", "HWUI", "SurfaceControl", "BLASTBufferQueue",
            "BufferQueueProducer", "RenderThread", "ImeTracker", "WindowOnBackDispatcher",
            "CompatibilityChangeReporter", "TrafficStats", "libEGL", "AdrenoGLES", "Adreno",
            "vulkan", "gralloc4", "qdgralloc", "ProfileInstaller", "ziparchive", "nativeloader",
            "libc", "DecorView", "DisplayManager", "InputTransport", "VRI", "ScrollIdentify",
            "OplusScrollToTopManager", "MiuiMultiWindowUtils", "HandWritingStubImpl",
            "ForceDarkHelperStubImpl", "Looper", "FramePredict", "FrameInsert", "ScrollerOptimizationManager",
            "AppScoutStateMachine", "SchedBoost", "ActivityThread", "ResourcesManager", "LoadedApk"
    ));

    // =========================================================================
    // 初始化：进程日志捕获 + 崩溃钩子
    // =========================================================================

    public static void init(Context context) {
        if (context == null) return;
        appContext = context.getApplicationContext();
        loadLogsIfNeeded(appContext);
        installCrashHandler(appContext);
        if (isAppLogEnabled(appContext)) {
            startAppLogCapture();
        }
    }

    private static synchronized void installCrashHandler(Context ctx) {
        if (crashHandlerInstalled) return;
        crashHandlerInstalled = true;
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                String stack = Log.getStackTraceString(throwable);
                String msg = "线程 [" + thread.getName() + "] 发生未捕获异常:\n" + stack;
                String now = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(new Date());
                LogEntry crashEntry = new LogEntry(
                        now,
                        ctx.getPackageName(),
                        msg,
                        LEVEL_ERROR,
                        MODULE_CRASH,
                        "UncaughtException"
                );
                synchronized (AutoTrackLogManager.class) {
                    logs.add(crashEntry);
                    trimIfNeededLocked();
                }
                saveLogsToDiskNow(ctx);
            } catch (Throwable ignored) {
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, throwable);
                }
            }
        });
    }

    public static synchronized void startAppLogCapture() {
        if (captureStarted || appContext == null) return;
        captureStarted = true;
        Thread t = new Thread(() -> {
            int pid = Process.myPid();
            while (captureStarted) {
                java.lang.Process proc = null;
                try {
                    proc = new ProcessBuilder("logcat", "--pid=" + pid, "-v", "time", "-T", "80")
                            .redirectErrorStream(true)
                            .start();
                    logcatProcess = proc;
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while (captureStarted && (line = reader.readLine()) != null) {
                            handleLogcatLine(line);
                        }
                    }
                } catch (Throwable ignored) {
                    if (!captureStarted) break;
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ie) {
                        break;
                    }
                } finally {
                    if (proc != null) {
                        try {
                            proc.destroy();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }, "Tally-LogcatCapture");
        t.setDaemon(true);
        t.start();
    }

    public static synchronized void stopAppLogCapture() {
        captureStarted = false;
        java.lang.Process proc = logcatProcess;
        logcatProcess = null;
        if (proc != null) {
            try {
                proc.destroy();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void handleLogcatLine(String line) {
        if (line == null || line.isEmpty() || line.startsWith("---------")) return;
        Matcher m = LOGCAT_TIME_PATTERN.matcher(line);
        if (!m.matches()) return;

        String time = m.group(1);
        String level = m.group(2);
        String tag = m.group(3) != null ? m.group(3).trim() : "";
        String msg = m.group(4) != null ? m.group(4).trim() : "";
        if (msg.isEmpty()) return;

        // 跳过 Verbose 与系统高噪音 D/I 日志，保留全部 W/E 报错与项目自身日志
        if ("V".equals(level)) return;
        boolean isWarnOrError = LEVEL_ERROR.equals(level) || "A".equals(level) || "F".equals(level) || LEVEL_WARN.equals(level);
        if (!isWarnOrError && isNoisySystemTag(tag)) {
            return;
        }
        // 避免自身日志写入产生回环
        if ("AutoTrackLogManager".equals(tag)) return;

        String pkg = appContext != null ? appContext.getPackageName() : "com.example.budgetapp";
        String module = inferModuleFromPackageOrTag(pkg, tag, msg);
        addEntryInternal(new LogEntry(time, pkg, msg, normalizeLevel(level), module, tag), false);
    }

    private static boolean isNoisySystemTag(String tag) {
        if (tag == null || tag.isEmpty()) return true;
        if (NOISY_SYSTEM_TAGS.contains(tag)) return true;
        return tag.startsWith("VRI[")
                || tag.startsWith("ViewRootImpl")
                || tag.startsWith("Miui")
                || tag.startsWith("Oplus")
                || tag.startsWith("Insets")
                || tag.startsWith("Ime")
                || tag.startsWith("Surface")
                || tag.startsWith("HWUI")
                || tag.startsWith("Gralloc")
                || tag.startsWith("Adreno")
                || tag.startsWith("GraphicBuffer")
                || tag.startsWith("Skia");
    }

    private static String normalizeLevel(String level) {
        if ("F".equals(level) || "A".equals(level)) return LEVEL_ERROR;
        return level;
    }

    private static String inferLevelFromMessage(String message) {
        if (message == null) return LEVEL_INFO;
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("exception") || lower.contains("fatal") || lower.contains("crash")
                || message.contains("失败") || message.contains("异常") || message.contains("错误") || message.contains("❌")) {
            return LEVEL_ERROR;
        }
        if (lower.contains("warn") || message.contains("警告") || message.contains("超时") || message.contains("⚠")) {
            return LEVEL_WARN;
        }
        return LEVEL_INFO;
    }

    private static String inferModuleFromPackageOrTag(String packageName, String tag, String msg) {
        String combined = ((tag != null ? tag : "") + " " + (msg != null ? msg : "")).toLowerCase(Locale.ROOT);
        if (combined.contains("uncaughtexception") || combined.contains("androidruntime") || combined.contains("fatal exception")) {
            return MODULE_CRASH;
        }
        if (combined.contains("xiaoai") || combined.contains("小爱")) {
            return MODULE_XIAOAI;
        }
        if (combined.contains("vector") || combined.contains("bge") || combined.contains("categorypredictor")
                || combined.contains("samplefilter") || combined.contains("向量")) {
            return MODULE_VECTOR;
        }
        if (combined.contains("aichat") || combined.contains("aiaccounting") || combined.contains("vision")
                || combined.contains("ocr") || combined.contains("prompt") || combined.contains("ai 记账") || combined.contains("ai记账")) {
            return MODULE_AI;
        }
        if (combined.contains("backup") || combined.contains("webdav") || combined.contains("demomode") || combined.contains("同步")) {
            return MODULE_BACKUP;
        }
        if (combined.contains("accessibility") || combined.contains("selecttospeak") || combined.contains("autotrack") || combined.contains("无障碍")) {
            return MODULE_A11Y;
        }
        // 非本应用包名通常来自无障碍界面抓取
        if (packageName != null && !packageName.isEmpty() && !"com.example.budgetapp".equals(packageName)) {
            return MODULE_A11Y;
        }
        return MODULE_OTHER;
    }

    // =========================================================================
    // 开关配置
    // =========================================================================

    /** 无障碍文本抓取开关（保持原方法名兼容既有调用） */
    public static boolean isLogEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_A11Y_LOG_ENABLED, false);
    }

    public static void setLogEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_A11Y_LOG_ENABLED, enabled).apply();
    }

    /** 应用自身运行日志抓取开关（默认开启） */
    public static boolean isAppLogEnabled(Context context) {
        if (context == null) return true;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_APP_LOG_ENABLED, true);
    }

    public static void setAppLogEnabled(Context context, boolean enabled) {
        if (context == null) return;
        appContext = context.getApplicationContext();
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_APP_LOG_ENABLED, enabled).apply();
        if (enabled) {
            startAppLogCapture();
        } else {
            stopAppLogCapture();
        }
    }

    // =========================================================================
    // 日志写入、持久化与读取
    // =========================================================================

    public static synchronized void loadLogsIfNeeded(Context context) {
        if (isLoaded || context == null) return;
        isLoaded = true;
        appContext = context.getApplicationContext();

        File logFile = new File(appContext.getFilesDir(), LOG_FILE_NAME);
        if (logFile.exists()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(logFile), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.trim().isEmpty()) continue;
                    try {
                        JSONObject obj = new JSONObject(line);
                        String t = obj.optString("t", "");
                        String p = obj.optString("p", "");
                        String m = obj.optString("m", "");
                        String l = obj.optString("l", inferLevelFromMessage(m));
                        String tag = obj.optString("g", p);
                        String mod = obj.optString("mod", inferModuleFromPackageOrTag(p, tag, m));
                        logs.add(new LogEntry(t, p, m, l, mod, tag));
                        if (MODULE_A11Y.equals(mod) && !p.isEmpty()) {
                            packages.add(p);
                        }
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 一次性迁移旧 SharedPreferences 中的历史无障碍日志
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedJson = prefs.getString(LEGACY_LOGS_KEY, null);
        if (savedJson != null && !savedJson.isEmpty()) {
            try {
                JSONArray array = new JSONArray(savedJson);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject obj = array.getJSONObject(i);
                    String p = obj.optString("p", "");
                    String m = obj.optString("m", "");
                    logs.add(new LogEntry(obj.optString("t", ""), p, m, inferLevelFromMessage(m), MODULE_A11Y, p));
                    if (!p.isEmpty()) packages.add(p);
                }
                prefs.edit().remove(LEGACY_LOGS_KEY).apply();
                scheduleSave();
            } catch (Exception ignored) {
            }
        }
        trimIfNeededLocked();
    }

    public static void saveLogsToDisk(Context context) {
        if (context != null) appContext = context.getApplicationContext();
        scheduleSave();
    }

    private static synchronized void scheduleSave() {
        if (appContext == null) return;
        if (pendingSaveTask != null && !pendingSaveTask.isDone()) return;
        final Context ctx = appContext;
        pendingSaveTask = saveExecutor.schedule(() -> saveLogsToDiskNow(ctx), 1500, TimeUnit.MILLISECONDS);
    }

    private static void saveLogsToDiskNow(Context context) {
        if (context == null) return;
        List<LogEntry> snapshot;
        synchronized (AutoTrackLogManager.class) {
            int start = Math.max(0, logs.size() - MAX_LOGS);
            snapshot = new ArrayList<>(logs.subList(start, logs.size()));
        }
        File file = new File(context.getFilesDir(), LOG_FILE_NAME);
        File tmp = new File(context.getFilesDir(), LOG_FILE_NAME + ".tmp");
        try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8))) {
            for (LogEntry e : snapshot) {
                JSONObject obj = new JSONObject();
                obj.put("t", e.time);
                obj.put("p", e.packageName);
                obj.put("m", e.message);
                obj.put("l", e.level);
                obj.put("mod", e.module);
                obj.put("g", e.tag);
                bw.write(obj.toString());
                bw.newLine();
            }
            bw.flush();
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(file);
        } catch (Exception ignored) {
        }
    }

    public static void setObserver(Runnable obs) {
        observer = obs;
    }

    /** 兼容既有无障碍 / 小爱日志写入入口 */
    public static void addLog(String packageName, String message) {
        String level = inferLevelFromMessage(message);
        String module = inferModuleFromPackageOrTag(packageName, "", message);
        String now = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(new Date());
        addEntryInternal(new LogEntry(now, packageName, message, level, module, packageName), true);
    }

    /** 主动写入带级别与模块的应用日志 */
    public static void addAppLog(String level, String module, String tag, String message) {
        String pkg = appContext != null ? appContext.getPackageName() : "com.example.budgetapp";
        String now = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(new Date());
        addEntryInternal(new LogEntry(now, pkg, message, level, module, tag), false);
    }

    private static void addEntryInternal(LogEntry entry, boolean recordPackage) {
        synchronized (AutoTrackLogManager.class) {
            if (recordPackage && entry.packageName != null && !entry.packageName.isEmpty()) {
                packages.add(entry.packageName);
            }
            logs.add(entry);
            trimIfNeededLocked();
        }
        scheduleSave();
        Runnable obs = observer;
        if (obs != null) {
            obs.run();
        }
    }

    private static void trimIfNeededLocked() {
        while (logs.size() > MAX_LOGS) {
            logs.remove(0);
        }
    }

    // =========================================================================
    // 查询与多维筛选
    // =========================================================================

    public static synchronized List<LogEntry> getLogs(Context context, String filterPackage) {
        return getFilteredLogs(context, LEVEL_ALL, MODULE_ALL, filterPackage, "");
    }

    public static synchronized List<LogEntry> getFilteredLogs(
            Context context,
            String levelFilter,
            String moduleFilter,
            String packageFilter,
            String keyword
    ) {
        loadLogsIfNeeded(context);
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        boolean checkPkg = packageFilter != null && !packageFilter.isEmpty()
                && !"全部".equals(packageFilter) && !"全部应用".equals(packageFilter);
        boolean checkModule = moduleFilter != null && !moduleFilter.isEmpty() && !MODULE_ALL.equals(moduleFilter);

        List<LogEntry> result = new ArrayList<>();
        for (LogEntry entry : logs) {
            if (checkModule && !moduleFilter.equals(entry.module)) {
                continue;
            }
            if (checkPkg && !packageFilter.equals(entry.packageName)) {
                continue;
            }
            if (!matchesLevel(entry, levelFilter)) {
                continue;
            }
            if (!kw.isEmpty()) {
                boolean matchMsg = entry.message != null && entry.message.toLowerCase(Locale.ROOT).contains(kw);
                boolean matchTag = entry.tag != null && entry.tag.toLowerCase(Locale.ROOT).contains(kw);
                boolean matchMod = entry.module != null && entry.module.toLowerCase(Locale.ROOT).contains(kw);
                boolean matchPkg = entry.packageName != null && entry.packageName.toLowerCase(Locale.ROOT).contains(kw);
                if (!matchMsg && !matchTag && !matchMod && !matchPkg) {
                    continue;
                }
            }
            result.add(entry);
        }
        return result;
    }

    private static boolean matchesLevel(LogEntry entry, String levelFilter) {
        if (levelFilter == null || levelFilter.isEmpty() || LEVEL_ALL.equals(levelFilter)) {
            return true;
        }
        if (LEVEL_ERROR.equals(levelFilter)) {
            return entry.isError();
        }
        if (LEVEL_WARN_PLUS.equals(levelFilter)) {
            return entry.isError() || entry.isWarn();
        }
        return levelFilter.equals(entry.level);
    }

    public static int countErrors(List<LogEntry> list) {
        if (list == null) return 0;
        int count = 0;
        for (LogEntry e : list) {
            if (e != null && e.isError()) count++;
        }
        return count;
    }

    public static synchronized List<String> getPackages(Context context) {
        loadLogsIfNeeded(context);
        List<String> list = new ArrayList<>();
        list.add("全部");
        list.addAll(packages);
        return list;
    }

    public static synchronized void clearLogs(Context context) {
        logs.clear();
        packages.clear();
        Context ctx = context != null ? context.getApplicationContext() : appContext;
        if (ctx != null) {
            File file = new File(ctx.getFilesDir(), LOG_FILE_NAME);
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().remove(LEGACY_LOGS_KEY).apply();
        }
        Runnable obs = observer;
        if (obs != null) obs.run();
    }

    public static String formatExportText(List<LogEntry> entries, String filterSummary) {
        StringBuilder sb = new StringBuilder();
        sb.append("--- Tally 运行日志 ---\n");
        if (filterSummary != null && !filterSummary.isEmpty()) {
            sb.append("筛选条件: ").append(filterSummary).append("\n");
        }
        sb.append("共 ").append(entries != null ? entries.size() : 0).append(" 条\n\n");
        if (entries != null) {
            for (LogEntry e : entries) {
                sb.append("[").append(e.time).append("] [").append(e.level).append("] [")
                        .append(e.module).append("] ")
                        .append(e.tag.isEmpty() ? e.packageName : e.tag)
                        .append(": ").append(e.message).append("\n");
            }
        }
        return sb.toString();
    }
}
