package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.utils.ExportUtils
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*

class FinFlowViewModel(
    application: Application,
    private val repository: FinanceRepository
) : AndroidViewModel(application) {

    private val context: Context get() = getApplication()

    // Screen States
    private val _currentScreen = MutableStateFlow("splash")
    val currentScreen: StateFlow<String> = _currentScreen.asStateFlow()

    fun navigateTo(screen: String) {
        _currentScreen.value = screen
    }

    // Selected Transaction for Detail Screen
    private val _selectedTransactionId = MutableStateFlow<Int?>(null)
    val selectedTransactionId: StateFlow<Int?> = _selectedTransactionId.asStateFlow()

    fun selectTransaction(id: Int) {
        _selectedTransactionId.value = id
        navigateTo("detail")
    }

    // Search and Filter State
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategoryFilter = MutableStateFlow<String?>(null)
    val selectedCategoryFilter: StateFlow<String?> = _selectedCategoryFilter.asStateFlow()

    private val _selectedTypeFilter = MutableStateFlow<String?>(null)
    val selectedTypeFilter: StateFlow<String?> = _selectedTypeFilter.asStateFlow()

    // List of active transactions, filtered dynamically
    val transactions: StateFlow<List<Transaction>> = combine(
        repository.allTransactions,
        _searchQuery,
        _selectedCategoryFilter,
        _selectedTypeFilter
    ) { rawList, query, catFilter, typeFilter ->
        var list = rawList
        if (query.isNotBlank()) {
            list = list.filter {
                it.title.contains(query, ignoreCase = true) ||
                it.category.contains(query, ignoreCase = true) ||
                (it.merchant ?: "").contains(query, ignoreCase = true) ||
                (it.notes).contains(query, ignoreCase = true)
            }
        }
        if (catFilter != null) {
            list = list.filter { it.category.equals(catFilter, ignoreCase = true) }
        }
        if (typeFilter != null) {
            list = list.filter { it.type.equals(typeFilter, ignoreCase = true) }
        }
        list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // All active budgets
    val budgets: StateFlow<List<Budget>> = repository.allBudgets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // All financial goals
    val goals: StateFlow<List<FinancialGoal>> = repository.allGoals
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Calculated metrics
    val totalBalance: StateFlow<Double> = repository.allTransactions.map { list ->
        val income = list.filter { it.type == "INCOME" }.sumOf { it.amount }
        val expense = list.filter { it.type == "EXPENSE" }.sumOf { it.amount }
        // For transfer we do not change main net balance (only moves cash between wallets)
        income - expense
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val accountBalances: StateFlow<Map<String, Double>> = repository.allTransactions.map { list ->
        val balances = mutableMapOf("Cash" to 450000.0, "Bank Account" to 8500000.0, "E-Wallet" to 1250000.0)
        
        // Calculate adjustments
        for (tx in list) {
            when (tx.type) {
                "INCOME" -> {
                    val current = balances[tx.account] ?: 0.0
                    balances[tx.account] = current + tx.amount
                }
                "EXPENSE" -> {
                    val current = balances[tx.account] ?: 0.0
                    balances[tx.account] = (current - tx.amount).coerceAtLeast(0.0)
                }
                "TRANSFER" -> {
                    val src = balances[tx.account] ?: 0.0
                    balances[tx.account] = (src - tx.amount).coerceAtLeast(0.0)
                    tx.destinationAccount?.let { dest ->
                        val destAmt = balances[dest] ?: 0.0
                        balances[dest] = destAmt + tx.amount
                    }
                }
            }
        }
        balances
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val totalIncome: StateFlow<Double> = repository.allTransactions.map { list ->
        list.filter { it.type == "INCOME" }.sumOf { it.amount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val totalExpense: StateFlow<Double> = repository.allTransactions.map { list ->
        list.filter { it.type == "EXPENSE" }.sumOf { it.amount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    // Undo delete support
    private var lastDeletedTransaction: Transaction? = null

    fun setFilters(query: String, category: String?, type: String?) {
        _searchQuery.value = query
        _selectedCategoryFilter.value = category
        _selectedTypeFilter.value = type
    }

    // Actions
    fun insertTransaction(
        title: String,
        amount: Double,
        type: String,
        category: String,
        account: String,
        destAccount: String? = null,
        date: Long = System.currentTimeMillis(),
        notes: String = "",
        merchant: String? = null,
        tax: Double? = null,
        discount: Double? = null,
        receiptImagePath: String? = null,
        ocrConfidence: Float? = null
    ) {
        viewModelScope.launch {
            val tx = Transaction(
                title = title,
                amount = amount,
                type = type,
                category = category,
                account = account,
                destinationAccount = destAccount,
                date = date,
                notes = notes,
                merchant = merchant,
                tax = tax,
                discount = discount,
                receiptImagePath = receiptImagePath,
                ocrConfidence = ocrConfidence
            )
            repository.insertTransaction(tx)
            checkBudgetAlerts(category)
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            lastDeletedTransaction = transaction
            repository.deleteTransaction(transaction)
        }
    }

    fun undoDelete() {
        lastDeletedTransaction?.let { tx ->
            viewModelScope.launch {
                repository.insertTransaction(tx)
                lastDeletedTransaction = null
            }
        }
    }

    fun addBudget(category: String, limit: Double) {
        viewModelScope.launch {
            val existing = budgets.value.find { it.category == category }
            val spent = existing?.spentAmount ?: 0.0
            repository.insertBudget(Budget(category = category, limitAmount = limit, spentAmount = spent))
        }
    }

    fun addGoal(title: String, target: Double, current: Double = 0.0, deadline: Long) {
        viewModelScope.launch {
            repository.insertGoal(FinancialGoal(title = title, targetAmount = target, currentAmount = current, deadline = deadline))
        }
    }

    fun deleteGoal(goal: FinancialGoal) {
        viewModelScope.launch {
            repository.deleteGoal(goal)
        }
    }

    // Budgets Limit Indicators & alert notifications
    private val _budgetAlert = MutableStateFlow<String?>(null)
    val budgetAlert: StateFlow<String?> = _budgetAlert.asStateFlow()

    fun dismissBudgetAlert() {
        _budgetAlert.value = null
    }

    private fun checkBudgetAlerts(category: String) {
        val budget = budgets.value.find { it.category == category }
        if (budget != null) {
            val percentage = (budget.spentAmount / budget.limitAmount) * 100
            if (percentage >= 100) {
                _budgetAlert.value = "⚠️ Anggaran '$category' Anda telah terlampaui! (Habis: ${percentage.toInt()}%)"
            } else if (percentage >= 80) {
                _budgetAlert.value = "⚠️ Anggaran '$category' Anda menyentuh batas kritis! (Sisa 20%)"
            }
        }
    }

    // Receipt Scan Flow States
    private val _scanLoading = MutableStateFlow(false)
    val scanLoading: StateFlow<Boolean> = _scanLoading.asStateFlow()

    private val _scannedResult = MutableStateFlow<LocalOcrResult?>(null)
    val scannedResult: StateFlow<LocalOcrResult?> = _scannedResult.asStateFlow()

    private val _aiResult = MutableStateFlow<GeminiReceiptResult?>(null)
    val aiResult: StateFlow<GeminiReceiptResult?> = _aiResult.asStateFlow()

    fun clearScannedResults() {
        _scannedResult.value = null
        _aiResult.value = null
    }

    fun processReceiptOffline(bitmap: Bitmap, imageUri: Uri? = null) {
        _scanLoading.value = true
        viewModelScope.launch {
            val ocr = LocalOcrExtractor.extractFromBitmap(bitmap)
            if (ocr != null) {
                // save bitmap locally
                val path = saveBitmapToInternal(bitmap)
                _scannedResult.value = ocr.copy(
                    rawText = path ?: "" // store path in rawText for convenience if needed
                )
            } else {
                _scannedResult.value = null
            }
            _scanLoading.value = false
        }
    }

    fun enhanceWithAI(recognizedText: String, bitmap: Bitmap? = null) {
        _scanLoading.value = true
        _aiResult.value = null
        viewModelScope.launch {
            val aiParsed = GeminiOcrService.analyzeReceiptWithAI(recognizedText, bitmap)
            _aiResult.value = aiParsed
            _scanLoading.value = false
        }
    }

    private fun saveBitmapToInternal(bitmap: Bitmap): String? {
        return try {
            val filename = "receipt_${System.currentTimeMillis()}.jpg"
            val file = File(context.filesDir, filename)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    // Local DB Export Sharing
    fun exportCSV(ctx: Context): Uri? {
        return ExportUtils.exportTransactionsToCSV(ctx, transactions.value)
    }

    fun exportPDF(ctx: Context): Uri? {
        return ExportUtils.exportTransactionsToPDF(ctx, transactions.value)
    }

    // JSON Local backup / restoration
    fun exportBackupJson(): String {
        return try {
            val root = JSONObject()
            
            // Transactions conversion
            val txArray = JSONArray()
            for (tx in transactions.value) {
                val tObj = JSONObject().apply {
                    put("id", tx.id)
                    put("title", tx.title)
                    put("amount", tx.amount)
                    put("type", tx.type)
                    put("category", tx.category)
                    put("account", tx.account)
                    put("destAccount", tx.destinationAccount ?: "")
                    put("date", tx.date)
                    put("notes", tx.notes)
                    put("merchant", tx.merchant ?: "")
                    put("tax", tx.tax ?: 0.0)
                    put("discount", tx.discount ?: 0.0)
                    put("receiptImagePath", tx.receiptImagePath ?: "")
                    put("ocrConfidence", tx.ocrConfidence ?: 1.0)
                }
                txArray.put(tObj)
            }
            root.put("transactions", txArray)

            // Budgets conversion
            val bgArray = JSONArray()
            for (bg in budgets.value) {
                val bgObj = JSONObject().apply {
                    put("category", bg.category)
                    put("limitAmount", bg.limitAmount)
                    put("spentAmount", bg.spentAmount)
                }
                bgArray.put(bgObj)
            }
            root.put("budgets", bgArray)

            // Goals conversion
            val gArray = JSONArray()
            for (g in goals.value) {
                val gObj = JSONObject().apply {
                    put("title", g.title)
                    put("targetAmount", g.targetAmount)
                    put("currentAmount", g.currentAmount)
                    put("deadline", g.deadline)
                }
                gArray.put(gObj)
            }
            root.put("goals", gArray)

            root.toString(4)
        } catch (e: Exception) {
            e.printStackTrace()
            "Error rendering JSON backup: ${e.message}"
        }
    }

    fun restoreBackupJson(jsonString: String): Boolean {
        return try {
            val root = JSONObject(jsonString)
            viewModelScope.launch {
                // Perform clean slate
                // Overwrite tables
                val txArray = root.optJSONArray("transactions")
                if (txArray != null) {
                    for (i in 0 until txArray.length()) {
                        val obj = txArray.getJSONObject(i)
                        val tx = Transaction(
                            id = obj.optInt("id", 0),
                            title = obj.getString("title"),
                            amount = obj.getDouble("amount"),
                            type = obj.getString("type"),
                            category = obj.getString("category"),
                            account = obj.getString("account"),
                            destinationAccount = obj.optString("destAccount").ifEmpty { null },
                            date = obj.getLong("date"),
                            notes = obj.optString("notes"),
                            merchant = obj.optString("merchant").ifEmpty { null },
                            tax = obj.optDouble("tax").let { if (it.isNaN()) null else it },
                            discount = obj.optDouble("discount").let { if (it.isNaN()) null else it },
                            receiptImagePath = obj.optString("receiptImagePath").ifEmpty { null }
                        )
                        repository.insertTransaction(tx)
                    }
                }

                val bgArray = root.optJSONArray("budgets")
                if (bgArray != null) {
                    for (i in 0 until bgArray.length()) {
                        val obj = bgArray.getJSONObject(i)
                        repository.insertBudget(
                            Budget(
                                category = obj.getString("category"),
                                limitAmount = obj.getDouble("limitAmount"),
                                spentAmount = obj.getDouble("spentAmount")
                            )
                        )
                    }
                }

                val gArray = root.optJSONArray("goals")
                if (gArray != null) {
                    for (i in 0 until gArray.length()) {
                        val obj = gArray.getJSONObject(i)
                        repository.insertGoal(
                            FinancialGoal(
                                title = obj.getString("title"),
                                targetAmount = obj.getDouble("targetAmount"),
                                currentAmount = obj.getDouble("currentAmount"),
                                deadline = obj.getLong("deadline")
                            )
                        )
                    }
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun exportToSaf(context: Context, treeUri: android.net.Uri, isCsv: Boolean): Boolean {
        val txs = transactions.value
        val resultUri = com.example.utils.ExportUtils.exportToSaf(context, treeUri, txs, isCsv)
        return resultUri != null
    }

    // Reset All State
    fun resetAllData() {
        viewModelScope.launch {
            repository.clearAllData()
            // Delete image cache locally
            val filesDir = context.filesDir
            filesDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("receipt_")) file.delete()
            }
            // Delete export cache
            val cacheDir = context.cacheDir
            cacheDir.listFiles()?.forEach { file ->
                if (file.name.contains("Export_") || file.name.contains("Report_")) file.delete()
            }
        }
    }

    init {
        viewModelScope.launch {
            repository.checkAndPrepopulate()
        }
    }
}

class FinFlowViewModelFactory(
    private val application: Application,
    private val repository: FinanceRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FinFlowViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return FinFlowViewModel(application, repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
