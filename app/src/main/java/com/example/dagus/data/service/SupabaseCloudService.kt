package com.example.dagus.data.service

import com.example.BuildConfig
import com.example.dagus.data.local.CategoryEntity
import com.example.dagus.data.local.CustomerCacheEntity
import com.example.dagus.data.local.DagusDao
import com.example.dagus.data.local.PendingSyncEntity
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.ProductEntity
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.local.SaleEntity
import com.example.dagus.data.local.SaleItemEntity
import com.example.dagus.data.local.StockBatchEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.local.SubcategoryEntity
import com.example.dagus.data.model.SunatTaxCalculator
import com.example.dagus.data.model.TaxAffectation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class SupabaseCredentials(
    val baseUrl: String,
    val anonKey: String,
    val fromEnvSecrets: Boolean,
    val fromDefaultFallback: Boolean = false
)

data class FullCloudSyncResult(
    val synced: Boolean,
    val message: String,
    val pendingRemaining: Int = 0,
    val errorDetail: String? = null
)

private data class TableFetchResult(
    val rows: JSONArray?,
    val httpCode: Int? = null,
    val errorDetail: String? = null
)

private data class MutationResult(
    val ok: Boolean,
    val httpCode: Int? = null,
    val errorDetail: String? = null
)

/**
 * Resolves effective Supabase project URL and Anon Key from:
 * 1) Runtime Settings override (Configuración -> Sincronización Nube) if entered in APK, or
 * 2) BuildConfig env secrets (`VITE_SUPABASE_URL` / `VITE_SUPABASE_ANON_KEY`), or
 * 3) Built-in default project fallback (so APKs built in GitHub Actions sync out-of-the-box).
 * Always enforces HTTPS on public hosts to prevent SSRF or cleartext leakage.
 */
object SupabaseConfigResolver {
    private const val PLACEHOLDER_URL = "MY_SUPABASE_URL"
    private const val PLACEHOLDER_KEY = "MY_SUPABASE_ANON_KEY"
    private val TRAILING_SERVICE_PATH_REGEX = Regex("/(rest|storage|realtime|auth)/v1/?$", RegexOption.IGNORE_CASE)

    const val DEFAULT_SUPABASE_URL = "https://dgpykwgblhrfavzdfswa.supabase.co"
    const val DEFAULT_SUPABASE_ANON_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImRncHlrd2dibGhyZmF2emRmc3dhIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTY1Mjc5MjMsImV4cCI6MjExMjEwMzkyM30.P0wv-RYuhVh1mHunMYuM0dT_7D3qepxMOesPr6TCArY"

    @Volatile
    internal var disableNetworkForTests: Boolean = false

    fun validateHttpsPublicUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "https") return null
        val host = parsed.host.lowercase(Locale.ROOT)
        if (
            host == "localhost" ||
            host == "127.0.0.1" ||
            host == "0.0.0.0" ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            host.startsWith("169.254.") ||
            Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\.").containsMatchIn(host)
        ) {
            return null
        }
        val portSuffix = if (parsed.port != 443) ":${parsed.port}" else ""
        val normalizedPath = parsed.encodedPath
            .replace(TRAILING_SERVICE_PATH_REGEX, "")
            .trimEnd('/')
        return "https://${parsed.host}$portSuffix$normalizedPath"
    }

    fun hasEnvCredentials(): Boolean {
        val envUrl = BuildConfig.VITE_SUPABASE_URL.trim()
        val envKey = BuildConfig.VITE_SUPABASE_ANON_KEY.trim()
        return envUrl.isNotEmpty() &&
            envUrl != PLACEHOLDER_URL &&
            validateHttpsPublicUrl(envUrl) != null &&
            envKey.isNotEmpty() &&
            envKey != PLACEHOLDER_KEY
    }

    fun defaultDisplayUrl(settings: StoreSettingsEntity): String {
        val runtimeUrl = settings.supabaseUrl.trim()
        if (runtimeUrl.isNotEmpty()) {
            return validateHttpsPublicUrl(runtimeUrl) ?: runtimeUrl
        }
        val envUrl = BuildConfig.VITE_SUPABASE_URL.trim()
        if (envUrl.isNotEmpty() && envUrl != PLACEHOLDER_URL) {
            validateHttpsPublicUrl(envUrl)?.let { return it }
        }
        return DEFAULT_SUPABASE_URL
    }

    fun defaultDisplayAnonKey(settings: StoreSettingsEntity): String {
        val runtimeKey = settings.supabaseAnonKey.trim()
        if (runtimeKey.isNotEmpty()) return runtimeKey
        val envKey = BuildConfig.VITE_SUPABASE_ANON_KEY.trim()
        if (envKey.isNotEmpty() && envKey != PLACEHOLDER_KEY) return envKey
        return DEFAULT_SUPABASE_ANON_KEY
    }

    fun resolve(settings: StoreSettingsEntity): SupabaseCredentials? {
        val runtimeUrl = settings.supabaseUrl.trim()
        val runtimeKey = settings.supabaseAnonKey.trim()
        if (runtimeUrl.isNotEmpty() && runtimeKey.isNotEmpty()) {
            val valid = validateHttpsPublicUrl(runtimeUrl) ?: return null
            return SupabaseCredentials(
                baseUrl = valid,
                anonKey = runtimeKey,
                fromEnvSecrets = false,
                fromDefaultFallback = false
            )
        }

        val envUrl = BuildConfig.VITE_SUPABASE_URL.trim()
        val envKey = BuildConfig.VITE_SUPABASE_ANON_KEY.trim()
        if (
            envUrl.isNotEmpty() &&
            envUrl != PLACEHOLDER_URL &&
            envKey.isNotEmpty() &&
            envKey != PLACEHOLDER_KEY
        ) {
            val valid = validateHttpsPublicUrl(envUrl)
            if (valid != null) {
                return SupabaseCredentials(
                    baseUrl = valid,
                    anonKey = envKey,
                    fromEnvSecrets = true,
                    fromDefaultFallback = false
                )
            }
        }

        val defaultValid = validateHttpsPublicUrl(DEFAULT_SUPABASE_URL) ?: return null
        return SupabaseCredentials(
            baseUrl = defaultValid,
            anonKey = DEFAULT_SUPABASE_ANON_KEY,
            fromEnvSecrets = false,
            fromDefaultFallback = true
        )
    }
}

