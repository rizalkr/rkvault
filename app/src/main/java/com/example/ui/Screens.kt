package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.Budget
import com.example.data.FinancialGoal
import com.example.data.LocalOcrResult
import com.example.data.Transaction
import com.example.ui.theme.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// --- Formatting Helpers ---
fun formatIDR(amount: Double): String {
    val format = NumberFormat.getCurrencyInstance(Locale("in", "ID"))
    return format.format(amount).replace("Rp", "Rp ").replace(",00", "")
}

fun getCategoryIcon(category: String): ImageVector {
    return when (category.lowercase()) {
        "food" -> Icons.Default.Restaurant
        "shopping" -> Icons.Default.ShoppingBag
        "transport" -> Icons.Default.DirectionsCar
        "salary" -> Icons.Default.AccountBalanceWallet
        "bills" -> Icons.Default.ReceiptLong
        "investment" -> Icons.Default.TrendingUp
        "entertainment" -> Icons.Default.LocalPlay
        "health" -> Icons.Default.LocalHospital
        else -> Icons.Default.Category
    }
}

fun getCategoryColor(category: String): Color {
    return when (category.lowercase()) {
        "food" -> Color(0xFFFBBF24) // Amber
        "shopping" -> Color(0xFFF472B6) // Pink
        "transport" -> Color(0xFF60A5FA) // Blue
        "salary" -> EmeraldGreen // Green
        "bills" -> Color(0xFFFB7185) // Rose
        "investment" -> ElectricIndigo
        "entertainment" -> Color(0xFFA78BFA) // Purple
        "health" -> Color(0xFF34D399) // Mint
        else -> Color(0xFF9CA3AF)
    }
}

// --- Main Root Navigation Orchestration ---
@Composable
fun MainNavigationContainer(viewModel: FinFlowViewModel) {
    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val budgetAlert by viewModel.budgetAlert.collectAsStateWithLifecycle()

    // Alert Dialogs for exceeding budgets
    budgetAlert?.let { alertMsg ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissBudgetAlert() },
            title = { Text("Atur Anggaran", fontWeight = FontWeight.Bold, color = CrimsonRose) },
            text = { Text(alertMsg, color = MaterialTheme.colorScheme.onBackground) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissBudgetAlert() }) {
                    Text("Paham", color = LightIndigo)
                }
            },
            containerColor = DarkSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    Scaffold(
        bottomBar = {
            if (currentScreen != "splash" && currentScreen != "scanner" && currentScreen != "add_transaction") {
                FinFlowBottomNavigation(
                    currentScreen = currentScreen,
                    onNavigate = { viewModel.navigateTo(it) }
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = currentScreen,
                transitionSpec = {
                    if (targetState == "dashboard" && initialState == "splash") {
                        fadeIn(tween(800)) togetherWith fadeOut(tween(800))
                    } else {
                        fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(220))
                    }
                },
                label = "ScreenTransition"
            ) { targetScreen ->
                when (targetScreen) {
                    "splash" -> SplashScreen(viewModel)
                    "dashboard" -> DashboardScreen(viewModel)
                    "transactions" -> TransactionListScreen(viewModel)
                    "add_transaction" -> AddTransactionScreen(viewModel)
                    "detail" -> TransactionDetailScreen(viewModel)
                    "analytics" -> AnalyticsScreen(viewModel)
                    "scanner" -> ReceiptScannerScreen(viewModel)
                    "budget" -> BudgetPlannerScreen(viewModel)
                    "settings" -> SettingsScreen(viewModel)
                    else -> DashboardScreen(viewModel)
                }
            }
        }
    }
}

// --- Composable: Custom Bottom Navigation Bar ---
@Composable
fun FinFlowBottomNavigation(
    currentScreen: String,
    onNavigate: (String) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        modifier = Modifier.clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
    ) {
        val items = listOf(
            NavigationItem("dashboard", "Dashboard", Icons.Default.Dashboard),
            NavigationItem("transactions", "Transaksi", Icons.Default.CompareArrows),
            NavigationItem("analytics", "Analisis", Icons.Default.Analytics),
            NavigationItem("budget", "Budget", Icons.Default.PieChart),
            NavigationItem("settings", "Setelan", Icons.Default.Settings)
        )

        items.forEach { item ->
            val selected = currentScreen == item.id
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(item.id) },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(item.label, fontSize = 10.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = EmeraldGreen,
                    unselectedIconColor = TextGray,
                    selectedTextColor = EmeraldGreen,
                    unselectedTextColor = TextGray,
                    indicatorColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    }
}

data class NavigationItem(val id: String, val label: String, val icon: ImageVector)

