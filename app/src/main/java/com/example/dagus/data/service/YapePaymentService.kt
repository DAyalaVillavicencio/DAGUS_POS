package com.example.dagus.data.service

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.example.dagus.data.local.DagusDatabase
import com.example.dagus.data.local.StoreSettingsEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

data class YapePaymentAlert(
    val id: String,
    val sender: String,
    val amount: Double,
    val rawText: String,
    val timestampMillis: Long,
    val formattedDateTime: String,
    val applied: Boolean = false
) {
    fun formattedAmount(): String = String.format(Locale.US, "%.2f", amount)

    fun bannerTitle(): String = "💰 Yape recibido: S/ ${formattedAmount()} — $sender"

    fun semanticFingerprint(): String {
        val normalizedSender = sender.trim().lowercase(Locale.ROOT)
        val bucket = timestampMillis / 30_000L
        return "$normalizedSender|${formattedAmount()}|$bucket"
    }
}

/**
 * In-process event bus so Yape payments captured on THIS phone surface instantly
 * in DAGUS POS without waiting for network round-trips, while Supabase Realtime
 * delivers the same alert to every other phone/tablet/Web client.
 */
object YapeAlertBus {
    private val _events = MutableSharedFlow<YapePaymentAlert>(extraBufferCapacity = 16)
    val events: SharedFlow<YapePaymentAlert> = _events.asSharedFlow()

    fun emit(alert: YapePaymentAlert) {
        _events.tryEmit(alert)
    }
}

data class YapeLastSendStatus(
    val isSuccess: Boolean,
    val summary: String,
    val errorDetail: String? = null,
    val timestampLabel: String = ""
)

/**
 * Stores user preference, mirrored Supabase credentials, and last send diagnostics for the
 * Yape Notification Detector so the background NotificationListenerService always has direct
 * access to credentials and reports live status into Settings.
 */
object YapeDetectorPreferences {
    private const val PREFS_NAME = "dagus_yape_detector_prefs"
    private const val KEY_ENABLED = "yape_detector_enabled"
    private const val KEY_VOICE_READOUT_ENABLED = "yape_voice_readout_enabled"
    private const val KEY_SUPABASE_URL = "mirrored_supabase_url"
    private const val KEY_SUPABASE_ANON_KEY = "mirrored_supabase_anon_key"
    private const val KEY_LAST_SEND_OK = "last_send_ok"
    private const val KEY_LAST_SEND_SUMMARY = "last_send_summary"
    private const val KEY_LAST_SEND_ERROR = "last_send_error"
    private const val KEY_LAST_SEND_TIME = "last_send_time"

    private val _lastSendStatusFlow = MutableStateFlow<YapeLastSendStatus?>(null)
    val lastSendStatusFlow: StateFlow<YapeLastSendStatus?> = _lastSendStatusFlow.asStateFlow()

    fun isNotificationAccessGranted(context: Context): Boolean {
        return runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        }.getOrDefault(false)
    }

    fun isUserEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENABLED, true)
    }

    fun setUserEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun isActive(context: Context): Boolean =
        isNotificationAccessGranted(context) && isUserEnabled(context)

    fun isVoiceReadoutEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_VOICE_READOUT_ENABLED, true)
    }

    fun setVoiceReadoutEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_VOICE_READOUT_ENABLED, enabled).apply()
    }

    fun saveSupabaseCredentials(context: Context, url: String, anonKey: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SUPABASE_URL, url.trim())
            .putString(KEY_SUPABASE_ANON_KEY, anonKey.trim())
            .apply()
    }

    fun loadSupabaseCredentials(context: Context): Pair<String, String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val url = prefs.getString(KEY_SUPABASE_URL, null)?.trim().orEmpty()
        val key = prefs.getString(KEY_SUPABASE_ANON_KEY, null)?.trim().orEmpty()
        return url to key
    }

    fun saveLastSendStatus(context: Context, status: YapeLastSendStatus) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_LAST_SEND_OK, status.isSuccess)
            .putString(KEY_LAST_SEND_SUMMARY, status.summary)
            .putString(KEY_LAST_SEND_ERROR, status.errorDetail.orEmpty())
            .putString(KEY_LAST_SEND_TIME, status.timestampLabel)
            .apply()
        _lastSendStatusFlow.value = status
    }

    fun loadLastSendStatus(context: Context): YapeLastSendStatus? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val summary = prefs.getString(KEY_LAST_SEND_SUMMARY, null)?.trim().orEmpty()
        if (summary.isEmpty()) return _lastSendStatusFlow.value
        val loaded = YapeLastSendStatus(
            isSuccess = prefs.getBoolean(KEY_LAST_SEND_OK, false),
            summary = summary,
            errorDetail = prefs.getString(KEY_LAST_SEND_ERROR, null)?.trim()?.takeIf { it.isNotEmpty() },
            timestampLabel = prefs.getString(KEY_LAST_SEND_TIME, null)?.trim().orEmpty()
        )
        if (_lastSendStatusFlow.value == null) {
            _lastSendStatusFlow.value = loaded
        }
        return loaded
    }
}

