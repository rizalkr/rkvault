package com.example.utils

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import com.example.data.Transaction
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

object ExportUtils {

    private fun formatIDR(amount: Double): String {
        val format = NumberFormat.getCurrencyInstance(Locale("in", "ID"))
        return format.format(amount).replace("Rp", "Rp ")
    }

    private fun formatDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun exportTransactionsToCSV(context: Context, transactions: List<Transaction>): Uri? {
        val csvHeader = "ID,Date,Title,Type,Category,Account,Amount,Merchant,Tax,Discount,Notes\n"
        val csvBuilder = StringBuilder().append(csvHeader)

        for (tx in transactions) {
            val cleanTitle = tx.title.replace("\"", "\"\"")
            val cleanNotes = tx.notes.replace("\"", "\"\"")
            val cleanMerchant = (tx.merchant ?: "").replace("\"", "\"\"")

            csvBuilder.append("${tx.id},")
                .append("${formatDate(tx.date)},")
                .append("\"$cleanTitle\",")
                .append("${tx.type},")
                .append("${tx.category},")
                .append("${tx.account},")
                .append("${tx.amount},")
                .append("\"$cleanMerchant\",")
                .append("${tx.tax ?: 0.0},")
                .append("${tx.discount ?: 0.0},")
                .append("\"$cleanNotes\"\n")
        }

        return try {
            val fileName = "RKVault_Export_${System.currentTimeMillis()}.csv"
            val file = File(context.cacheDir, fileName)
            FileOutputStream(file).use { out ->
                out.write(csvBuilder.toString().toByteArray())
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun exportTransactionsToPDF(context: Context, transactions: List<Transaction>): Uri? {
        val pdfDocument = PdfDocument()
        
        // A4 Dimensions: 595 x 842 points
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        // Custom paints
        val textPaint = Paint().apply {
            color = Color.BLACK
            textSize = 10f
            isAntiAlias = true
        }

        val titlePaint = Paint().apply {
            color = Color.rgb(79, 70, 229) // Indigo Accent
            textSize = 20f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val subtitlePaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 11f
            isAntiAlias = true
        }

        val headerPaint = Paint().apply {
            color = Color.rgb(20, 23, 33) // Deep obsidian matching theme
            style = Paint.Style.FILL
            isAntiAlias = true
        }

        val headerTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 11f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val borderPaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
            style = Paint.Style.STROKE
            isAntiAlias = true
        }

        val incomePaint = Paint().apply {
            color = Color.rgb(16, 185, 129) // Emerald
            textSize = 10f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val expensePaint = Paint().apply {
            color = Color.rgb(239, 68, 68) // Crimson
            textSize = 10f
            isFakeBoldText = true
            isAntiAlias = true
        }

        // Draw visual header banner
        canvas.drawRect(0f, 0f, 595f, 110f, headerPaint)
        
        // Draw Header Text inside banner
        headerTextPaint.textSize = 24f
        canvas.drawText("FinFlow Report", 30f, 50f, headerTextPaint)
        
        headerTextPaint.textSize = 10f
        val sdfStamp = SimpleDateFormat("dd MMMM yyyy HH:mm:ss", Locale.getDefault())
        canvas.drawText("Generated on: ${sdfStamp.format(Date())}", 30f, 75f, headerTextPaint)
        canvas.drawText("Currency: IDR (Indonesian Rupiah)", 30f, 92f, headerTextPaint)

        // Draw summaries
        val totalIncome = transactions.filter { it.type == "INCOME" }.sumOf { it.amount }
        val totalExpense = transactions.filter { it.type == "EXPENSE" }.sumOf { it.amount }
        val netSavings = totalIncome - totalExpense

        var currentY = 140f

        // Draw spending metric widgets
        textPaint.textSize = 12f
        textPaint.isFakeBoldText = true
        canvas.drawText("FINANCIAL BALANCE SUMMARY", 30f, currentY, textPaint)
        textPaint.isFakeBoldText = false
        currentY += 15f
        canvas.drawLine(30f, currentY, 565f, currentY, borderPaint)
        currentY += 20f

        // Row metrics
        textPaint.textSize = 10f
        canvas.drawText("Total Inflow (Income):", 35f, currentY, textPaint)
        canvas.drawText(formatIDR(totalIncome), 170f, currentY, incomePaint)

        canvas.drawText("Total Outflow (Expense):", 300f, currentY, textPaint)
        canvas.drawText(formatIDR(totalExpense), 440f, currentY, expensePaint)
        currentY += 20f

        canvas.drawText("Net Cash Flow:", 35f, currentY, textPaint)
        val savingsPaint = if (netSavings >= 0) incomePaint else expensePaint
        canvas.drawText(formatIDR(netSavings), 170f, currentY, savingsPaint)

        canvas.drawText("Data pointsCount:", 300f, currentY, textPaint)
        canvas.drawText("${transactions.size} records", 440f, currentY, textPaint)
        currentY += 35f

        // Draw category breakdown title
        textPaint.textSize = 12f
        textPaint.isFakeBoldText = true
        canvas.drawText("CATEGORY SPENDING BREAKDOWN", 30f, currentY, textPaint)
        textPaint.isFakeBoldText = false
        currentY += 15f
        canvas.drawLine(30f, currentY, 565f, currentY, borderPaint)
        currentY += 20f

        // Paint category distribution bars
        val categoryExpenses = transactions.filter { it.type == "EXPENSE" }
            .groupBy { it.category }
            .mapValues { entry -> entry.value.sumOf { it.amount } }
            .toList()
            .sortedByDescending { it.second }

        val maxCatVal = categoryExpenses.firstOrNull()?.second ?: 1.0
        val barMaxLen = 180f

        textPaint.textSize = 9f
        var catCount = 0
        for ((cat, amt) in categoryExpenses.take(4)) {
            val barLen = ((amt / maxCatVal) * barMaxLen).toFloat()
            canvas.drawText(cat, 35f, currentY + 8f, textPaint)
            // draw progress bar
            val barPaint = Paint().apply {
                color = Color.rgb(79, 70, 229)
                style = Paint.Style.FILL
            }
            canvas.drawRect(120f, currentY, 120f + barLen, currentY + 10f, barPaint)
            
            // Draw amount label
            canvas.drawText(formatIDR(amt), 320f, currentY + 8f, textPaint)
            currentY += 20f
            catCount++
        }
        if (catCount == 0) {
            canvas.drawText("No expenses recorded yet in this layout.", 35f, currentY, textPaint)
            currentY += 15f
        }

        currentY += 20f

        // Draw transaction records table
        textPaint.textSize = 12f
        textPaint.isFakeBoldText = true
        canvas.drawText("RECENT TRANSACTIONS TABLE", 30f, currentY, textPaint)
        textPaint.isFakeBoldText = false
        currentY += 15f
        canvas.drawLine(30f, currentY, 565f, currentY, borderPaint)
        currentY += 15f

        // Table Header
        val colDateX = 30f
        val colTitleX = 120f
        val colTypeX = 280f
        val colCatX = 360f
        val colAmtX = 460f

        textPaint.isFakeBoldText = true
        canvas.drawText("Date", colDateX, currentY, textPaint)
        canvas.drawText("Merchant / Details", colTitleX, currentY, textPaint)
        canvas.drawText("Type", colTypeX, currentY, textPaint)
        canvas.drawText("Category", colCatX, currentY, textPaint)
        canvas.drawText("Amount", colAmtX, currentY, textPaint)
        textPaint.isFakeBoldText = false

        currentY += 10f
        canvas.drawLine(30f, currentY, 565f, currentY, borderPaint)
        currentY += 15f

        // Limit count because height of single page is restricted to 842 points.
        textPaint.textSize = 8f
        for (tx in transactions.take(18)) {
            if (currentY > 800) break  // Page safety limit

            canvas.drawText(formatDate(tx.date), colDateX, currentY, textPaint)
            
            val tDesc = if (tx.title.length > 28) tx.title.substring(0, 25) + "..." else tx.title
            canvas.drawText(tDesc, colTitleX, currentY, textPaint)
            
            canvas.drawText(tx.type, colTypeX, currentY, textPaint)
            canvas.drawText(tx.category, colCatX, currentY, textPaint)
            
            val cellPaint = if (tx.type == "INCOME") incomePaint else expensePaint
            cellPaint.textSize = 8f
            canvas.drawText(formatIDR(tx.amount), colAmtX, currentY, cellPaint)

            currentY += 18f
        }

        pdfDocument.finishPage(page)

        return try {
            val fileName = "RKVault_Report_${System.currentTimeMillis()}.pdf"
            val file = File(context.cacheDir, fileName)
            FileOutputStream(file).use { out ->
                pdfDocument.writeTo(out)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            pdfDocument.close()
        }
    }

    fun exportToSaf(context: Context, treeUri: Uri, transactions: List<Transaction>, isCsv: Boolean): Uri? {
        val documentFile = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri) ?: return null
        
        // Auto create folders: "RK Vault/[CSV|PDF]/YYYY-MM-DD"
        val appFolder = documentFile.findFile("RK Vault") ?: documentFile.createDirectory("RK Vault")
        val formatStr = if (isCsv) "CSV" else "PDF"
        val typeFolder = appFolder?.findFile(formatStr) ?: appFolder?.createDirectory(formatStr)
        val dateFolderStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val dateFolder = typeFolder?.findFile(dateFolderStr) ?: typeFolder?.createDirectory(dateFolderStr)
        
        if (dateFolder == null) return null
        
        val ext = if (isCsv) "csv" else "pdf"
        val mimeType = if (isCsv) "text/csv" else "application/pdf"
        val fileName = "RKVault_Export_${System.currentTimeMillis()}.$ext"
        
        val newFile = dateFolder.createFile(mimeType, fileName) ?: return null
        
        try {
            context.contentResolver.openOutputStream(newFile.uri)?.use { out ->
                if (isCsv) {
                    val csvHeader = "ID,Date,Title,Type,Category,Account,Amount,Merchant,Tax,Discount,Notes\n"
                    val csvBuilder = java.lang.StringBuilder().append(csvHeader)
                    for (tx in transactions) {
                        val cleanTitle = tx.title.replace("\"", "\"\"")
                        val cleanNotes = tx.notes.replace("\"", "\"\"")
                        val cleanMerchant = (tx.merchant ?: "").replace("\"", "\"\"")
                        csvBuilder.append("${tx.id},")
                            .append("${formatDate(tx.date)},")
                            .append("\"$cleanTitle\",")
                            .append("${tx.type},")
                            .append("${tx.category},")
                            .append("${tx.account},")
                            .append("${tx.amount},")
                            .append("\"$cleanMerchant\",")
                            .append("${tx.tax ?: 0.0},")
                            .append("${tx.discount ?: 0.0},")
                            .append("\"$cleanNotes\"\n")
                    }
                    out.write(csvBuilder.toString().toByteArray())
                } else {
                    // Pre-generate PDF using existing rich logic to Cache
                    val cachePdfUri = exportTransactionsToPDF(context, transactions)
                    if (cachePdfUri != null) {
                        context.contentResolver.openInputStream(cachePdfUri)?.use { instream ->
                            instream.copyTo(out)
                        }
                    }
                }
            }
            return newFile.uri
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }
}
