package com.example.budgetapp.database;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface CategoryAnchorDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(CategoryAnchor anchor);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<CategoryAnchor> anchors);

    @Query("SELECT * FROM category_anchors WHERE type = :type")
    List<CategoryAnchor> loadByType(int type);

    @Query("SELECT * FROM category_anchors WHERE type = :type AND category = :category AND subCategory = :sub LIMIT 1")
    CategoryAnchor find(int type, String category, String sub);

    @Query("SELECT COUNT(*) FROM category_anchors")
    int count();

    @Query("SELECT COUNT(*) FROM category_anchors WHERE modelVersion != :version")
    int countStale(String version);

    @Query("DELETE FROM category_anchors WHERE type = :type AND category = :category")
    void deleteByCategory(int type, String category);

    @Query("DELETE FROM category_anchors WHERE modelVersion != :version")
    int deleteStale(String version);

    @Query("DELETE FROM category_anchors")
    void deleteAll();
}