/**
 * Regex parser and JSON serializer for official Yape Peru (`com.bcp.innovacxion.yapeapp`)
 * incoming payment notifications and Supabase `movimientos_caja` (`type = "YAPE_ALERT"`) rows.
 */
object YapePaymentParser {
    const val YAPE_PACKAGE_NAME = "com.bcp.innovacxion.yapeapp"
    const val YAPE_ALERT_TYPE = "YAPE_ALERT"
    const val TABLE_CASH_MOVEMENTS = "movimientos_caja"

    private const val AMOUNT_PATTERN =
        """([0-9]{1,3}(?:,[0-9]{3})*(?:[.,][0-9]{1,2})?|[0-9]+(?:[.,][0-9]{1,2})?)"""

    // Pattern 1: "Juan Perez te envió un pago por S/ 45.00" / "Yape! Maria te envió S/ 20.50" / "Luis te yapeó S/ 10"
    private val PATTERN_SENDER_SENT_PAYMENT = Regex(
        """(?:^|(?:¡?\s*Yape!?\s+|¡?\s*Confirmaci[oó]n[^:]*:\s*))([A-Za-zÁÉÍÓÚáéíóúÑñÜü0-9.'&\- ]{2,80}?)\s+te\s+(?:envi[oó]|yape[oó])(?:\s+un\s+(?:pago|yapeo|monto))?(?:\s+por)?\s*S/\.?\s*$AMOUNT_PATTERN""",
        RegexOption.IGNORE_CASE
    )

    // Pattern 2: "Recibiste un yapeo de Carlos Mendoza por S/ 18.50" / "Recibiste un pago de Ana por S/ 30"
    private val PATTERN_RECEIVED_FROM_SENDER = Regex(
        """recibiste\s+(?:un\s+)?(?:yapeo|pago|transferencia)\s+de\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü0-9.'&\- ]{2,80}?)\s+(?:por\s+)?S/\.?\s*$AMOUNT_PATTERN""",
        RegexOption.IGNORE_CASE
    )

    // Pattern 3: "Recibiste S/ 25.00 de Ana Torres" / "Recibiste un yapeo de S/ 25.00 de Ana Torres"
    private val PATTERN_RECEIVED_AMOUNT_FROM_SENDER = Regex(
        """recibiste(?:\s+un\s+(?:yapeo|pago|transferencia))?(?:\s+(?:de|por))?\s*S/\.?\s*$AMOUNT_PATTERN\s+de\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü0-9.'&\- ]{2,80}?)(?:\.|!|,|\s+el\s+c[oó]d|$)""",
        RegexOption.IGNORE_CASE
    )

    // Pattern 4: Fallback if title is sender or generic and body has "S/ XX.XX" alongside incoming cue
    private val PATTERN_INCOMING_CUE = Regex(
        """(te\s+envi[oó]|te\s+yape[oó]|recibiste\s+(?:un\s+)?(?:yapeo|pago|S/)|yapeo\s+recibido|pago\s+recibido)""",
        RegexOption.IGNORE_CASE
    )

    private val PATTERN_OUTGOING_OR_PROMO = Regex(
        """(yapeaste|enviaste|pagaste|realizaste\s+un\s+pago|compraste|recargaste|c[oó]digo\s+de\s+verificaci[oó]n|clave\s+din[aá]mica)""",
        RegexOption.IGNORE_CASE
    )