/**
 * Full Supabase PostgREST + Storage client for DAGUS POS.
 * Synchronizes all 7 shared tables (`usuarios_pos`, `categorias`, `subcategorias`,
 * `productos` + variants, `lotes_stock`, `clientes`, `ventas` + items + NV01 correlatives)
 * and uploads product photos to the public `productos-imagenes` Storage bucket.
 */
class SupabaseCloudService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isConfigured(settings: StoreSettingsEntity): Boolean =
        SupabaseConfigResolver.resolve(settings) != null

    // --- Supabase Storage (bucket: productos-imagenes) ---

    suspend fun uploadProductImage(
        localFile: File,
        settings: StoreSettingsEntity
    ): Result<String> = withContext(Dispatchers.IO) {
        val creds = SupabaseConfigResolver.resolve(settings)
            ?: return@withContext Result.failure(IllegalStateException("Supabase no configurado"))
        if (!localFile.exists() || localFile.length() <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Archivo de imagen no encontrado"))
        }
        if (localFile.length() > MAX_IMAGE_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("Imagen excede el límite de 6 MB"))
        }

        val safeName = "prod_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        val uploadUrl = buildStorageUploadUrl(creds.baseUrl, safeName)
        val publicUrl = buildPublicImageUrl(creds.baseUrl, safeName)

        try {
            val bytes = localFile.readBytes()
            val req = Request.Builder()
                .url(uploadUrl)
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .addHeader("x-upsert", "true")
                .addHeader("Content-Type", "image/jpeg")
                .post(bytes.toRequestBody("image/jpeg".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success(publicUrl)
                } else {
                    Result.failure(Exception("Error al subir foto a Storage (HTTP ${resp.code})"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadStoreLogo(
        localFile: File,
        settings: StoreSettingsEntity
    ): Result<String> = withContext(Dispatchers.IO) {
        val creds = SupabaseConfigResolver.resolve(settings)
            ?: return@withContext Result.failure(IllegalStateException("Supabase no configurado"))
        if (!localFile.exists() || localFile.length() <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Archivo de logo no encontrado"))
        }
        if (localFile.length() > MAX_IMAGE_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("Logo excede el límite de 6 MB"))
        }

        val uploadUrl = buildStorageUploadUrl(creds.baseUrl, STORE_LOGO_OBJECT_NAME)
        val publicUrl = buildPublicImageUrl(creds.baseUrl, STORE_LOGO_OBJECT_NAME)

        try {
            val bytes = localFile.readBytes()
            val req = Request.Builder()
                .url(uploadUrl)
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .addHeader("x-upsert", "true")
                .addHeader("Content-Type", "image/png")
                .post(bytes.toRequestBody("image/png".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success(publicUrl)
                } else {
                    Result.failure(Exception("Error al subir logo a Storage (HTTP ${resp.code})"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteStoreLogo(settings: StoreSettingsEntity): Boolean = withContext(Dispatchers.IO) {
        val creds = SupabaseConfigResolver.resolve(settings) ?: return@withContext false
        try {
            val req = Request.Builder()
                .url(buildStorageUploadUrl(creds.baseUrl, STORE_LOGO_OBJECT_NAME))
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .delete()
                .build()
            client.newCall(req).execute().use { it.isSuccessful || it.code == 404 }
        } catch (_: Exception) {
            false
        }
    }

    fun checkRemoteStoreLogoUrl(creds: SupabaseCredentials): String? {
        val publicUrl = buildPublicImageUrl(creds.baseUrl, STORE_LOGO_OBJECT_NAME)
        return try {
            val req = Request.Builder()
                .url(publicUrl)
                .head()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) publicUrl else null
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun buildStorageUploadUrl(baseUrl: String, fileName: String): String =
        "${baseUrl.trimEnd('/')}/storage/v1/object/$STORAGE_BUCKET/$fileName"

    internal fun buildPublicImageUrl(baseUrl: String, fileName: String): String =
        "${baseUrl.trimEnd('/')}/storage/v1/object/public/$STORAGE_BUCKET/$fileName"

    // --- Serialization Helpers (exact schema shared with Web @supabase/supabase-js) ---

    internal fun categoryToJson(cat: CategoryEntity): JSONObject = JSONObject().apply {
        put("id", cat.id)
        put("name", cat.name)
        put("icon_key", cat.iconKey)
        put("updated_at", System.currentTimeMillis())
    }

    internal fun subcategoryToJson(sub: SubcategoryEntity): JSONObject = JSONObject().apply {
        put("id", sub.id)
        put("category_id", sub.categoryId)
        put("name", sub.name)
        put("updated_at", System.currentTimeMillis())
    }

    internal fun productToJson(
        product: ProductEntity,
        variants: List<ProductVariantEntity>
    ): JSONObject = JSONObject().apply {
        put("id", product.id)
        put("name", product.name)
        put("barcode", product.barcode ?: JSONObject.NULL)
        put("category_id", product.categoryId)
        put("subcategory_id", product.subcategoryId ?: JSONObject.NULL)
        put("base_unit_code", product.baseUnitCode)
        put("cost_price", product.costPrice)
        put("min_stock_alert", product.minStockAlert)
        val remoteImg = product.imageUri?.takeIf { it.startsWith("https://", ignoreCase = true) }
        put("image_url", remoteImg ?: JSONObject.NULL)
        put("drawable_key", product.drawableKey ?: JSONObject.NULL)
        put("tracks_expiry", product.tracksExpiry)
        put("has_independent_variant_stock", product.hasIndependentVariantStock)
        put("created_at", product.createdAtMillis)
        put("updated_at", System.currentTimeMillis())
        val vArr = JSONArray()
        variants.forEach { v ->
            vArr.put(
                JSONObject().apply {
                    put("id", v.id)
                    put("name", v.name)
                    put("unit_code", v.unitCode)
                    put("conversion_factor", v.conversionFactor)
                    put("sale_price", v.salePrice)
                    put("barcode", v.barcode ?: JSONObject.NULL)
                    put("is_default", v.isDefault)
                    put("is_service", product.isService)
                    put("tax_type", TaxAffectation.fromCode(product.taxType).name)
                }
            )
        }
        put("variants", vArr)
    }

    internal fun batchToJson(batch: StockBatchEntity): JSONObject = JSONObject().apply {
        put("id", batch.id)
        put("product_id", batch.productId)
        put("variant_id", batch.variantId ?: JSONObject.NULL)
        put("batch_number", batch.batchNumber)
        put("quantity_remaining", batch.quantityRemaining)
        put("expiry_date_epoch_day", batch.expiryDateEpochDay ?: JSONObject.NULL)
        put("received_at", batch.receivedAtMillis)
        put("notes", batch.notes)
        put("updated_at", System.currentTimeMillis())
    }

    internal fun saleToJson(sale: SaleEntity, items: List<SaleItemEntity>): JSONObject = JSONObject().apply {
        put("full_number", sale.fullNumber)
        put("series", sale.series)
        put("correlative", sale.correlative)
        put("document_type_label", sale.documentTypeLabel)
        put("created_at", sale.createdAtMillis)
        put("customer_doc_type", sale.customerDocType)
        put("customer_doc_number", sale.customerDocNumber)
        put("customer_name", sale.customerName)
        put("customer_address", sale.customerAddress)
        put("customer_whatsapp", sale.customerWhatsapp)
        put("payment_method", sale.paymentMethod)
        put("total_amount", sale.totalAmount)
        put("amount_received", sale.amountReceived)
        put("change_given", sale.changeGiven)
        put("attended_by", sale.attendedBy)
        put("notes", sale.notes)
        val iArr = JSONArray()
        items.forEach { item ->
            iArr.put(
                JSONObject().apply {
                    put("product_id", item.productId ?: JSONObject.NULL)
                    put("variant_id", item.variantId ?: JSONObject.NULL)
                    put("description", item.description)
                    put("variant_name", item.variantName ?: JSONObject.NULL)
                    put("unit_code", item.unitCode)
                    put("quantity", item.quantity)
                    put("catalog_unit_price", item.catalogUnitPrice)
                    put("applied_unit_price", item.appliedUnitPrice)
                    put("is_price_edited", item.isPriceEdited)
                    put("is_free_sale", item.isFreeSale)
                    put("conversion_factor", item.conversionFactor)
                    put("subtotal", item.subtotal)
                    put("tax_type", TaxAffectation.fromCode(item.taxType).name)
                    put("igv_amount", item.igvAmount)
                }
            )
        }
        put("items", iArr)
    }

    internal fun customerToJson(customer: CustomerCacheEntity): JSONObject = JSONObject().apply {
        put("doc_type", customer.docType)
        put("doc_number", customer.docNumber)
        put("full_name", customer.fullName)
        put("address", customer.address)
        put("sunat_estado", customer.sunatEstado)
        put("sunat_condicion", customer.sunatCondicion)
        put("whatsapp", customer.whatsapp)
        put("updated_at", customer.updatedAtMillis)
    }

    internal fun userToJson(user: PosUserEntity): JSONObject = JSONObject().apply {
        put("uuid", user.uuid)
        put("username", user.username)
        put("display_name", user.displayName)
        put("role", user.role)
        put("password_hash", user.passwordHash)
        put("is_active", user.isActive)
        put("updated_at", user.updatedAtMillis)
    }

    // --- Generic PostgREST Upsert / Delete / Select ---

    internal fun formatSupabaseHttpError(table: String, httpCode: Int, rawBody: String): String {
        val cleaned = rawBody.trim()
        if (cleaned.isEmpty()) {
            return "Tabla '$table' — HTTP $httpCode (respuesta vacía de Supabase)"
        }
        val parsedSummary = runCatching {
            val obj = JSONObject(cleaned)
            val code = obj.optString("code").trim()
            val message = obj.optString("message").trim()
                .ifEmpty { obj.optString("error_description").trim() }
                .ifEmpty { obj.optString("error").trim() }
            val details = obj.optString("details").trim().takeUnless { it.equals("null", true) }.orEmpty()
            val hint = obj.optString("hint").trim().takeUnless { it.equals("null", true) }.orEmpty()
            buildList {
                if (code.isNotEmpty()) add("[$code]")
                if (message.isNotEmpty()) add(message)
                if (details.isNotEmpty()) add("Detalle: $details")
                if (hint.isNotEmpty()) add("Sugerencia: $hint")
            }.joinToString(" · ")
        }.getOrNull().orEmpty()

        val summary = if (parsedSummary.isNotEmpty()) parsedSummary else cleaned.take(260)
        return "Tabla '$table' — HTTP $httpCode: $summary"
    }

    private suspend fun upsertRecordDetailed(
        table: String,
        onConflictColumn: String,
        payloadJson: String,
        settings: StoreSettingsEntity
    ): MutationResult = withContext(Dispatchers.IO) {
        if (SupabaseConfigResolver.disableNetworkForTests) {
            return@withContext MutationResult(ok = false, errorDetail = "Red deshabilitada en pruebas")
        }
        val creds = SupabaseConfigResolver.resolve(settings)
            ?: return@withContext MutationResult(ok = false, errorDetail = "Credenciales de Supabase no válidas")
        try {
            val encodedConflict = URLEncoder.encode(onConflictColumn, "UTF-8")
            val req = Request.Builder()
                .url("${creds.baseUrl}/rest/v1/$table?on_conflict=$encodedConflict")
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(payloadJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    MutationResult(ok = true, httpCode = resp.code)
                } else {
                    val body = resp.body?.string().orEmpty()
                    MutationResult(
                        ok = false,
                        httpCode = resp.code,
                        errorDetail = formatSupabaseHttpError(table, resp.code, body)
                    )
                }
            }
        } catch (e: Exception) {
            MutationResult(
                ok = false,
                errorDetail = "Tabla '$table' — Error de red (${e.javaClass.simpleName}): ${e.localizedMessage ?: "sin conexión"}"
            )
        }
    }

    suspend fun upsertRecord(
        table: String,
        onConflictColumn: String,
        payloadJson: String,
        settings: StoreSettingsEntity
    ): Boolean = upsertRecordDetailed(table, onConflictColumn, payloadJson, settings).ok

    suspend fun deleteRecord(
        table: String,
        keyColumn: String,
        keyValue: String,
        settings: StoreSettingsEntity
    ): Boolean = withContext(Dispatchers.IO) {
        if (SupabaseConfigResolver.disableNetworkForTests) return@withContext false
        val creds = SupabaseConfigResolver.resolve(settings) ?: return@withContext false
        try {
            val encodedVal = URLEncoder.encode(keyValue, "UTF-8")
            val req = Request.Builder()
                .url("${creds.baseUrl}/rest/v1/$table?$keyColumn=eq.$encodedVal")
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .delete()
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    private fun fetchTableDetailed(
        creds: SupabaseCredentials,
        table: String,
        query: String = "select=*"
    ): TableFetchResult {
        if (SupabaseConfigResolver.disableNetworkForTests) {
            return TableFetchResult(rows = null, errorDetail = "Red deshabilitada en pruebas")
        }
        return try {
            val req = Request.Builder()
                .url("${creds.baseUrl}/rest/v1/$table?$query")
                .addHeader("apikey", creds.anonKey)
                .addHeader("Authorization", "Bearer ${creds.anonKey}")
                .addHeader("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return TableFetchResult(
                        rows = null,
                        httpCode = resp.code,
                        errorDetail = formatSupabaseHttpError(table, resp.code, body)
                    )
                }
                TableFetchResult(rows = JSONArray(body), httpCode = resp.code)
            }
        } catch (e: Exception) {
            TableFetchResult(
                rows = null,
                errorDetail = "Tabla '$table' — Error de red (${e.javaClass.simpleName}): ${e.localizedMessage ?: "sin conexión"}"
            )
        }
    }

    // --- Offline Queue Flush (uploads pending mutations & queued local photos on reconnect) ---

    suspend fun flushPendingOps(dao: DagusDao, settings: StoreSettingsEntity): Int = withContext(Dispatchers.IO) {
        val creds = SupabaseConfigResolver.resolve(settings) ?: return@withContext dao.getPendingSyncOps().size
        val ops = dao.getPendingSyncOps()
        for (op in ops) {
            val ok = when (op.operation) {
                OP_UPLOAD_IMAGE -> handleQueuedImageUpload(dao, op, settings)
                OP_DELETE -> {
                    val keyCol = when (op.tableName) {
                        TABLE_USERS -> "uuid"
                        TABLE_CUSTOMERS -> "doc_number"
                        TABLE_SALES -> "full_number"
                        else -> "id"
                    }
                    deleteRecord(op.tableName, keyCol, op.recordKey, settings)
                }
                else -> {
                    val conflictCol = when (op.tableName) {
                        TABLE_USERS -> "uuid"
                        TABLE_CUSTOMERS -> "doc_number"
                        TABLE_SALES -> "full_number"
                        else -> "id"
                    }
                    upsertRecord(op.tableName, conflictCol, op.payloadJson, settings)
                }
            }
            if (ok) {
                dao.deletePendingSyncById(op.id)
            } else {
                // Stop flushing if connectivity dropped mid-way
                break
            }
        }
        // Also upload any local-only product image files not yet in Supabase Storage
        val localPhotoProducts = dao.getAllProducts().filter { p ->
            val uri = p.imageUri
            !uri.isNullOrBlank() && !uri.startsWith("https://", ignoreCase = true) && File(uri).exists()
        }
        for (prod in localPhotoProducts) {
            val file = File(prod.imageUri!!)
            val uploaded = uploadProductImage(file, settings)
            uploaded.onSuccess { publicUrl ->
                val updated = prod.copy(imageUri = publicUrl)
                dao.updateProduct(updated)
                val variants = dao.getVariantsForProduct(prod.id)
                upsertRecord(TABLE_PRODUCTS, "id", productToJson(updated, variants).toString(), settings)
            }
        }
        dao.getPendingSyncOps().size
    }

    private suspend fun handleQueuedImageUpload(
        dao: DagusDao,
        op: PendingSyncEntity,
        settings: StoreSettingsEntity
    ): Boolean {
        val productId = op.recordKey.toLongOrNull() ?: return true
        val payload = runCatching { JSONObject(op.payloadJson) }.getOrNull() ?: return true
        val localPath = payload.optString("local_path").trim()
        if (localPath.isEmpty()) return true
        val file = File(localPath)
        if (!file.exists()) return true

        val uploaded = uploadProductImage(file, settings).getOrNull() ?: return false
        val prod = dao.getProductById(productId) ?: return true
        val updated = prod.copy(imageUri = uploaded)
        dao.updateProduct(updated)
        val variants = dao.getVariantsForProduct(productId)
        return upsertRecord(TABLE_PRODUCTS, "id", productToJson(updated, variants).toString(), settings)
    }

    // --- Full Bidirectional Cloud Sync across all 7 tables ---

    suspend fun fullSync(dao: DagusDao, settings: StoreSettingsEntity): FullCloudSyncResult =
        withContext(Dispatchers.IO) {
            if (SupabaseConfigResolver.disableNetworkForTests) {
                return@withContext FullCloudSyncResult(
                    synced = false,
                    message = "Modo prueba local",
                    pendingRemaining = dao.getPendingSyncOps().size
                )
            }
            val creds = SupabaseConfigResolver.resolve(settings)
                ?: return@withContext FullCloudSyncResult(
                    synced = false,
                    message = "URL de Supabase inválida (debe iniciar con https:// y ser un dominio público)",
                    pendingRemaining = dao.getPendingSyncOps().size,
                    errorDetail = "Verifica VITE_SUPABASE_URL y VITE_SUPABASE_ANON_KEY en Configuración."
                )

            try {
                val errorDetails = mutableListOf<String>()

                // 1. Flush offline pending operations first
                val pendingAfterFlush = flushPendingOps(dao, settings)

                // 2. Sync categorias
                val catsFetch = fetchTableDetailed(creds, TABLE_CATEGORIES, "select=*&order=id.asc")
                val remoteCats = catsFetch.rows
                    ?: return@withContext FullCloudSyncResult(
                        synced = false,
                        message = "Error al conectar con Supabase${catsFetch.httpCode?.let { " (HTTP $it)" } ?: ""}",
                        pendingRemaining = pendingAfterFlush,
                        errorDetail = catsFetch.errorDetail
                            ?: "No se pudo consultar la tabla '$TABLE_CATEGORIES' en ${creds.baseUrl}"
                    )
                val localCats = dao.getAllCategories()
                val remoteCatIds = mutableSetOf<Long>()
                for (i in 0 until remoteCats.length()) {
                    val obj = remoteCats.getJSONObject(i)
                    val id = obj.optLong("id", 0L)
                    val name = obj.optString("name").trim()
                    if (id > 0L && name.isNotEmpty()) {
                        remoteCatIds.add(id)
                        val entity = CategoryEntity(
                            id = id,
                            name = name,
                            iconKey = obj.optString("icon_key", "store").ifBlank { "store" }
                        )
                        if (dao.getCategoryById(id) != null) dao.updateCategory(entity) else dao.insertCategory(entity)
                    }
                }
                localCats.filter { it.id !in remoteCatIds }.forEach { cat ->
                    val res = upsertRecordDetailed(TABLE_CATEGORIES, "id", categoryToJson(cat).toString(), settings)
                    if (!res.ok && res.errorDetail != null) errorDetails.add(res.errorDetail)
                }

                // 3. Sync subcategorias
                val subsFetch = fetchTableDetailed(creds, TABLE_SUBCATEGORIES, "select=*&order=id.asc")
                if (subsFetch.errorDetail != null) errorDetails.add(subsFetch.errorDetail)
                val remoteSubs = subsFetch.rows
                val localSubs = dao.getAllSubcategories()
                val remoteSubIds = mutableSetOf<Long>()
                if (remoteSubs != null) {
                    for (i in 0 until remoteSubs.length()) {
                        val obj = remoteSubs.getJSONObject(i)
                        val id = obj.optLong("id", 0L)
                        val catId = obj.optLong("category_id", 0L)
                        val name = obj.optString("name").trim()
                        if (id > 0L && catId > 0L && name.isNotEmpty() && dao.getCategoryById(catId) != null) {
                            remoteSubIds.add(id)
                            val entity = SubcategoryEntity(id = id, categoryId = catId, name = name)
                            if (dao.getSubcategoryById(id) != null) dao.updateSubcategory(entity) else dao.insertSubcategory(entity)
                        }
                    }
                }
                localSubs.filter { it.id !in remoteSubIds }.forEach { sub ->
                    val res = upsertRecordDetailed(TABLE_SUBCATEGORIES, "id", subcategoryToJson(sub).toString(), settings)
                    if (!res.ok && res.errorDetail != null) errorDetails.add(res.errorDetail)
                }

                // 4. Sync productos (including variants JSONB)
                val prodsFetch = fetchTableDetailed(creds, TABLE_PRODUCTS, "select=*&order=id.asc")
                if (prodsFetch.errorDetail != null) errorDetails.add(prodsFetch.errorDetail)
                val remoteProds = prodsFetch.rows
                val localProds = dao.getAllProducts()
                val remoteProdIds = mutableSetOf<Long>()
                if (remoteProds != null) {
                    for (i in 0 until remoteProds.length()) {
                        val obj = remoteProds.getJSONObject(i)
                        val id = obj.optLong("id", 0L)
                        val name = obj.optString("name").trim()
                        val catId = obj.optLong("category_id", 0L)
                        if (id <= 0L || name.isEmpty() || dao.getCategoryById(catId) == null) continue
                        remoteProdIds.add(id)

                        val existingLocal = dao.getProductById(id)
                        val remoteImgUrl = obj.optString("image_url").trim()
                            .takeIf { it.startsWith("https://", ignoreCase = true) }
                        val subIdRaw = if (obj.isNull("subcategory_id")) null else obj.optLong("subcategory_id", 0L).takeIf { it > 0L }
                        val validSubId = subIdRaw?.takeIf { dao.getSubcategoryById(it) != null }

                        val variantsArr = obj.optJSONArray("variants")
                        var inferredIsService = false
                        var inferredTaxType = TaxAffectation.GRAVADO.name
                        if (variantsArr != null && variantsArr.length() > 0) {
                            val firstV = variantsArr.getJSONObject(0)
                            inferredIsService = firstV.optBoolean("is_service", false)
                            inferredTaxType = TaxAffectation.fromCode(firstV.optString("tax_type")).name
                        }

                        val entity = ProductEntity(
                            id = id,
                            name = name,
                            barcode = obj.optString("barcode").trim().takeUnless { it.isEmpty() || it.equals("null", true) },
                            categoryId = catId,
                            subcategoryId = validSubId,
                            baseUnitCode = obj.optString("base_unit_code", "NIU").ifBlank { "NIU" },
                            costPrice = obj.optDouble("cost_price", 0.0),
                            minStockAlert = obj.optDouble("min_stock_alert", 10.0),
                            imageUri = remoteImgUrl ?: existingLocal?.imageUri,
                            drawableKey = obj.optString("drawable_key").trim().takeUnless { it.isEmpty() || it.equals("null", true) }
                                ?: existingLocal?.drawableKey,
                            tracksExpiry = obj.optBoolean("tracks_expiry", false),
                            hasIndependentVariantStock = obj.optBoolean("has_independent_variant_stock", false),
                            isService = inferredIsService,
                            taxType = inferredTaxType,
                            createdAtMillis = obj.optLong("created_at", existingLocal?.createdAtMillis ?: System.currentTimeMillis())
                        )
                        if (existingLocal != null) dao.updateProduct(entity) else dao.insertProduct(entity)

                        if (variantsArr != null && variantsArr.length() > 0) {
                            val keepIds = mutableListOf<Long>()
                            for (vIdx in 0 until variantsArr.length()) {
                                val vObj = variantsArr.getJSONObject(vIdx)
                                val vId = vObj.optLong("id", 0L)
                                val vName = vObj.optString("name").trim().ifEmpty { "Unidad" }
                                val variantEntity = ProductVariantEntity(
                                    id = vId,
                                    productId = id,
                                    name = vName,
                                    unitCode = vObj.optString("unit_code", entity.baseUnitCode).ifBlank { entity.baseUnitCode },
                                    conversionFactor = vObj.optDouble("conversion_factor", 1.0).coerceAtLeast(0.001),
                                    salePrice = vObj.optDouble("sale_price", 0.0).coerceAtLeast(0.0),
                                    barcode = vObj.optString("barcode").trim().takeUnless { it.isEmpty() || it.equals("null", true) },
                                    isDefault = vObj.optBoolean("is_default", vIdx == 0)
                                )
                                val savedVid = if (vId > 0L && dao.getVariantById(vId) != null) {
                                    dao.updateVariant(variantEntity)
                                    vId
                                } else {
                                    dao.insertVariant(variantEntity)
                                }
                                keepIds.add(savedVid)
                            }
                            if (keepIds.isNotEmpty()) {
                                dao.deleteVariantsExcept(id, keepIds)
                            }
                        }
                    }
                }
                localProds.filter { it.id !in remoteProdIds }.forEach { prod ->
                    val variants = dao.getVariantsForProduct(prod.id)
                    val res = upsertRecordDetailed(TABLE_PRODUCTS, "id", productToJson(prod, variants).toString(), settings)
                    if (!res.ok && res.errorDetail != null) errorDetails.add(res.errorDetail)
                }

                // 5. Sync lotes_stock
                val batchesFetch = fetchTableDetailed(creds, TABLE_STOCK_BATCHES, "select=*&order=id.asc")
                if (batchesFetch.errorDetail != null) errorDetails.add(batchesFetch.errorDetail)
                val remoteBatches = batchesFetch.rows
                val localBatches = dao.getAllStockBatches()
                val remoteBatchIds = mutableSetOf<Long>()
                if (remoteBatches != null) {
                    for (i in 0 until remoteBatches.length()) {
                        val obj = remoteBatches.getJSONObject(i)
                        val id = obj.optLong("id", 0L)
                        val productId = obj.optLong("product_id", 0L)
                        if (id <= 0L || dao.getProductById(productId) == null) continue
                        remoteBatchIds.add(id)
                        val variantId = if (obj.isNull("variant_id")) null else obj.optLong("variant_id", 0L).takeIf { it > 0L }
                        val expiryDay = if (obj.isNull("expiry_date_epoch_day")) null else obj.optLong("expiry_date_epoch_day")
                        val batchEntity = StockBatchEntity(
                            id = id,
                            productId = productId,
                            variantId = variantId,
                            batchNumber = obj.optString("batch_number", "LOT-$id"),
                            quantityRemaining = obj.optDouble("quantity_remaining", 0.0).coerceAtLeast(0.0),
                            expiryDateEpochDay = expiryDay,
                            receivedAtMillis = obj.optLong("received_at", System.currentTimeMillis()),
                            notes = obj.optString("notes").trim()
                        )
                        if (dao.getBatchById(id) != null) dao.updateBatch(batchEntity) else dao.insertBatch(batchEntity)
                    }
                }
                localBatches.filter { it.id !in remoteBatchIds }.forEach { batch ->
                    val res = upsertRecordDetailed(TABLE_STOCK_BATCHES, "id", batchToJson(batch).toString(), settings)
                    if (!res.ok && res.errorDetail != null) errorDetails.add(res.errorDetail)
                }

                // 6. Sync clientes
                val clientsFetch = fetchTableDetailed(creds, TABLE_CUSTOMERS, "select=*&order=updated_at.desc&limit=500")
                if (clientsFetch.errorDetail != null) errorDetails.add(clientsFetch.errorDetail)
                val remoteClients = clientsFetch.rows
                val localClients = dao.getAllCustomers()
                val remoteClientDocs = mutableSetOf<String>()
                if (remoteClients != null) {
                    for (i in 0 until remoteClients.length()) {
                        val obj = remoteClients.getJSONObject(i)
                        val docNum = obj.optString("doc_number").filter { it.isDigit() }
                        val fullName = obj.optString("full_name").trim()
                        if (docNum.isEmpty() || fullName.isEmpty()) continue
                        remoteClientDocs.add(docNum)
                        val existing = dao.getCustomerByDocNumber(docNum)
                        val remoteTs = obj.optLong("updated_at", 0L)
                        if (existing == null || remoteTs >= existing.updatedAtMillis) {
                            dao.upsertCustomer(
                                CustomerCacheEntity(
                                    id = existing?.id ?: 0L,
                                    docType = obj.optString("doc_type", if (docNum.length == 11) "RUC" else "DNI"),
                                    docNumber = docNum,
                                    fullName = fullName,
                                    address = obj.optString("address").trim(),
                                    sunatEstado = obj.optString("sunat_estado").trim(),
                                    sunatCondicion = obj.optString("sunat_condicion").trim(),
                                    whatsapp = obj.optString("whatsapp").trim(),
                                    updatedAtMillis = remoteTs.takeIf { it > 0L } ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
                localClients.filter { it.docNumber !in remoteClientDocs }.forEach { client ->
                    val res = upsertRecordDetailed(TABLE_CUSTOMERS, "doc_number", customerToJson(client).toString(), settings)
                    if (!res.ok && res.errorDetail != null) errorDetails.add(res.errorDetail)
                }

                // 7. Sync ventas (including items JSONB & NV01/B001/F001/COT1/T001 correlatives)
                val salesFetch = fetchTableDetailed(creds, TABLE_SALES, "select=*&order=created_at.desc&limit=300")
                if (salesFetch.errorDetail != null) errorDetails.add(salesFetch.errorDetail)
                val remoteSales = salesFetch.rows
                val localSales = dao.getAllSales()
                val remoteSaleNumbers = mutableSetOf<String>()
                var maxInternalCorrelative = settings.nextInternalCorrelative - 1
                var maxBoletaCorrelative = settings.nextBoletaCorrelative - 1
                var maxFacturaCorrelative = settings.nextFacturaCorrelative - 1
                var maxQuoteCorrelative = settings.nextQuoteCorrelative - 1
                var maxGuiaCorrelative = settings.nextGuiaCorrelative - 1

                if (remoteSales != null) {
                    for (i in 0 until remoteSales.length()) {
                        val obj = remoteSales.getJSONObject(i)
                        val fullNumber = obj.optString("full_number").trim()
                        val series = obj.optString("series").trim()
                        val correlative = obj.optInt("correlative", 0)
                        if (fullNumber.isEmpty() || series.isEmpty()) continue
                        remoteSaleNumbers.add(fullNumber)

                        if (series.equals(settings.internalSeries, ignoreCase = true) && correlative > maxInternalCorrelative) {
                            maxInternalCorrelative = correlative
                        } else if (series.equals(settings.boletaSeries, ignoreCase = true) && correlative > maxBoletaCorrelative) {
                            maxBoletaCorrelative = correlative
                        } else if (series.equals(settings.facturaSeries, ignoreCase = true) && correlative > maxFacturaCorrelative) {
                            maxFacturaCorrelative = correlative
                        } else if (series.equals(settings.quoteSeries, ignoreCase = true) && correlative > maxQuoteCorrelative) {
                            maxQuoteCorrelative = correlative
                        } else if (series.equals(settings.guiaSeries, ignoreCase = true) && correlative > maxGuiaCorrelative) {
                            maxGuiaCorrelative = correlative
                        }

                        val existingSale = dao.getSaleByFullNumber(fullNumber)
                        val saleEntity = SaleEntity(
                            id = existingSale?.id ?: 0L,
                            series = series,
                            correlative = correlative,
                            fullNumber = fullNumber,
                            documentTypeLabel = obj.optString("document_type_label", "NOTA DE VENTA"),
                            createdAtMillis = obj.optLong("created_at", System.currentTimeMillis()),
                            customerDocType = obj.optString("customer_doc_type", "SIN_DOCUMENTO"),
                            customerDocNumber = obj.optString("customer_doc_number").trim(),
                            customerName = obj.optString("customer_name", "CLIENTE VARIOS").ifBlank { "CLIENTE VARIOS" },
                            customerAddress = obj.optString("customer_address").trim(),
                            customerWhatsapp = obj.optString("customer_whatsapp").trim(),
                            paymentMethod = obj.optString("payment_method", "EFECTIVO"),
                            totalAmount = obj.optDouble("total_amount", 0.0),
                            amountReceived = obj.optDouble("amount_received", 0.0),
                            changeGiven = obj.optDouble("change_given", 0.0),
                            attendedBy = obj.optString("attended_by", "Administrador DAGUS").ifBlank { "Administrador DAGUS" },
                            notes = obj.optString("notes").trim()
                        )

                        val saleId = if (existingSale != null) {
                            dao.updateSale(saleEntity)
                            existingSale.id
                        } else {
                            dao.insertSale(saleEntity)
                        }

                        val itemsArr = obj.optJSONArray("items")
                        if (itemsArr != null && existingSale == null) {
                            val itemEntities = mutableListOf<SaleItemEntity>()
                            for (idx in 0 until itemsArr.length()) {
                                val itObj = itemsArr.getJSONObject(idx)
                                val sub = itObj.optDouble("subtotal", 0.0)
                                val taxType = TaxAffectation.fromCode(itObj.optString("tax_type"))
                                val igvAmt = if (itObj.has("igv_amount")) {
                                    itObj.optDouble("igv_amount", SunatTaxCalculator.computeItemIgv(sub, taxType))
                                } else {
                                    SunatTaxCalculator.computeItemIgv(sub, taxType)
                                }
                                itemEntities.add(
                                    SaleItemEntity(
                                        saleId = saleId,
                                        productId = if (itObj.isNull("product_id")) null else itObj.optLong("product_id").takeIf { it > 0L },
                                        variantId = if (itObj.isNull("variant_id")) null else itObj.optLong("variant_id").takeIf { it > 0L },
                                        description = itObj.optString("description", "Ítem"),
                                        variantName = itObj.optString("variant_name").trim().takeUnless { it.isEmpty() || it.equals("null", true) },
                                        unitCode = itObj.optString("unit_code", "NIU").ifBlank { "NIU" },
                                        quantity = itObj.optDouble("quantity", 1.0),
                                        catalogUnitPrice = itObj.optDouble("catalog_unit_price", 0.0),
                                        appliedUnitPrice = itObj.optDouble("applied_unit_price", 0.0),
                                        isPriceEdited = itObj.optBoolean("is_price_edited", false),
                                        isFreeSale = itObj.optBoolean("is_free_sale", false),
                                        conversionFactor = itObj.optDouble("conversion_factor", 1.0),
                                        subtotal = sub,
                                        taxType = taxType.name,
                                        igvAmount = igvAmt
                                    )
                                )
                            }
                            if (itemEntities.isNotEmpty()) {
                                dao.insertSaleItems(itemEntities)
                            }
                        }
                    }
                }
                localSales.filter { it.fullNumber !in remoteSaleNumbers }.forEach { sale ->
                    val items = dao.getSaleItemsForSale(sale.id)
                    val res = upsertRecordDetailed(TABLE_SALES, "full_number", saleToJson(sale, items).toString(), settings)
                    if (!res.ok && res.errorDetail != null) errorDetails.add(res.errorDetail)
                }

                // Keep correlatives & Store Logo synchronized across Web and Android
                val currentSettings = dao.getSettings() ?: settings
                val nextInternal = maxOf(currentSettings.nextInternalCorrelative, maxInternalCorrelative + 1)
                val nextBoleta = maxOf(currentSettings.nextBoletaCorrelative, maxBoletaCorrelative + 1)
                val nextFactura = maxOf(currentSettings.nextFacturaCorrelative, maxFacturaCorrelative + 1)
                val nextQuote = maxOf(currentSettings.nextQuoteCorrelative, maxQuoteCorrelative + 1)
                val nextGuia = maxOf(currentSettings.nextGuiaCorrelative, maxGuiaCorrelative + 1)
                val remoteLogoUrl = if (currentSettings.logoUri.isBlank()) {
                    checkRemoteStoreLogoUrl(creds).orEmpty()
                } else {
                    currentSettings.logoUri
                }
                if (
                    nextInternal != currentSettings.nextInternalCorrelative ||
                    nextBoleta != currentSettings.nextBoletaCorrelative ||
                    nextFactura != currentSettings.nextFacturaCorrelative ||
                    nextQuote != currentSettings.nextQuoteCorrelative ||
                    nextGuia != currentSettings.nextGuiaCorrelative ||
                    remoteLogoUrl != currentSettings.logoUri
                ) {
                    dao.upsertSettings(
                        currentSettings.copy(
                            nextInternalCorrelative = nextInternal,
                            nextBoletaCorrelative = nextBoleta,
                            nextFacturaCorrelative = nextFactura,
                            nextQuoteCorrelative = nextQuote,
                            nextGuiaCorrelative = nextGuia,
                            logoUri = remoteLogoUrl
                        )
                    )
                }

                val remaining = dao.getPendingSyncOps().size
                val aggregatedError = errorDetails.distinct().take(4).joinToString("\n").ifBlank { null }
                FullCloudSyncResult(
                    synced = aggregatedError == null,
                    message = when {
                        aggregatedError != null -> "Sincronizado con advertencias (${errorDetails.distinct().size} error(es) en Supabase)"
                        remaining == 0 -> "Sincronizado en la nube con Supabase"
                        else -> "Sincronizado parcialmente ($remaining cambios pendientes)"
                    },
                    pendingRemaining = remaining,
                    errorDetail = aggregatedError
                )
            } catch (e: Exception) {
                FullCloudSyncResult(
                    synced = false,
                    message = "Modo offline (${e.localizedMessage ?: "sin conexión"}) — cambios guardados localmente",
                    pendingRemaining = dao.getPendingSyncOps().size,
                    errorDetail = "Error de red (${e.javaClass.simpleName}): ${e.localizedMessage ?: "No se pudo conectar a ${creds.baseUrl}"}"
                )
            }
        }

    companion object {
        const val STORAGE_BUCKET = "productos-imagenes"
        const val STORE_LOGO_OBJECT_NAME = "logo-comercio.png"
        const val TABLE_USERS = "usuarios_pos"
        const val TABLE_CATEGORIES = "categorias"
        const val TABLE_SUBCATEGORIES = "subcategorias"
        const val TABLE_PRODUCTS = "productos"
        const val TABLE_STOCK_BATCHES = "lotes_stock"
        const val TABLE_CUSTOMERS = "clientes"
        const val TABLE_SALES = "ventas"

        const val OP_UPSERT = "UPSERT"
        const val OP_DELETE = "DELETE"
        const val OP_UPLOAD_IMAGE = "UPLOAD_IMAGE"

        private const val MAX_IMAGE_BYTES = 6 * 1024 * 1024L
    }
}
