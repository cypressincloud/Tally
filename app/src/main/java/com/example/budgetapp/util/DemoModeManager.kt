package com.example.budgetapp.util

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import com.example.budgetapp.MainActivity
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Goal
import com.example.budgetapp.database.RecurringRule
import com.example.budgetapp.database.RenewalItem
import com.example.budgetapp.database.Transaction
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/**
 * 演示数据模式管理器：
 * - 开启时切换至独立数据库 `budget_demo_database` 并填充覆盖上月/本月/下月及全模块的固定虚拟数据；
 * - 备份用户与数据相关的 SharedPreferences（预算、分类、自动续费、模块开关、加班薪资等），
 *   不影响主题、壁纸、振动、WebDAV 凭据、生物识别等个性化配置；
 * - 关闭时完整恢复用户原有偏好设置并切回真实数据库 `budget_database`，真实数据零污染。
 */
object DemoModeManager {

    private const val APP_PREFS = "app_prefs"
    private const val CATEGORY_PREFS = "category_prefs"
    private const val TAG_PREFS = "tag_prefs"
    private const val BACKUP_APP_PREFS = "demo_backup_app_prefs"
    private const val BACKUP_CATEGORY_PREFS = "demo_backup_category_prefs"
    private const val BACKUP_TAG_PREFS = "demo_backup_tag_prefs"
    private const val KEY_DEMO_MODE = "demo_mode_enabled"
    private const val DEMO_DB_NAME = "budget_demo_database"
    private const val ABSENT_MARKER = "__DEMO_KEY_ABSENT__"

    private val MANAGED_APP_KEYS = listOf(
        "is_budget_enabled",
        "is_detailed_budget_enabled",
        "monthly_budget",
        "budget_start_time",
        "last_budget_tab",
        "key_enable_assets_module",
        "enable_details_module",
        "key_default_asset_id",
        "key_renewal_list_json",
        "weekday_overtime_rate",
        "holiday_overtime_rate",
        "monthly_base_salary",
        "enable_currency",
        "single_currency_mode",
        "default_currency_code",
        "default_currency_symbol"
    )

