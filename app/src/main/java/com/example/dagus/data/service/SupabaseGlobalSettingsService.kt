package com.example.dagus.data.service

import android.graphics.Bitmap
import android.util.Base64
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.UserRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

data class GlobalSettingsUserDto(
    val uuid: String,
    val username: String,
    val displayName: String,
    val role: String,
    val plainPassword: String? = null,
    val passwordHash: String? = null,
    val isActive: Boolean = true,
    val updatedAtMillis: Long = 0L
)

data class GlobalSettingsPayload(
    val logoBase64: String? = null,
    val hasExplicitLogoKey: Boolean = false,
    val logoUpdatedAtMillis: Long = 0L,
    val users: List<GlobalSettingsUserDto> = emptyList(),
    val hasExplicitUsersKey: Boolean = false,
    val usersUpdatedAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val rawJson: JSONObject = JSONObject()
)

data class GlobalSettingsRemoteRecord(
    val rowId: String? = null,
    val payloadColumn: String = "notes",
    val payloadIsJsonObject: Boolean = false,
    val rowUpdatedAtMillis: Long = 0L,
    val payload: GlobalSettingsPayload
)

/**
 * Bidirectional synchronization of Web <-> Android global settings stored in Supabase
 * `movimientos_caja` under `type = "SYSTEM_CONFIG"` and `concept = "DAGUS_GLOBAL_SETTINGS"`.
 *
 * Keeps the 7 core POS tables untouched and guarantees 100% compatibility with Web DAGUS POS
 * for:
 *  1) Business Receipt Logo (Base64 compressed to max 260px width)
 *  2) POS Users & Credentials (name, role, username, password; max 2 accounts)
 */
