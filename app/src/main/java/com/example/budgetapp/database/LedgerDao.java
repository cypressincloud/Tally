package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface LedgerDao {

    class LedgerSummary {
        public long ledgerId;
        public int transactionCount;
        public double totalExpense;
        public double totalIncome;
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(LedgerEntity ledger);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<LedgerEntity> ledgers);

    @Update
    void update(LedgerEntity ledger);

    @Delete
    void delete(LedgerEntity ledger);

    @Query("SELECT * FROM ledgers ORDER BY isDefault DESC, sortOrder ASC, id ASC")
    LiveData<List<LedgerEntity>> getAllLedgersLive();

    @Query("SELECT * FROM ledgers ORDER BY isDefault DESC, sortOrder ASC, id ASC")
    List<LedgerEntity> getAllLedgersSync();

    @Query("SELECT * FROM ledgers WHERE id = :id LIMIT 1")
    LedgerEntity getLedgerByIdSync(long id);

    @Query("SELECT * FROM ledgers WHERE id = :id LIMIT 1")
    LiveData<LedgerEntity> getLedgerByIdLive(long id);

    @Query("UPDATE ledgers SET isArchived = :archived WHERE id = :ledgerId")
    void updateArchived(long ledgerId, boolean archived);

    @Query("UPDATE ledgers SET myMemberId = :memberId WHERE id = :ledgerId")
    void updateMyMemberId(long ledgerId, String memberId);

    @Query("UPDATE ledgers SET roomId = :roomId, roomToken = :roomToken, roomSecret = :roomSecret, lastSyncSeq = :lastSyncSeq WHERE id = :ledgerId")
    void updateSyncRoomInfo(long ledgerId, String roomId, String roomToken, String roomSecret, long lastSyncSeq);

    @Query("UPDATE ledgers SET lastSyncSeq = :lastSyncSeq WHERE id = :ledgerId")
    void updateLastSyncSeq(long ledgerId, long lastSyncSeq);

    @Query("SELECT * FROM ledgers WHERE roomId = :roomId LIMIT 1")
    LedgerEntity getLedgerByRoomIdSync(String roomId);

    @Query("SELECT * FROM ledgers WHERE isDefault = 1 LIMIT 1")
    LedgerEntity getDefaultLedgerSync();

    @Query("SELECT * FROM ledgers WHERE isDefault = 1 LIMIT 1")
    LiveData<LedgerEntity> getDefaultLedgerLive();

    @Query("SELECT COUNT(*) FROM ledgers WHERE type = 'NORMAL'")
    int countNormalLedgersSync();

    @Query("SELECT COUNT(*) FROM ledgers")
    int countAllLedgersSync();

    @Query("UPDATE ledgers SET isDefault = 0")
    void clearDefaultFlag();

    @Query("UPDATE ledgers SET isDefault = 1 WHERE id = :ledgerId AND type = 'NORMAL'")
    void setDefaultById(long ledgerId);

    @Query("DELETE FROM ledgers WHERE id = :ledgerId")
    void deleteById(long ledgerId);

    @Query("DELETE FROM ledgers")
    void deleteAll();

    /**
     * 卡片摘要聚合查询：按 ledgerId 一次性汇总笔数、累计支出、累计收入
     */
    @Query("SELECT ledgerId AS ledgerId, " +
            "COUNT(*) AS transactionCount, " +
            "COALESCE(SUM(CASE WHEN type = 0 AND category != '资产互转' THEN amount ELSE 0 END), 0) AS totalExpense, " +
            "COALESCE(SUM(CASE WHEN type = 1 AND category != '资产互转' THEN amount ELSE 0 END), 0) AS totalIncome " +
            "FROM transactions " +
            "WHERE isSettled = 1 " +
            "GROUP BY ledgerId")
    LiveData<List<LedgerSummary>> getLedgerSummariesLive();

    @Query("SELECT COUNT(*) FROM transactions WHERE ledgerId = :ledgerId")
    int countTransactionsByLedgerSync(long ledgerId);

    @Query("UPDATE transactions SET ledgerId = :targetLedgerId WHERE ledgerId = :sourceLedgerId")
    void migrateTransactions(long sourceLedgerId, long targetLedgerId);

    @Query("DELETE FROM transactions WHERE ledgerId = :ledgerId")
    void deleteTransactionsByLedger(long ledgerId);
}