    private val PATTERN_SOLES_AMOUNT = Regex("""S/\.?\s*$AMOUNT_PATTERN""", RegexOption.IGNORE_CASE)

    fun parseNotification(
        packageName: String?,
        title: String?,
        text: String?,
        bigText: String? = null,
        timestampMillis: Long = System.currentTimeMillis()
    ): YapePaymentAlert? {
        if (packageName?.trim() != YAPE_PACKAGE_NAME) return null

        val cleanTitle = title.orEmpty().trim()
        val body = bigText?.trim().orEmpty().ifBlank { text.orEmpty().trim() }
        if (body.isEmpty() && cleanTitle.isEmpty()) return null

        val combinedRaw = when {
            body.isNotEmpty() && cleanTitle.isNotEmpty() && !body.contains(cleanTitle, ignoreCase = true) ->
                "$cleanTitle: $body"
            body.isNotEmpty() -> body
            else -> cleanTitle
        }

        val hasIncomingCue = PATTERN_INCOMING_CUE.containsMatchIn(combinedRaw)
        if (!hasIncomingCue) return null
        if (PATTERN_OUTGOING_OR_PROMO.containsMatchIn(combinedRaw)) return null

        val candidates = listOf(body, combinedRaw, cleanTitle).filter { it.isNotBlank() }

        var extractedSender: String? = null
        var extractedAmount: Double? = null

        for (candidate in candidates) {
            PATTERN_SENDER_SENT_PAYMENT.find(candidate)?.let { match ->
                val senderCandidate = cleanSenderName(match.groupValues[1])
                val amountCandidate = parseAmount(match.groupValues[2])
                if (amountCandidate != null) {
                    extractedSender = senderCandidate
                    extractedAmount = amountCandidate
                }
            }
            if (extractedAmount != null) break

            PATTERN_RECEIVED_FROM_SENDER.find(candidate)?.let { match ->
                val senderCandidate = cleanSenderName(match.groupValues[1])
                val amountCandidate = parseAmount(match.groupValues[2])
                if (amountCandidate != null) {
                    extractedSender = senderCandidate
                    extractedAmount = amountCandidate
                }
            }
            if (extractedAmount != null) break

            PATTERN_RECEIVED_AMOUNT_FROM_SENDER.find(candidate)?.let { match ->
                val amountCandidate = parseAmount(match.groupValues[1])
                val senderCandidate = cleanSenderName(match.groupValues[2])
                if (amountCandidate != null) {
                    extractedSender = senderCandidate
                    extractedAmount = amountCandidate
                }
            }
            if (extractedAmount != null) break
        }

        // Last-resort incoming match: incoming cue + S/ amount present, sender defaults to "Cliente Yape"
        if (extractedAmount == null) {
            val amountMatch = PATTERN_SOLES_AMOUNT.find(combinedRaw) ?: return null
            extractedAmount = parseAmount(amountMatch.groupValues[1]) ?: return null
            extractedSender = "Cliente Yape"
        }

        val finalAmount = extractedAmount
        val finalSender = extractedSender?.takeIf { it.isNotBlank() } ?: "Cliente Yape"

        return YapePaymentAlert(
            id = "local-${UUID.randomUUID()}",
            sender = finalSender,
            amount = finalAmount,
            rawText = body.ifBlank { combinedRaw },
            timestampMillis = timestampMillis,
            formattedDateTime = formatTimestamp(timestampMillis),
            applied = false
        )
    }

