package com.example.budgetapp.database;

/**
 * 轻量级 SQL 聚合 DTO：用于关于页等仅需总条数与最早日期的场景，避免拉取全表账单。
 */
public class TransactionStatsSummary {
    public int count;
    public Long earliestDate;
}