class SupabaseGlobalSettingsService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun isConfigured(settings: StoreSettingsEntity): Boolean =
        SupabaseConfigResolver.resolve(settings) != null

    suspend fun fetchGlobalSettings(settings: StoreSettingsEntity): Result<GlobalSettingsRemoteRecord?> =
        withContext(Dispatchers.IO) {
            if (SupabaseConfigResolver.disableNetworkForTests) {
                return@withContext Result.success(null)
            }
            val creds = SupabaseConfigResolver.resolve(settings)
                ?: return@withContext Result.failure(IllegalStateException("Supabase no configurado"))

            val encodedType = URLEncoder.encode(SYSTEM_CONFIG_TYPE, "UTF-8")
            val encodedConcept = URLEncoder.encode(GLOBAL_SETTINGS_CONCEPT, "UTF-8")
            val url = "${creds.baseUrl}/rest/v1/$TABLE_CASH_MOVEMENTS" +
                "?type=eq.$encodedType&concept=eq.$encodedConcept&select=*&limit=5"

            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .addHeader("apikey", creds.anonKey)
                    .addHeader("Authorization", "Bearer ${creds.anonKey}")
                    .addHeader("Accept", "application/json")
                    .get()
                    .build()

                client.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}: ${body.take(220)}")
                    }
                    val arr = JSONArray(body)
                    if (arr.length() == 0) return@use null
                    // Pick the most recently updated matching SYSTEM_CONFIG row
                    var best: GlobalSettingsRemoteRecord? = null
                    for (i in 0 until arr.length()) {
                        val row = arr.optJSONObject(i) ?: continue
                        val parsed = parseGlobalSettingsRow(row) ?: continue
                        if (best == null || parsed.rowUpdatedAtMillis >= best.rowUpdatedAtMillis) {
                            best = parsed
                        }
                    }
                    best
                }
            }
        }

    suspend fun upsertGlobalSettings(
        settings: StoreSettingsEntity,
        existing: GlobalSettingsRemoteRecord?,
        updatedJson: JSONObject
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (SupabaseConfigResolver.disableNetworkForTests) {
            return@withContext Result.success(false)
        }
        val creds = SupabaseConfigResolver.resolve(settings)
            ?: return@withContext Result.failure(IllegalStateException("Supabase no configurado"))

        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val serializedValue: Any = if (existing?.payloadIsJsonObject == true) {
            updatedJson
        } else {
            updatedJson.toString()
        }

        // Case 1: Update existing row with PATCH
        if (existing != null) {
            val encodedType = URLEncoder.encode(SYSTEM_CONFIG_TYPE, "UTF-8")
            val encodedConcept = URLEncoder.encode(GLOBAL_SETTINGS_CONCEPT, "UTF-8")
            val filterQuery = if (!existing.rowId.isNullOrBlank()) {
                "id=eq.${URLEncoder.encode(existing.rowId, "UTF-8")}"
            } else {
                "type=eq.$encodedType&concept=eq.$encodedConcept"
            }

            val columnsToTry = buildList {
                add(existing.payloadColumn)
                CANDIDATE_JSON_COLUMNS.forEach { if (it !in this) add(it) }
            }

            var lastErr = ""
            for (col in columnsToTry) {
                val bodyObj = JSONObject().apply {
                    put(col, serializedValue)
                }
                val req = Request.Builder()
                    .url("${creds.baseUrl}/rest/v1/$TABLE_CASH_MOVEMENTS?$filterQuery")
                    .addHeader("apikey", creds.anonKey)
                    .addHeader("Authorization", "Bearer ${creds.anonKey}")
                    .addHeader("Prefer", "return=minimal")
                    .patch(bodyObj.toString().toRequestBody(jsonMedia))
                    .build()

                val outcome = runCatching {
                    client.newCall(req).execute().use { resp ->
                        val respBody = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            true
                        } else {
                            lastErr = "HTTP ${resp.code}: ${respBody.take(200)}"
                            if (!isMissingColumnError(resp.code, respBody)) {
                                throw IllegalStateException(lastErr)
                            }
                            false
                        }
                    }
                }
                if (outcome.isFailure) return@withContext Result.failure(outcome.exceptionOrNull()!!)
                if (outcome.getOrNull() == true) return@withContext Result.success(true)
            }
            return@withContext Result.failure(IllegalStateException(lastErr.ifBlank { "No se pudo actualizar $GLOBAL_SETTINGS_CONCEPT" }))
        }

        // Case 2: Insert new SYSTEM_CONFIG row with automatic column fallback
        var lastInsertErr = ""
        for (col in CANDIDATE_JSON_COLUMNS) {
            val bodyObj = JSONObject().apply {
                put("type", SYSTEM_CONFIG_TYPE)
                put("concept", GLOBAL_SETTINGS_CONCEPT)
                put("amount", 0.0)
                put(col, updatedJson.toString())
            }
            val req = Request.Builder()
                .url("${creds.baseUrl}/rest/v1/$TABLE_CASH_MOVEMENTS")
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .addHeader("Prefer", "return=minimal")
                .post(bodyObj.toString().toRequestBody(jsonMedia))
                .build()

            val outcome = runCatching {
                client.newCall(req).execute().use { resp ->
                    val respBody = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        true
                    } else {
                        lastInsertErr = "HTTP ${resp.code}: ${respBody.take(200)}"
                        if (!isMissingColumnError(resp.code, respBody)) {
                            throw IllegalStateException(lastInsertErr)
                        }
                        false
                    }
                }
            }
            if (outcome.isFailure) return@withContext Result.failure(outcome.exceptionOrNull()!!)
            if (outcome.getOrNull() == true) return@withContext Result.success(true)
        }
        Result.failure(IllegalStateException(lastInsertErr.ifBlank { "No se pudo crear $GLOBAL_SETTINGS_CONCEPT" }))
    }

    private fun isMissingColumnError(code: Int, body: String): Boolean {
        if (code != 400 && code != 404 && code != 422) return false
        val lower = body.lowercase(Locale.ROOT)
        return lower.contains("pgrst204") ||
            lower.contains("could not find") ||
            lower.contains("column") ||
            lower.contains("schema cache")
    }

    companion object {
        const val TABLE_CASH_MOVEMENTS = "movimientos_caja"
        const val SYSTEM_CONFIG_TYPE = "SYSTEM_CONFIG"
        const val YAPE_ALERT_TYPE = "YAPE_ALERT"
        const val GLOBAL_SETTINGS_CONCEPT = "DAGUS_GLOBAL_SETTINGS"
        const val MAX_LOGO_WIDTH_PX = 260
        const val MAX_GLOBAL_USERS = 2
        private const val MAX_PNG_BYTES = 45_000

        private val CANDIDATE_JSON_COLUMNS = listOf(
            "notes",
            "description",
            "details",
            "metadata",
            "data",
            "payload",
            "config",
            "reference",
            "observaciones"
        )

        private val LOGO_KEYS = listOf(
            "logoBase64",
            "logo_base64",
            "logo",
            "logoDataUrl",
            "logo_data_url",
            "storeLogo",
            "store_logo",
            "companyLogo",
            "company_logo",
            "businessLogo",
            "business_logo",
            "receiptLogo",
            "receipt_logo"
        )

        /**
         * Returns true if a `movimientos_caja` row is the internal DAGUS global config record
         * and MUST be excluded from all cash register calculations and movement lists.
         */
        fun isSystemConfigCashMovement(type: String?, concept: String?): Boolean {
            val cleanType = type?.trim()?.uppercase(Locale.ROOT).orEmpty()
            val cleanConcept = concept?.trim()?.uppercase(Locale.ROOT).orEmpty()
            return cleanType == SYSTEM_CONFIG_TYPE || cleanConcept == GLOBAL_SETTINGS_CONCEPT
        }

        /**
         * Returns true if a `movimientos_caja` row is a real-time Yape notification alert
         * (`type = "YAPE_ALERT"`), which MUST be excluded from cash register totals so
         * sales paid via Yape are never double-counted.
         */
        fun isYapeAlertCashMovement(type: String?): Boolean {
            return type?.trim()?.uppercase(Locale.ROOT) == YAPE_ALERT_TYPE
        }

        /**
         * Returns true for any internal `movimientos_caja` row (`SYSTEM_CONFIG` or `YAPE_ALERT`)
         * that should be excluded from cash audits (arqueos de caja) and visible movement lists.
         */
        fun isInternalCashMovement(type: String?, concept: String?): Boolean {
            return isSystemConfigCashMovement(type, concept) || isYapeAlertCashMovement(type)
        }

        /**
         * Filters out SYSTEM_CONFIG / DAGUS_GLOBAL_SETTINGS and YAPE_ALERT rows from any list of cash movements.
         */
        fun <T> filterVisibleCashMovements(
            items: List<T>,
            typeSelector: (T) -> String?,
            conceptSelector: (T) -> String?
        ): List<T> = items.filterNot { isInternalCashMovement(typeSelector(it), conceptSelector(it)) }

        /**
         * Scales any business logo bitmap to at most 260px width (preserving aspect ratio)
         * and encodes it as a compact data URI (`data:image/png;base64,...` or JPEG fallback
         * when PNG exceeds 45 KB) suitable for JSON storage in `DAGUS_GLOBAL_SETTINGS`.
         */
        fun compressLogoBitmapToBase64(bitmap: Bitmap): Pair<ByteArray, String> {
            val targetBitmap = if (bitmap.width > MAX_LOGO_WIDTH_PX) {
                val ratio = MAX_LOGO_WIDTH_PX.toFloat() / bitmap.width.toFloat()
                val targetHeight = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, MAX_LOGO_WIDTH_PX, targetHeight, true)
            } else {
                bitmap
            }
            return try {
                val pngOut = ByteArrayOutputStream()
                targetBitmap.compress(Bitmap.CompressFormat.PNG, 92, pngOut)
                val pngBytes = pngOut.toByteArray()
                if (pngBytes.size <= MAX_PNG_BYTES) {
                    val dataUri = "data:image/png;base64," + Base64.encodeToString(pngBytes, Base64.NO_WRAP)
                    pngBytes to dataUri
                } else {
                    val jpgOut = ByteArrayOutputStream()
                    targetBitmap.compress(Bitmap.CompressFormat.JPEG, 82, jpgOut)
                    val jpgBytes = jpgOut.toByteArray()
                    val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(jpgBytes, Base64.NO_WRAP)
                    jpgBytes to dataUri
                }
            } finally {
                if (targetBitmap !== bitmap) {
                    targetBitmap.recycle()
                }
            }
        }

        /**
         * Decodes either a `data:image/...;base64,<payload>` URI or raw Base64 image string to bytes.
         */
        fun decodeLogoBase64ToBytes(rawLogo: String?): ByteArray? {
            val clean = rawLogo?.trim().orEmpty()
            if (clean.isEmpty()) return null
            if (clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true)
            ) {
                return null
            }
            val base64Part = if (clean.startsWith("data:", ignoreCase = true)) {
                val commaIdx = clean.indexOf(',')
                if (commaIdx < 0) return null
                clean.substring(commaIdx + 1).trim()
            } else {
                clean
            }
            if (base64Part.length < 16) return null
            return runCatching {
                val decoded = Base64.decode(base64Part, Base64.DEFAULT)
                decoded.takeIf { it.isNotEmpty() }
            }.getOrNull()
        }

        fun parseGlobalSettingsRow(row: JSONObject): GlobalSettingsRemoteRecord? {
            val rowId = when {
                row.has("id") && !row.isNull("id") -> row.optString("id").trim().takeIf { it.isNotEmpty() }
                row.has("uuid") && !row.isNull("uuid") -> row.optString("uuid").trim().takeIf { it.isNotEmpty() }
                else -> null
            }
            val rowUpdatedAt = extractTimestampMillis(
                row,
                "updated_at", "updatedAt", "created_at", "createdAt", "date", "timestamp"
            )

            // 1. Check known candidate columns first
            for (col in CANDIDATE_JSON_COLUMNS) {
                if (!row.has(col) || row.isNull(col)) continue
                val extracted = extractJsonObjectFromValue(row.opt(col))
                if (extracted != null) {
                    return GlobalSettingsRemoteRecord(
                        rowId = rowId,
                        payloadColumn = col,
                        payloadIsJsonObject = extracted.second,
                        rowUpdatedAtMillis = rowUpdatedAt,
                        payload = parseGlobalSettingsJson(extracted.first, rowUpdatedAt)
                    )
                }
            }

            // 2. Fallback: scan any remaining column containing a JSON object
            val keys = row.keys()
            while (keys.hasNext()) {
                val col = keys.next()
                if (col in setOf("id", "uuid", "type", "concept", "amount", "created_at", "updated_at")) continue
                if (row.isNull(col)) continue
                val extracted = extractJsonObjectFromValue(row.opt(col))
                if (extracted != null) {
                    return GlobalSettingsRemoteRecord(
                        rowId = rowId,
                        payloadColumn = col,
                        payloadIsJsonObject = extracted.second,
                        rowUpdatedAtMillis = rowUpdatedAt,
                        payload = parseGlobalSettingsJson(extracted.first, rowUpdatedAt)
                    )
                }
            }

            // Row exists with empty JSON payload
            return GlobalSettingsRemoteRecord(
                rowId = rowId,
                payloadColumn = "notes",
                payloadIsJsonObject = false,
                rowUpdatedAtMillis = rowUpdatedAt,
                payload = GlobalSettingsPayload(updatedAtMillis = rowUpdatedAt, rawJson = JSONObject())
            )
        }

        private fun extractJsonObjectFromValue(value: Any?): Pair<JSONObject, Boolean>? {
            return when (value) {
                is JSONObject -> value to true
                is String -> {
                    val trimmed = value.trim()
                    if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                        runCatching { JSONObject(trimmed) to false }.getOrNull()
                    } else null
                }
                else -> null
            }
        }

        fun parseGlobalSettingsJson(json: JSONObject, rowUpdatedAt: Long = 0L): GlobalSettingsPayload {
            val payloadUpdatedAt = extractTimestampMillis(json, "updatedAt", "updated_at", "timestamp")
                .takeIf { it > 0L } ?: rowUpdatedAt

            // Extract logo from top-level or nested containers (`business`, `company`, `store`, `settings`)
            var logoValue: String? = null
            var hasExplicitLogoKey = false
            val containers = buildList {
                add(json)
                listOf("business", "company", "store", "settings", "config").forEach { nested ->
                    json.optJSONObject(nested)?.let { add(it) }
                }
            }
            for (container in containers) {
                for (key in LOGO_KEYS) {
                    if (container.has(key)) {
                        hasExplicitLogoKey = true
                        val candidate = container.optString(key, "").trim()
                        if (candidate.isNotEmpty() && !candidate.equals("null", ignoreCase = true)) {
                            logoValue = candidate
                            break
                        }
                    }
                }
                if (logoValue != null) break
            }
            val logoUpdatedAt = extractTimestampMillis(
                json, "logoUpdatedAt", "logo_updated_at", "updatedAt", "updated_at"
            ).takeIf { it > 0L } ?: payloadUpdatedAt

            // Extract users array (max 2 accounts)
            val usersKey = listOf("users", "usuarios", "posUsers", "pos_users")
                .firstOrNull { json.has(it) && json.optJSONArray(it) != null }
            val hasExplicitUsersKey = usersKey != null
            val usersArr = usersKey?.let { json.optJSONArray(it) }
            val parsedUsers = mutableListOf<GlobalSettingsUserDto>()
            if (usersArr != null) {
                for (i in 0 until usersArr.length()) {
                    if (parsedUsers.size >= MAX_GLOBAL_USERS) break
                    val u = usersArr.optJSONObject(i) ?: continue
                    val username = firstNonBlank(u, "username", "usuario", "user", "login")
                        ?.lowercase(Locale.ROOT)
                        ?: continue
                    val displayName = firstNonBlank(u, "displayName", "display_name", "name", "nombre", "fullName")
                        ?: username
                    val rawRole = firstNonBlank(u, "role", "rol", "profile", "perfil") ?: "CAJERO"
                    val normalizedRole = UserRole.fromCode(rawRole).name
                    val rawUuid = firstNonBlank(u, "uuid", "id")
                        ?: UUID.nameUUIDFromBytes("dagus-user-$username".toByteArray(Charsets.UTF_8)).toString()
                    val plainPassword = firstNonBlank(u, "password", "clave", "pass", "pin")
                        ?.takeUnless { isHashedPasswordFormat(it) }
                    val passwordHash = firstNonBlank(u, "password_hash", "passwordHash", "hash")
                        ?: firstNonBlank(u, "password", "clave")?.takeIf { isHashedPasswordFormat(it) }
                    val isActive = when {
                        u.has("isActive") -> u.optBoolean("isActive", true)
                        u.has("is_active") -> u.optBoolean("is_active", true)
                        u.has("active") -> u.optBoolean("active", true)
                        u.has("activo") -> u.optBoolean("activo", true)
                        else -> true
                    }
                    val uUpdatedAt = extractTimestampMillis(u, "updatedAt", "updated_at")
                        .takeIf { it > 0L } ?: payloadUpdatedAt

                    parsedUsers.add(
                        GlobalSettingsUserDto(
                            uuid = rawUuid,
                            username = username,
                            displayName = displayName,
                            role = normalizedRole,
                            plainPassword = plainPassword,
                            passwordHash = passwordHash,
                            isActive = isActive,
                            updatedAtMillis = uUpdatedAt
                        )
                    )
                }
            }
            val usersUpdatedAt = extractTimestampMillis(
                json, "usersUpdatedAt", "users_updated_at", "updatedAt", "updated_at"
            ).takeIf { it > 0L } ?: payloadUpdatedAt

            return GlobalSettingsPayload(
                logoBase64 = logoValue,
                hasExplicitLogoKey = hasExplicitLogoKey,
                logoUpdatedAtMillis = logoUpdatedAt,
                users = parsedUsers,
                hasExplicitUsersKey = hasExplicitUsersKey,
                usersUpdatedAtMillis = usersUpdatedAt,
                updatedAtMillis = payloadUpdatedAt,
                rawJson = JSONObject(json.toString())
            )
        }

        /**
         * Merges updated logo and/or user list into the existing `DAGUS_GLOBAL_SETTINGS` JSON
         * without clobbering any other settings managed by Web DAGUS POS.
         */
        fun buildMergedGlobalSettingsJson(
            existingPayload: GlobalSettingsPayload?,
            updateLogo: Boolean = false,
            newLogoBase64: String? = null,
            updateUsers: Boolean = false,
            localUsers: List<PosUserEntity> = emptyList(),
            plainPasswordsByUuidOrUsername: Map<String, String> = emptyMap(),
            nowMillis: Long = System.currentTimeMillis()
        ): JSONObject {
            val base = existingPayload?.rawJson?.let { JSONObject(it.toString()) } ?: JSONObject()

            if (updateLogo) {
                val cleanLogo = newLogoBase64?.trim().orEmpty()
                base.put("logo", cleanLogo)
                base.put("logoBase64", cleanLogo)
                base.put("logoUpdatedAt", nowMillis)
            }

            if (updateUsers) {
                val existingByUuid = existingPayload?.users?.associateBy { it.uuid }.orEmpty()
                val existingByUsername = existingPayload?.users?.associateBy { it.username.lowercase(Locale.ROOT) }.orEmpty()

                val usersArray = JSONArray()
                localUsers.take(MAX_GLOBAL_USERS).forEach { user ->
                    val existingRemote = existingByUuid[user.uuid]
                        ?: existingByUsername[user.username.lowercase(Locale.ROOT)]
                    val explicitPlain = plainPasswordsByUuidOrUsername[user.uuid]
                        ?: plainPasswordsByUuidOrUsername[user.username.lowercase(Locale.ROOT)]
                    // Preserve remote plain password only if it still matches this user's local hash
                    val preservedRemotePlain = existingRemote?.plainPassword?.takeIf { candidate ->
                        PasswordSecurity.verifyPassword(candidate, user.passwordHash)
                    }
                    val resolvedPlain = explicitPlain ?: preservedRemotePlain

                    val uObj = JSONObject().apply {
                        put("id", user.uuid)
                        put("uuid", user.uuid)
                        put("username", user.username)
                        put("displayName", user.displayName)
                        put("name", user.displayName)
                        put("role", user.role)
                        put("password_hash", user.passwordHash)
                        put("passwordHash", user.passwordHash)
                        if (!resolvedPlain.isNullOrEmpty()) {
                            put("password", resolvedPlain)
                        }
                        put("isActive", user.isActive)
                        put("is_active", user.isActive)
                        put("updatedAt", user.updatedAtMillis.takeIf { it > 0L } ?: nowMillis)
                    }
                    usersArray.put(uObj)
                }
                base.put("users", usersArray)
                base.put("usersUpdatedAt", nowMillis)
            }

            base.put("updatedAt", nowMillis)
            return base
        }

        private fun isHashedPasswordFormat(value: String): Boolean {
            val clean = value.trim()
            return clean.startsWith("pbkdf2_sha256$", ignoreCase = true) ||
                clean.startsWith("sha256$", ignoreCase = true) ||
                clean.startsWith("\$2a\$") ||
                clean.startsWith("\$2b\$")
        }

        private fun firstNonBlank(obj: JSONObject, vararg keys: String): String? {
            for (k in keys) {
                if (!obj.has(k) || obj.isNull(k)) continue
                val v = obj.optString(k, "").trim()
                if (v.isNotEmpty() && !v.equals("null", ignoreCase = true)) return v
            }
            return null
        }

        private fun extractTimestampMillis(obj: JSONObject, vararg keys: String): Long {
            for (k in keys) {
                if (!obj.has(k) || obj.isNull(k)) continue
                val raw = obj.opt(k)
                when (raw) {
                    is Number -> {
                        val v = raw.toLong()
                        if (v > 0L) return if (v < 10_000_000_000L) v * 1000L else v
                    }
                    is String -> {
                        val s = raw.trim()
                        val numeric = s.toLongOrNull()
                        if (numeric != null && numeric > 0L) {
                            return if (numeric < 10_000_000_000L) numeric * 1000L else numeric
                        }
                        val parsedIso = parseIsoTimestamp(s)
                        if (parsedIso > 0L) return parsedIso
                    }
                }
            }
            return 0L
        }

        private fun parseIsoTimestamp(raw: String): Long {
            if (raw.length < 10) return 0L
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd HH:mm:ss"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    val fmt = SimpleDateFormat(pattern, Locale.US)
                    fmt.timeZone = TimeZone.getTimeZone("UTC")
                    fmt.parse(raw)?.time ?: 0L
                }.getOrDefault(0L)
                if (parsed > 0L) return parsed
            }
            return 0L
        }
    }
}
