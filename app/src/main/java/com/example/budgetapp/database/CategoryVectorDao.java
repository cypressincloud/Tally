package com.example.budgetapp.database;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface CategoryVectorDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insert(CategoryVector v);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertAll(List<CategoryVector> list);

    @Update
    void update(CategoryVector v);

    @Query("SELECT * FROM category_vectors WHERE textHash = :hash AND type = :type " +
            "AND category = :category AND subCategory = :sub LIMIT 1")
    CategoryVector find(String hash, int type, String category, String sub);

    @Query("SELECT * FROM category_vectors WHERE transactionId = :txId LIMIT 1")
    CategoryVector findByTransactionId(int txId);

    @Query("SELECT * FROM category_vectors WHERE transactionId = :txId")
    List<CategoryVector> findAllByTransactionId(int txId);

    @Query("SELECT * FROM category_vectors WHERE type = :type")
    List<CategoryVector> loadByType(int type);

    @Query("SELECT * FROM category_vectors WHERE type = :type AND category = :category AND subCategory = :sub")
    List<CategoryVector> loadByPair(int type, String category, String sub);

    @Query("SELECT COUNT(*) FROM category_vectors")
    int count();

    @Query("SELECT COUNT(*) FROM category_vectors WHERE type = :type")
    int countByType(int type);

    @Query("SELECT COUNT(DISTINCT category || '|' || subCategory) FROM category_vectors")
    int countDistinctPairs();

    @Query("SELECT COUNT(DISTINCT category) FROM category_vectors")
    int countDistinctCategories();

    @Query("SELECT COUNT(*) FROM category_vectors WHERE modelVersion != :version")
    int countStale(String version);

    @Query("UPDATE category_vectors SET hitCount = hitCount + 1, lastHitAt = :time WHERE id = :id")
    void markHit(int id, long time);

    @Query("UPDATE category_vectors SET category = :category, subCategory = :sub, weight = :weight, " +
            "source = :source, vector = :vector, lastHitAt = :time WHERE id = :id")
    void relabel(int id, String category, String sub, double weight, int source, byte[] vector, long time);

    @Query("UPDATE category_vectors SET subCategory = :sub, weight = :weight, source = :source, " +
            "lastHitAt = :time WHERE id = :id")
    void relabelSubOnly(int id, String sub, double weight, int source, long time);

    @Query("UPDATE category_vectors SET hitCount = CASE WHEN hitCount < :minHits THEN :minHits ELSE hitCount + 1 END, " +
            "weight = :weight, source = :source, lastHitAt = :time WHERE id = :id")
    void boostStrongCorrection(int id, double weight, int source, int minHits, long time);

    @Query("DELETE FROM category_vectors WHERE textHash = :hash AND type = :type " +
            "AND NOT (category = :keepCategory AND subCategory = :keepSub)")
    void deleteConflictingByHash(String hash, int type, String keepCategory, String keepSub);

    @Query("DELETE FROM category_vectors WHERE id = :id")
    void deleteById(int id);

    @Query("DELETE FROM category_vectors WHERE transactionId = :txId")
    void deleteByTransactionId(int txId);

    @Query("DELETE FROM category_vectors WHERE modelVersion != :version")
    int deleteStale(String version);

    @Query("DELETE FROM category_vectors")
    void deleteAll();

    @Query("SELECT COALESCE(SUM(LENGTH(vector)), 0) FROM category_vectors")
    long totalVectorBytes();

    /** LRU 淘汰：优先删除最久未命中且权重最低的样本 */
    @Query("SELECT id FROM category_vectors ORDER BY lastHitAt ASC, weight ASC LIMIT :limit")
    List<Integer> findEvictable(int limit);

    @Query("DELETE FROM category_vectors WHERE id IN (:ids)")
    void deleteByIds(List<Integer> ids);
}