    internal fun parseAmount(raw: String): Double? {
        val cleaned = raw.trim().replace(" ", "")
        if (cleaned.isEmpty()) return null

        val normalized = when {
            cleaned.contains(",") && cleaned.contains(".") -> {
                // Standard Peru format: "1,250.50" -> comma is thousands separator
                cleaned.replace(",", "")
            }
            cleaned.contains(",") -> {
                val afterComma = cleaned.substringAfterLast(",")
                if (afterComma.length <= 2) {
                    // Decimal comma: "45,50" -> "45.50"
                    cleaned.replace(",", ".")
                } else {
                    // Thousands comma without decimals: "1,250" -> "1250"
                    cleaned.replace(",", "")
                }
            }
            else -> cleaned
        }

        val parsed = normalized.toDoubleOrNull() ?: return null
        if (parsed <= 0.0 || parsed.isNaN() || parsed.isInfinite() || parsed > 1_000_000.0) {
            return null
        }
        return BigDecimal.valueOf(parsed).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    internal fun cleanSenderName(raw: String): String {
        var name = raw.trim()
        val prefixes = listOf(
            "¡Yape!",
            "Yape!",
            "Yape:",
            "Confirmación de Pago:",
            "Confirmacion de Pago:",
            "Confirmación de Pago",
            "Confirmacion de Pago",
            "¡Recibiste un yapeo!:",
            "Recibiste un yapeo:"
        )
        for (prefix in prefixes) {
            if (name.startsWith(prefix, ignoreCase = true)) {
                name = name.substring(prefix.length).trim()
            }
        }
        name = name.trim(':', '-', '!', '¡', '.', ',', ' ')
            .replace(Regex("""\s+"""), " ")
        return name.ifBlank { "Cliente Yape" }
    }

    fun formatTimestamp(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return fmt.format(Date(timestampMillis))
    }

    /**
     * Builds the exact JSON payload required for the `concept` column of `movimientos_caja`:
     * `{"sender": "<nombre>", "amount": <monto>, "raw": "<texto_notificacion>", "applied": false}`
     */
    fun buildConceptJson(alert: YapePaymentAlert): String {
        val roundedAmount = BigDecimal.valueOf(alert.amount).setScale(2, RoundingMode.HALF_UP).toDouble()
        return JSONObject().apply {
            put("sender", alert.sender)
            put("amount", roundedAmount)
            put("raw", alert.rawText)
            put("applied", alert.applied)
            put("timestamp", alert.formattedDateTime)
            put("timestamp_ms", alert.timestampMillis)
        }.toString()
    }

    /**
     * Parses a Supabase `movimientos_caja` row (from Realtime `postgres_changes` or REST GET)
     * into a [YapePaymentAlert] when `type == "YAPE_ALERT"`.
     */
    fun parseSupabaseRow(row: JSONObject): YapePaymentAlert? {
        val rowType = row.optString("type").trim()
        if (!rowType.equals(YAPE_ALERT_TYPE, ignoreCase = true)) return null

        val rowId = when {
            row.has("id") && !row.isNull("id") -> row.optString("id").trim()
            row.has("uuid") && !row.isNull("uuid") -> row.optString("uuid").trim()
            else -> ""
        }.ifBlank { "remote-${UUID.randomUUID()}" }

        val conceptObj: JSONObject? = when (val rawConcept = row.opt("concept")) {
            is JSONObject -> rawConcept
            is String -> runCatching { JSONObject(rawConcept.trim()) }.getOrNull()
            null -> null
            else -> null
        }

        val sender = conceptObj?.optString("sender")?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }
            ?: "Cliente Yape"
        val conceptAmount = conceptObj?.optDouble("amount", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
        val rowAmount = row.optDouble("amount", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
        val amount = conceptAmount ?: rowAmount ?: return null
        val roundedAmount = BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).toDouble()

        val rawText = conceptObj?.optString("raw")?.trim().orEmpty()
            .ifBlank { row.optString("concept").trim() }
        val applied = conceptObj?.optBoolean("applied", false) ?: false

        val tsMillis = extractRowTimestampMillis(conceptObj, row)
        val formattedTime = conceptObj?.optString("timestamp")?.trim()?.takeIf { it.isNotEmpty() }
            ?: formatTimestamp(tsMillis)

        return YapePaymentAlert(
            id = rowId,
            sender = sender,
            amount = roundedAmount,
            rawText = rawText,
            timestampMillis = tsMillis,
            formattedDateTime = formattedTime,
            applied = applied
        )
    }

    private fun extractRowTimestampMillis(conceptObj: JSONObject?, row: JSONObject): Long {
        val fromConcept = conceptObj?.optLong("timestamp_ms", 0L) ?: 0L
        if (fromConcept > 0L) return fromConcept

        val isoCandidates = listOf(
            row.optString("created_at"),
            row.optString("createdAt"),
            row.optString("date"),
            row.optString("timestamp")
        )
        for (raw in isoCandidates) {
            val parsed = parseIsoTimestamp(raw.trim())
            if (parsed > 0L) return parsed
        }
        return System.currentTimeMillis()
    }

    private fun parseIsoTimestamp(raw: String): Long {
        if (raw.length < 10) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US)
                if (pattern.endsWith("'Z'") || pattern == "yyyy-MM-dd HH:mm:ss") {
                    fmt.timeZone = TimeZone.getTimeZone("UTC")
                }
                fmt.parse(raw)?.time ?: 0L
            }.getOrDefault(0L)
            if (parsed > 0L) return parsed
        }
        return 0L
    }
}

