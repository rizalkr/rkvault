package com.example.data

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class GeminiReceiptResult(
    val merchant: String,
    val date: String, // YYYY-MM-DD
    val total: Double,
    val items: String,
    val tax: Double,
    val discount: Double,
    val category: String, // "Food", "Shopping", "Transport", "Salary", "Bills", "Investment", "Entertainment", "Health", "Others"
    val insights: String
)

object GeminiOcrService {
    private const val TAG = "GeminiOcrService"

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun Bitmap.toBase64(): String {
        return try {
            val outputStream = ByteArrayOutputStream()
            compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
            Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            ""
        }
    }

    suspend fun analyzeReceiptWithAI(
        recognizedText: String,
        bitmap: Bitmap? = null
    ): GeminiReceiptResult? = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.e(TAG, "Gemini API key is not configured or placeholder.")
            return@withContext null
        }

        val prompt = if (bitmap != null) {
            "You are a premium fintech engine. Extract the details of this Indonesian receipt from BOTH the provided text and image. Output a valid JSON response strictly matching the schema parameters: {merchant, date, total, items, tax, discount, category: ('Food', 'Shopping', 'Transport', 'Bills', 'Investment', 'Entertainment', 'Health', 'Others'), insights}"
        } else {
            "You are a premium fintech engine. Parse the following OCR-extracted text from an Indonesian receipt:\n\n$recognizedText\n\nExtract financial details and output a valid JSON response strictly matching the schema parameters: {merchant, date, total, items, tax, discount, category: ('Food', 'Shopping', 'Transport', 'Bills', 'Investment', 'Entertainment', 'Health', 'Others'), insights}"
        }

        try {
            val contentObj = JSONObject()
            val partsArr = JSONArray()

            val textPart = JSONObject().apply { put("text", prompt) }
            partsArr.put(textPart)

            if (bitmap != null) {
                val imageBase64 = bitmap.toBase64()
                if (imageBase64.isNotEmpty()) {
                    val imagePart = JSONObject().apply {
                        val inlineDataObj = JSONObject().apply {
                            put("mimeType", "image/jpeg")
                            put("data", imageBase64)
                        }
                        put("inlineData", inlineDataObj)
                    }
                    partsArr.put(imagePart)
                }
            }

            contentObj.put("parts", partsArr)
            val contentsArr = JSONArray().put(contentObj)

            val rootObj = JSONObject().apply {
                put("contents", contentsArr)
                
                val genConfig = JSONObject().apply {
                    val respFormat = JSONObject().apply {
                        put("responseMimeType", "application/json")
                    }
                    put("responseFormat", respFormat)
                    put("temperature", 0.15)
                }
                put("generationConfig", genConfig)
            }

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = rootObj.toString().toRequestBody(mediaType)

            // Direct REST endpoint for fast delivery:
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"

            val request = Request.Builder()
                .url(url)
                .post(requestBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e(TAG, "Gemini call failed: Http code = ${response.code}")
                    return@withContext null
                }

                val responseBodyStr = response.body?.string() ?: return@withContext null
                val rootResp = JSONObject(responseBodyStr)
                val candidates = rootResp.optJSONArray("candidates") ?: return@withContext null
                val firstCandidate = candidates.optJSONObject(0) ?: return@withContext null
                val content = firstCandidate.optJSONObject("content") ?: return@withContext null
                val parts = content.optJSONArray("parts") ?: return@withContext null
                val firstPart = parts.optJSONObject(0) ?: return@withContext null
                val textResult = firstPart.optString("text") ?: return@withContext null

                val resultObj = JSONObject(textResult)
                GeminiReceiptResult(
                    merchant = resultObj.optString("merchant", "Merchant Local"),
                    date = resultObj.optString("date", "2026-05-22"),
                    total = resultObj.optDouble("total", 0.0),
                    items = resultObj.optString("items", "Receipt Purchase"),
                    tax = resultObj.optDouble("tax", 0.0),
                    discount = resultObj.optDouble("discount", 0.0),
                    category = resultObj.optString("category", "Others"),
                    insights = resultObj.optString("insights", "Financial transaction logged successfully.")
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gemini OCR call failed: ${e.message}", e)
            null
        }
    }
}
