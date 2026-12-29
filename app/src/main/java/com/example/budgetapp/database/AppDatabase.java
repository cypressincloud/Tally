package com.example.budgetapp.database;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.annotation.NonNull;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(entities = {Transaction.class, AssetAccount.class, Goal.class, RecurringRule.class,
        CategoryVector.class, CategoryAnchor.class, LedgerEntity.class,
        LedgerMemberEntity.class, SplitExpenseEntity.class, PendingOpEntity.class, BigItem.class}, version = 41, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {

    public abstract TransactionDao transactionDao();
    public abstract AssetAccountDao assetAccountDao();

    public abstract GoalDao goalDao();
    
    public abstract RecurringRuleDao recurringRuleDao();

    /** 向量库：分类样本 */
    public abstract CategoryVectorDao categoryVectorDao();

    /** 向量库：分类锚点 */
    public abstract CategoryAnchorDao categoryAnchorDao();

    /** 多账本：账本表 */
    public abstract LedgerDao ledgerDao();

    /** AA 记账：成员、分摊账单、离线待上传队列 */
    public abstract AaLedgerDao aaLedgerDao();

    /** 我的大件：耐用消费品日均成本与摊销跟踪 */
    public abstract BigItemDao bigItemDao();

    private static volatile AppDatabase INSTANCE;
    private static final int NUMBER_OF_THREADS = 4;
    public static final ExecutorService databaseWriteExecutor = Executors.newFixedThreadPool(NUMBER_OF_THREADS);

    // ... 保持之前的 MIGRATION
    static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase database) { database.execSQL("ALTER TABLE transactions ADD COLUMN remark TEXT DEFAULT ''"); }
    };
    static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase database) { database.execSQL("CREATE TABLE IF NOT EXISTS `asset_accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT, `amount` REAL NOT NULL, `type` INTEGER NOT NULL, `updateTime` INTEGER NOT NULL)"); }
    };
    static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase database) { database.execSQL("ALTER TABLE transactions ADD COLUMN assetId INTEGER NOT NULL DEFAULT 0"); }
    };
    static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase database) { database.execSQL("ALTER TABLE transactions ADD COLUMN currencySymbol TEXT DEFAULT '¥'"); }
    };
    static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase database) { database.execSQL("ALTER TABLE asset_accounts ADD COLUMN currencySymbol TEXT DEFAULT '¥'"); }
    };
    static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase database) { database.execSQL("ALTER TABLE transactions ADD COLUMN subCategory TEXT DEFAULT ''"); }
    };

    static final Migration MIGRATION_8_9 = new Migration(8, 9) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE transactions ADD COLUMN photoPath TEXT DEFAULT ''");
        }
    };

    // 【新增 2】版本 9 -> 10 迁移：AssetAccount 增加理财相关字段
    // boolean 在 SQLite 中存储为 INTEGER，0 为 false，1 为 true
    static final Migration MIGRATION_9_10 = new Migration(9, 10) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN isFixedTerm INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN durationMonths INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN interestRate REAL NOT NULL DEFAULT 0.0");
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN expectedReturn REAL NOT NULL DEFAULT 0.0");
        }
    };

    // 2. 新增 10 -> 11 的迁移逻辑
    static final Migration MIGRATION_10_11 = new Migration(10, 11) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN isCompoundInterest INTEGER NOT NULL DEFAULT 0");
        }
    };

    // 2. 【新增】11 -> 12 的迁移逻辑
    static final Migration MIGRATION_11_12 = new Migration(11, 12) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN depositDate INTEGER NOT NULL DEFAULT 0");
        }
    };

    // 【全新增加】12 -> 13 的迁移逻辑：新建 goals 表
    static final Migration MIGRATION_12_13 = new Migration(12, 13) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // boolean 在 SQLite 中用 INTEGER 存储，所以 isPriority 是 INTEGER
            database.execSQL("CREATE TABLE IF NOT EXISTS `goals` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT, " +
                    "`targetAmount` REAL NOT NULL, " +
                    "`savedAmount` REAL NOT NULL, " +
                    "`isPriority` INTEGER NOT NULL)");
        }
    };

    static final Migration MIGRATION_13_14 = new Migration(13, 14) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // 为 goals 表增加 createdAt 字段
            database.execSQL("ALTER TABLE goals ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0");
        }
    };

    // 2. 增加 14 -> 15 的迁移逻辑
    static final Migration MIGRATION_14_15 = new Migration(14, 15) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE goals ADD COLUMN isFinished INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE goals ADD COLUMN finishedDate INTEGER NOT NULL DEFAULT 0");
        }
    };

    // 【新增】15 -> 16 的迁移逻辑：为 transactions 表的 date, type, category 添加索引，提升查询速度
    static final Migration MIGRATION_15_16 = new Migration(15, 16) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_date` ON `transactions` (`date`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_type` ON `transactions` (`type`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_category` ON `transactions` (`category`)");
        }
    };

    // 2. 【新增】16 -> 17 的迁移逻辑：增加 isIncludedInTotal 字段
    static final Migration MIGRATION_16_17 = new Migration(16, 17) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // boolean 在 SQLite 中用 INTEGER 存储，1 代表 true，0 代表 false
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN isIncludedInTotal INTEGER NOT NULL DEFAULT 1");
        }
    };

    // ========== 新增：17 -> 18 的迁移逻辑 (添加 colorType) ==========
    static final Migration MIGRATION_17_18 = new Migration(17, 18) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN colorType INTEGER NOT NULL DEFAULT 0");
        }
    };
    // ================================================================

    static final Migration MIGRATION_18_19 = new Migration(18, 19) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN customColorHex TEXT DEFAULT ''");
        }
    };

    static final Migration MIGRATION_19_20 = new Migration(19, 20) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // 为旧表增加新列，默认值给空字符串以避免旧数据为 null 导致的异常
            database.execSQL("ALTER TABLE transactions ADD COLUMN targetObject TEXT DEFAULT ''");
        }
    };

    static final Migration MIGRATION_20_21 = new Migration(20, 21) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // boolean 类型在 SQLite 中存储为 INTEGER，defaultValue "false" 对应 0
            database.execSQL("ALTER TABLE transactions ADD COLUMN excludeFromBudget INTEGER NOT NULL DEFAULT 0");
        }
    };

    // 【新增】21 -> 22 的迁移逻辑：添加分期相关字段
    static final Migration MIGRATION_21_22 = new Migration(21, 22) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN totalInstallments INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN installmentAmount REAL NOT NULL DEFAULT 0.0");
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN paidInstallments TEXT DEFAULT '[]'");
        }
    };

    // 【新增】22 -> 23 的迁移逻辑：添加资产图标字段
    static final Migration MIGRATION_22_23 = new Migration(22, 23) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN svgIcon TEXT DEFAULT ''");
        }
    };

    static final Migration MIGRATION_23_24 = new Migration(23, 24) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE asset_accounts ADD COLUMN assetCategory TEXT DEFAULT ''");
        }
    };

    // 【周期记账】24 -> 25 的迁移逻辑：为 transactions 表添加周期记账相关字段
    static final Migration MIGRATION_24_25 = new Migration(24, 25) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE transactions ADD COLUMN isSettled INTEGER NOT NULL DEFAULT 1");
            database.execSQL("ALTER TABLE transactions ADD COLUMN recurringRuleId INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE transactions ADD COLUMN scheduledExecuteTime INTEGER NOT NULL DEFAULT 0");
        }
    };

    // 【周期记账】25 -> 26 的迁移逻辑：创建 recurring_rules 表
    static final Migration MIGRATION_25_26 = new Migration(25, 26) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `recurring_rules` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`type` INTEGER NOT NULL, " +
                    "`amount` REAL NOT NULL, " +
                    "`currencySymbol` TEXT, " +
                    "`category` TEXT, " +
                    "`subCategory` TEXT, " +
                    "`assetId` INTEGER NOT NULL, " +
                    "`periodUnit` TEXT, " +
                    "`periodInterval` INTEGER NOT NULL, " +
                    "`startDate` INTEGER NOT NULL, " +
                    "`endDate` INTEGER NOT NULL, " +
                    "`triggerTime` TEXT, " +
                    "`note` TEXT, " +
                    "`isEnabled` INTEGER NOT NULL, " +
                    "`createTime` INTEGER NOT NULL)");
        }
    };

    // 【周期记账】26 -> 27 的迁移逻辑：为 transactions 表添加索引以优化查询性能
    static final Migration MIGRATION_26_27 = new Migration(26, 27) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_isSettled` ON `transactions` (`isSettled`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_recurringRuleId` ON `transactions` (`recurringRuleId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_scheduledExecuteTime` ON `transactions` (`scheduledExecuteTime`)");
        }
    };

    // 【向量分类】27 -> 28：新增 category_vectors / category_anchors 两张表
    static final Migration MIGRATION_27_28 = new Migration(27, 28) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            // 这两张表是本次新增的，迁移时一定不存在。
            // 先 DROP 是为了防御：若上一次迁移因校验失败留下半成品表，这里可以自愈重建。
            database.execSQL("DROP TABLE IF EXISTS `category_vectors`");
            database.execSQL("DROP TABLE IF EXISTS `category_anchors`");

            database.execSQL("CREATE TABLE IF NOT EXISTS `category_vectors` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`textHash` TEXT NOT NULL, " +
                    "`rawText` TEXT NOT NULL, " +
                    "`coreText` TEXT NOT NULL, " +
                    "`type` INTEGER NOT NULL, " +
                    "`category` TEXT NOT NULL, " +
                    "`subCategory` TEXT NOT NULL, " +
                    "`vector` BLOB NOT NULL, " +
                    "`weight` REAL NOT NULL, " +
                    "`hitCount` INTEGER NOT NULL, " +
                    "`source` INTEGER NOT NULL, " +
                    "`transactionId` INTEGER NOT NULL, " +
                    "`modelVersion` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`lastHitAt` INTEGER NOT NULL)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_category_vectors_type_category_subCategory` " +
                    "ON `category_vectors` (`type`, `category`, `subCategory`)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_category_vectors_textHash_type_category_subCategory` " +
                    "ON `category_vectors` (`textHash`, `type`, `category`, `subCategory`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_category_vectors_transactionId` " +
                    "ON `category_vectors` (`transactionId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_category_vectors_modelVersion` " +
                    "ON `category_vectors` (`modelVersion`)");

            database.execSQL("CREATE TABLE IF NOT EXISTS `category_anchors` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`type` INTEGER NOT NULL, " +
                    "`category` TEXT NOT NULL, " +
                    "`subCategory` TEXT NOT NULL, " +
                    "`anchorText` TEXT NOT NULL, " +
                    "`vector` BLOB NOT NULL, " +
                    "`modelVersion` TEXT NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_category_anchors_type_category_subCategory` " +
                    "ON `category_anchors` (`type`, `category`, `subCategory`)");
        }
    };

    static final Migration MIGRATION_28_29 = new Migration(28, 29) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `asset_accounts` ADD COLUMN `noteText` TEXT DEFAULT ''");
            database.execSQL("ALTER TABLE `asset_accounts` ADD COLUMN `photoPaths` TEXT DEFAULT '[]'");
        }
    };

    static final Migration MIGRATION_29_30 = new Migration(29, 30) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_isSettled_date` ON `transactions` (`isSettled`, `date`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_isSettled_type_date` ON `transactions` (`isSettled`, `type`, `date`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_assetId_date` ON `transactions` (`assetId`, `date`)");
        }
    };

    // 【多账本】30 -> 31：新增 ledgers 表、默认账本，并为 transactions 添加 ledgerId 列及索引
    static final Migration MIGRATION_30_31 = new Migration(30, 31) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `ledgers` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`syncId` TEXT NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`description` TEXT NOT NULL, " +
                    "`type` TEXT NOT NULL, " +
                    "`isDefault` INTEGER NOT NULL, " +
                    "`includeInTotal` INTEGER NOT NULL, " +
                    "`sortOrder` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`roomId` TEXT, " +
                    "`roomSecret` TEXT, " +
                    "`myMemberId` TEXT, " +
                    "`lastSyncSeq` INTEGER NOT NULL)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_ledgers_syncId` ON `ledgers` (`syncId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_ledgers_isDefault` ON `ledgers` (`isDefault`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_ledgers_includeInTotal` ON `ledgers` (`includeInTotal`)");

            long now = System.currentTimeMillis();
            database.execSQL("INSERT OR IGNORE INTO `ledgers` " +
                    "(`id`, `syncId`, `name`, `description`, `type`, `isDefault`, `includeInTotal`, `sortOrder`, `createdAt`, `roomId`, `roomSecret`, `myMemberId`, `lastSyncSeq`) " +
                    "VALUES (1, 'default-ledger-0001', '日常账本', '', 'NORMAL', 1, 1, 0, " + now + ", NULL, NULL, NULL, 0)");

            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `ledgerId` INTEGER NOT NULL DEFAULT 1");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_ledgerId` ON `transactions` (`ledgerId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_ledgerId_date` ON `transactions` (`ledgerId`, `date`)");
        }
    };

    // 【AA 记账】31 -> 32：为 ledgers 添加 roomToken/isArchived，并新增 ledger_members / split_expenses / pending_ops 表
    static final Migration MIGRATION_31_32 = new Migration(31, 32) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `ledgers` ADD COLUMN `roomToken` TEXT");
            database.execSQL("ALTER TABLE `ledgers` ADD COLUMN `isArchived` INTEGER NOT NULL DEFAULT 0");

            database.execSQL("CREATE TABLE IF NOT EXISTS `ledger_members` (" +
                    "`memberId` TEXT NOT NULL, " +
                    "`ledgerId` INTEGER NOT NULL, " +
                    "`nickname` TEXT NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "`isDeleted` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`memberId`))");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_members_ledgerId` ON `ledger_members` (`ledgerId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_members_ledgerId_isDeleted` ON `ledger_members` (`ledgerId`, `isDeleted`)");

            database.execSQL("CREATE TABLE IF NOT EXISTS `split_expenses` (" +
                    "`expenseId` TEXT NOT NULL, " +
                    "`ledgerId` INTEGER NOT NULL, " +
                    "`totalAmount` INTEGER NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`category` TEXT NOT NULL, " +
                    "`note` TEXT NOT NULL, " +
                    "`payerId` TEXT NOT NULL, " +
                    "`splitMode` TEXT NOT NULL, " +
                    "`sharesJson` TEXT NOT NULL, " +
                    "`expenseDate` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "`isDeleted` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`expenseId`))");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_split_expenses_ledgerId` ON `split_expenses` (`ledgerId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_split_expenses_ledgerId_isDeleted_expenseDate` ON `split_expenses` (`ledgerId`, `isDeleted`, `expenseDate`)");

            database.execSQL("CREATE TABLE IF NOT EXISTS `pending_ops` (" +
                    "`opId` TEXT NOT NULL, " +
                    "`ledgerId` INTEGER NOT NULL, " +
                    "`entityType` TEXT NOT NULL, " +
                    "`entityId` TEXT NOT NULL, " +
                    "`encryptedPayload` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`opId`))");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_ops_ledgerId` ON `pending_ops` (`ledgerId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_ops_ledgerId_createdAt` ON `pending_ops` (`ledgerId`, `createdAt`)");
        }
    };

    // 【AA 记账】32 -> 33：为 split_expenses 增加二级分类字段 subCategory
    static final Migration MIGRATION_32_33 = new Migration(32, 33) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `split_expenses` ADD COLUMN `subCategory` TEXT NOT NULL DEFAULT ''");
        }
    };

    // 【信用卡账单/还款日】33 -> 34：为 asset_accounts 增加信用额度、账单日、还款日及高亮颜色字段
    static final Migration MIGRATION_33_34 = new Migration(33, 34) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `asset_accounts` ADD COLUMN `creditLimit` REAL NOT NULL DEFAULT 0.0");
            database.execSQL("ALTER TABLE `asset_accounts` ADD COLUMN `billingDay` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `asset_accounts` ADD COLUMN `repaymentDayType` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `asset_accounts` ADD COLUMN `repaymentDayValue` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `asset_accounts` ADD COLUMN `repaymentHighlightColor` TEXT DEFAULT ''");
        }
    };

    // 【报销与退款抵扣】34 -> 35：为 transactions 增加报销状态、累计抵扣金额、到账时间与入账资产 ID
    static final Migration MIGRATION_34_35 = new Migration(34, 35) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `reimburseStatus` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `reimbursedAmount` REAL NOT NULL DEFAULT 0.0");
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `reimburseTime` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `reimburseAssetId` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_reimburseStatus` ON `transactions` (`reimburseStatus`)");
        }
    };

    // 【大额摊销与我的大件】35 -> 36：新增 big_items 表，并为 transactions 增加 amortizeMonths 字段
    static final Migration MIGRATION_35_36 = new Migration(35, 36) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `amortizeMonths` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("CREATE TABLE IF NOT EXISTS `big_items` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT, " +
                    "`category` TEXT, " +
                    "`purchasePrice` REAL NOT NULL, " +
                    "`purchaseDate` INTEGER NOT NULL, " +
                    "`expectedMonths` INTEGER NOT NULL DEFAULT 0, " +
                    "`status` INTEGER NOT NULL DEFAULT 0, " +
                    "`retireDate` INTEGER NOT NULL DEFAULT 0, " +
                    "`resalePrice` REAL NOT NULL DEFAULT 0.0, " +
                    "`linkedTransactionId` INTEGER NOT NULL DEFAULT 0, " +
                    "`note` TEXT, " +
                    "`photoPath` TEXT)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_big_items_status` ON `big_items` (`status`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_big_items_purchaseDate` ON `big_items` (`purchaseDate`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_big_items_linkedTransactionId` ON `big_items` (`linkedTransactionId`)");
        }
    };

    // 【我的大件二级分类】36 -> 37：为 big_items 增加 subCategory 字段
    static final Migration MIGRATION_36_37 = new Migration(36, 37) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `big_items` ADD COLUMN `subCategory` TEXT DEFAULT ''");
        }
    };

    // 【轻量场景标签】37 -> 38：为 transactions 增加 tags 字段
    static final Migration MIGRATION_37_38 = new Migration(37, 38) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `tags` TEXT DEFAULT ''");
        }
    };

    // 【索引瘦身优化】38 -> 39：移除 transactions 表 6 个被组合索引覆盖或低基数冗余单列索引，提升写入/导入速度并缩小库体积
    static final Migration MIGRATION_38_39 = new Migration(38, 39) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("DROP INDEX IF EXISTS `index_transactions_type`");
            database.execSQL("DROP INDEX IF EXISTS `index_transactions_category`");
            database.execSQL("DROP INDEX IF EXISTS `index_transactions_isSettled`");
            database.execSQL("DROP INDEX IF EXISTS `index_transactions_scheduledExecuteTime`");
            database.execSQL("DROP INDEX IF EXISTS `index_transactions_ledgerId`");
            database.execSQL("DROP INDEX IF EXISTS `index_transactions_reimburseStatus`");
        }
    };

    // 【全链路转账】39 -> 40：为 transactions 增加转入账户 ID (targetAssetId) 与可选手续费 (transferFee)
    static final Migration MIGRATION_39_40 = new Migration(39, 40) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `targetAssetId` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `transferFee` REAL NOT NULL DEFAULT 0.0");
        }
    };

    // 【多币种换算】40 -> 41：为 transactions 增加汇率 (exchangeRate) 与折算后账户变动金额 (assetAmount)
    static final Migration MIGRATION_40_41 = new Migration(40, 41) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `exchangeRate` REAL NOT NULL DEFAULT 0.0");
            database.execSQL("ALTER TABLE `transactions` ADD COLUMN `assetAmount` REAL NOT NULL DEFAULT 0.0");
        }
    };

    private static void ensureDefaultLedgerRow(@NonNull SupportSQLiteDatabase db) {
        try (android.database.Cursor c = db.query("SELECT COUNT(*) FROM `ledgers`")) {
            if (c.moveToFirst() && c.getInt(0) == 0) {
                long now = System.currentTimeMillis();
                db.execSQL("INSERT OR IGNORE INTO `ledgers` " +
                        "(`id`, `syncId`, `name`, `description`, `type`, `isDefault`, `includeInTotal`, `sortOrder`, `createdAt`, `roomId`, `roomToken`, `roomSecret`, `myMemberId`, `lastSyncSeq`, `isArchived`) " +
                        "VALUES (1, 'default-ledger-0001', '日常账本', '', 'NORMAL', 1, 1, 0, " + now + ", NULL, NULL, NULL, NULL, 0, 0)");
            }
        } catch (Throwable ignored) {}
    }

    private static final RoomDatabase.Callback SQLITE_PERF_CALLBACK = new RoomDatabase.Callback() {
        @Override
        public void onCreate(@NonNull SupportSQLiteDatabase db) {
            super.onCreate(db);
            ensureDefaultLedgerRow(db);
        }

        @Override
        public void onOpen(@NonNull SupportSQLiteDatabase db) {
            super.onOpen(db);
            try {
                db.execSQL("PRAGMA synchronous = NORMAL");
                db.execSQL("PRAGMA cache_size = -8000");
                db.execSQL("PRAGMA temp_store = MEMORY");
            } catch (Throwable ignored) {}
            ensureDefaultLedgerRow(db);
        }
    };

    public static AppDatabase getDatabase(final Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    Context appContext = context.getApplicationContext();
                    String dbName = com.example.budgetapp.util.DemoModeManager.isDemoMode(appContext)
                            ? "budget_demo_database"
                            : "budget_database";
                    INSTANCE = Room.databaseBuilder(appContext,
                                    AppDatabase.class, dbName)
                            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                            .addCallback(SQLITE_PERF_CALLBACK)
                            .addMigrations(
                                    MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                                    MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
                                    MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                                    MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
                                    MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17,
                                    MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20,
                                    MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23,
                                    MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26,
                                    MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29,
                                    MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37, MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41
                            )
                            .build();
                }
            }
        }
        return INSTANCE;
    }

    /**
     * 关闭并重置当前数据库单例，用于演示模式与真实数据之间安全切换
     */
    public static void resetInstance() {
        synchronized (AppDatabase.class) {
            if (INSTANCE != null) {
                try {
                    if (INSTANCE.isOpen()) {
                        INSTANCE.close();
                    }
                } catch (Exception ignored) {
                }
                INSTANCE = null;
            }
        }
    }
}
