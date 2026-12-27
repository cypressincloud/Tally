package com.example.budgetapp.vector;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * bge-small-zh-v1.5 的本地推理封装。
 *
 * - 输入：input_ids / attention_mask / token_type_ids
 * - 输出：last_hidden_state，取 [CLS]（第 0 个 token）后做 L2 归一化
 * - 单线程执行器串行化调用（OrtSession 非线程安全）
 */
public final class BgeEmbedder {

    private static final String TAG = "BgeEmbedder";

    private static volatile BgeEmbedder INSTANCE;

    private final Context appContext;
    private final ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "bge-embed");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private OrtEnvironment env;
    private OrtSession session;
    private BgeTokenizer tokenizer;
    private int dim = VectorConfig.EMBED_DIM;

    private volatile boolean ready = false;
    private volatile boolean loading = false;
    private volatile long lastLoadAttempt = 0L;
    private volatile long lastUsedAt = 0L;
    private final AtomicBoolean warmedUp = new AtomicBoolean(false);

    private BgeEmbedder(Context ctx) {
        this.appContext = ctx.getApplicationContext();
    }

    public static BgeEmbedder get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (BgeEmbedder.class) {
                if (INSTANCE == null) {
                    INSTANCE = new BgeEmbedder(ctx);
                }
            }
        }
        return INSTANCE;
    }

    public boolean isReady() {
        return ready;
    }

    public ExecutorService executor() {
        return exec;
    }

    public int dim() {
        return dim;
    }

    /** 后台预热：加载模型 + 跑一次空推理，避免首次记账卡顿 */
    public void warmUpAsync() {
        if (ready) return;
        // 加载失败后 30 秒内不再重试，避免每笔账单都重复解压/建 session
        long now = System.currentTimeMillis();
        if (now - lastLoadAttempt < 30_000L) return;
        lastLoadAttempt = now;
        exec.execute(() -> {
            try {
                ensureLoaded();
                if (ready && warmedUp.compareAndSet(false, true)) {
                    long t0 = System.currentTimeMillis();
                    embedSync("预热");
                    Log.i(TAG, "warmup done in " + (System.currentTimeMillis() - t0) + "ms");
                }
            } catch (Throwable e) {
                Log.w(TAG, "warmup failed", e);
            }
        });
    }

    public synchronized void ensureLoaded() {
        if (ready || loading) return;
        loading = true;
        long t0 = System.currentTimeMillis();
        try {
            if (tokenizer == null) {
                tokenizer = new BgeTokenizer(appContext);
            }
            if (!tokenizer.isLoaded()) {
                throw new IllegalStateException("vocab.txt 加载失败");
            }

            File modelFile = prepareModelFile();
            env = OrtEnvironment.getEnvironment();

            OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
            opts.setIntraOpNumThreads(Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors() / 2)));
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);

            session = env.createSession(modelFile.getAbsolutePath(), opts);
            ready = true;
            VectorConfig.setModelReady(appContext, true);
            Log.i(TAG, "model loaded in " + (System.currentTimeMillis() - t0)
                    + "ms, inputs=" + session.getInputNames());
        } catch (Throwable e) {
            ready = false;
            VectorConfig.setModelReady(appContext, false);
            Log.e(TAG, "model load failed", e);
        } finally {
            loading = false;
        }
    }

    /** 把 assets 里的 onnx 复制到 filesDir（ORT 需要文件路径，直接读 byte[] 会多占 24MB） */
    private File prepareModelFile() throws Exception {
        File dir = new File(appContext.getFilesDir(), "vector");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("无法创建模型目录");
        }
        File out = new File(dir, "bge-small-zh-v1.5-int8.onnx");

        long assetSize = -1;
        try (InputStream is = appContext.getAssets().open(VectorConfig.MODEL_ASSET)) {
            assetSize = is.available();
        } catch (Exception ignored) {
        }

        if (out.exists() && assetSize > 0 && out.length() == assetSize) {
            return out;
        }

        try (InputStream is = appContext.getAssets().open(VectorConfig.MODEL_ASSET);
             OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = is.read(buf)) > 0) {
                os.write(buf, 0, n);
            }
            os.flush();
        }
        Log.i(TAG, "model copied to " + out.getAbsolutePath() + " (" + out.length() + " bytes)");
        return out;
    }

    /** 同步编码，调用方需自行保证不在主线程。synchronized：OrtSession 非线程安全 */
    public synchronized float[] embedSync(String text) {
        lastUsedAt = System.currentTimeMillis();
        if (!ready) {
            ensureLoaded();
            if (!ready) return null;
        }
        try {
            BgeTokenizer.Encoding enc = tokenizer.encode(text, BgeTokenizer.MAX_LEN);
            long[] shape = new long[]{1, enc.length()};

            try (OnnxTensor ids = OnnxTensor.createTensor(env, LongBuffer.wrap(enc.inputIds), shape);
                 OnnxTensor mask = OnnxTensor.createTensor(env, LongBuffer.wrap(enc.attentionMask), shape);
                 OnnxTensor types = OnnxTensor.createTensor(env, LongBuffer.wrap(enc.tokenTypeIds), shape)) {

                Map<String, OnnxTensor> inputs = new HashMap<>();
                inputs.put("input_ids", ids);
                inputs.put("attention_mask", mask);
                inputs.put("token_type_ids", types);

                try (OrtSession.Result result = session.run(inputs)) {
                    Object v = result.get(0).getValue();
                    if (!(v instanceof float[][][])) {
                        Log.e(TAG, "unexpected output type: " + (v == null ? "null" : v.getClass()));
                        return null;
                    }
                    float[][][] hidden = (float[][][]) v;
                    float[] cls = hidden[0][0];
                    dim = cls.length;
                    return l2normalize(cls);
                }
            }
        } catch (Throwable e) {
            Log.e(TAG, "embed failed", e);
            return null;
        }
    }

    /** 异步编码 */
    public void embedAsync(String text, Callback cb) {
        exec.execute(() -> {
            float[] v = embedSync(text);
            if (cb != null) cb.onResult(v);
        });
    }

    /**
     * 带超时的同步编码（在调用线程等待）。
     * 供无障碍链路使用：超过 PREDICT_TIMEOUT_MS 就放弃，走兜底分类。
     */
    public float[] embedWithTimeout(String text, long timeoutMs) {
        // 已经在推理线程上（如 CategoryPredictor 直接跑在 bge-embed 线程）→ 直接同步执行，
        // 否则提交到同一线程再等待会自我死锁。
        if (Thread.currentThread().getName().startsWith("bge-embed")) {
            return embedSync(text);
        }
        if (!ready) {
            warmUpAsync();
            return null;
        }
        final float[][] holder = new float[1][];
        final CountDownLatch latch = new CountDownLatch(1);
        exec.execute(() -> {
            try {
                holder[0] = embedSync(text);
            } finally {
                latch.countDown();
            }
        });
        try {
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                Log.w(TAG, "embed timeout: " + text);
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        return holder[0];
    }

    /** 批量编码（学习用），batch 内串行，批间可回调进度 */
    public List<float[]> embedBatch(List<String> texts, Progress progress) {
        List<float[]> out = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i++) {
            if (progress != null && progress.isCancelled()) break;
            float[] v = embedSync(texts.get(i));
            out.add(v);
            if (progress != null) progress.onStep(i + 1, texts.size());
        }
        return out;
    }

    private static float[] l2normalize(float[] v) {
        double sum = 0;
        for (float x : v) sum += x * x;
        double norm = Math.sqrt(sum);
        if (norm < 1e-8) return v;
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = (float) (v[i] / norm);
        }
        return out;
    }

    /**
     * 若当前已创建实例且满足空闲时间阈值，则在推理串行线程释放 OrtSession（回收 40~70MB Native 内存）。
     * 下次触发无障碍/AI 分类时会自动按需重新加载。
     */
    public static void releaseIfLoadedAsync(long minIdleMs) {
        BgeEmbedder inst = INSTANCE;
        if (inst == null || !inst.ready) return;
        inst.releaseSessionAsync(minIdleMs);
    }

    public void releaseSessionAsync(long minIdleMs) {
        if (!ready) return;
        exec.execute(() -> releaseSessionIfIdle(minIdleMs));
    }

    private synchronized void releaseSessionIfIdle(long minIdleMs) {
        if (!ready || session == null) return;
        long idle = System.currentTimeMillis() - lastUsedAt;
        if (minIdleMs > 0L && lastUsedAt > 0L && idle < minIdleMs) {
            return;
        }
        try {
            session.close();
            Log.i(TAG, "released idle OrtSession after " + idle + "ms to save native memory");
        } catch (Throwable ignored) {
        }
        session = null;
        ready = false;
        warmedUp.set(false);
        lastLoadAttempt = 0L;
    }

    public synchronized void close() {
        try {
            if (session != null) session.close();
        } catch (Exception ignored) {
        }
        session = null;
        ready = false;
        warmedUp.set(false);
    }

    public interface Callback {
        void onResult(float[] vector);
    }

    public interface Progress {
        void onStep(int done, int total);

        boolean isCancelled();
    }
}
