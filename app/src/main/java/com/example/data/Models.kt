package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val amount: Double,
    val type: String, // "INCOME", "EXPENSE", "TRANSFER"
    val category: String, // "Food", "Shopping", "Transport", "Salary", "Bills", "Investment", "Entertainment", "Health", "Others"
    val account: String, // "Cash", "Bank Account", "E-Wallet"
    val destinationAccount: String? = null, // Used if type is "TRANSFER"
    val date: Long, // timestamp
    val notes: String = "",
    val merchant: String? = null,
    val tax: Double? = null,
    val discount: Double? = null,
    val receiptImagePath: String? = null,
    val ocrConfidence: Float? = null
)

@Entity(tableName = "budgets")
data class Budget(
    @PrimaryKey val category: String,
    val limitAmount: Double,
    val spentAmount: Double = 0.0
)

@Entity(tableName = "financial_goals")
data class FinancialGoal(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val targetAmount: Double,
    val currentAmount: Double = 0.0,
    val deadline: Long
)
