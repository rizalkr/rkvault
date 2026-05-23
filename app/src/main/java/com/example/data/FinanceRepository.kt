package com.example.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FinanceRepository(private val db: AppDatabase) {

    val allTransactions: Flow<List<Transaction>> = db.transactionDao.getAllTransactions()
    val allBudgets: Flow<List<Budget>> = db.budgetDao.getAllBudgets()
    val allGoals: Flow<List<FinancialGoal>> = db.goalDao.getAllGoals()

    fun getTransactionsInRange(startDate: Long, endDate: Long): Flow<List<Transaction>> {
        return db.transactionDao.getTransactionsInRange(startDate, endDate)
    }

    fun searchTransactions(query: String): Flow<List<Transaction>> {
        return db.transactionDao.searchTransactions(query)
    }

    suspend fun getTransactionById(id: Int): Transaction? = withContext(Dispatchers.IO) {
        db.transactionDao.getTransactionById(id)
    }

    suspend fun insertTransaction(transaction: Transaction): Long = withContext(Dispatchers.IO) {
        val id = db.transactionDao.insertTransaction(transaction)
        // Also update spent limits dynamically when inserting expense
        if (transaction.type == "EXPENSE") {
            updateBudgetSpent(transaction.category, transaction.amount)
        }
        id
    }

    suspend fun deleteTransaction(transaction: Transaction) = withContext(Dispatchers.IO) {
        db.transactionDao.deleteTransaction(transaction)
        if (transaction.type == "EXPENSE") {
            updateBudgetSpent(transaction.category, -transaction.amount) // subtract spending
        }
    }

    suspend fun updateTransaction(transaction: Transaction, oldTransaction: Transaction) = withContext(Dispatchers.IO) {
        db.transactionDao.updateTransaction(transaction)
        if (oldTransaction.type == "EXPENSE") {
            updateBudgetSpent(oldTransaction.category, -oldTransaction.amount)
        }
        if (transaction.type == "EXPENSE") {
            updateBudgetSpent(transaction.category, transaction.amount)
        }
    }

    suspend fun insertBudget(budget: Budget) = withContext(Dispatchers.IO) {
        db.budgetDao.insertBudget(budget)
    }

    suspend fun deleteBudget(budget: Budget) = withContext(Dispatchers.IO) {
        db.budgetDao.deleteBudget(budget)
    }

    private suspend fun updateBudgetSpent(category: String, delta: Double) {
        val currentBudgets = db.budgetDao.getAllBudgets().first()
        val budget = currentBudgets.find { it.category == category }
        if (budget != null) {
            val updatedBudget = budget.copy(spentAmount = (budget.spentAmount + delta).coerceAtLeast(0.0))
            db.budgetDao.insertBudget(updatedBudget)
        } else {
            // Auto create standard budget if spent but no budget limit set yet
            db.budgetDao.insertBudget(Budget(category = category, limitAmount = 2500000.0, spentAmount = delta.coerceAtLeast(0.0)))
        }
    }

    suspend fun insertGoal(goal: FinancialGoal) = withContext(Dispatchers.IO) {
        db.goalDao.insertGoal(goal)
    }

    suspend fun deleteGoal(goal: FinancialGoal) = withContext(Dispatchers.IO) {
        db.goalDao.deleteGoal(goal)
    }

    suspend fun updateGoal(goal: FinancialGoal) = withContext(Dispatchers.IO) {
        db.goalDao.updateGoal(goal)
    }

    suspend fun checkAndPrepopulate() = withContext(Dispatchers.IO) {
        // Dummy data prepopulation logic removed. We start with a truly empty state.
    }

    suspend fun clearAllData() = withContext(Dispatchers.IO) {
        db.clearAllTables()
    }
}