    @JvmStatic
    fun isDemoMode(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEMO_MODE, false)
    }

    @JvmStatic
    fun enableDemoMode(context: Context, onComplete: Runnable?) {
        val appContext = context.applicationContext
        AppDatabase.databaseWriteExecutor.execute {
            try {
                if (!isDemoMode(appContext)) {
                    backupUserPrefs(appContext)
                }

                // 1. 先标记演示模式并重置数据库单例，使后续 getDatabase() 指向独立演示库
                appContext.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_DEMO_MODE, true)
                    .commit()

                AppDatabase.resetInstance()
                appContext.deleteDatabase(DEMO_DB_NAME)
                File(appContext.filesDir, "demo_asset_photos").deleteRecursively()

                // 2. 填充固定演示数据
                val db = AppDatabase.getDatabase(appContext)
                val defaultAssetId = seedDemoDatabase(appContext, db)

                // 3. 写入与演示数据匹配的预算、分类、续费、加班薪资及模块开关配置
                applyDemoPrefs(appContext, defaultAssetId)
            } finally {
                if (onComplete != null) {
                    Handler(Looper.getMainLooper()).post(onComplete)
                }
            }
        }
    }

    @JvmStatic
    fun disableDemoMode(context: Context, onComplete: Runnable?) {
        val appContext = context.applicationContext
        AppDatabase.databaseWriteExecutor.execute {
            try {
                // 1. 恢复用户原有的 SharedPreferences
                restoreUserPrefs(appContext)

                // 2. 关闭演示模式标志并切回真实数据库
                appContext.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_DEMO_MODE, false)
                    .commit()

                AppDatabase.resetInstance()
                appContext.deleteDatabase(DEMO_DB_NAME)
                File(appContext.filesDir, "demo_asset_photos").deleteRecursively()
            } finally {
                if (onComplete != null) {
                    Handler(Looper.getMainLooper()).post(onComplete)
                }
            }
        }
    }

    @JvmStatic
    fun restartToMain(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        context.startActivity(intent)
    }

    // =========================================================================
    // 偏好设置快照与恢复
    // =========================================================================

    private fun backupUserPrefs(context: Context) {
        val appPrefs = context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
        val backupApp = context.getSharedPreferences(BACKUP_APP_PREFS, Context.MODE_PRIVATE)
        val appAll = appPrefs.all

        val keysToBackup = LinkedHashSet<String>(MANAGED_APP_KEYS)
        for (key in appAll.keys) {
            if (key.startsWith("budget_")) {
                keysToBackup.add(key)
            }
        }

        val appEditor = backupApp.edit().clear()
        appEditor.putStringSet("__backed_up_keys__", keysToBackup)
        for (key in keysToBackup) {
            putPrefValue(appEditor, key, appAll[key])
        }
        appEditor.commit()

        // 完整备份分类配置（category_prefs 仅存放分类及二级分类）
        val catPrefs = context.getSharedPreferences(CATEGORY_PREFS, Context.MODE_PRIVATE)
        val backupCat = context.getSharedPreferences(BACKUP_CATEGORY_PREFS, Context.MODE_PRIVATE)
        val catEditor = backupCat.edit().clear()
        for ((key, value) in catPrefs.all) {
            putPrefValue(catEditor, key, value)
        }
        catEditor.commit()

        // 完整备份常用场景标签（tag_prefs），避免演示标签污染用户真实标签库
        val tagPrefs = context.getSharedPreferences(TAG_PREFS, Context.MODE_PRIVATE)
        val backupTag = context.getSharedPreferences(BACKUP_TAG_PREFS, Context.MODE_PRIVATE)
        val tagEditor = backupTag.edit().clear()
        for ((key, value) in tagPrefs.all) {
            putPrefValue(tagEditor, key, value)
        }
        tagEditor.commit()
    }

    private fun restoreUserPrefs(context: Context) {
        val appPrefs = context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
        val backupApp = context.getSharedPreferences(BACKUP_APP_PREFS, Context.MODE_PRIVATE)
        val appEditor = appPrefs.edit()

        // 先移除演示模式写入的所有 budget_* 键
        for (key in appPrefs.all.keys) {
            if (key.startsWith("budget_")) {
                appEditor.remove(key)
            }
        }

        val backedUpKeys = backupApp.getStringSet("__backed_up_keys__", emptySet()) ?: emptySet()
        val backupAll = backupApp.all
        for (key in backedUpKeys) {
            val value = backupAll[key]
            if (value == null || value == ABSENT_MARKER) {
                appEditor.remove(key)
            } else {
                putPrefValue(appEditor, key, value)
            }
        }
        appEditor.commit()
        backupApp.edit().clear().commit()

        // 恢复分类配置
        val catPrefs = context.getSharedPreferences(CATEGORY_PREFS, Context.MODE_PRIVATE)
        val backupCat = context.getSharedPreferences(BACKUP_CATEGORY_PREFS, Context.MODE_PRIVATE)
        val catEditor = catPrefs.edit().clear()
        for ((key, value) in backupCat.all) {
            putPrefValue(catEditor, key, value)
        }
        catEditor.commit()
        backupCat.edit().clear().commit()

        // 恢复用户原有常用场景标签
        val tagPrefs = context.getSharedPreferences(TAG_PREFS, Context.MODE_PRIVATE)
        val backupTag = context.getSharedPreferences(BACKUP_TAG_PREFS, Context.MODE_PRIVATE)
        val tagEditor = tagPrefs.edit().clear()
        for ((key, value) in backupTag.all) {
            putPrefValue(tagEditor, key, value)
        }
        tagEditor.commit()
        backupTag.edit().clear().commit()
    }

    @Suppress("UNCHECKED_CAST")
    private fun putPrefValue(editor: SharedPreferences.Editor, key: String, value: Any?) {
        when (value) {
            null -> editor.putString(key, ABSENT_MARKER)
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Float -> editor.putFloat(key, value)
            is Long -> editor.putLong(key, value)
            is String -> editor.putString(key, value)
            is Set<*> -> editor.putStringSet(key, HashSet(value as Set<String>))
        }
    }

    private fun applyDemoPrefs(context: Context, defaultAssetId: Int) {
        val today = LocalDate.now()
        val lastMonth = YearMonth.from(today).minusMonths(1)
        val currMonth = YearMonth.from(today)
        val nextMonth = YearMonth.from(today).plusMonths(1)
        val budgetStartMs = today.minusMonths(2).withDayOfMonth(1)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        val appPrefs = context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
        val editor = appPrefs.edit()
        // 清理旧的 budget_cat_* 避免残留
        for (key in appPrefs.all.keys) {
            if (key.startsWith("budget_")) {
                editor.remove(key)
            }
        }
        editor.putBoolean("is_budget_enabled", true)
        editor.putBoolean("is_detailed_budget_enabled", true)
        editor.putFloat("monthly_budget", 5200f)
        editor.putLong("budget_start_time", budgetStartMs)
        editor.putFloat("budget_${lastMonth.year}_${lastMonth.monthValue}", 5200f)
        editor.putFloat("budget_${currMonth.year}_${currMonth.monthValue}", 5200f)
        editor.putFloat("budget_${nextMonth.year}_${nextMonth.monthValue}", 5200f)

        // 详细分类预算（合计 5200）
        editor.putFloat("budget_cat_餐饮", 1400f)
        editor.putFloat("budget_cat_交通", 350f)
        editor.putFloat("budget_cat_购物", 900f)
        editor.putFloat("budget_cat_娱乐", 450f)
        editor.putFloat("budget_cat_居家", 1600f)
        editor.putFloat("budget_cat_医疗", 250f)
        editor.putFloat("budget_cat_教育", 250f)

        // 开启资产、明细与多币种汇率模块，设置默认资产与薪资标准
        editor.putBoolean("key_enable_assets_module", true)
        editor.putBoolean("enable_details_module", true)
        editor.putBoolean("enable_currency", true)
        editor.putBoolean("single_currency_mode", true)
        editor.putString("default_currency_code", "CNY")
        editor.putString("default_currency_symbol", "¥")
        editor.putInt("key_default_asset_id", defaultAssetId)
        editor.putFloat("weekday_overtime_rate", 65f)
        editor.putFloat("holiday_overtime_rate", 130f)
        editor.putFloat("monthly_base_salary", 12500f)
        editor.commit()

        // 演示分类与二级分类
        val catPrefs = context.getSharedPreferences(CATEGORY_PREFS, Context.MODE_PRIVATE)
        catPrefs.edit()
            .putString("key_expense_categories", "餐饮,交通,购物,娱乐,医疗,教育,居家,自定义")
            .putString("key_income_categories", "工资,奖金,投资,兼职,礼金,自定义")
            .putBoolean("enable_sub_category", true)
            .putString("sub_cat_餐饮", "早餐,午餐,晚餐,咖啡饮品,零食水果,聚餐")
            .putString("sub_cat_交通", "地铁公交,打车,加油停车,高铁机票")
            .putString("sub_cat_购物", "日用百货,服饰鞋包,数码配件,美妆护肤")
            .putString("sub_cat_娱乐", "电影演出,游戏会员,运动健身,旅行")
            .putString("sub_cat_医疗", "门诊挂号,药品保健,体检")
            .putString("sub_cat_教育", "书籍资料,在线课程,考试培训")
            .putString("sub_cat_居家", "房租,水电煤,物业宽带,家政维修")
            .putString("sub_cat_工资", "基本工资,补贴津贴")
            .putString("sub_cat_奖金", "绩效奖金,项目奖金")
            .putString("sub_cat_投资", "基金收益,定期利息,股票分红")
            .putString("sub_cat_兼职", "设计咨询,稿费")
            .commit()

        // 演示自动续费项目
        val renewals = listOf(
            RenewalItem().apply {
                period = "Month"
                year = today.year
                month = today.monthValue
                day = 5
                `object` = "Apple Music 个人版"
                amount = 11.0f
            },
            RenewalItem().apply {
                period = "Month"
                year = today.year
                month = today.monthValue
                day = 12
                `object` = "iCloud+ 200GB 存储"
                amount = 21.0f
            },
            RenewalItem().apply {
                period = "Year"
                year = today.year
                month = 10
                day = 18
                `object` = "B站年度大会员"
                amount = 148.0f
            },
            RenewalItem().apply {
                period = "Year"
                year = today.year
                month = 6
                day = 1
                `object` = "WPS 超级会员"
                amount = 178.0f
            }
        )
        AssistantConfig(context).saveRenewalList(renewals)
    }

    // =========================================================================
    // 演示数据库填充：资产 / 目标 / 周期规则 / 上月+本月+下月账单
    // =========================================================================

    private fun seedDemoDatabase(context: Context, db: AppDatabase): Int {
        val today = LocalDate.now()
        val lastMonth = YearMonth.from(today).minusMonths(1)
        val currMonth = YearMonth.from(today)
        val nextMonth = YearMonth.from(today).plusMonths(1)
        val nowMs = System.currentTimeMillis()

        // 生成演示用凭证图片（借条 / 转账截图 / 分期发票）
        val photoDir = File(context.filesDir, "demo_asset_photos").apply {
            deleteRecursively()
            mkdirs()
        }
        val lentVoucher1 = generateDemoVoucherImage(
            File(photoDir, "demo_lent_1.png"),
            title = "微信转账凭证",
            amount = "¥1,500.00",
            lines = listOf("收款方：小林", "付款方式：招商银行储蓄卡", "转账说明：临时周转借款", "状态：对方已收钱"),
            accentColor = Color.parseColor("#07C160")
        )
        val lentVoucher2 = generateDemoVoucherImage(
            File(photoDir, "demo_lent_2.png"),
            title = "电子借条确认单",
            amount = "¥1,500.00",
            lines = listOf("借款人：小林", "约定还款：下月发薪日", "计息方式：朋友周转免息", "备注：已双方微信确认"),
            accentColor = Color.parseColor("#3482FF")
        )
        val creditVoucher = generateDemoVoucherImage(
            File(photoDir, "demo_credit_1.png"),
            title = "招商银行信用卡账单",
            amount = "¥2,480.00",
            lines = listOf("账单周期：本月 18 日出账", "最后还款日：次月 5 日", "最低还款额：¥248.00", "状态：待全额还款"),
            accentColor = Color.parseColor("#E53935")
        )
        val instVoucher1 = generateDemoVoucherImage(
            File(photoDir, "demo_inst_1.png"),
            title = "Apple 电子发票凭证",
            amount = "¥14,388.00",
            lines = listOf("商品：MacBook Pro 14寸", "付款方式：12期免息分期", "每期金额：¥1,199.00", "已还期数：5 / 12 期"),
            accentColor = Color.parseColor("#546E7A")
        )
        val instVoucher2 = generateDemoVoucherImage(
            File(photoDir, "demo_inst_2.png"),
            title = "分期还款计划表",
            amount = "剩余 7 期",
            lines = listOf("扣款日：每月 10 日", "每期本金：¥1,199.00", "分期手续费：¥0.00（免息）", "剩余待还：¥8,393.00"),
            accentColor = Color.parseColor("#3482FF")
        )

        // 1. 资产账户（覆盖全部 5 种类型：资产、理财、负债、分期、借出）
        val assetDao = db.assetAccountDao()
        val demoAssets = listOf(
            AssetAccount("招商银行储蓄卡", 28650.00, 0).apply {
                assetCategory = "银行卡"
                updateTime = nowMs - 1000L
            },
            AssetAccount("支付宝余额宝", 12480.50, 0).apply {
                assetCategory = "线上钱包"
                updateTime = nowMs - 2000L
            },
            AssetAccount("微信零钱", 3260.80, 0).apply {
                assetCategory = "线上钱包"
                updateTime = nowMs - 3000L
            },
            AssetAccount("交通银行工资卡", 15800.00, 0).apply {
                assetCategory = "银行卡"
                updateTime = nowMs - 4000L
            },
            AssetAccount("现金钱包", 850.00, 0).apply {
                assetCategory = "现金"
                updateTime = nowMs - 5000L
            },
            // 外币资产账户（演示多币种与自动汇率换算）
            AssetAccount("招行美元现汇", 1280.00, 0).apply {
                assetCategory = "银行卡"
                currencySymbol = "$"
                updateTime = nowMs - 5200L
            },
            AssetAccount("香港八达通", 620.00, 0).apply {
                assetCategory = "线上钱包"
                currencySymbol = "HK$"
                updateTime = nowMs - 5400L
            },
            // 理财 (type = 3)
            AssetAccount("招商一年定期存款", 50000.00, 3).apply {
                isFixedTerm = true
                durationMonths = 12
                interestRate = 2.35
                expectedReturn = 51175.00
                depositDate = ts(lastMonth.minusMonths(2), 1, 10, 0)
                isCompoundInterest = false
                updateTime = nowMs - 6000L
            },
            AssetAccount("沪深300指数基金", 22600.00, 3).apply {
                isFixedTerm = false
                durationMonths = 0
                interestRate = 4.20
                expectedReturn = 23549.20
                depositDate = ts(lastMonth.minusMonths(5), 15, 14, 30)
                isCompoundInterest = true
                updateTime = nowMs - 7000L
            },
            // 负债 (type = 1) —— 覆盖「每月固定还款日」与「账单日后 N 天」两种信用账单模式及自定义日历配色
            AssetAccount("招商银行信用卡", 2480.00, 1).apply {
                creditLimit = 30000.0
                billingDay = 18
                repaymentDayType = CreditCardBillingHelper.REPAY_TYPE_FIXED_DAY
                repaymentDayValue = 5
                repaymentHighlightColor = CreditCardBillingHelper.encodeHighlightColors("#FF5A5F", "#3478F6")
                noteText = "每月 18 日出账单，次月 5 日为最后还款日，已设置到期前提醒全额还款。"
                setPhotoPathsList(listOfNotNull(creditVoucher))
                updateTime = nowMs - 8000L
            },
            AssetAccount("支付宝花呗", 690.50, 1).apply {
                creditLimit = 10000.0
                billingDay = 1
                repaymentDayType = CreditCardBillingHelper.REPAY_TYPE_FIXED_DAY
                repaymentDayValue = 9
                repaymentHighlightColor = CreditCardBillingHelper.encodeHighlightColors("#FF9500", "#00A896")
                noteText = "每月 1 日出账单，每月 9 日自动从余额宝扣款还款。"
                updateTime = nowMs - 9000L
            },
            AssetAccount("京东白条", 420.00, 1).apply {
                creditLimit = 8000.0
                billingDay = 25
                repaymentDayType = CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL
                repaymentDayValue = 15
                repaymentHighlightColor = CreditCardBillingHelper.encodeHighlightColors("#7B61FF", "#E5A100")
                noteText = "每月 25 日出账单，出账后 15 天为最后还款日。"
                updateTime = nowMs - 9500L
            },
            // 分期 (type = 4)
            AssetAccount("MacBook Pro 14寸分期", 14388.00, 4).apply {
                totalInstallments = 12
                installmentAmount = 1199.00
                paidInstallments = "[1,2,3,4,5]"
                noteText = "Apple 官网 12 期免息分期购入，每月 10 日扣款 ¥1,199.00，已留存电子发票与还款计划。"
                setPhotoPathsList(listOfNotNull(instVoucher1, instVoucher2))
                updateTime = nowMs - 10000L
            },
            // 借出 (type = 2)
            AssetAccount("借给小林", 1500.00, 2).apply {
                noteText = "小林临时周转借款，已通过微信转账，约定下月工资发放后一次性归还。"
                setPhotoPathsList(listOfNotNull(lentVoucher1, lentVoucher2))
                updateTime = nowMs - 11000L
            }
        )
        demoAssets.forEach { assetDao.insert(it) }

        val savedAssets = assetDao.getAllAssetsSync()
        fun assetIdOf(name: String): Int = savedAssets.firstOrNull { it.name == name }?.id ?: 0

        val idCmb = assetIdOf("招商银行储蓄卡")
        val idAlipay = assetIdOf("支付宝余额宝")
        val idWechat = assetIdOf("微信零钱")
        val idBocom = assetIdOf("交通银行工资卡")
        val idCredit = assetIdOf("招商银行信用卡")
        val idHuabei = assetIdOf("支付宝花呗")
        val idBaitiao = assetIdOf("京东白条")
        val idUsd = assetIdOf("招行美元现汇")
        val idHkd = assetIdOf("香港八达通")

        // 2. 储蓄目标（包含优先目标、进行中目标与已完成目标）
        val goalDao = db.goalDao()
        goalDao.insertAll(
            listOf(
                Goal("欧洲秋季旅行基金", 25000.0, 14800.0, true, ts(lastMonth.minusMonths(1), 5, 9, 0)),
                Goal("索尼微单相机", 12000.0, 6500.0, false, ts(lastMonth.minusMonths(1), 12, 18, 0)),
                Goal("家庭应急备用金", 50000.0, 32000.0, false, ts(lastMonth.minusMonths(2), 1, 10, 0)),
                Goal("降噪耳机心愿", 2299.0, 2299.0, false, ts(lastMonth.minusMonths(1), 2, 12, 0)).apply {
                    isFinished = true
                    finishedDate = ts(lastMonth, 18, 20, 15)
                }
            )
        )

        // 3. 周期记账规则
        val ruleDao = db.recurringRuleDao()
        val rentRuleId = ruleDao.insert(
            RecurringRule().apply {
                type = 0
                amount = 1400.0
                currencySymbol = "¥"
                category = "居家"
                subCategory = "房租"
                assetId = idCmb
                periodUnit = "MONTH"
                periodInterval = 1
                startDate = ts(lastMonth, 5, 0, 0)
                triggerTime = "08:00"
                note = "合租主卧月租"
                isEnabled = true
            }
        ).toInt()
        val salaryRuleId = ruleDao.insert(
            RecurringRule().apply {
                type = 1
                amount = 12500.0
                currencySymbol = "¥"
                category = "工资"
                subCategory = "基本工资"
                assetId = idBocom
                periodUnit = "MONTH"
                periodInterval = 1
                startDate = ts(lastMonth, 10, 0, 0)
                triggerTime = "09:30"
                note = "月度基本薪资"
                isEnabled = true
            }
        ).toInt()
        val gymRuleId = ruleDao.insert(
            RecurringRule().apply {
                type = 0
                amount = 199.0
                currencySymbol = "¥"
                category = "娱乐"
                subCategory = "运动健身"
                assetId = idAlipay
                periodUnit = "MONTH"
                periodInterval = 1
                startDate = ts(lastMonth, 1, 0, 0)
                triggerTime = "10:00"
                note = "健身房月卡"
                isEnabled = true
            }
        ).toInt()

        // 4. 交易记录：上月 + 本月 + 下月
        val txs = mutableListOf<Transaction>()

        // ---------------- 上月 ----------------
        txs += makeTx(ts(lastMonth, 1, 10, 0), 0, "娱乐", "运动健身", 199.0, "健身房月卡", "自动续扣", idAlipay, recurringId = gymRuleId)
        txs += makeTx(ts(lastMonth, 2, 8, 25), 0, "餐饮", "早餐", 18.5, "豆浆油条鸡蛋", "", idWechat)
        txs += makeTx(ts(lastMonth, 3, 12, 15), 0, "餐饮", "午餐", 42.0, "轻食沙拉套餐", "", idAlipay)
        txs += makeTx(ts(lastMonth, 4, 19, 10), 0, "交通", "地铁公交", 80.0, "交通卡充值", "", idAlipay)
        txs += makeTx(ts(lastMonth, 5, 8, 0), 0, "居家", "房租", 1400.0, "合租主卧月租", "按月转账", idCmb, recurringId = rentRuleId)
        txs += makeTx(ts(lastMonth, 6, 15, 20), 0, "餐饮", "咖啡饮品", 32.0, "冰美式 + 拿铁", "", idWechat)
        txs += makeTx(ts(lastMonth, 8, 20, 40), 0, "购物", "日用百货", 168.0, "纸巾洗衣液囤货", "京东自营", idCredit)
        txs += makeTx(ts(lastMonth, 10, 9, 30), 1, "工资", "基本工资", 12500.0, "上月工资入账", "", idBocom, recurringId = salaryRuleId)
        txs += makeTx(ts(lastMonth, 11, 10, 15), 2, "资产互转", "", 3000.0, "招商银行储蓄卡 -> 支付宝余额宝", "月度定投划转", idCmb, excludeBudget = true)
        txs += makeTx(ts(lastMonth, 12, 21, 30), 1, "加班", "", 195.0, "工作日加班 3.0 小时", "版本上线联调", idBocom)
        txs += makeTx(ts(lastMonth, 13, 18, 45), 0, "餐饮", "聚餐", 268.0, "部门火锅聚餐", "", idWechat)
        txs += makeTx(ts(lastMonth, 14, 14, 10), 0, "教育", "书籍资料", 126.0, "设计心理学与架构书", "", idAlipay)
        txs += makeTx(ts(lastMonth, 15, 16, 0), 1, "奖金", "绩效奖金", 1800.0, "季度绩效发放", "", idBocom)
        txs += makeTx(ts(lastMonth, 16, 11, 30), 0, "医疗", "药品保健", 95.0, "维生素与常备药", "", idWechat)
        txs += makeTx(ts(lastMonth, 18, 19, 50), 0, "购物", "服饰鞋包", 459.0, "秋季通勤外套", "", idCredit)
        txs += makeTx(ts(lastMonth, 19, 13, 20), 0, "餐饮", "午餐", 56.0, "日式豚骨拉面", "", idAlipay)
        txs += makeTx(ts(lastMonth, 20, 17, 30), 1, "加班", "", 520.0, "周末加班 4.0 小时", "大促保障值班", idBocom)
        txs += makeTx(ts(lastMonth, 21, 20, 15), 0, "娱乐", "电影演出", 118.0, "IMAX 电影票两张", "", idWechat)
        txs += makeTx(ts(lastMonth, 22, 15, 0), 1, "投资", "基金收益", 420.5, "指数基金阶段分红", "", idAlipay)
        txs += makeTx(ts(lastMonth, 23, 9, 40), 0, "居家", "水电煤", 164.5, "水电燃气账单", "", idAlipay)
        txs += makeTx(ts(lastMonth, 25, 18, 10), 0, "餐饮", "零食水果", 88.0, "阳光玫瑰与车厘子", "", idWechat)
        txs += makeTx(ts(lastMonth, 26, 22, 5), 0, "交通", "打车", 64.0, "晚归网约车", "", idAlipay)
        txs += makeTx(ts(lastMonth, 27, 12, 40), 0, "餐饮", "晚餐", 136.0, "粤式茶餐厅", "", idWechat)
        txs += makeTx(ts(lastMonth, 28, 16, 30), 0, "购物", "数码配件", 229.0, "氮化镓 65W 充电器", "", idCredit)

        // ---------------- 本月 ----------------
        txs += makeTx(ts(currMonth, 1, 10, 0), 0, "娱乐", "运动健身", 199.0, "健身房月卡", "自动续扣", idAlipay, recurringId = gymRuleId)
        txs += makeTx(ts(currMonth, 2, 8, 30), 0, "餐饮", "早餐", 22.0, "生煎包 + 鲜奶", "", idWechat)
        txs += makeTx(ts(currMonth, 3, 12, 20), 0, "餐饮", "午餐", 48.0, "牛肉拌饭套餐", "", idAlipay)
        txs += makeTx(ts(currMonth, 4, 18, 50), 0, "交通", "地铁公交", 100.0, "本月地铁充值", "", idAlipay)
        txs += makeTx(ts(currMonth, 5, 8, 0), 0, "居家", "房租", 1400.0, "合租主卧月租", "按月转账", idCmb, recurringId = rentRuleId)
        txs += makeTx(ts(currMonth, 5, 11, 15), 0, "娱乐", "游戏会员", 11.0, "Apple Music 自动续费", "", idAlipay)
        txs += makeTx(ts(currMonth, 6, 21, 0), 1, "加班", "", 130.0, "工作日加班 2.0 小时", "需求评审整理", idBocom)
        txs += makeTx(ts(currMonth, 7, 19, 30), 0, "餐饮", "聚餐", 312.0, "朋友聚会烤肉", "", idWechat)
        txs += makeTx(ts(currMonth, 8, 15, 10), 0, "购物", "日用百货", 185.0, "洗护用品补货", "", idCredit)
        txs += makeTx(ts(currMonth, 9, 13, 0), 0, "餐饮", "咖啡饮品", 36.0, "燕麦拿铁", "", idWechat)
        txs += makeTx(ts(currMonth, 10, 9, 30), 1, "工资", "基本工资", 12500.0, "本月工资入账", "", idBocom, recurringId = salaryRuleId)
        txs += makeTx(ts(currMonth, 11, 17, 20), 0, "医疗", "门诊挂号", 142.0, "口腔洁牙护理", "", idWechat)
        txs += makeTx(ts(currMonth, 12, 10, 0), 2, "资产互转", "", 2000.0, "招商银行储蓄卡 -> 微信零钱", "日常零用划转", idCmb, excludeBudget = true)
        txs += makeTx(ts(currMonth, 12, 14, 15), 0, "娱乐", "游戏会员", 21.0, "iCloud+ 200GB 续费", "", idAlipay)
        txs += makeTx(ts(currMonth, 13, 20, 40), 0, "购物", "数码配件", 389.0, "磁吸充电宝", "", idCredit)
        txs += makeTx(ts(currMonth, 14, 16, 0), 1, "兼职", "设计咨询", 1200.0, "UI 走查与原型建议", "", idAlipay)
        txs += makeTx(ts(currMonth, 15, 22, 10), 1, "加班", "", 260.0, "工作日加班 4.0 小时", "性能调优专项", idBocom)
        txs += makeTx(ts(currMonth, 16, 12, 30), 0, "餐饮", "午餐", 64.0, "湘菜馆双人餐", "", idWechat)
        txs += makeTx(ts(currMonth, 17, 19, 15), 0, "教育", "在线课程", 199.0, "英语口语实战课", "", idAlipay)
        txs += makeTx(ts(currMonth, 18, 15, 30), 1, "投资", "定期利息", 368.0, "理财收益到账", "", idAlipay)
        txs += makeTx(ts(currMonth, 19, 18, 45), 0, "餐饮", "零食水果", 96.5, "山姆鲜果烘焙", "", idWechat)
        txs += makeTx(ts(currMonth, 20, 21, 0), 0, "娱乐", "电影演出", 248.0, "Livehouse 演出票", "超预算示例", idCredit)
        txs += makeTx(ts(currMonth, 21, 16, 30), 1, "加班", "", 390.0, "周末加班 3.0 小时", "季度复盘材料", idBocom)
        txs += makeTx(ts(currMonth, 22, 9, 15), 0, "居家", "水电煤", 158.0, "本月水电宽带", "", idAlipay)
        txs += makeTx(ts(currMonth, 24, 21, 45), 0, "交通", "打车", 58.0, "机场快线打车", "", idAlipay)
        txs += makeTx(ts(currMonth, 25, 19, 0), 0, "餐饮", "晚餐", 178.0, "日式烧鸟居酒屋", "", idWechat)
        txs += makeTx(ts(currMonth, 26, 14, 50), 0, "购物", "美妆护肤", 215.0, "防晒霜与洁面", "", idCredit)
        txs += makeTx(ts(currMonth, 28, 12, 10), 0, "餐饮", "午餐", 45.0, "手工牛肉面", "", idWechat)

        // ---------------- 下月 ----------------
        txs += makeTx(ts(nextMonth, 1, 10, 0), 0, "娱乐", "运动健身", 199.0, "健身房月卡计划", "", idAlipay, recurringId = gymRuleId)
        txs += makeTx(ts(nextMonth, 3, 9, 10), 0, "餐饮", "咖啡饮品", 38.0, "精品手冲咖啡", "", idWechat)
        txs += makeTx(ts(nextMonth, 5, 8, 0), 0, "居家", "房租", 1400.0, "下月合租房租", "", idCmb, recurringId = rentRuleId)
        txs += makeTx(ts(nextMonth, 7, 19, 0), 0, "餐饮", "聚餐", 246.0, "好友生日聚餐预订", "", idWechat)
        txs += makeTx(ts(nextMonth, 9, 8, 45), 0, "交通", "地铁公交", 100.0, "下月交通卡充值", "", idAlipay)
        txs += makeTx(ts(nextMonth, 10, 9, 30), 1, "工资", "基本工资", 12500.0, "下月预计工资", "", idBocom, recurringId = salaryRuleId)
        txs += makeTx(ts(nextMonth, 12, 15, 20), 0, "购物", "数码配件", 329.0, "预购机械键盘键帽", "", idCredit)
        txs += makeTx(ts(nextMonth, 15, 20, 0), 0, "教育", "在线课程", 199.0, "年度技术专栏订阅", "", idAlipay)
        txs += makeTx(ts(nextMonth, 18, 14, 0), 1, "投资", "基金收益", 385.0, "预计理财收益", "", idAlipay)
        txs += makeTx(ts(nextMonth, 20, 10, 30), 0, "居家", "水电煤", 165.0, "下月预计水电费", "", idAlipay)
        txs += makeTx(ts(nextMonth, 23, 18, 20), 0, "餐饮", "零食水果", 112.0, "周末超市采购计划", "", idWechat)
        txs += makeTx(ts(nextMonth, 26, 20, 0), 0, "娱乐", "电影演出", 98.0, "新片预售电影票", "待生效周期示例", idAlipay, settled = false)

        // ---------------- 信用卡 / 花呗 / 京东白条 专属账单流水（覆盖已出账单、未出账单与部分还款） ----------------
        fun dateTs(d: LocalDate, hour: Int, minute: Int): Long =
            LocalDateTime.of(d.year, d.monthValue, d.dayOfMonth, hour, minute)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        // 1) 招商银行信用卡（每月 18 日出账 / 次月 5 日还款）：已出消费 + 未出消费 + 部分还款互转
        val cmbLastBill = if (today.dayOfMonth >= 18) today.withDayOfMonth(18) else lastMonth.atDay(18)
        txs += makeTx(dateTs(cmbLastBill.minusDays(14), 19, 20), 0, "购物", "日用百货", 960.0, "招行卡·山姆会员店采购", "山姆会员店", idCredit)
        txs += makeTx(dateTs(cmbLastBill.minusDays(8), 15, 10), 0, "购物", "服饰鞋包", 680.0, "招行卡·秋冬外套", "优衣库门店", idCredit)
        txs += makeTx(dateTs(cmbLastBill.minusDays(3), 10, 30), 0, "医疗", "体检", 520.0, "招行卡·年度常规体检", "美年大健康", idCredit)
        val cmbUnbilledDay1 = cmbLastBill.plusDays(1).let { if (it.isAfter(today)) today else it }
        txs += makeTx(dateTs(cmbUnbilledDay1, 14, 15), 0, "餐饮", "咖啡饮品", 88.0, "招行卡·精品咖啡豆", "星巴克臻选", idCredit)
        txs += makeTx(dateTs(today.minusDays(1).let { if (it.isBefore(cmbLastBill.plusDays(1))) cmbUnbilledDay1 else it }, 20, 40), 0, "购物", "数码配件", 232.0, "招行卡·磁吸充电宝", "Apple 官网", idCredit)
        txs += makeTx(dateTs(cmbUnbilledDay1, 9, 30), 2, "资产互转", "", 500.0, "招商银行储蓄卡 → 招商银行信用卡", "信用卡部分还款", idCmb, excludeBudget = true)

        // 2) 支付宝花呗（每月 1 日出账 / 每月 9 日还款）：上期已出 + 本期未出
        val hbLastBill = today.withDayOfMonth(1)
        txs += makeTx(dateTs(hbLastBill.minusDays(12), 18, 25), 0, "餐饮", "零食水果", 245.5, "花呗·盒马鲜生采购", "盒马鲜生", idHuabei)
        txs += makeTx(dateTs(hbLastBill.minusDays(6), 9, 5), 0, "餐饮", "咖啡饮品", 99.0, "花呗·咖啡周卡", "瑞幸咖啡", idHuabei)
        txs += makeTx(dateTs(hbLastBill.minusDays(2), 21, 15), 0, "购物", "日用百货", 186.0, "花呗·家居收纳", "淘宝旗舰店", idHuabei)
        val hbUnbilledDay = hbLastBill.plusDays(2).let { if (it.isAfter(today)) today else it }
        txs += makeTx(dateTs(hbUnbilledDay, 12, 10), 0, "餐饮", "午餐", 62.0, "花呗·工作日简餐", "美团外卖", idHuabei)
        txs += makeTx(dateTs(today, 8, 40), 0, "交通", "打车", 98.0, "花呗·早高峰打车", "滴滴出行", idHuabei)

        // 3) 京东白条（每月 25 日出账 / 出账后 15 天还款）：上期已出 + 本期未出
        val btLastBill = if (today.dayOfMonth >= 25) today.withDayOfMonth(25) else lastMonth.atDay(25)
        txs += makeTx(dateTs(btLastBill.minusDays(10), 20, 5), 0, "购物", "日用百货", 219.0, "白条·家庭日化囤货", "京东自营", idBaitiao)
        txs += makeTx(dateTs(btLastBill.minusDays(4), 16, 40), 0, "教育", "书籍资料", 126.0, "白条·技术书籍购入", "京东图书", idBaitiao)
        val btUnbilledDay = btLastBill.plusDays(1).let { if (it.isAfter(today)) today else it }
        txs += makeTx(dateTs(btUnbilledDay, 11, 20), 0, "购物", "日用百货", 75.0, "白条·抽纸洗衣液", "京东超市", idBaitiao)

        // 4) 【报销与退款抵扣】演示账单（2 笔待报销 + 1 笔全额退款 + 1 笔部分报销抵扣）
        txs += makeTx(dateTs(today.minusDays(2), 9, 15), 0, "交通", "高铁", 386.0, "出差往返高铁票", "铁路12306（待报销）", idCmb).apply {
            reimburseStatus = Transaction.REIMBURSE_PENDING
            tags = "出差"
        }
        txs += makeTx(dateTs(today.minusDays(1), 19, 30), 0, "餐饮", "聚餐", 540.0, "项目组庆功聚餐垫付", "海底捞火锅（待报销）", idWechat).apply {
            reimburseStatus = Transaction.REIMBURSE_PENDING
            tags = "出差,团队聚餐"
        }
        txs += makeTx(dateTs(today.minusDays(5), 21, 10), 0, "购物", "服饰鞋包", 299.0, "尺码不合已全额退货", "淘宝旗舰店", idAlipay).apply {
            reimburseStatus = Transaction.REIMBURSE_DONE
            reimbursedAmount = 299.0
            reimburseTime = dateTs(today.minusDays(3), 14, 20)
            reimburseAssetId = idAlipay
            tags = "双十二"
        }
        txs += makeTx(dateTs(today.minusDays(4), 15, 0), 0, "交通", "住宿", 480.0, "出差酒店住宿（公司报销 350）", "亚朵酒店", idCmb).apply {
            reimburseStatus = Transaction.REIMBURSE_DONE
            reimbursedAmount = 350.0
            reimburseTime = dateTs(today.minusDays(1), 11, 0)
            reimburseAssetId = idCmb
            tags = "出差"
        }

        // 5) 【大额按月摊销】演示账单（月/年统计切换「摊销视角」即可直观对比）
        txs += makeTx(dateTs(today.minusDays(3), 16, 20), 0, "娱乐", "运动健身", 1800.0, "年度健身卡（12期摊销）", "乐刻健身年卡", idCmb).apply {
            amortizeMonths = 12
            tags = "健身计划"
        }
        txs += makeTx(dateTs(lastMonth.atDay(15), 11, 0), 0, "购物", "数码配件", 2400.0, "降噪耳机（12期摊销）", "索尼 WH-1000XM5", idCredit).apply {
            amortizeMonths = 12
            tags = "数码升级"
        }

        // 6) 【当日多笔精选账单 + 场景标签 + 防重复清理测试样本】
        txs += makeTx(dateTs(today, 8, 20), 0, "餐饮", "早餐", 14.5, "鲜肉包与豆浆", "楼下早餐铺", idWechat).apply {
            tags = "日常通勤"
        }
        txs += makeTx(dateTs(today, 10, 15), 0, "餐饮", "咖啡饮品", 18.0, "冰生椰拿铁", "瑞幸咖啡", idAlipay).apply {
            tags = "咖啡续命,日常通勤"
        }
        // 故意保留一笔 1 分钟后的同金额/同商户重复账单，便于体验「设置 → 防重复记账与清理」
        txs += makeTx(dateTs(today, 10, 16), 0, "餐饮", "咖啡饮品", 18.0, "冰生椰拿铁（重复样本）", "瑞幸咖啡", idAlipay).apply {
            tags = "咖啡续命"
        }
        txs += makeTx(dateTs(today, 12, 35), 0, "餐饮", "午餐", 42.0, "烤鸡腿轻食能量碗", "轻食沙拉", idWechat).apply {
            tags = "健身计划"
        }
        txs += makeTx(dateTs(today.minusDays(6), 19, 10), 0, "餐饮", "聚餐", 228.0, "周末老友潮汕牛肉火锅", "八合里牛肉火锅", idWechat).apply {
            tags = "周末探店"
        }
        txs += makeTx(dateTs(today.minusDays(9), 14, 30), 0, "餐饮", "咖啡饮品", 34.0, "手冲耶加雪菲", "Manner 咖啡", idAlipay).apply {
            tags = "咖啡续命,周末探店"
        }

        // 7) 【多币种与跨币种自动换算】演示账单（美元订阅 / 港币消费 / 外币刷人民币信用卡）
        txs += makeTx(dateTs(today.minusDays(1), 10, 5), 0, "娱乐", "游戏会员", 20.00, "ChatGPT Plus 月度订阅", "OpenAI（美元直扣）", idUsd, currency = "$").apply {
            assetAmount = 20.00
            tags = "海外订阅"
        }
        txs += makeTx(dateTs(today.minusDays(2), 16, 40), 0, "娱乐", "游戏会员", 14.99, "Steam 独立游戏购入", "Steam（人民币卡跨币种扣款）", idCredit, currency = "$").apply {
            assetAmount = ExchangeRateManager.convertAmountSync(context, 14.99, "$", "¥")
            tags = "海外订阅"
        }
        txs += makeTx(dateTs(today.minusDays(4), 13, 15), 0, "餐饮", "午餐", 68.00, "港式烧腊双拼饭", "中环茶餐厅（港币扣款）", idHkd, currency = "HK$").apply {
            assetAmount = 68.00
            tags = "跨境消费"
        }
        txs += makeTx(dateTs(today.minusDays(7), 18, 25), 0, "购物", "日用百货", 2480.0, "免税店伴手礼", "东京羽田免税店（日元刷招行卡）", idCredit, currency = "JP¥").apply {
            assetAmount = ExchangeRateManager.convertAmountSync(context, 2480.0, "JP¥", "¥")
            tags = "跨境消费"
        }

        // 清空并写入演示专用常用标签库（关闭演示模式时自动还原用户真实标签库）
        context.getSharedPreferences(TAG_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        TagManager.recordUsedTags(
            context,
            listOf("日常通勤", "咖啡续命", "周末探店", "出差", "团队聚餐", "数码升级", "健身计划", "双十二", "海外订阅", "跨境消费")
        )

        db.transactionDao().insertAll(txs)

        // 7) 【我的大件】演示数据（3 件服役中 + 1 件已转卖回血，补齐二级分类标签）
        val bigItems = listOf(
            com.example.budgetapp.database.BigItem("MacBook Pro 14寸", "数码", 14388.0, dateTs(today.minusDays(265), 10, 0), 48).apply {
                subCategory = "笔记本电脑"
                note = "Apple 官网 12 期免息 · 日常主力生产力"
            },
            com.example.budgetapp.database.BigItem("索尼 WH-1000XM5 降噪耳机", "数码", 2400.0, dateTs(lastMonth.atDay(15), 11, 0), 24).apply {
                subCategory = "音频设备"
                note = "通勤与办公降噪神器"
            },
            com.example.budgetapp.database.BigItem("乐刻健身年卡", "运动", 1800.0, dateTs(today.minusDays(3), 16, 20), 12).apply {
                subCategory = "健身会籍"
                note = "每周 3 次力量训练"
            },
            com.example.budgetapp.database.BigItem("iPhone 14 Pro 256G", "数码", 8899.0, dateTs(today.minusDays(730), 14, 0), 24).apply {
                subCategory = "手机"
                status = com.example.budgetapp.database.BigItem.STATUS_RESOLD
                retireDate = dateTs(today.minusDays(30), 18, 0)
                resalePrice = 4200.0
                note = "闲鱼面交出掉，回血 4200"
            }
        )
        db.bigItemDao().insertAll(bigItems)
        return idCmb
    }

    private fun ts(ym: YearMonth, day: Int, hour: Int, minute: Int): Long {
        val safeDay = day.coerceIn(1, ym.lengthOfMonth())
        return LocalDateTime.of(ym.year, ym.monthValue, safeDay, hour, minute)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }

    private fun makeTx(
        dateMs: Long,
        type: Int,
        category: String,
        subCategory: String,
        amount: Double,
        note: String,
        remark: String,
        assetId: Int,
        excludeBudget: Boolean = false,
        settled: Boolean = true,
        recurringId: Int = 0,
        currency: String = "¥"
    ): Transaction {
        return Transaction(dateMs, type, category, amount, note, remark).apply {
            this.subCategory = subCategory
            this.assetId = assetId
            this.currencySymbol = currency
            this.excludeFromBudget = excludeBudget
            this.isSettled = settled
            this.recurringRuleId = recurringId
            if (!settled) {
                this.scheduledExecuteTime = dateMs
            }
        }
    }

    private fun generateDemoVoucherImage(
        outFile: File,
        title: String,
        amount: String,
        lines: List<String>,
        accentColor: Int
    ): String? {
        return try {
            val w = 900
            val h = 1120
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.parseColor("#F5F6FA"))

            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            val cardRect = RectF(56f, 80f, (w - 56).toFloat(), (h - 80).toFloat())
            canvas.drawRoundRect(cardRect, 42f, 42f, cardPaint)

            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
            val headerRect = RectF(56f, 80f, (w - 56).toFloat(), 260f)
            canvas.drawRoundRect(headerRect, 42f, 42f, headerPaint)
            canvas.drawRect(56f, 200f, (w - 56).toFloat(), 260f, headerPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 46f
                isFakeBoldText = true
            }
            canvas.drawText(title, 108f, 185f, titlePaint)

            val amountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                textSize = 84f
                isFakeBoldText = true
            }
            canvas.drawText(amount, 108f, 390f, amountPaint)

            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E8EAF0")
                strokeWidth = 2.5f
            }
            canvas.drawLine(108f, 448f, (w - 108).toFloat(), 448f, dividerPaint)

            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#333842")
                textSize = 36f
            }
            var y = 540f
            for (line in lines) {
                canvas.drawText(line, 108f, y, bodyPaint)
                y += 88f
            }

            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#9AA0AD")
                textSize = 28f
            }
            canvas.drawText("柏芸记账 演示凭证 · 仅用于界面功能展示", 108f, (h - 140).toFloat(), footerPaint)

            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 92, fos)
            }
            bmp.recycle()
            outFile.absolutePath
        } catch (_: Throwable) {
            null
        }
    }
}
