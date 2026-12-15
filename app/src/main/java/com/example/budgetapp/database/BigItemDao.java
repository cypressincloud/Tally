package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface BigItemDao {

    @Insert
    void insert(BigItem item);

    @Insert
    long insertAndReturnId(BigItem item);

    @Insert
    void insertAll(List<BigItem> items);

    @Update
    void update(BigItem item);

    @Delete
    void delete(BigItem item);

    @Query("DELETE FROM big_items")
    void deleteAll();

    @Query("SELECT * FROM big_items ORDER BY status ASC, purchaseDate DESC, id DESC")
    LiveData<List<BigItem>> getAllBigItemsLive();

    @Query("SELECT * FROM big_items ORDER BY status ASC, purchaseDate DESC, id DESC")
    List<BigItem> getAllBigItemsSync();

    @Query("SELECT * FROM big_items WHERE id = :id LIMIT 1")
    BigItem getByIdSync(int id);

    @Query("SELECT * FROM big_items WHERE linkedTransactionId = :txId LIMIT 1")
    BigItem getByLinkedTransactionIdSync(int txId);
}
