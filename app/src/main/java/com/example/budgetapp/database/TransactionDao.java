package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface TransactionDao {
    @Insert
    void insert(Transaction transaction);

    @Insert
    long insertAndReturnId(Transaction transaction);

    @Delete
    void delete(Transaction transaction);

    @Update
    void update(Transaction transaction);

    @Query("SELECT * FROM transactions ORDER BY date DESC")
    LiveData<List<Transaction>> getAllTransactions();

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    Transaction getByIdSync(int id);

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    LiveData<Transaction> getByIdLive(int id);

    @Query("SELECT * FROM transactions WHERE isSettled = 1 AND (remark LIKE :tagPattern OR note LIKE :tagPattern) ORDER BY date DESC")
    LiveData<List<Transaction>> getSettledTransactionsByTagLikeLive(String tagPattern);

    @Query("SELECT * FROM transactions WHERE isSettled = 1 AND (remark LIKE :tagPattern OR note LIKE :tagPattern) ORDER BY date ASC")
    List<Transaction> getSettledTransactionsByTagLikeSync(String tagPattern);

    @Query("SELECT * FROM transactions WHERE isSettled = 1 AND (remark LIKE '%#%' OR note LIKE '%#%') ORDER BY date DESC")
    LiveData<List<Transaction>> getSettledTransactionsWithTagsLive();

    @Query("SELECT * FROM transactions WHERE assetId IN (:assetIds) OR targetObject IN (:assetNames) ORDER BY date DESC")
    LiveData<List<Transaction>> getTransactionsForAccountsLive(List<Integer> assetIds, List<String> assetNames);

    @Query("SELECT * FROM transactions ORDER BY id DESC LIMIT 1")
    Transaction getLatestSync();

    @Query("SELECT COUNT(*) FROM transactions")
    int getTotalCountSync();

    @Query("SELECT * FROM transactions")
    List<Transaction> getAllTransactionsSync();

    @Insert
    void insertAll(List<Transaction> transactions);

    @Query("DELETE FROM transactions")
    void deleteAll();

    // 【新增】小组件使用：同步查询指定时间段加班总收入
    @Query("SELECT SUM(amount) FROM transactions WHERE date >= :start AND date <= :end AND type = 1 AND category = '加班' AND isSettled = 1")
    Double getOvertimeTotalAmountSync(long start, long end);

    // 【新增】小组件使用：同步查询指定时间段所有加班记录（用于计算时长）
    @Query("SELECT * FROM transactions WHERE date >= :start AND date <= :end AND type = 1 AND category = '加班' AND isSettled = 1")
    List<Transaction> getOvertimeTransactionsSync(long start, long end);

    @Query("SELECT * FROM transactions WHERE date >= :start AND date <= :end")
    List<Transaction> getTransactionsByRange(long start, long end);

    // 【新增】批量修改一级分类名称（历史账单同步）
    @Query("UPDATE transactions SET category = :newCategory WHERE category = :oldCategory")
    void updateCategoryName(String oldCategory, String newCategory);

    // 【新增】批量修改二级分类名称（历史账单同步）
    @Query("UPDATE transactions SET subCategory = :newSubCategory WHERE category = :parentCategory AND subCategory = :oldSubCategory")
    void updateSubCategoryName(String parentCategory, String oldSubCategory, String newSubCategory);

    // 【新增】预设分类迁移：统计/读取收支账单并按 ID 批量重定向分类
    @Query("SELECT COUNT(*) FROM transactions WHERE type IN (0, 1) AND category != '资产互转'")
    int getIncomeExpenseCountSync();

    @Query("SELECT * FROM transactions WHERE type IN (0, 1) AND category != '资产互转'")
    List<Transaction> getIncomeExpenseTransactionsSync();

    @Query("UPDATE transactions SET category = :newCategory, subCategory = :newSubCategory WHERE id = :id")
    void updateCategoryById(int id, String newCategory, String newSubCategory);



    // ================= 以下为新增的高性能优化查询 =================

    // 1. 按需查询：只获取指定时间段内的账单（用于首页日历按月加载）
    @Query("SELECT * FROM transactions WHERE date >= :start AND date <= :end ORDER BY date DESC")
    LiveData<List<Transaction>> getTransactionsByRangeLive(long start, long end);

    // 1b. 高性能范围查询：仅查询指定时间段内已生效的账单（命中 (isSettled, date) 复合索引，供统计/预算使用）
    @Query("SELECT * FROM transactions WHERE isSettled = 1 AND date >= :start AND date <= :end ORDER BY date DESC")
    LiveData<List<Transaction>> getSettledTransactionsByRangeLive(long start, long end);

    // 1c. 轻量级统计聚合：仅返回总笔数与最早记录时间（避免关于页等场景全表加载）
    @Query("SELECT COUNT(*) AS count, MIN(date) AS earliestDate FROM transactions")
    LiveData<TransactionStatsSummary> getTransactionStatsSummaryLive();

    // 2. 高级过滤：用于明细页 (DetailsFragment) 的高级筛选，null 表示该条件不限制
    // 使用普通的 LiveData<List<Transaction>> 返回类型，并加上金额筛选条件和资产筛选
    @Query("SELECT t.* FROM transactions t " +
            "LEFT JOIN asset_accounts a ON t.assetId = a.id " +
            "WHERE t.date BETWEEN :startDate AND :endDate " +
            "AND t.isSettled = 1 " +
            "AND (:type IS NULL OR t.type = :type) " +
            "AND (:minAmount IS NULL OR t.amount >= :minAmount) " +
            "AND (:maxAmount IS NULL OR t.amount <= :maxAmount) " +
            "AND (:keyword IS NULL OR t.category LIKE '%' || :keyword || '%' OR t.subCategory LIKE '%' || :keyword || '%' OR t.note LIKE '%' || :keyword || '%') " +
            "AND (:assetName IS NULL OR a.name LIKE '%' || :assetName || '%' OR t.remark LIKE '%' || :assetName || '%') " +
            "ORDER BY t.date DESC")
    LiveData<List<Transaction>> getFilteredTransactions(long startDate, long endDate, Integer type, Float minAmount, Float maxAmount, String keyword, String assetName);

    @Query("SELECT t.* FROM transactions t " +
            "LEFT JOIN asset_accounts a ON t.assetId = a.id " +
            "WHERE t.date BETWEEN :startDate AND :endDate " +
            "AND t.isSettled = 1 " +
            "AND (:type IS NULL OR t.type = :type) " +
            "AND (:minAmount IS NULL OR t.amount >= :minAmount) " +
            "AND (:maxAmount IS NULL OR t.amount <= :maxAmount) " +
            "AND (:keyword IS NULL OR t.category LIKE '%' || :keyword || '%' OR t.subCategory LIKE '%' || :keyword || '%' OR t.note LIKE '%' || :keyword || '%') " +
            "AND (:assetName IS NULL OR a.name LIKE '%' || :assetName || '%' OR t.remark LIKE '%' || :assetName || '%') " +
            "ORDER BY t.date DESC")
    List<Transaction> getFilteredTransactionsSync(long startDate, long endDate, Integer type, Float minAmount, Float maxAmount, String keyword, String assetName);

    // 【新增】供桌面小组件使用：同步聚合查询指定时间的收入或支出总和（支出按净支出计算）
    @Query("SELECT SUM(CASE WHEN type = 0 THEN MAX(0.0, amount - reimbursedAmount) ELSE amount END) FROM transactions WHERE date >= :start AND date <= :end AND type = :type AND category != '资产互转' AND isSettled = 1")
    Double getTotalAmountByTypeSync(long start, long end, int type);


    // 3. 聚合查询：直接让数据库计算指定时间段的收入或支出总和（支出按净支出计算）
    @Query("SELECT SUM(CASE WHEN type = 0 THEN MAX(0.0, amount - reimbursedAmount) ELSE amount END) FROM transactions WHERE date >= :start AND date <= :end AND type = :type AND category != '资产互转' AND isSettled = 1")
    LiveData<Double> getTotalAmountByTypeLive(long start, long end, int type);

    // 4. 聚合查询：直接计算加班总收入
    @Query("SELECT SUM(amount) FROM transactions WHERE date >= :start AND date <= :end AND type = 1 AND category = '加班' AND isSettled = 1")
    LiveData<Double> getOvertimeTotalAmountLive(long start, long end);

    // 【新增】年视图专用的轻量级查询：只取3个字段，直接排除互转和转账（支出按净支出计算）
    @Query("SELECT date, type, CASE WHEN type = 0 THEN MAX(0.0, amount - reimbursedAmount) ELSE amount END AS amount FROM transactions WHERE date >= :start AND date <= :end AND type IN (0, 1) AND category != '资产互转' AND isSettled = 1")
    List<TransactionMinimal> getMinimalTransactionsSync(long start, long end);

    /**
     * 【优化】年视图专用：查询指定年份内，哪些月份存在记账记录
     * 返回 1 到 12 的整数列表
     * date / 1000 是因为数据库存的是毫秒，strftime 需要秒
     */
    @Query("SELECT DISTINCT CAST(strftime('%m', date / 1000, 'unixepoch', 'localtime') AS INTEGER) " +
            "FROM transactions " +
            "WHERE date >= :start AND date <= :end " +
            "AND type IN (0, 1) AND category != '资产互转' AND isSettled = 1")
    List<Integer> getMonthsWithDataSync(long start, long end);

    // ============ 周期记账相关查询 ============

    /**
     * 查询指定时间范围内的未生效账单（包括已生效和未生效）
     * 用于日历明细列表展示
     */
    @Query("SELECT * FROM transactions WHERE date >= :start AND date <= :end ORDER BY date DESC, isSettled DESC")
    LiveData<List<Transaction>> getTransactionsIncludingUnsettledLive(long start, long end);

    /**
     * 同步查询指定日期的所有账单（包括未生效的灰色账单）
     */
    @Query("SELECT * FROM transactions WHERE date >= :start AND date <= :end ORDER BY date DESC, isSettled DESC")
    List<Transaction> getTransactionsIncludingUnsettledSync(long start, long end);

    /**
     * 查询所有需要激活的账单（已到生效时间但尚未生效）
     */
    @Query("SELECT * FROM transactions WHERE isSettled = 0 AND scheduledExecuteTime <= :currentTime")
    List<Transaction> getPendingActivationTransactionsSync(long currentTime);

    /**
     * 查询指定周期规则生成的所有未生效账单
     */
    @Query("SELECT * FROM transactions WHERE recurringRuleId = :ruleId AND isSettled = 0")
    List<Transaction> getUnsettledTransactionsByRuleSync(int ruleId);

    /**
     * 批量删除指定规则的所有未生效账单
     */
    @Query("DELETE FROM transactions WHERE recurringRuleId = :ruleId AND isSettled = 0")
    void deleteUnsettledTransactionsByRule(int ruleId);

    // ============ 多账本隔离与总账本汇总查询（ledgerId <= 0 代表总账本） ============

    @Query("SELECT * FROM transactions " +
            "WHERE ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId)) " +
            "ORDER BY date DESC")
    LiveData<List<Transaction>> getTransactionsByLedgerLive(long ledgerId);

    @Query("SELECT * FROM transactions " +
            "WHERE date >= :start AND date <= :end " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId)) " +
            "ORDER BY date DESC")
    LiveData<List<Transaction>> getTransactionsByRangeAndLedgerLive(long start, long end, long ledgerId);

    @Query("SELECT * FROM transactions " +
            "WHERE isSettled = 1 AND date >= :start AND date <= :end " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId)) " +
            "ORDER BY date DESC")
    LiveData<List<Transaction>> getSettledTransactionsByRangeAndLedgerLive(long start, long end, long ledgerId);

    @Query("SELECT t.* FROM transactions t " +
            "LEFT JOIN asset_accounts a ON t.assetId = a.id " +
            "WHERE t.date BETWEEN :startDate AND :endDate " +
            "AND t.isSettled = 1 " +
            "AND ((:ledgerId <= 0 AND t.ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND t.ledgerId = :ledgerId)) " +
            "AND (:type IS NULL OR t.type = :type) " +
            "AND (:minAmount IS NULL OR t.amount >= :minAmount) " +
            "AND (:maxAmount IS NULL OR t.amount <= :maxAmount) " +
            "AND (:keyword IS NULL OR t.category LIKE '%' || :keyword || '%' OR t.subCategory LIKE '%' || :keyword || '%' OR t.note LIKE '%' || :keyword || '%') " +
            "AND (:assetName IS NULL OR a.name LIKE '%' || :assetName || '%' OR t.remark LIKE '%' || :assetName || '%') " +
            "ORDER BY t.date DESC")
    LiveData<List<Transaction>> getFilteredTransactionsByLedger(long startDate, long endDate, Integer type, Float minAmount, Float maxAmount, String keyword, String assetName, long ledgerId);

    @Query("SELECT t.* FROM transactions t " +
            "LEFT JOIN asset_accounts a ON t.assetId = a.id " +
            "WHERE t.date BETWEEN :startDate AND :endDate " +
            "AND t.isSettled = 1 " +
            "AND ((:ledgerId <= 0 AND t.ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND t.ledgerId = :ledgerId)) " +
            "AND (:type IS NULL OR t.type = :type) " +
            "AND (:minAmount IS NULL OR t.amount >= :minAmount) " +
            "AND (:maxAmount IS NULL OR t.amount <= :maxAmount) " +
            "AND (:keyword IS NULL OR t.category LIKE '%' || :keyword || '%' OR t.subCategory LIKE '%' || :keyword || '%' OR t.note LIKE '%' || :keyword || '%') " +
            "AND (:assetName IS NULL OR a.name LIKE '%' || :assetName || '%' OR t.remark LIKE '%' || :assetName || '%') " +
            "ORDER BY t.date DESC")
    List<Transaction> getFilteredTransactionsByLedgerSync(long startDate, long endDate, Integer type, Float minAmount, Float maxAmount, String keyword, String assetName, long ledgerId);

    @Query("SELECT SUM(CASE WHEN type = 0 THEN MAX(0.0, amount - reimbursedAmount) ELSE amount END) FROM transactions " +
            "WHERE date >= :start AND date <= :end AND type = :type AND category != '资产互转' AND isSettled = 1 " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId))")
    LiveData<Double> getTotalAmountByTypeAndLedgerLive(long start, long end, int type, long ledgerId);

    @Query("SELECT SUM(amount) FROM transactions " +
            "WHERE date >= :start AND date <= :end AND type = 1 AND category = '加班' AND isSettled = 1 " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId))")
    LiveData<Double> getOvertimeTotalAmountAndLedgerLive(long start, long end, long ledgerId);

    @Query("SELECT date, type, CASE WHEN type = 0 THEN MAX(0.0, amount - reimbursedAmount) ELSE amount END AS amount FROM transactions " +
            "WHERE date >= :start AND date <= :end AND type IN (0, 1) AND category != '资产互转' AND isSettled = 1 " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId))")
    List<TransactionMinimal> getMinimalTransactionsByLedgerSync(long start, long end, long ledgerId);

    @Query("SELECT DISTINCT CAST(strftime('%m', date / 1000, 'unixepoch', 'localtime') AS INTEGER) " +
            "FROM transactions " +
            "WHERE date >= :start AND date <= :end " +
            "AND type IN (0, 1) AND category != '资产互转' AND isSettled = 1 " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId))")
    List<Integer> getMonthsWithDataByLedgerSync(long start, long end, long ledgerId);

    @Query("SELECT * FROM transactions " +
            "WHERE date >= :start AND date <= :end " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId)) " +
            "ORDER BY date DESC, isSettled DESC")
    List<Transaction> getTransactionsIncludingUnsettledByLedgerSync(long start, long end, long ledgerId);

    @Query("SELECT * FROM transactions " +
            "WHERE date >= :start AND date <= :end " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId))")
    List<Transaction> getTransactionsByRangeAndLedgerSync(long start, long end, long ledgerId);

    // ============ 报销与退款抵扣相关查询 ============

    @Query("SELECT * FROM transactions " +
            "WHERE type = 0 AND isSettled = 1 AND reimburseStatus = 1 " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId)) " +
            "ORDER BY date DESC")
    LiveData<List<Transaction>> getPendingReimburseTransactionsByLedgerLive(long ledgerId);

    @Query("SELECT * FROM transactions " +
            "WHERE type = 0 AND isSettled = 1 AND (reimburseStatus > 0 OR reimbursedAmount > 0.004) " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId)) " +
            "ORDER BY reimburseStatus ASC, date DESC")
    LiveData<List<Transaction>> getReimburseHistoryTransactionsByLedgerLive(long ledgerId);

    // ============ 大额按月摊销查询 ============

    @Query("SELECT * FROM transactions " +
            "WHERE type = 0 AND isSettled = 1 AND amortizeMonths >= 2 AND category != '资产互转' " +
            "AND ((:ledgerId <= 0 AND ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)) " +
            "OR (:ledgerId > 0 AND ledgerId = :ledgerId))")
    List<Transaction> getAmortizedExpenseTransactionsByLedgerSync(long ledgerId);

    // ============ 防重复记账与历史重复扫描查询 ============

    @Query("SELECT * FROM transactions " +
            "WHERE type = :type AND isSettled = 1 AND category != '资产互转' " +
            "AND ABS(amount - :amount) < 0.01 " +
            "AND date >= :startTime AND date <= :endTime " +
            "ORDER BY date DESC")
    List<Transaction> findPotentialDuplicatesSync(int type, double amount, long startTime, long endTime);

}
