package com.example.budgetapp.util;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 统一后台线程池，收敛分散的裸 {@code new Thread(...).start()} 调用，
 * 限制并发线程上限并统一命名，便于排查性能问题与避免线程风暴。
 */
public final class AppExecutors {

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    /** 通用磁盘 / 数据库 / 文件导入导出 IO 线程池（有界，闲置自动回收） */
    private static final ThreadPoolExecutor IO_EXECUTOR = createBoundedPool(
            "tally-io-",
            2,
            Math.max(4, Runtime.getRuntime().availableProcessors()),
            30L
    );

    /** 网络 / AI API / WebDAV 请求线程池 */
    private static final ThreadPoolExecutor NETWORK_EXECUTOR = createBoundedPool(
            "tally-net-",
            2,
            6,
            30L
    );

    /** 单线程串行队列（适用于日志落盘、向量增量学习等需保序的轻量后台任务） */
    private static final ExecutorService SERIAL_EXECUTOR = Executors.newSingleThreadExecutor(
            namedFactory("tally-serial-", Thread.NORM_PRIORITY - 1)
    );

    private AppExecutors() {}

    private static ThreadPoolExecutor createBoundedPool(
            String prefix,
            int corePoolSize,
            int maxPoolSize,
            long keepAliveSeconds
    ) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                corePoolSize,
                maxPoolSize,
                keepAliveSeconds,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                namedFactory(prefix, Thread.NORM_PRIORITY)
        );
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    private static ThreadFactory namedFactory(String prefix, int priority) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.getAndIncrement());
            thread.setDaemon(true);
            thread.setPriority(priority);
            return thread;
        };
    }

    public static ExecutorService io() {
        return IO_EXECUTOR;
    }

    public static ExecutorService network() {
        return NETWORK_EXECUTOR;
    }

    public static ExecutorService serial() {
        return SERIAL_EXECUTOR;
    }

    public static void runOnIo(Runnable task) {
        if (task != null) {
            IO_EXECUTOR.execute(task);
        }
    }

    public static Future<?> submitIo(Runnable task) {
        return IO_EXECUTOR.submit(task);
    }

    public static void runOnNetwork(Runnable task) {
        if (task != null) {
            NETWORK_EXECUTOR.execute(task);
        }
    }

    public static Future<?> submitNetwork(Runnable task) {
        return NETWORK_EXECUTOR.submit(task);
    }

    public static void runOnSerial(Runnable task) {
        if (task != null) {
            SERIAL_EXECUTOR.execute(task);
        }
    }

    public static void runOnMain(Runnable task) {
        if (task == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            MAIN_HANDLER.post(task);
        }
    }
}
