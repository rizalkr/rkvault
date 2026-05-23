package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.*
import java.util.regex.Pattern
import kotlin.coroutines.resume

data class LocalOcrResult(
    val merchant: String,
    val date: String, // YYYY-MM-DD
    val total: Double,
    val items: String,
    val tax: Double,
    val discount: Double,
    val category: String,
    val confidence: Float, // 0.0 to 1.0f
    val rawText: String
)

object LocalOcrExtractor {
    private const val TAG = "LocalOcrExtractor"

    suspend fun extractFromImage(context: Context, uri: Uri): LocalOcrResult? {
        return try {
            val inputImage = InputImage.fromFilePath(context, uri)
            processInputImage(inputImage)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load image from Uri", e)
            null
        }
    }

    suspend fun extractFromBitmap(bitmap: Bitmap): LocalOcrResult? {
        return try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            processInputImage(inputImage)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load image from Bitmap", e)
            null
        }
    }

    private suspend fun processInputImage(inputImage: InputImage): LocalOcrResult? = suspendCancellableCoroutine { continuation ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val rawText = visionText.text
                if (rawText.isBlank()) {
                    continuation.resume(null)
                } else {
                    val result = parseRawText(rawText)
                    continuation.resume(result)
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "ML Kit OCR processing failed", e)
                continuation.resume(null)
            }
    }

    private fun parseRawText(rawText: String): LocalOcrResult {
        val lines = rawText.lines()

        var merchant = "Unknown Merchant"
        var date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        var total = 0.0
        val itemsList = mutableListOf<String>()
        var tax = 0.0
        var discount = 0.0
        var category = "Others"

        // Step 1: Merchant detection (typically first few lines containing reasonable text, avoiding headers with numbers or dates)
        val merchantKeywords = listOf(
            "MARKT", "MARKET", "MART", "COFFEE", "CAFE", "RESTO", "STATION",
            "INDOMARET", "ALFAMART", "STARBUCKS", "PERTAMINA", "WARUNG", "SHOP", "STORE",
            "MCDONALDS", "KFC", "BURGER", "SUPERINDO", "HERO", "TRANSMART", "KOPI", "BAKSO", "SATE"
        )

        for (i in 0 until minOf(lines.size, 5)) {
            val line = lines[i].trim()
            if (line.isNotEmpty() && line.length > 3 && !line.contains(Regex("\\d{4}"))) {
                // If contains coordinates or keyword or looks like title
                merchant = line
                break
            }
        }

        // Refine merchant name
        for (line in lines.take(6)) {
            val upper = line.uppercase()
            val foundMatch = merchantKeywords.firstOrNull { upper.contains(it) }
            if (foundMatch != null) {
                merchant = line.trim()
                break
            }
        }

        // Cleanup merchant from symbols/trash
        merchant = merchant.replace(Regex("[^a-zA-Z0-9\\s()&.-]"), "").trim()
        if (merchant.isBlank()) merchant = "Merchant Local"

        // Step 2: Date parsing helper
        val dateRegexes = listOf(
            "\\b(\\d{2})[-/](\\d{2})[-/](\\d{4})\\b", // dd-mm-yyyy or mm-dd-yyyy
            "\\b(\\d{4})[-/](\\d{2})[-/](\\d{2})\\b", // yyyy-mm-dd
            "\\b(\\d{1,2})\\s(Jan|Feb|Mar|Apr|Mei|Jun|Jul|Agu|Sep|Okt|Nov|Des)\\w*\\s(\\d{4})\\b" // 12 Mei 2026
        )

        var dateFound = false
        for (line in lines) {
            for (regex in dateRegexes) {
                val pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE)
                val matcher = pattern.matcher(line)
                if (matcher.find()) {
                    try {
                        val matchedDate = matcher.group(0)!!
                        date = parseDateString(matchedDate)
                        dateFound = true
                        break
                    } catch (e: Exception) {
                        // fallback
                    }
                }
            }
            if (dateFound) break
        }

        // Step 3: Total, PPN (tax), Discount, and Item parsing
        val totalKeywords = listOf("TOTAL", "BAYAR", "JUMLAH", "NET", "DUE", "GRAND TOTAL", "SUBTOTAL")
        val taxKeywords = listOf("PPN", "PAJAK", "TAX", "PB1")
        val discountKeywords = listOf("DISC", "DISCOUNT", "POTONGAN", "HEMAT", "PROMO")

        val priceRegex = Regex("(?<=^|\\s)(?:Rp\\.?\\s*)?(\\d{1,3}(?:[.,]\\d{3})+|\\d{3,})")

        var hasPaidAmount = false
        for (line in lines) {
            val upper = line.uppercase()

            if (discountKeywords.any { upper.contains(it) }) {
                val match = priceRegex.find(line)
                if (match != null) {
                    discount = parsePriceValue(match.groupValues[1])
                }
            }

            else if (taxKeywords.any { upper.contains(it) }) {
                val match = priceRegex.find(line)
                if (match != null) {
                    tax = parsePriceValue(match.groupValues[1])
                }
            }

            else if (totalKeywords.any { upper.contains(it) }) {
                val match = priceRegex.find(line)
                if (match != null) {
                    val parsedAmount = parsePriceValue(match.groupValues[1])
                    if (parsedAmount > total) {
                        total = parsedAmount
                        hasPaidAmount = true
                    }
                }
            }

            else if (line.isNotEmpty() && line.any { it.isLetter() } && line.any { it.isDigit() }) {
                if (itemsList.size < 5 && line.length > 5 &&
                    !totalKeywords.any { upper.contains(it) } &&
                    !taxKeywords.any { upper.contains(it) } &&
                    !discountKeywords.any { upper.contains(it) } &&
                    !upper.contains("TELP") && !upper.contains("COMP") && !upper.contains("DATE")
                ) {
                    val cleanItemLine = line.replace(Regex("[#*\\|=]"), "").trim()
                    if (cleanItemLine.length > 4) {
                        itemsList.add(cleanItemLine)
                    }
                }
            }
        }

        category = autoEvaluateCategory(merchant, itemsList)

        if (total == 0.0) {
            var maxVal = 0.0
            for (line in lines) {
                if (totalKeywords.none { line.uppercase().contains(it) }) {
                    val match = priceRegex.find(line)
                    if (match != null) {
                        val v = parsePriceValue(match.groupValues[1])
                        if (v > maxVal && v < 5000000.0) {
                            maxVal = v
                        }
                    }
                }
            }
            if (maxVal > 0.0) {
                total = maxVal
            }
        }

        var confidenceScore = 0.3f
        if (merchant != "Unknown Merchant" && merchant != "Merchant Local") confidenceScore += 0.2f
        if (dateFound) confidenceScore += 0.2f
        if (hasPaidAmount) confidenceScore += 0.2f
        if (itemsList.isNotEmpty()) confidenceScore += 0.1f

        return LocalOcrResult(
            merchant = merchant,
            date = date,
            total = total,
            items = if (itemsList.isEmpty()) "Receipt Purchase" else itemsList.joinToString(", "),
            tax = tax,
            discount = discount,
            category = category,
            confidence = confidenceScore.coerceIn(0.1f, 0.95f),
            rawText = rawText
        )
    }

    private fun parsePriceValue(rawPrice: String): Double {
        var cleaned = rawPrice.trim()
        if (cleaned.contains(",") && cleaned.contains(".")) {
            val commaIndex = cleaned.indexOf(",")
            val dotIndex = cleaned.indexOf(".")
            cleaned = if (commaIndex > dotIndex) {
                cleaned.substring(0, commaIndex).replace(".", "")
            } else {
                cleaned.substring(0, dotIndex).replace(",", "")
            }
        } else if (cleaned.contains(".")) {
            val parts = cleaned.split(".")
            cleaned = if (parts.size > 2 || (parts.size == 2 && parts[1].length == 3)) {
                cleaned.replace(".", "")
            } else {
                if (parts[1].length == 2) {
                    parts[0].replace(".", "")
                } else {
                    cleaned.replace(".", "")
                }
            }
        } else if (cleaned.contains(",")) {
            val parts = cleaned.split(",")
            cleaned = if (parts.size > 2 || (parts.size == 2 && parts[1].length == 3)) {
                cleaned.replace(",", "")
            } else {
                if (parts[1].length == 2) parts[0].replace(",", "") else cleaned.replace(",", "")
            }
        }
        return cleaned.toDoubleOrNull() ?: 0.0
    }

    private fun parseDateString(rawDate: String): String {
        val clean = rawDate.replace("/", "-").trim()
        val parts = clean.split("-")
        if (parts.size == 3) {
            return if (parts[0].length == 4) {
                val y = parts[0]
                val m = parts[1].padStart(2, '0')
                val d = parts[2].padStart(2, '0')
                "$y-$m-$d"
            } else {
                val d = parts[0].padStart(2, '0')
                val m = parts[1].padStart(2, '0')
                val y = parts[2]
                "$y-$m-$d"
            }
        }

        val idMonths = mapOf(
            "jan" to "01", "feb" to "02", "mar" to "03", "apr" to "04",
            "mei" to "05", "jun" to "06", "jul" to "07", "agu" to "08",
            "sep" to "09", "okt" to "10", "nov" to "11", "des" to "12"
        )
        val upperClean = clean.lowercase()
        for ((name, valNum) in idMonths) {
            if (upperClean.contains(name)) {
                val matches = Regex("\\d+").findAll(clean).toList()
                if (matches.size >= 2) {
                    val d = matches[0].value.padStart(2, '0')
                    val y = matches[1].value
                    if (y.length == 4) {
                        return "$y-$valNum-$d"
                    }
                }
            }
        }

        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    }

    private fun autoEvaluateCategory(merchant: String, items: List<String>): String {
        val upper = merchant.uppercase() + " " + items.joinToString(" ").uppercase()
        return when {
            upper.contains("HEALTH") || upper.contains("APOTEK") || upper.contains("HALODOC") || upper.contains("DOC") || upper.contains("KLINIK") || upper.contains("OBAT") -> "Health"
            upper.contains("COFFEE") || upper.contains("CAFE") || upper.contains("RESTO") || upper.contains("WARUNG") || upper.contains("SATE") || upper.contains("BAKSO") || upper.contains("FOOD") || upper.contains("KOPI") || upper.contains("MAKAN") || upper.contains("TEH") -> "Food"
            upper.contains("INDOMARET") || upper.contains("ALFAMART") || upper.contains("MART") || upper.contains("MALL") || upper.contains("TOKOPEDIA") || upper.contains("SHOPEE") || upper.contains("BELANJA") || upper.contains("SUPER") -> "Shopping"
            upper.contains("GOJEK") || upper.contains("GRAB") || upper.contains("PERTAMINA") || upper.contains("TRANSIT") || upper.contains("TIKET") || upper.contains("TAXI") || upper.contains("KA") || upper.contains("KERETA") || upper.contains("BENSIN") -> "Transport"
            upper.contains("PLN") || upper.contains("LISTRIK") || upper.contains("WATER") || upper.contains("TELKOM") || upper.contains("INTERNET") || upper.contains("BILL") || upper.contains("BPJS") -> "Bills"
            upper.contains("CINEMA") || upper.contains("XXI") || upper.contains("BIOSKOP") || upper.contains("CGV") || upper.contains("STATION") || upper.contains("GAME") || upper.contains("PLAY") -> "Entertainment"
            upper.contains("SAHAM") || upper.contains("INVEST") || upper.contains("DEPOSITO") || upper.contains("REKSA") || upper.contains("EMAS") -> "Investment"
            upper.contains("PLUIT") || upper.contains("GAJI") || upper.contains("SALARY") || upper.contains("REVENUE") || upper.contains("PAYROLL") -> "Salary"
            else -> "Others"
        }
    }
}
