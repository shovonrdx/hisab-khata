package com.hisabkhata.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.hisabkhata.app.model.Transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional AI scanning with the Google Gemini API (generateContent).
 * The user supplies their own API key in Settings; it is stored only in
 * SharedPreferences on the device and sent directly to Google.
 */
object GeminiOcr {

    const val DEFAULT_MODEL = "gemini-2.5-flash"

    private const val MAX_IMAGE_DIM = 1600
    private const val JPEG_QUALITY = 85

    class PreparedImage(val bytes: ByteArray, val mimeType: String)

    private const val PROMPT = """You are an OCR assistant for a Bangla money manager app.
Read the attached image (handwritten or printed Bangla/English list or receipt) and extract EVERY money entry.
Return ONLY JSON in this exact shape:
{"entries":[{"note":"<item or person name>","amount":<number>,"type":"EXPENSE" or "INCOME"}]}

Rules:
- Each line/item with an amount is one entry. Keep the item name (note) exactly as written; if it is written in English, write the note in Bangla (Bangla spelling or Banglish transliterated to Bangla).
- "amount" must be a plain number without commas or currency symbols (convert Bangla digits ০-৯ to 0-9).
- Lines like "মোট", "সর্বমোট", "Total" are totals: skip them.
- Use "INCOME" only when the line clearly means money received (আয়, জমা, বেতন, পেলাম, পেয়েছি, received, salary). Otherwise use "EXPENSE".
- If a line has no amount, skip it. If no entries are found return {"entries":[]}."""

    /** Decode the picked image, downscale it and compress to JPEG for upload. */
    suspend fun prepareImage(context: Context, uri: Uri): PreparedImage? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            // Decode once to get bounds + bitmap; reuse for sample calculation + JPEG output.
            val optsInit = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, optsInit) }
            if (optsInit.outWidth <= 0 || optsInit.outHeight <= 0) return@withContext null

            var sample = 1
            var w = optsInit.outWidth
            var h = optsInit.outHeight
            while (w / 2 >= MAX_IMAGE_DIM || h / 2 >= MAX_IMAGE_DIM) {
                sample *= 2
                w /= 2
                h /= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return@withContext null

            // Compute scale factor: if we already downsampled (sample>1), use 1x;
            // otherwise downscale to MAX_IMAGE_DIM.
            val maxSide = maxOf(decoded.width, decoded.height)
            val scale = if (sample > 1) 1f else MAX_IMAGE_DIM.toFloat() / maxSide
            val scaledWidth = (decoded.width * scale).toInt().coerceAtLeast(1)
            val scaledHeight = (decoded.height * scale).toInt().coerceAtLeast(1)
            val bitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(decoded, scaledWidth, scaledHeight, true)
            } else {
                decoded
            }

            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            PreparedImage(out.toByteArray(), "image/jpeg")
        } catch (_: Exception) {
            null
        }
    }

    /** Send the image to Gemini and parse the returned entries. Throws on HTTP/JSON errors. */
    suspend fun scan(apiKey: String, model: String, image: PreparedImage): Result<List<ScanEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                val body = JSONObject().apply {
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject().apply {
                                put("role", "user")
                                put(
                                    "parts",
                                    JSONArray()
                                        .put(JSONObject().put("text", PROMPT))
                                        .put(
                                            JSONObject().put(
                                                "inline_data",
                                                JSONObject()
                                                    .put("mime_type", image.mimeType)
                                                    .put("data", Base64.encodeToString(image.bytes, Base64.NO_WRAP))
                                            )
                                        )
                                )
                            }
                        )
                    )
                    put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", 0.1)
                            .put("responseMimeType", "application/json")
                    )
                }.toString()

                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30_000
                    readTimeout = 90_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                try {
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    if (code !in 200..299) {
                        throw RuntimeException(extractErrorMessage(response, code))
                    }
                    val text = extractCandidateText(response)
                    parseEntries(text)
                } finally {
                    conn.disconnect()
                }
            }
        }

    private fun extractCandidateText(response: String): String {
        val root = JSONObject(response)
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            sb.append(parts.getJSONObject(i).optString("text", ""))
        }
        return sb.toString()
    }

    private fun extractErrorMessage(response: String, code: Int): String {
        return try {
            val err = JSONObject(response).optJSONObject("error")
            val msg = err?.optString("message").orEmpty()
            if (msg.isNotBlank()) msg.take(180) else "HTTP $code"
        } catch (_: Exception) {
            "HTTP $code"
        }
    }

    /** Parse the model's JSON (tolerates code fences / surrounding prose). */
    fun parseEntries(raw: String): List<ScanEntry> {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```").trim()
            if (text.endsWith("```")) text = text.removeSuffix("```").trim()
        }
        val start = text.indexOfFirst { it == '{' || it == '[' }
        val endObj = text.lastIndexOf('}')
        val endArr = text.lastIndexOf(']')
        val end = maxOf(endObj, endArr)
        if (start < 0 || end <= start) return emptyList()
        val json = text.substring(start, end + 1).trim()

        val arr: JSONArray = if (json.startsWith("[")) {
            JSONArray(json)
        } else {
            val obj = JSONObject(json)
            obj.optJSONArray("entries")
                ?: obj.optJSONArray("items")
                ?: obj.optJSONArray("data")
                ?: return emptyList()
        }

        val entries = mutableListOf<ScanEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val note = (o.optString("note").ifBlank { o.optString("name") }).trim()
            val amountRaw = o.opt("amount") ?: o.opt("value") ?: continue
            val amountText = ScanParser.toEnglishDigits(amountRaw.toString())
                .replace(",", "").replace("৳", "").replace(" ", "").trim()
            val amount = amountText.toDoubleOrNull()
            if (amount == null || amount <= 0.0) continue
            val typeRaw = o.optString("type").uppercase()
            val type = if (typeRaw.startsWith("IN") || typeRaw == "আয়" || typeRaw == "জমা") {
                Transaction.Type.INCOME
            } else {
                Transaction.Type.EXPENSE
            }
            entries.add(ScanEntry(note = note, amountText = amountText, type = type))
        }
        return entries
    }
}
