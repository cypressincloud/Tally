package com.example.budgetapp.ai;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.aa.AaQuickRecordHelper;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.ui.AiChatActivity;
import com.example.budgetapp.util.BookkeepingToastHelper;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.LedgerManager;
import com.example.budgetapp.util.ScreenshotAutoSaveManager;
import com.example.budgetapp.util.TagManager;
import com.example.budgetapp.vector.BgeEmbedder;
import com.example.budgetapp.vector.CategoryPredictor;
import com.example.budgetapp.vector.VectorConfig;
import com.example.budgetapp.widget.WidgetUtils;
import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 控制中心「截屏记账」处理管线（方式 B）：
 * - 未开启 AI 静默记账：将截图写入私有缓存并直接拉起 AiChatActivity 展示识别卡片；
 * - 已开启 AI 静默记账：留在当前 App，纯后台完成视觉/OCR 识别、向量分类、双向资产入库与悬浮 Toast 反馈。
 */
public final class BackgroundAiScreenshotHelper {

    private static final String TAG = "BgAiScreenshot";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private BackgroundAiScreenshotHelper() {}

    public static void processCapturedBitmap(Context context, Bitmap rawBitmap) {
        if (context == null || rawBitmap == null) return;
        final Context appCtx = context.getApplicationContext();

        WORKER.execute(() -> {
            Bitmap scaledBitmap = null;
            try {
                scaledBitmap = prepareVisionScreenshot(rawBitmap);
                if (scaledBitmap != rawBitmap && !rawBitmap.isRecycled()) {
                    rawBitmap.recycle();
                }

                ByteArrayOutputStream out = new ByteArrayOutputStream();
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 75, out);
                byte[] jpegBytes = out.toByteArray();

                // 写入私有缓存目录（不污染系统相册）
                File cacheFile = saveToTempCache(appCtx, jpegBytes);
                if (cacheFile == null) {
                    BookkeepingToastHelper.showMessage(appCtx, "截屏记账：保存临时截图失败");
                    return;
                }

                AiConfig aiConfig = AiConfig.load(appCtx);
                if (!aiConfig.enabled || !aiConfig.hasAnyScreenshotSupport()) {
                    BookkeepingToastHelper.showMessage(appCtx, "截屏记账：请先启用 AI 并配置视觉或文本模型");
                    launchAiChatWithScreenshot(appCtx, cacheFile.getAbsolutePath());
                    return;
                }

                boolean isSilent = AiConfig.isSilentAiRecordingEnabled(appCtx);
                if (!isSilent) {
                    // 未开启 AI 静默记账 -> 直接跳转 AI 记账页展示识别进度与确认卡片
                    launchAiChatWithScreenshot(appCtx, cacheFile.getAbsolutePath());
                    return;
                }

                // 已开启 AI 静默记账 -> 留在当前 App，纯后台识图并入账
                BookkeepingToastHelper.showProgress(appCtx, "识别中", "AI 截屏识图中…", "截屏记账：正在识图…");

                String savedPhotoPath = "";
                try {
                    String path = new ScreenshotAutoSaveManager(appCtx).saveScreenshot(scaledBitmap);
                    if (path != null) savedPhotoPath = path;
                } catch (Throwable ignored) {}

                if (VectorConfig.isEnabled(appCtx)) {
                    try {
                        BgeEmbedder.get(appCtx).warmUpAsync();
                    } catch (Throwable ignored) {}
                }

                AiAccountingClient aiClient = new AiAccountingClient();
                aiClient.setConfig(aiConfig);
                List<TransactionDraft> drafts = null;
                Exception lastError = null;

                // 优先级 1：视觉模型
                if (aiConfig.isVisionReady()) {
                    try {
                        drafts = aiClient.parseVisionImage(appCtx, "请提取截图里的记账信息。", jpegBytes, "image/jpeg");
                    } catch (Exception e) {
                        lastError = e;
                        Log.w(TAG, "Vision parse failed, trying OCR fallback", e);
                    }
                }

                // 优先级 2：OCR + 文本模型降级
                if ((drafts == null || drafts.isEmpty()) && aiConfig.isTextReady()) {
                    try {
                        ScreenshotOcrHelper ocrHelper = new ScreenshotOcrHelper();
                        OcrExtractResult ocrResult = ocrHelper.extract(scaledBitmap);
                        if (ocrResult != null && ocrResult.hasText()) {
                            drafts = aiClient.parseText(appCtx, ocrResult.buildPrompt());
                        } else if (lastError == null) {
                            lastError = new IllegalStateException("未能从截图中提取到有效文字");
                        }
                    } catch (Exception e) {
                        lastError = e;
                        Log.w(TAG, "OCR+Text parse failed", e);
                    }
                }

                if (drafts == null || drafts.isEmpty()) {
                    String msg = (lastError != null && lastError.getMessage() != null && !lastError.getMessage().isEmpty())
                            ? lastError.getMessage()
                            : "未识别到有效账单";
                    if (msg.length() > 48) {
                        msg = msg.substring(0, 48) + "…";
                    }
                    com.example.budgetapp.util.HyperIslandHelper.dismiss(appCtx);
                    BookkeepingToastHelper.showMessage(appCtx, "截屏记账失败：" + msg);
                    return;
                }

                // 若当前有 AA 账本半静默接管且包含支出账单，拉起 AI 记账页让用户确认
                long aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(appCtx);
                if (aaTakeoverLedgerId > 0L) {
                    for (TransactionDraft d : drafts) {
                        if (d != null && !d.isTransfer && d.type == 0) {
                            com.example.budgetapp.util.HyperIslandHelper.dismiss(appCtx);
                            launchAiChatWithScreenshot(appCtx, cacheFile.getAbsolutePath());
                            return;
                        }
                    }
                }

                applyVectorCategoryFirst(appCtx, drafts);

                int savedCount = 0;
                double savedTotal = 0d;
                TransactionDraft firstSaved = null;
                for (TransactionDraft draft : drafts) {
                    if (draft == null || draft.amount <= 0d) continue;
                    if (!savedPhotoPath.isEmpty()) {
                        draft.photoPath = savedPhotoPath;
                    }
                    if (persistDraftSync(appCtx, draft)) {
                        savedCount++;
                        savedTotal += draft.amount;
                        if (firstSaved == null) firstSaved = draft;
                    }
                }

                if (savedCount > 0) {
                    WidgetUtils.updateAllWidgets(appCtx);
                    BackupManager.triggerAutoUploadIfEnabled(appCtx);
                    if (savedCount == 1 && firstSaved != null) {
                        BookkeepingToastHelper.show(
                                appCtx,
                                "截屏记账",
                                firstSaved.type,
                                firstSaved.amount,
                                firstSaved.category,
                                firstSaved.subCategory,
                                firstSaved.note
                        );
                    } else {
                        BookkeepingToastHelper.showBatchResult(appCtx, "截屏记账", savedCount, savedTotal);
                    }
                } else {
                    com.example.budgetapp.util.HyperIslandHelper.dismiss(appCtx);
                    BookkeepingToastHelper.showMessage(appCtx, "截屏记账：未识别到可入账的账单");
                }
            } catch (Throwable t) {
                Log.e(TAG, "Background screenshot accounting failed", t);
                com.example.budgetapp.util.HyperIslandHelper.dismiss(appCtx);
                BookkeepingToastHelper.showMessage(appCtx, "截屏记账失败：" + (t.getMessage() != null ? t.getMessage() : "未知错误"));
            } finally {
                if (scaledBitmap != null && !scaledBitmap.isRecycled()) {
                    scaledBitmap.recycle();
                }
            }
        });
    }

    private static void launchAiChatWithScreenshot(Context appCtx, String filePath) {
        Intent intent = new Intent(appCtx, AiChatActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra(XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH, filePath);
        appCtx.startActivity(intent);
    }

    private static File saveToTempCache(Context appCtx, byte[] jpegBytes) {
        try {
            File dir = new File(appCtx.getCacheDir(), "qs_screenshots");
            if (!dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            // 清理超过 30 分钟的旧缓存
            long expireBefore = System.currentTimeMillis() - 30L * 60L * 1000L;
            File[] existing = dir.listFiles();
            if (existing != null) {
                for (File f : existing) {
                    if (f != null && f.lastModified() < expireBefore) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                }
            }
            File outFile = new File(dir, "qs_ai_" + System.currentTimeMillis() + ".jpg");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(jpegBytes);
                fos.flush();
            }
            return outFile;
        } catch (Exception e) {
            Log.e(TAG, "Failed to write temp screenshot cache", e);
            return null;
        }
    }

    /**
     * 针对手机支付/账单截图的极速预处理：
     * 保留完整画面不做裁剪，仅等比缩放至长边 960px，文字保持锐利的同时显著缩小上传体积与视觉 Token 消耗。
     */
    public static Bitmap prepareVisionScreenshot(Bitmap source) {
        if (source == null) return null;
        return scaleBitmap(source, 960);
    }

    private static Bitmap scaleBitmap(Bitmap source, int maxEdge) {
        int width = source.getWidth();
        int height = source.getHeight();
        int largest = Math.max(width, height);
        if (largest <= maxEdge) {
            return source;
        }
        float scale = (float) maxEdge / (float) largest;
        return Bitmap.createScaledBitmap(
                source,
                Math.max(1, Math.round(width * scale)),
                Math.max(1, Math.round(height * scale)),
                true
        );
    }

    private static void applyVectorCategoryFirst(Context appCtx, List<TransactionDraft> drafts) {
        if (drafts == null || drafts.isEmpty()) return;
        if (!VectorConfig.isEnabled(appCtx)) return;

        boolean subEnabled = CategoryManager.isSubCategoryEnabled(appCtx);
        List<String> expenseCats = CategoryManager.getExpenseCategories(appCtx);
        List<String> incomeCats = CategoryManager.getIncomeCategories(appCtx);

        for (TransactionDraft draft : drafts) {
            if (draft == null || draft.isTransfer || (draft.type != 0 && draft.type != 1)) continue;
            String queryText = draft.note != null ? draft.note.trim() : "";
            if (queryText.isEmpty()) continue;
            try {
                CategoryPredictor.Prediction pred = CategoryPredictor.predict(appCtx, queryText, draft.type);
                if (pred == null || pred.source != 0 || pred.category == null || pred.category.isEmpty()) {
                    continue;
                }
                List<String> validParents = (draft.type == 1) ? incomeCats : expenseCats;
                if (validParents == null || !validParents.contains(pred.category)) continue;

                String aiCat = draft.category;
                String aiSub = draft.subCategory;
                // Tier 1（用户本机账单/强纠正）绝对优先；Tier 2（内置预训练种子）仅在 AI 未给具体分类或极高置信度（rawSim >= 0.78）时覆盖
                boolean aiHasConcreteCategory = aiCat != null && !aiCat.isEmpty()
                        && validParents.contains(aiCat)
                        && !"杂项".equals(aiCat) && !"其他".equals(aiCat) && !"待分类".equals(aiCat);
                if (pred.fromSeedFallback && aiHasConcreteCategory && pred.rawSim < 0.78f) {
                    if (subEnabled && pred.category.equals(aiCat)
                            && (aiSub == null || aiSub.isEmpty())
                            && pred.subCategory != null && !pred.subCategory.isEmpty()) {
                        List<String> validSubs = CategoryManager.getSubCategories(appCtx, aiCat);
                        if (validSubs != null && validSubs.contains(pred.subCategory)) {
                            draft.subCategory = pred.subCategory;
                        }
                    }
                    continue;
                }
                draft.category = pred.category;
                if (subEnabled) {
                    List<String> validSubs = CategoryManager.getSubCategories(appCtx, pred.category);
                    if (pred.subCategory != null && !pred.subCategory.isEmpty()
                            && validSubs != null && validSubs.contains(pred.subCategory)) {
                        draft.subCategory = pred.subCategory;
                    } else if (pred.category.equals(aiCat)
                            && aiSub != null && !aiSub.isEmpty()
                            && validSubs != null && validSubs.contains(aiSub)) {
                        draft.subCategory = aiSub;
                    } else {
                        draft.subCategory = "";
                    }
                } else {
                    draft.subCategory = "";
                }
            } catch (Throwable t) {
                Log.w(TAG, "Vector classify failed, keep AI category", t);
            }
        }
    }

    private static boolean persistDraftSync(Context appCtx, TransactionDraft draft) {
        AppDatabase db = AppDatabase.getDatabase(appCtx);
        long defaultLedgerId = LedgerManager.getDefaultLedgerIdSync(appCtx);

        if (draft.isTransfer || draft.type == 2) {
            if (draft.fromAssetId <= 0 || draft.toAssetId <= 0 || draft.fromAssetId == draft.toAssetId) {
                return false;
            }
            AssetAccount fromAcc = db.assetAccountDao().getAssetByIdSync(draft.fromAssetId);
            AssetAccount toAcc = db.assetAccountDao().getAssetByIdSync(draft.toAssetId);
            if (fromAcc == null || toAcc == null) return false;

            double amount = draft.amount;
            double fee = Math.max(0d, draft.transferFee);
            double discount = Math.max(0d, draft.discount);

            Transaction tx = draft.toTransaction();
            tx.type = 2;
            tx.category = "资产互转";
            tx.subCategory = "";
            tx.assetId = fromAcc.id;
            tx.targetAssetId = toAcc.id;
            tx.transferFee = fee;
            tx.ledgerId = defaultLedgerId;
            TagManager.autoPopulateTagsIfNeeded(appCtx, tx);
            db.transactionDao().insert(tx);

            // 扣减转出账户（含手续费，扣除还款优惠）
            double outDelta = Math.max(0d, amount + fee - discount);
            if (fromAcc.type == 0) {
                fromAcc.amount -= outDelta;
            } else if (fromAcc.type == 1 || fromAcc.type == 2) {
                fromAcc.amount += outDelta;
            }
            db.assetAccountDao().update(fromAcc);

            // 增加转入账户
            if (toAcc.type == 0) {
                toAcc.amount += amount;
            } else if (toAcc.type == 1 || toAcc.type == 2) {
                toAcc.amount = Math.max(0d, toAcc.amount - amount);
            }
            db.assetAccountDao().update(toAcc);
            return true;
        }

        draft.ledgerId = defaultLedgerId;
        Transaction tx = draft.toTransaction();
        tx.ledgerId = defaultLedgerId;
        TagManager.autoPopulateTagsIfNeeded(appCtx, tx);
        db.transactionDao().insert(tx);

        if (tx.assetId > 0) {
            AssetAccount asset = db.assetAccountDao().getAssetByIdSync(tx.assetId);
            if (asset != null) {
                if (asset.type == 0) {
                    if (tx.type == 1 || tx.type == 3) asset.amount += tx.amount;
                    else asset.amount -= tx.amount;
                } else if (asset.type == 1 || asset.type == 2) {
                    if (tx.type == 1 || tx.type == 3) asset.amount -= tx.amount;
                    else asset.amount += tx.amount;
                }
                db.assetAccountDao().update(asset);
            }
        }
        return true;
    }
}