/**
 * Inserts and queries `YAPE_ALERT` records in the existing Supabase `movimientos_caja` table
 * without creating any new database tables.
 */
class SupabaseYapeAlertService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun buildInsertPayload(
        alert: YapePaymentAlert,
        userId: String? = null,
        includeUserId: Boolean = true
    ): JSONObject {
        val roundedAmount = BigDecimal.valueOf(alert.amount).setScale(2, RoundingMode.HALF_UP).toDouble()
        return JSONObject().apply {
            put("type", YapePaymentParser.YAPE_ALERT_TYPE)
            put("amount", roundedAmount)
            put("concept", YapePaymentParser.buildConceptJson(alert))
            if (includeUserId) {
                val cleanUserId = userId?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanUserId != null) {
                    put("user_id", cleanUserId)
                } else {
                    put("user_id", JSONObject.NULL)
                }
            }
        }
    }

    /**
     * Resolves Supabase credentials from persistent app config (Room StoreSettings + mirrored
     * SharedPreferences, falling back to default project credentials), attaches the current
     * session user_id (or null), inserts into `public.movimientos_caja`, and records the exact
     * diagnostic status so both the background NotificationListenerService and the Settings
     * test button share 100% identical logic.
     */
    suspend fun sendYapeAlertFromContext(
        context: Context,
        alert: YapePaymentAlert,
        settingsOverride: StoreSettingsEntity? = null
    ): Result<YapePaymentAlert> = withContext(Dispatchers.IO) {
        val roomSettings = settingsOverride ?: runCatching {
            DagusDatabase.getInstance(context.applicationContext).dagusDao().getSettings()
        }.getOrNull() ?: StoreSettingsEntity()

        val (mirroredUrl, mirroredKey) = YapeDetectorPreferences.loadSupabaseCredentials(context.applicationContext)
        val effectiveSettings = roomSettings.copy(
            supabaseUrl = roomSettings.supabaseUrl.trim().ifBlank { mirroredUrl },
            supabaseAnonKey = roomSettings.supabaseAnonKey.trim().ifBlank { mirroredKey }
        )

        val persistedSession = SessionPersistenceStore.load(context.applicationContext)
        val currentUserId = persistedSession?.userUuid?.trim()?.takeIf { it.isNotEmpty() }

        val result = insertYapeAlert(
            settings = effectiveSettings,
            alert = alert,
            userId = currentUserId
        )

        val timeLabel = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        if (result.isSuccess) {
            YapeDetectorPreferences.saveLastSendStatus(
                context.applicationContext,
                YapeLastSendStatus(
                    isSuccess = true,
                    summary = "Último envío: OK (S/ ${alert.formattedAmount()})",
                    errorDetail = null,
                    timestampLabel = timeLabel
                )
            )
        } else {
            val errMsg = result.exceptionOrNull()?.localizedMessage?.trim().orEmpty()
                .ifBlank { "Error desconocido al enviar a Supabase" }
            YapeDetectorPreferences.saveLastSendStatus(
                context.applicationContext,
                YapeLastSendStatus(
                    isSuccess = false,
                    summary = "Último envío: ERROR (S/ ${alert.formattedAmount()})",
                    errorDetail = errMsg,
                    timestampLabel = timeLabel
                )
            )
        }
        result
    }

    suspend fun insertYapeAlert(
        settings: StoreSettingsEntity,
        alert: YapePaymentAlert,
        userId: String? = null
    ): Result<YapePaymentAlert> = withContext(Dispatchers.IO) {
        if (SupabaseConfigResolver.disableNetworkForTests) {
            return@withContext Result.success(alert)
        }
        val creds = SupabaseConfigResolver.resolve(settings)
            ?: return@withContext Result.failure(IllegalStateException("Supabase no configurado (URL/Key vacías o inválidas)"))

        val firstAttempt = executeInsertPost(
            creds = creds,
            bodyObj = buildInsertPayload(alert = alert, userId = userId, includeUserId = true),
            alert = alert
        )
        if (firstAttempt.isSuccess) return@withContext firstAttempt

        val firstError = firstAttempt.exceptionOrNull()?.message.orEmpty()
        val lowerErr = firstError.lowercase(Locale.ROOT)

        // If Postgres rejected user_id due to UUID/bigint type or foreign-key constraint, retry with user_id = null
        val isUserIdValueRejected = !userId.isNullOrBlank() && (
            lowerErr.contains("user_id") ||
                lowerErr.contains("22p02") ||
                lowerErr.contains("23503") ||
                lowerErr.contains("invalid input syntax") ||
                lowerErr.contains("foreign key")
            )
        if (isUserIdValueRejected) {
            val nullUserRetry = executeInsertPost(
                creds = creds,
                bodyObj = buildInsertPayload(alert = alert, userId = null, includeUserId = true),
                alert = alert
            )
            if (nullUserRetry.isSuccess) return@withContext nullUserRetry

            val secondErrLower = nullUserRetry.exceptionOrNull()?.message.orEmpty().lowercase(Locale.ROOT)
            if (secondErrLower.contains("pgrst204") && secondErrLower.contains("user_id")) {
                return@withContext executeInsertPost(
                    creds = creds,
                    bodyObj = buildInsertPayload(alert = alert, userId = null, includeUserId = false),
                    alert = alert
                )
            }
            return@withContext nullUserRetry
        }

        // If PostgREST schema cache reports column `user_id` doesn't exist, retry without `user_id`
        if (lowerErr.contains("pgrst204") && lowerErr.contains("user_id")) {
            return@withContext executeInsertPost(
                creds = creds,
                bodyObj = buildInsertPayload(alert = alert, userId = null, includeUserId = false),
                alert = alert
            )
        }

        firstAttempt
    }

    private fun executeInsertPost(
        creds: SupabaseCredentials,
        bodyObj: JSONObject,
        alert: YapePaymentAlert
    ): Result<YapePaymentAlert> {
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val url = "${creds.baseUrl}/rest/v1/${YapePaymentParser.TABLE_CASH_MOVEMENTS}"

        return runCatching {
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept-Profile", "public")
                .addHeader("Content-Profile", "public")
                .addHeader("Prefer", "return=representation")
                .post(bodyObj.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(request).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}: ${respBody.ifBlank { resp.message }.take(280)}")
                }
                val parsed = runCatching {
                    val arr = JSONArray(respBody)
                    if (arr.length() > 0) YapePaymentParser.parseSupabaseRow(arr.getJSONObject(0)) else null
                }.getOrNull()
                parsed ?: alert
            }
        }
    }

    suspend fun fetchRecentYapeAlerts(
        settings: StoreSettingsEntity,
        limit: Int = 8
    ): Result<List<YapePaymentAlert>> = withContext(Dispatchers.IO) {
        if (SupabaseConfigResolver.disableNetworkForTests) {
            return@withContext Result.success(emptyList())
        }
        val creds = SupabaseConfigResolver.resolve(settings)
            ?: return@withContext Result.failure(IllegalStateException("Supabase no configurado"))

        val encodedType = URLEncoder.encode(YapePaymentParser.YAPE_ALERT_TYPE, "UTF-8")
        val url = "${creds.baseUrl}/rest/v1/${YapePaymentParser.TABLE_CASH_MOVEMENTS}" +
            "?type=eq.$encodedType&select=*&order=id.desc&limit=$limit"

        runCatching {
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .addHeader("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}: ${respBody.take(220)}")
                }
                val arr = JSONArray(respBody)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        YapePaymentParser.parseSupabaseRow(obj)?.let { add(it) }
                    }
                }
            }
        }
    }
}
