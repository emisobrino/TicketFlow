package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.data.model.CurrencyCatalog
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

private const val TAG = "ReceiptAiRepository"

class ReceiptAiRepository {

    companion object {
        internal const val MAX_PDF_BYTES = 20 * 1024 * 1024 // Firebase AI Logic inline media limit (20 MB)

        internal fun isPdfUri(context: Context, uri: Uri): Boolean {
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            if (mime.equals("application/pdf", ignoreCase = true)) return true

            val pathOrUri = uri.toString().lowercase(Locale.US)
            if (pathOrUri.endsWith(".pdf")) return true

            return runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val header = ByteArray(5)
                    val read = stream.read(header)
                    read >= 4 &&
                        header[0] == '%'.code.toByte() &&
                        header[1] == 'P'.code.toByte() &&
                        header[2] == 'D'.code.toByte() &&
                        header[3] == 'F'.code.toByte()
                } ?: false
            }.getOrDefault(false)
        }

        internal fun readPdfBytesLimited(
            context: Context,
            uri: Uri,
            maxBytes: Int = MAX_PDF_BYTES
        ): Result<ByteArray> {
            return try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    val output = ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) {
                            return Result.failure(
                                IllegalArgumentException("El archivo PDF supera el límite de 20 MB.")
                            )
                        }
                        output.write(buffer, 0, read)
                    }
                    output.toByteArray()
                }
                if (bytes == null || bytes.isEmpty()) {
                    Result.failure(IllegalArgumentException("No se pudo leer el archivo PDF seleccionado."))
                } else {
                    Result.success(bytes)
                }
            } catch (e: Exception) {
                Result.failure(IllegalArgumentException("No se pudo abrir la factura PDF seleccionada.", e))
            }
        }
    }

    private val receiptSchema = Schema.obj(
        properties = mapOf(
            "merchantName" to Schema.string(
                description = "Store, vendor, or merchant name on the receipt."
            ),
            "receiptDate" to Schema.string(
                description = "Receipt date strictly in YYYY-MM-DD format."
            ),
            "currency" to Schema.string(
                description = "3-letter ISO 4217 currency code such as USD, MXN, EUR, ARS, COP, CLP, PEN."
            ),
            "subtotalAmount" to Schema.double(
                description = "Net amount before taxes. If not printed, calculate totalAmount minus taxAmount."
            ),
            "taxAmount" to Schema.double(
                description = "Total tax/VAT/IVA amount. Use 0.0 if none is shown."
            ),
            "totalAmount" to Schema.double(
                description = "Final total paid amount."
            ),
            "category" to Schema.enumeration(
                values = ExpenseCategory.entries.map { it.name },
                description = "Best matching expense category for the receipt or bill."
            ),
            "deductible" to Schema.boolean(
                description = "True if typically tax-deductible for an independent contractor or business."
            ),
            "lineItems" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "description" to Schema.string(description = "Short item name or description"),
                        "amount" to Schema.double(description = "Item total price")
                    )
                ),
                description = "Up to 20 line items extracted from the receipt."
            ),
            "confidenceNote" to Schema.string(
                description = "Brief note in Spanish summarizing what was detected or warning if part of the receipt was blurry.",
                nullable = true
            )
        ),
        optionalProperties = listOf("confidenceNote")
    )

    private val config = generationConfig {
        responseMimeType = "application/json"
        responseSchema = receiptSchema
    }

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = config
        )
    }

    suspend fun analyzeReceipt(context: Context, imageUri: Uri): Result<ExpenseDraftInput> {
        return try {
            val appContext = context.applicationContext
            val isPdf = withContext(Dispatchers.IO) { isPdfUri(appContext, imageUri) }
            val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val prompt = """
                Analyze this receipt or invoice document carefully and extract all financial details into JSON.
                Rules:
                - If the receipt date is partially illegible or missing, use $todayIso.
                - Ensure receiptDate strictly follows YYYY-MM-DD.
                - Infer the 3-letter currency code from symbols/country clues (e.g., MXN for RFC/IVA Mexico, ARS for Argentina, COP for Colombia, EUR for €, USD for $ in US, UYU for Uruguay). Default to UYU if uncertain.
                - Ensure subtotalAmount + taxAmount roughly equals totalAmount, and all amounts are non-negative numbers.
                - Categorize accurately: FUEL (gasoline), TOOLS (equipment/hardware), MEALS (food/restaurants), TRANSPORT (tolls/parking/rides), SERVICES (utilities such as UTE, Antel, OSE, electricity, water, internet, mobile, software, repairs), RENT (alquiler/lease/rent), COMMON_EXPENSES (gastos comunes/condo/building fees), CLOTHING (ropa/apparel/workwear), TECHNOLOGY (tecnologia/electronics/computers/phones), CARD_PAYMENT (pago de tarjetas/credit card statement payment), OTHER.
                - Write confidenceNote in Spanish (1 short sentence).
            """.trimIndent()

            val requestContent = if (isPdf) {
                val pdfBytes = withContext(Dispatchers.IO) {
                    readPdfBytesLimited(appContext, imageUri)
                }.getOrElse { error ->
                    return Result.failure(error)
                }
                content {
                    inlineData(pdfBytes, "application/pdf")
                    text(prompt)
                }
            } else {
                val bitmap = withContext(Dispatchers.IO) {
                    decodeScaledBitmap(appContext, imageUri)
                } ?: return Result.failure(IllegalArgumentException("No se pudo abrir la imagen seleccionada."))
                content {
                    image(bitmap)
                    text(prompt)
                }
            }

            val response = withTimeout(60_000L) {
                model.generateContent(requestContent)
            }

            val jsonText = response.text
                ?: return Result.failure(IllegalStateException("El modelo devolvió una respuesta vacía."))

            ReceiptJsonParser.parse(jsonText, todayIso)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Receipt analysis timed out", e)
            Result.failure(Exception("El análisis tardó más de 60 segundos. Reintenta con mejor conexión.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI receipt extraction failed", e)
            Result.failure(e)
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        val maxSide = 1600
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width
                val height = info.size.height
                val largest = max(width, height)
                if (largest > maxSide) {
                    val scale = maxSide.toFloat() / largest.toFloat()
                    decoder.setTargetSize(
                        (width * scale).toInt().coerceAtLeast(1),
                        (height * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            var sampleSize = 1
            val largest = max(boundsOpts.outWidth, boundsOpts.outHeight)
            while (largest / sampleSize > maxSide) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        }
    }
}

internal object ReceiptJsonParser {
    private const val MAX_AMOUNT = 10_000_000.0

    fun parse(jsonString: String, fallbackDate: String): Result<ExpenseDraftInput> {
        val json = try {
            JSONObject(jsonString)
        } catch (e: JSONException) {
            return Result.failure(IllegalArgumentException("La respuesta de IA no tuvo un formato JSON válido.", e))
        }

        val merchant = json.optString("merchantName", "").trim().ifBlank { "Comercio detectado" }
        val rawDate = json.optString("receiptDate", fallbackDate).trim()
        val receiptDate = if (ExpenseDataSupport.isValidIsoDate(rawDate)) {
            rawDate
        } else {
            fallbackDate
        }
        val rawCurrency = CurrencyCatalog.normalizeCode(
            json.optString("currency", CurrencyCatalog.DEFAULT_CURRENCY_CODE)
        )
        val currency = if (CurrencyCatalog.isValidIsoCurrencyCode(rawCurrency)) {
            rawCurrency
        } else {
            CurrencyCatalog.DEFAULT_CURRENCY_CODE
        }

        val total = sanitizeAmount(json.optDouble("totalAmount", 0.0))
        val tax = sanitizeAmount(json.optDouble("taxAmount", 0.0))
        val rawSubtotal = sanitizeAmount(json.optDouble("subtotalAmount", (total - tax).coerceAtLeast(0.0)))
        val subtotal = if (rawSubtotal <= 0.0 && total > 0.0) {
            (total - tax).coerceAtLeast(0.0)
        } else {
            rawSubtotal
        }

        val category = ExpenseCategory.fromRaw(json.optString("category", "OTHER"))
        val deductible = json.optBoolean("deductible", true)

        val itemsArray = json.optJSONArray("lineItems")
        val itemsSummary = mutableListOf<String>()
        if (itemsArray != null) {
            for (i in 0 until minOf(itemsArray.length(), 25)) {
                val itemObj = itemsArray.optJSONObject(i) ?: continue
                val desc = itemObj.optString("description", "").trim()
                val amount = sanitizeAmount(itemObj.optDouble("amount", 0.0))
                if (desc.isNotEmpty()) {
                    val formattedPrice = String.format(Locale.US, "%.2f", amount)
                    itemsSummary.add("$desc • $currency $formattedPrice".take(120))
                }
            }
        }

        val confidenceNote = json.optString("confidenceNote", "")
            .trim()
            .take(300)
            .ifBlank { null }

        return Result.success(
            ExpenseDraftInput(
                merchantName = merchant.take(120),
                totalAmount = roundTwo(total),
                taxAmount = roundTwo(tax),
                subtotalAmount = roundTwo(subtotal),
                currency = currency,
                category = category,
                receiptDate = receiptDate,
                projectTag = "",
                deductible = deductible,
                notes = "",
                lineItemsSummary = itemsSummary,
                source = ExpenseSource.AI_SCAN,
                confidenceNote = confidenceNote
            )
        )
    }

    private fun sanitizeAmount(raw: Double): Double =
        if (raw.isFinite()) raw.coerceIn(0.0, MAX_AMOUNT) else 0.0

    private fun roundTwo(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
}