// --- Composable: Dashboard Screen ---
@Composable
fun DashboardScreen(viewModel: FinFlowViewModel) {
    val totalBalance by viewModel.totalBalance.collectAsStateWithLifecycle()
    val totalIncome by viewModel.totalIncome.collectAsStateWithLifecycle()
    val totalExpense by viewModel.totalExpense.collectAsStateWithLifecycle()
    val accountBalances by viewModel.accountBalances.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val budgets by viewModel.budgets.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Welcome Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Halo, Fin-Planner!",
                        fontSize = 14.sp,
                        color = TextGray
                    )
                    Text(
                        text = "Kelola Rupiah Anda",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                
                // Fast Scan Button (FAB replacement at top header)
                IconButton(
                    onClick = { 
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        viewModel.navigateTo("scanner") 
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .background(
                            Brush.linearGradient(listOf(ElectricIndigo, LightIndigo)),
                            CircleShape
                        )
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Scan Receipt", tint = Color.White)
                }
            }
        }

        // premium Credit/Debit Gradient Balance Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF1E1E2F),
                                Color(0xFF11111F),
                                Color(0xFF090A15)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(1000f, 1000f)
                        )
                    )
                    .border(1.dp, Color(0xFF2C2C3F), RoundedCornerShape(24.dp))
                    .padding(24.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Total Saldo RK Vault", color = TextGray, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = formatIDR(totalBalance),
                                color = Color.White,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Icon(
                            Icons.Default.Waves,
                            contentDescription = "Contactless icon",
                            tint = LightIndigo.copy(alpha = 0.5f),
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    // Inflow & Outflow pills side-by-side
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Masuk", tint = EmeraldGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Column {
                                Text("Pemasukan", color = TextGray, fontSize = 9.sp)
                                Text(formatIDR(totalIncome), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        
                        Divider(modifier = Modifier.height(24.dp).width(1.dp), color = Color(0xFF2C2C3F))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Keluar", tint = CrimsonRose, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Column {
                                Text("Pengeluaran", color = TextGray, fontSize = 9.sp)
                                Text(formatIDR(totalExpense), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Wallets/Accounts Credit Card horizontal list
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Dompet & Akun",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    WalletCard(name = "Cash", amount = accountBalances["Cash"] ?: 0.0, icon = Icons.Default.Money, colorPair = listOf(Color(0xFF10B981), Color(0xFF047857)))
                    WalletCard(name = "Bank Account", amount = accountBalances["Bank Account"] ?: 0.0, icon = Icons.Default.AccountBalance, colorPair = listOf(Color(0xFF4F46E5), Color(0xFF3730A3)))
                    WalletCard(name = "E-Wallet", amount = accountBalances["E-Wallet"] ?: 0.0, icon = Icons.Default.QrCodeScanner, colorPair = listOf(Color(0xFFF59E0B), Color(0xFFB45309)))
                }
            }
        }

        // Dynamic category spending alert warning cards
        item {
            budgets.find { it.spentAmount >= it.limitAmount }?.let { overspentBudget ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CrimsonRose.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CrimsonRose.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = "Peringatan", tint = CrimsonRose)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Peringatan Anggaran!", fontWeight = FontWeight.Bold, color = CrimsonRose, fontSize = 13.sp)
                            Text("Anggaran '${overspentBudget.category}' Anda telah overspend!", color = MaterialTheme.colorScheme.onBackground, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Recent Transactions Section Header with VIEW ALL link
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Transaksi Terakhir",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(onClick = { viewModel.navigateTo("transactions") }) {
                    Text("Lihat Semua", color = LightIndigo, fontSize = 13.sp)
                }
            }
        }

        // Recent limit 4 transactions list
        if (transactions.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Belum ada transaksi. Klik Tambahkan transaksi baru.", color = TextGray, fontSize = 12.sp)
                }
            }
        } else {
            items(transactions.take(4)) { tx ->
                TransactionRow(transaction = tx, onClick = {
                    viewModel.selectTransaction(tx.id)
                })
            }
        }

        // Fast Quick Add Button
        item {
            Button(
                onClick = { viewModel.navigateTo("add_transaction") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("add_transaction_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Transaction")
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tambah Transaksi Manual", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

// --- Companion Composed Widget: Wallet Credit Card ---
@Composable
fun WalletCard(
    name: String,
    amount: Double,
    icon: ImageVector,
    colorPair: List<Color>
) {
    Card(
        modifier = Modifier
            .width(160.dp)
            .height(100.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { /* Tap interaction possibility */ },
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(colorPair))
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                }
                Text(
                    text = formatIDR(amount),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// --- Companion Composed Widget: Transaction Row ---
@Composable
fun TransactionRow(
    transaction: Transaction,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Rounded category circle
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(getCategoryColor(transaction.category).copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = getCategoryIcon(transaction.category),
                contentDescription = transaction.category,
                tint = getCategoryColor(transaction.category),
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Title and notes or wallet name
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = transaction.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${transaction.account} • ${SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(transaction.date))}",
                fontSize = 11.sp,
                color = TextGray
            )
        }

        // Amount, color depending on Income vs Expense
        val amountPrefix = if (transaction.type == "INCOME") "+" else "-"
        val amountColor = if (transaction.type == "INCOME") EmeraldGreen else CrimsonRose
        
        Text(
            text = "$amountPrefix ${formatIDR(transaction.amount)}",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = amountColor
        )
    }
}

// --- Composable: Transaction List Screen (Historical Lookup & Search) ---
@Composable
fun TransactionListScreen(viewModel: FinFlowViewModel) {
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategoryFilter.collectAsStateWithLifecycle()
    val selectedType by viewModel.selectedTypeFilter.collectAsStateWithLifecycle()

    val categories = listOf("Food", "Shopping", "Transport", "Salary", "Bills", "Investment", "Entertainment", "Health", "Others")
    val types = listOf("EXPENSE" to "Pengeluaran", "INCOME" to "Pemasukan")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // App Header
        Text(
            text = "Daftar Transaksi",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Custom Search Text Field with search icon and close icon
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.setFilters(it, selectedCategory, selectedType) },
            placeholder = { Text("Cari merchant, kategori, catatan...", color = TextGray) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = TextGray) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setFilters("", selectedCategory, selectedType) }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextGray)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("search_field"),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricIndigo,
                unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            singleLine = true
        )

        // Filter Type chips row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            types.forEach { (typeVal, label) ->
                val isSelected = selectedType == typeVal
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        val next = if (isSelected) null else typeVal
                        viewModel.setFilters(searchQuery, selectedCategory, next)
                    },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricIndigo.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricIndigo
                    )
                )
            }
        }

        // Horizontal Category filtering scroll
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { cat ->
                val isSelected = selectedCategory == cat
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        val next = if (isSelected) null else cat
                        viewModel.setFilters(searchQuery, next, selectedType)
                    },
                    label = { Text(cat) },
                    leadingIcon = {
                        Icon(
                            getCategoryIcon(cat),
                            contentDescription = cat,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = getCategoryColor(cat).copy(alpha = 0.2f),
                        selectedLabelColor = getCategoryColor(cat)
                    )
                )
            }
        }

        // Transaction lazy items
        if (transactions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.FindInPage, contentDescription = "Kosong", tint = TextGray, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Transaksi tidak ditemukan", color = TextGray, fontSize = 14.sp)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(transactions) { tx ->
                    TransactionRow(transaction = tx, onClick = {
                        viewModel.selectTransaction(tx.id)
                    })
                }
            }
        }
    }
}

