package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/**
 * AA 记账数据访问接口（成员表、AA 账单表、离线待上传队列）
 */
@Dao
public interface AaLedgerDao {

    class AaLedgerSummary {
        public long ledgerId;
        public int expenseCount;
        public long totalAmountCents;
    }

    // ==================== 成员 ====================

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertMember(LedgerMemberEntity member);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertMembers(List<LedgerMemberEntity> members);

    @Update
    void updateMember(LedgerMemberEntity member);

    @Query("SELECT * FROM ledger_members WHERE ledgerId = :ledgerId AND isDeleted = 0 ORDER BY updatedAt ASC, memberId ASC")
    LiveData<List<LedgerMemberEntity>> getActiveMembersLive(long ledgerId);

    @Query("SELECT * FROM ledger_members WHERE ledgerId = :ledgerId ORDER BY isDeleted ASC, updatedAt ASC, memberId ASC")
    LiveData<List<LedgerMemberEntity>> getAllMembersLive(long ledgerId);

    @Query("SELECT * FROM ledger_members WHERE ledgerId = :ledgerId ORDER BY isDeleted ASC, updatedAt ASC")
    List<LedgerMemberEntity> getAllMembersSync(long ledgerId);

    @Query("SELECT * FROM ledger_members")
    List<LedgerMemberEntity> getAllMembersGlobalSync();

    @Query("SELECT * FROM ledger_members WHERE memberId = :memberId LIMIT 1")
    LedgerMemberEntity getMemberByIdSync(String memberId);

    @Query("UPDATE ledger_members SET isDeleted = 1, updatedAt = :updatedAt WHERE memberId = :memberId")
    void softDeleteMember(String memberId, long updatedAt);

    @Query("DELETE FROM ledger_members WHERE ledgerId = :ledgerId")
    void deleteMembersByLedger(long ledgerId);

    @Query("DELETE FROM ledger_members")
    void deleteAllMembers();

    // ==================== AA 账单 ====================

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertExpense(SplitExpenseEntity expense);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertExpenses(List<SplitExpenseEntity> expenses);

    @Update
    void updateExpense(SplitExpenseEntity expense);

    @Query("SELECT * FROM split_expenses WHERE ledgerId = :ledgerId AND isDeleted = 0 ORDER BY expenseDate DESC, updatedAt DESC")
    LiveData<List<SplitExpenseEntity>> getActiveExpensesLive(long ledgerId);

    @Query("SELECT * FROM split_expenses WHERE ledgerId = :ledgerId AND isDeleted = 0 ORDER BY expenseDate DESC, updatedAt DESC")
    List<SplitExpenseEntity> getActiveExpensesSync(long ledgerId);

    @Query("SELECT * FROM split_expenses")
    List<SplitExpenseEntity> getAllExpensesGlobalSync();

    @Query("SELECT * FROM split_expenses WHERE expenseId = :expenseId LIMIT 1")
    SplitExpenseEntity getExpenseByIdSync(String expenseId);

    @Query("UPDATE split_expenses SET isDeleted = 1, updatedAt = :updatedAt WHERE expenseId = :expenseId")
    void softDeleteExpense(String expenseId, long updatedAt);

    @Query("DELETE FROM split_expenses WHERE ledgerId = :ledgerId")
    void deleteExpensesByLedger(long ledgerId);

    @Query("DELETE FROM split_expenses")
    void deleteAllExpenses();

    /**
     * 多账本管理页卡片摘要聚合：一次性统计每个 AA 账本的未删除账单笔数与总金额（分）
     */
    @Query("SELECT ledgerId AS ledgerId, " +
            "COUNT(*) AS expenseCount, " +
            "COALESCE(SUM(totalAmount), 0) AS totalAmountCents " +
            "FROM split_expenses " +
            "WHERE isDeleted = 0 " +
            "GROUP BY ledgerId")
    LiveData<List<AaLedgerSummary>> getAaLedgerSummariesLive();

    // ==================== 离线待上传队列 ====================

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertPendingOp(PendingOpEntity op);

    @Query("SELECT * FROM pending_ops WHERE ledgerId = :ledgerId ORDER BY createdAt ASC")
    List<PendingOpEntity> getPendingOpsSync(long ledgerId);

    @Query("SELECT DISTINCT entityId FROM pending_ops WHERE ledgerId = :ledgerId AND entityType = 'EXPENSE'")
    LiveData<List<String>> getPendingExpenseIdsLive(long ledgerId);

    @Query("DELETE FROM pending_ops WHERE opId = :opId")
    void deletePendingOp(String opId);

    @Query("DELETE FROM pending_ops WHERE ledgerId = :ledgerId")
    void deletePendingOpsByLedger(long ledgerId);

    @Query("DELETE FROM pending_ops")
    void deleteAllPendingOps();
}