// --- Composable: Add Manual Transaction Screen ---
@Composable
fun AddTransactionScreen(viewModel: FinFlowViewModel) {
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("EXPENSE") } // "EXPENSE", "INCOME", "TRANSFER"
    var category by remember { mutableStateOf("Food") }
    var account by remember { mutableStateOf("Bank Account") }
    var destAccount by remember { mutableStateOf("E-Wallet") }
    var notes by remember { mutableStateOf("") }
    
    val categories = listOf("Food", "Shopping", "Transport", "Salary", "Bills", "Investment", "Entertainment", "Health", "Others")
    val accounts = listOf("Bank Account", "Cash", "E-Wallet")

    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.navigateTo("dashboard") }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
            }
            Text(
                text = "Tambah Transaksi Baru",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Ledger segment tabs: INCOME vs EXPENSE vs TRANSFER
        TabRow(
            selectedTabIndex = if (type == "EXPENSE") 0 else if (type == "INCOME") 1 else 2,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.clip(RoundedCornerShape(12.dp))
        ) {
            Tab(selected = type == "EXPENSE", onClick = { type = "EXPENSE" }) {
                PaddingText(text = "Pengeluaran", active = type == "EXPENSE")
            }
            Tab(selected = type == "INCOME", onClick = { type = "INCOME" }) {
                PaddingText(text = "Pemasukan", active = type == "INCOME")
            }
            Tab(selected = type == "TRANSFER", onClick = { type = "TRANSFER" }) {
                PaddingText(text = "Transfer", active = type == "TRANSFER")
            }
        }

        // Title Input
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Deskripsi / Judul", color = TextGray) },
            modifier = Modifier.fillMaxWidth().testTag("tx_title_input"),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ElectricIndigo)
        )

        // Amount Input
        OutlinedTextField(
            value = amountText,
            onValueChange = { amountText = it },
            label = { Text("Jumlah (Rupiah)", color = TextGray) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("tx_amount_input"),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ElectricIndigo)
        )

        // Account Wallet Selection Spinner (Source Wallet)
        Text("Pilih Akun Dompet", fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            accounts.forEach { acc ->
                val active = account == acc
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) ElectricIndigo else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { account = acc }
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(acc, color = if (active) Color.White else MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Destination Account Wallet Selection Spinner (Destination Wallet, only shown if Transfer)
        if (type == "TRANSFER") {
            Text("Pilih Akun Tujuan", fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                accounts.forEach { acc ->
                    val active = destAccount == acc
                    val disabled = account == acc // Cannot transfer to same account
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    active -> EmeraldGreen
                                    disabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                            .clickable(enabled = !disabled) { destAccount = acc }
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(acc, color = if (active) Color.White else if (disabled) TextGray else MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Category selection spinner
        if (type != "TRANSFER") {
            Text("Kategori Penyaluran", fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    val active = category == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) getCategoryColor(cat) else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { category = cat }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(getCategoryIcon(cat), contentDescription = null, tint = if (active) Color.White else getCategoryColor(cat), modifier = Modifier.size(14.dp))
                            Text(cat, color = if (active) Color.White else MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Notes Input
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Catatan Tambahan (Opsional)", color = TextGray) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ElectricIndigo)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Save Button with fields validation
        Button(
            onClick = {
                val amt = amountText.toDoubleOrNull()
                if (title.isBlank()) {
                    Toast.makeText(context, "Judul tidak boleh kosong", Toast.LENGTH_SHORT).show()
                } else if (amt == null || amt <= 0) {
                    Toast.makeText(context, "Masukkan jumlah rupiah yang valid", Toast.LENGTH_SHORT).show()
                } else {
                    viewModel.insertTransaction(
                        title = title,
                        amount = amt,
                        type = type,
                        category = if (type == "TRANSFER") "Others" else category,
                        account = account,
                        destAccount = if (type == "TRANSFER") destAccount else null,
                        notes = notes
                    )
                    Toast.makeText(context, "Transaksi berhasil disimpan!", Toast.LENGTH_SHORT).show()
                    viewModel.navigateTo("dashboard")
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("save_manual_tx_btn"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
        ) {
            Text("Simpan Transaksi", fontWeight = FontWeight.Bold)
        }
    }
}

// Custom Segment Tab label text padding
@Composable
fun PaddingText(text: String, active: Boolean) {
    Box(
        modifier = Modifier.padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = if (active) ElectricIndigo else TextGray)
    }
}

// --- Composable: Transaction Detail Screen ---
@Composable
fun TransactionDetailScreen(viewModel: FinFlowViewModel) {
    val id by viewModel.selectedTransactionId.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val currentTx = transactions.find { it.id == id }

    val context = LocalContext.current

    if (currentTx == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Transaksi tidak ditemukan")
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // App Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.navigateTo("dashboard") }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
            }
            Text(
                text = "Rincian Transaksi",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Monzo-style High Detail Transaction Receipt card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Large circular category icon
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(getCategoryColor(currentTx.category).copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        getCategoryIcon(currentTx.category),
                        contentDescription = null,
                        tint = getCategoryColor(currentTx.category),
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    text = currentTx.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                val displayPrefix = if (currentTx.type == "INCOME") "+" else "-"
                val displayColor = if (currentTx.type == "INCOME") EmeraldGreen else CrimsonRose
                
                Text(
                    text = "$displayPrefix ${formatIDR(currentTx.amount)}",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    color = displayColor
                )

                Divider(color = MaterialTheme.colorScheme.surfaceVariant, thickness = 1.dp)

                // Descriptive meta entries grid-like layout
                MetaDetailRow(label = "Tanggal", value = SimpleDateFormat("dd MMMM yyyy, HH:mm", Locale.getDefault()).format(Date(currentTx.date)))
                MetaDetailRow(label = "Tipe Aliran", value = currentTx.type)
                MetaDetailRow(label = "Kategori", value = currentTx.category)
                MetaDetailRow(label = "Sumber Wallet", value = currentTx.account)
                
                if (currentTx.destinationAccount != null) {
                    MetaDetailRow(label = "Dompet Penerima", value = currentTx.destinationAccount)
                }

                if (currentTx.merchant != null) {
                    MetaDetailRow(label = "Nama Toko / Merchant", value = currentTx.merchant)
                }

                if (currentTx.tax != null && currentTx.tax > 0.0) {
                    MetaDetailRow(label = "Ppn / Pajak", value = formatIDR(currentTx.tax))
                }

                if (currentTx.discount != null && currentTx.discount > 0.0) {
                    MetaDetailRow(label = "Potongan Promo", value = "- " + formatIDR(currentTx.discount))
                }

                if (currentTx.notes.isNotBlank()) {
                    MetaDetailRow(label = "Komentar / Note", value = currentTx.notes)
                }

                // If receipt photograph exists, load via Coil AsyncImage
                currentTx.receiptImagePath?.let { path ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("LAMPIRAN FOTO NOTA (RECEIPT)", fontSize = 10.sp, color = TextGray, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Start))
                    Spacer(modifier = Modifier.height(4.dp))
                    AsyncImage(
                        model = File(path),
                        contentDescription = "Nota",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Delete Row featuring Undo notifications
        Button(
            onClick = {
                viewModel.deleteTransaction(currentTx)
                viewModel.navigateTo("dashboard")
                Toast.makeText(context, "Arsip transaksi berhasil dihapus!", Toast.LENGTH_LONG).show()
                // Let's print out simulated alert suggesting undo
            },
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRose),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("delete_tx_btn"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.Delete, contentDescription = "Delete")
            Spacer(modifier = Modifier.width(8.dp))
            Text("Hapus Catatan Ini", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun MetaDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextGray, fontSize = 12.sp)
        Text(value, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

// --- Composable: Spendings Analytics Screen with procedural Canvas Charts ---
@Composable
fun AnalyticsScreen(viewModel: FinFlowViewModel) {
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val totalExpense by viewModel.totalExpense.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Analisis Pengeluaran",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Segment cards representing statistics
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Total Keluar (Bulan Ini)", color = TextGray, fontSize = 12.sp)
                    Text(formatIDR(totalExpense), fontWeight = FontWeight.Bold, fontSize = 24.sp, color = CrimsonRose)
                }
                Icon(Icons.Default.TrendingDown, contentDescription = "Trending Down", tint = CrimsonRose, modifier = Modifier.size(36.dp))
            }
        }

        // Draw dynamic Canvas Pie Chart from actual transactions
        Text("Alokasi Pos Kategori", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        
        val expenses = transactions.filter { it.type == "EXPENSE" }
        val categoryTotals = expenses.groupBy { it.category }
            .mapValues { entry -> entry.value.sumOf { it.amount } }

        if (expenses.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Tambahkan catatan pengeluaran untuk menggambar ringkasan visual.", color = TextGray, fontSize = 12.sp)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Canvas Pie Chart drawing block
                Canvas(
                    modifier = Modifier
                        .size(130.dp)
                        .padding(8.dp)
                ) {
                    var currentStartAngle = 0f
                    val outerTotal = categoryTotals.values.sum()
                    if (outerTotal > 0.0) {
                        categoryTotals.forEach { (cat, amt) ->
                            val sweep = ((amt / outerTotal) * 360f).toFloat()
                            drawArc(
                                color = getCategoryColor(cat),
                                startAngle = currentStartAngle,
                                sweepAngle = sweep,
                                useCenter = true,
                                size = Size(size.width, size.height)
                            )
                            currentStartAngle += sweep
                        }
                    } else {
                        drawCircle(color = Color.LightGray, radius = size.width / 2f)
                    }
                }

                // Legend List on the side
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val outerTotal = categoryTotals.values.sum()
                    categoryTotals.forEach { (cat, amt) ->
                        val percent = if (outerTotal > 0) ((amt / outerTotal) * 100).toInt() else 0
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(getCategoryColor(cat), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$cat ($percent%)",
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }
        }

        // Spending History Bar Chart (Visual 7 Days block)
        Text("Tren Pengeluaran 7 Hari", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            // Group expenses over last 7 days dynamically
            val now = System.currentTimeMillis()
            val dayMs = 24 * 60 * 60 * 1000L
            val last7DaysAmounts = DoubleArray(7)
            val dayLabels = arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

            // Gather actual expenses for each relative slot
            for (i in 0..6) {
                val start = now - (7 - i) * dayMs
                val end = now - (6 - i) * dayMs
                val sum = expenses.filter { it.date in start..end }.sumOf { it.amount }
                last7DaysAmounts[i] = sum
            }

            val maxVal = last7DaysAmounts.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0

            Canvas(modifier = Modifier.fillMaxSize()) {
                val paddingX = 20f
                val spacingX = (size.width - 2 * paddingX) / 7f
                val chartHeight = size.height - 30f // save room for bottom texts

                // Draw simple horizontal background dashes
                for (j in 1..3) {
                    val y = chartHeight * (j / 4f)
                    drawLine(color = Color.LightGray.copy(alpha = 0.2f), start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 1f)
                }

                // Draw vertical bars
                for (i in 0..6) {
                    val x = paddingX + i * spacingX + (spacingX - 16f) / 2f
                    val barHt = ((last7DaysAmounts[i] / maxVal) * chartHeight).toFloat()
                    val y = chartHeight - barHt

                    drawRoundRect(
                        color = ElectricIndigo,
                        topLeft = Offset(x, y),
                        size = Size(16f, barHt),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                    )
                }
            }

            // Print letters horizontally underneath
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                dayLabels.forEach { label ->
                    Text(label, fontSize = 10.sp, color = TextGray)
                }
            }
        }
    }
}

// --- Composable: Receipt Scanner Screen & Simulation Mode ---
@Composable
fun ReceiptScannerScreen(viewModel: FinFlowViewModel) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val scanLoading by viewModel.scanLoading.collectAsStateWithLifecycle()
    val scannedResult by viewModel.scannedResult.collectAsStateWithLifecycle()
    val aiResult by viewModel.aiResult.collectAsStateWithLifecycle()

    var cameraPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraPermissionGranted = granted
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                if (bitmap != null) {
                    viewModel.processReceiptOffline(bitmap)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // CameraX references
    val lifecycleOwner = LocalLifecycleOwner.current
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    // Capture Image and perform simulated presets
    var simulatePresetIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        if (!cameraPermissionGranted) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Simulated Receipts data provider
    val indomaretText = """
        INDOMARET SWAYAN
        JL. PEJATEN BARAT NO 10A
        TELP: 021-7890123
        =============================
        2 MEI 2026 - 14:32:10
        -----------------------------
        KOPI KENANGAN MANTAN   28.000
        SARI ROTI TAWAR        15.000
        INDOMIE GORENG SP      13.000
        PPN 11%               5.600
        DISC PROMO MAT         -5.000
        =============================
        TOTAL BELANJA         56.600
        CASH                  100.000
        KEMBALI               43.400
        =============================
        TERIMA KASIH ATAS KUNJUNGAN
    """.trimIndent()

    val starbucksText = """
        STARBUCKS COFFEE KEMANG
        JL. KEMANG RAYA NO. 12
        =============================
        DATE: 15/05/2026 - 10:15
        -----------------------------
        1x CARAMEL MACCHIATO   65.000
        1x CROISSANT CHOCOLAT  35.000
        SUBTOTAL              100.000
        PAJAK 10%             10.000
        =============================
        GRAND TOTAL          110.000
        =============================
        WE DECLARED HIGH CONFIDENCE
    """.trimIndent()

    val pertaminaText = """
        SPBU PERTAMINA 31.12301
        JL. DR. SURIPTO JAKARTA
        =============================
        TANGGAL: 20-05-2026
        -----------------------------
        PERTAMAX TURBO       150.000
        JUMLAH LITER           10.0L
        TOTAL BAYAR          150.000
        =============================
        SUKSES DISALURKAN
    """.trimIndent()

    if (scanLoading) {
        Box(
            modifier = Modifier.fillMaxSize().background(DarkBg.copy(alpha = 0.8f)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = ElectricIndigo)
                Spacer(modifier = Modifier.height(14.dp))
                Text("Memproses Nota dengan AI & ML Kit...", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Optimalisasi teks & koreksi perspektif...", color = TextGray, fontSize = 11.sp)
            }
        }
        return
    }

    // Form confirmation when scannedResult exists but NOT saved yet
    if (scannedResult != null) {
        // Confirmation form allows user to double check
        var correctedTitle by remember { mutableStateOf(scannedResult!!.merchant) }
        var correctedAmount by remember { mutableStateOf(scannedResult!!.total.toString()) }
        var correctedCategory by remember { mutableStateOf(scannedResult!!.category) }
        var correctedDateString by remember { mutableStateOf(scannedResult!!.date) }
        var correctedItems by remember { mutableStateOf(scannedResult!!.items) }
        var correctedTax by remember { mutableStateOf(scannedResult!!.tax.toString()) }
        var correctedDiscount by remember { mutableStateOf(scannedResult!!.discount.toString()) }
        var correctedNotes by remember { mutableStateOf("") }

        val categories = listOf("Food", "Shopping", "Transport", "Salary", "Bills", "Investment", "Entertainment", "Health", "Others")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Konfirmasi Hasil Scan", fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(
                text = "ML Kit OCR melokalisasi teks receipt dengan akurasi ${(scannedResult!!.confidence * 100).toInt()}%. Silakan verifikasi hasil di bawah.",
                fontSize = 12.sp,
                color = TextGray
            )

            if (scannedResult!!.confidence < 0.7f) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AmberOrange.copy(alpha = 0.15f)),
                    border = BorderStroke(1.dp, AmberOrange)
                ) {
                    Text(
                        "⚠️ Perhatian: Kepercayaan OCR rendah. Periksa rincian jumlah total & merchant agar sesuai.",
                        fontSize = 11.sp,
                        color = Color.White,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Correction input forms
            OutlinedTextField(
                value = correctedTitle,
                onValueChange = { correctedTitle = it },
                label = { Text("Merchant / Toko") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = correctedAmount,
                onValueChange = { correctedAmount = it },
                label = { Text("Total Belanja (Rupiah)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = correctedItems,
                onValueChange = { correctedItems = it },
                label = { Text("Daftar Barang (Itemized)") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = correctedCategory,
                onValueChange = { correctedCategory = it },
                label = { Text("Kategori Alokasi") },
                modifier = Modifier.fillMaxWidth()
            )

            // Horizontal helper chips for quick categorization on confirmation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    val isAct = correctedCategory == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isAct) ElectricIndigo else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { correctedCategory = cat }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(cat, color = Color.White, fontSize = 11.sp)
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = correctedTax,
                    onValueChange = { correctedTax = it },
                    label = { Text("Pajak (Rp)") },
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = correctedDiscount,
                    onValueChange = { correctedDiscount = it },
                    label = { Text("Diskon (Rp)") },
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = correctedNotes,
                onValueChange = { correctedNotes = it },
                label = { Text("Catatan / Analisis AI") },
                modifier = Modifier.fillMaxWidth()
            )

            // ADVANCED GEMINI AI ENHANCEMENT BUTTON
            Button(
                onClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    viewModel.enhanceWithAI(scannedResult!!.rawText, null)
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = "AI")
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tingkatkan Akurasi dengan Gemini AI", fontWeight = FontWeight.Bold)
            }

            // Render AI results directly inside form if received
            aiResult?.let { gemini ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, EmeraldGreen, RoundedCornerShape(16.dp)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Success", tint = EmeraldGreen)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Rekomendasi Gemini AI Diterapkan!", fontWeight = FontWeight.Bold, color = EmeraldGreen, fontSize = 13.sp)
                        }
                        Text("Merchant: ${gemini.merchant}", fontSize = 11.sp, color = Color.White)
                        Text("Total: ${formatIDR(gemini.total)}", fontSize = 11.sp, color = Color.White)
                        Text("Category: ${gemini.category}", fontSize = 11.sp, color = Color.White)
                        Text("Advisory Insight: ${gemini.insights}", fontSize = 11.sp, color = TextGray)

                        // Button to adopt AI suggestions
                        Button(
                            onClick = {
                                correctedTitle = gemini.merchant
                                correctedAmount = gemini.total.toString()
                                correctedCategory = gemini.category
                                correctedItems = gemini.items
                                correctedTax = gemini.tax.toString()
                                correctedDiscount = gemini.discount.toString()
                                correctedNotes = gemini.insights
                            },
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Gunakan Hasil AI", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.clearScannedResults() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Batal")
                }

                Button(
                    onClick = {
                        val finalAmt = correctedAmount.toDoubleOrNull() ?: 0.0
                        viewModel.insertTransaction(
                            title = correctedTitle,
                            amount = finalAmt,
                            type = "EXPENSE",
                            category = correctedCategory,
                            account = "E-Wallet", // Default scanned
                            notes = "Scanned receipt\nItems: $correctedItems\n" + correctedNotes,
                            merchant = correctedTitle,
                            tax = correctedTax.toDoubleOrNull(),
                            discount = correctedDiscount.toDoubleOrNull(),
                            receiptImagePath = if (scannedResult!!.rawText.startsWith("/")) scannedResult!!.rawText else null,
                            ocrConfidence = scannedResult!!.confidence
                        )
                        viewModel.clearScannedResults()
                        viewModel.navigateTo("dashboard")
                        Toast.makeText(context, "Selesai! Transaksi Berhasil Discan.", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Konfirmasi")
                }
            }
        }
        return
    }

    // Capture / simulation panel when no scannedResult loaded yet
    Box(modifier = Modifier.fillMaxSize()) {
        if (cameraPermissionGranted) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        
                        imageCapture = ImageCapture.Builder().build()
                        val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                        try {
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner, cameraSelector, preview, imageCapture
                            )
                        } catch (exc: Exception) {
                            Log.e("CameraX", "Binding failed", exc)
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0C0C14)), // Cosmic dark background
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.NoPhotography, contentDescription = "No Camera", tint = TextGray, modifier = Modifier.size(64.dp))
                    Text("Izin Kamera Diperlukan", color = Color.White, fontWeight = FontWeight.Bold)
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Izinkan Kamera")
                    }
                }
            }
        }

        // Overlay scanning zone UI
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            // Corner-bracketed Receipt scanning zone
            Box(
                modifier = Modifier
                    .size(width = 280.dp, height = 400.dp)
                    .border(
                        width = 1.dp,
                        color = ElectricIndigo.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(12.dp)
                    )
            ) {
                // Brackets
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 6f
                    val len = 35f
                    val color = ElectricIndigo

                    // Top-left corner
                    drawLine(color, Offset(0f, 0f), Offset(len, 0f), strokeW)
                    drawLine(color, Offset(0f, 0f), Offset(0f, len), strokeW)

                    // Top-right corner
                    drawLine(color, Offset(size.width, 0f), Offset(size.width - len, 0f), strokeW)
                    drawLine(color, Offset(size.width, 0f), Offset(size.width, len), strokeW)

                    // Bottom-left corner
                    drawLine(color, Offset(0f, size.height), Offset(len, size.height), strokeW)
                    drawLine(color, Offset(0f, size.height), Offset(0f, size.height - len), strokeW)

                    // Bottom-right corner
                    drawLine(color, Offset(size.width, size.height), Offset(size.width - len, size.height), strokeW)
                    drawLine(color, Offset(size.width, size.height), Offset(size.width, size.height - len), strokeW)
                }

                // Inner scanning cues
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = "Simulated Camera",
                        tint = ElectricIndigo.copy(alpha = 0.8f),
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Pindai Nota RK Vault",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Arahkan nota ke dalam kotak atau pilih dari galeri.",
                        color = TextGray,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Futuristic neon scanning line horizontal sweep animation
        val infiniteTransition = rememberInfiniteTransition(label = "Laser")
        val scanLineY by infiniteTransition.animateFloat(
            initialValue = 0.1f,
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "LaserLine"
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val lineY = size.height * scanLineY
            drawLine(
                color = ElectricIndigo,
                start = Offset(0f, lineY),
                end = Offset(size.width, lineY),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
            // draw subtle green gradient overlay below laser
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(ElectricIndigo.copy(alpha = 0.15f), Color.Transparent),
                    startY = lineY - 200f,
                    endY = lineY
                ),
                topLeft = Offset(0f, lineY - 200f),
                size = Size(size.width, 200f)
            )
        }

        // Top Controls Back
        IconButton(
            onClick = { viewModel.navigateTo("dashboard") },
            modifier = Modifier
                .padding(24.dp)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                .align(Alignment.TopStart)
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        
        // Gallery Button
        IconButton(
            onClick = { galleryLauncher.launch("image/*") },
            modifier = Modifier
                .padding(24.dp)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                .align(Alignment.TopEnd)
        ) {
            Icon(Icons.Default.PhotoLibrary, contentDescription = "Gallery", tint = Color.White)
        }

        // Bottom simulation overlay controls so users can trigger OCR check without camera hardware
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.75f))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (cameraPermissionGranted) {
                Button(
                    onClick = {
                        val file = File(context.cacheDir, "temp_scan.jpg")
                        val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
                        imageCapture?.takePicture(
                            outputOptions, ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                    val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                                    viewModel.processReceiptOffline(bitmap)
                                }
                                override fun onError(exception: ImageCaptureException) {
                                    Toast.makeText(context, "Gagal mengambil gambar", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
                ) {
                    Icon(Icons.Default.Camera, contentDescription = "Cap", tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Jepret Kamera", fontWeight = FontWeight.Bold)
                }
            }

            Text("Simulasi Nota untuk Emulator", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("Karena dijalankan di cloud browser, gunakan preset nota Indonesia di bawah untuk verifikasi langsung OCR & AI:", color = TextGray, fontSize = 11.sp, textAlign = TextAlign.Center)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val mockBmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
                        scope.launch {
                            viewModel.processReceiptOffline(mockBmp)
                            // manually inject extracted text parsing details
                            viewModel.enhanceWithAI(indomaretText, null)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo)
                ) {
                    Text("Indomaret", fontSize = 11.sp)
                }

                Button(
                    onClick = {
                        val mockBmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
                        scope.launch {
                            viewModel.processReceiptOffline(mockBmp)
                            viewModel.enhanceWithAI(starbucksText, null)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo)
                ) {
                    Text("Starbucks", fontSize = 11.sp)
                }

                Button(
                    onClick = {
                        val mockBmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
                        scope.launch {
                            viewModel.processReceiptOffline(mockBmp)
                            viewModel.enhanceWithAI(pertaminaText, null)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo)
                ) {
                    Text("Pertamina", fontSize = 11.sp)
                }
            }
        }
    }
}

// --- Composable: Budget Planner Screen ---
@Composable
fun BudgetPlannerScreen(viewModel: FinFlowViewModel) {
    val budgets by viewModel.budgets.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()

    var inputCategory by remember { mutableStateOf("Food") }
    var inputLimit by remember { mutableStateOf("") }

    val categories = listOf("Food", "Shopping", "Transport", "Bills", "Entertainment", "Health", "Others")
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Atur Anggaran Kategori",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Add limit Card Form
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Atur Limit Harian/Bulanan Kategori", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                
                // Horizontal category selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        val act = inputCategory == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (act) getCategoryColor(cat) else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { inputCategory = cat }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(cat, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                OutlinedTextField(
                    value = inputLimit,
                    onValueChange = { inputLimit = it },
                    label = { Text("Batas Anggaran (Rupiah)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("budget_limit_input")
                )

                Button(
                    onClick = {
                        val lim = inputLimit.toDoubleOrNull()
                        if (lim == null || lim <= 0) {
                            Toast.makeText(context, "Jumlah limit tidak valid", Toast.LENGTH_SHORT).show()
                        } else {
                            viewModel.addBudget(inputCategory, lim)
                            inputLimit = ""
                            Toast.makeText(context, "Limit anggaran '$inputCategory' disimpan!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("add_budget_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo)
                ) {
                    Text("Terapkan Limit Anggaran", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Active List with progress bars
        Text("Daftar Anggaran Aktif", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        
        if (budgets.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("Belum ada batasan anggaran yang diset.", color = TextGray)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(budgets) { bg ->
                    val percentage = if (bg.limitAmount > 0) bg.spentAmount / bg.limitAmount else 0.0
                    val progressValue = percentage.coerceIn(0.0, 1.0).toFloat()
                    val barColor = if (progressValue >= 0.9f) CrimsonRose else if (progressValue >= 0.7f) AmberOrange else EmeraldGreen

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(getCategoryIcon(bg.category), contentDescription = null, tint = getCategoryColor(bg.category))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(bg.category, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                Text("${(percentage * 100).toInt()}% Terpakai", fontSize = 11.sp, color = TextGray)
                            }

                            // Linear M3 indicator with calculated color
                            LinearProgressIndicator(
                                progress = { progressValue },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = barColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Pemakaian: " + formatIDR(bg.spentAmount), fontSize = 11.sp, color = TextGray)
                                Text("Limit: " + formatIDR(bg.limitAmount), fontSize = 11.sp, color = barColor, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- Composable: Settings Screen (Backup Restore & Exports PDF/CSV) ---
@Composable
fun SettingsScreen(viewModel: FinFlowViewModel) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var backupJsonText by remember { mutableStateOf("") }
    var restoreInputText by remember { mutableStateOf("") }
    var showRestoreDialog by remember { mutableStateOf(false) }

    var exportTargetIsCsv by remember { mutableStateOf(false) }
    val exportSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val success = viewModel.exportToSaf(context, uri, exportTargetIsCsv)
            if (success) {
                Toast.makeText(context, "Laporan berhasil disimpan di RK Vault folder SAF!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Gagal menulisi folder tujuan.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // App Header
        Text(
            text = "Setelan Aplikasi & Ekspor",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // CSV & PDF exports card section
        Text("Laporan & Unduh Transaksi", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                
                // Export PDF Options
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val pdfUri = viewModel.exportPDF(context)
                            if (pdfUri != null) {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, pdfUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Bagikan Laporan PDF RK Vault"))
                            } else {
                                Toast.makeText(context, "Gagal membuat PDF", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share PDF", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share PDF", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            exportTargetIsCsv = false
                            exportSafLauncher.launch(null)
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricIndigo),
                        border = BorderStroke(1.dp, ElectricIndigo),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = "Save PDF", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save to Folder", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                // Export CSV Options
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val csvUri = viewModel.exportCSV(context)
                            if (csvUri != null) {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_STREAM, csvUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Bagikan Arsip CSV Transaksi"))
                            } else {
                                Toast.makeText(context, "Gagal membuat CSV", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share CSV", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share CSV", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            exportTargetIsCsv = true
                            exportSafLauncher.launch(null)
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldGreen),
                        border = BorderStroke(1.dp, EmeraldGreen),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = "Save CSV", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save to Folder", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Database Backup Card section (bi-directional JSON)
        Text("Cadangan Data (Backup & Restore)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                
                // Generate Backup Code Button
                Button(
                    onClick = {
                        val code = viewModel.exportBackupJson()
                        backupJsonText = code
                        // copy to clipboard too
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText("RK Vault Backup", code)
                        clipboard.setPrimaryClip(clip)
                        Toast.makeText(context, "Teks cadangan disalin ke Clipboard!", Toast.LENGTH_LONG).show()
                    },
                    modifier = Modifier.fillMaxWidth().height(45.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Salin Kode Backup JSON", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                if (backupJsonText.isNotEmpty()) {
                    Text(
                        text = "Gunakan kode backup ini untuk dipindahkan ke device lain. Simpan kode ini di catatan Anda.",
                        fontSize = 11.sp,
                        color = TextGray
                    )
                }

                Divider()

                // Restore backup dialog trigger
                Button(
                    onClick = { showRestoreDialog = true },
                    modifier = Modifier.fillMaxWidth().height(45.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AmberOrange)
                ) {
                    Icon(Icons.Default.RestorePage, contentDescription = "Restore")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pulihkan dari Kode Backup", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        // Clean Database / reset dummy presets
        Text("Zona Bahaya", fontWeight = FontWeight.Bold, color = CrimsonRose, fontSize = 14.sp)
        Button(
            onClick = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                viewModel.resetAllData()
                Toast.makeText(context, "Database telah direset ke preset pabrik Indonesia!", Toast.LENGTH_SHORT).show()
            },
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRose.copy(alpha = 0.2f), contentColor = CrimsonRose),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(Icons.Default.DeleteForever, contentDescription = "Reset")
            Spacer(modifier = Modifier.width(8.dp))
            Text("Reset Database", fontWeight = FontWeight.Bold)
        }

        // Credits footer
        Text(
            text = "RK Vault build v1.0.4 - Premium Fintech Platform\nIndonesian Rupiah Standardized OCR\nAI Assistant by Gemini Pro Flash",
            textAlign = TextAlign.Center,
            fontSize = 10.sp,
            color = TextGray,
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp)
        )
    }

    // Restore Backup code enter Dialog
    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text("Pulihkan Cadangan JSON", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tempel kode format JSON cadangan (backup) Anda di bawah ini:", fontSize = 11.sp, color = TextGray)
                    OutlinedTextField(
                        value = restoreInputText,
                        onValueChange = { restoreInputText = it },
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                        label = { Text("Kode JSON") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (restoreInputText.isBlank()) {
                            Toast.makeText(context, "Teks tidak boleh kosong", Toast.LENGTH_SHORT).show()
                        } else {
                            val success = viewModel.restoreBackupJson(restoreInputText)
                            if (success) {
                                Toast.makeText(context, "Cadangan berhasil dipulihkan!", Toast.LENGTH_SHORT).show()
                                showRestoreDialog = false
                                restoreInputText = ""
                            } else {
                                Toast.makeText(context, "Gagal memproses kode. Format JSON tidak sesuai.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
                ) {
                    Text("Terapkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text("Kembali")
                }
            },
            containerColor = DarkSurface
        )
    }
}

// --- Composable: Splash Screen ---
@Composable
fun SplashScreen(viewModel: FinFlowViewModel) {
    var scale by remember { mutableFloatStateOf(0.7f) }
    var alphaVal by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        androidx.compose.animation.core.animate(0.7f, 1f, animationSpec = tween(durationMillis = 1000, easing = FastOutSlowInEasing)) { value, _ ->
            scale = value
        }
    }
    LaunchedEffect(Unit) {
        androidx.compose.animation.core.animate(0f, 1f, animationSpec = tween(durationMillis = 800, easing = LinearEasing)) { value, _ ->
            alphaVal = value
        }
        kotlinx.coroutines.delay(1200)
        viewModel.navigateTo("dashboard")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0C0C14)), // AMOLED dark
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.scale(scale).alpha(alphaVal)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Security, 
                    contentDescription = null, 
                    tint = EmeraldGreen, // Vibrant Green Accent
                    modifier = Modifier.size(100.dp)
                )
                // Keyhole in the center (negative space / dark)
                Icon(
                    imageVector = Icons.Default.VpnKey,
                    contentDescription = null, 
                    tint = Color(0xFF0C0C14), 
                    modifier = Modifier.size(40.dp)
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "RK Vault",
                fontSize = 28.sp,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            Text(
                text = "Premium Fintech",
                fontSize = 12.sp,
                color = TextGray,
                letterSpacing = 4.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
