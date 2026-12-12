package com.example.dagus.data.service

import com.example.dagus.data.local.CustomerCacheEntity
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.StoreSettingsEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SupabaseSyncResult(
    val synced: Boolean,
    val message: String,
    val remoteUsers: List<PosUserEntity> = emptyList(),
    val errorDetail: String? = null
)

/**
 * Synchronizes the `usuarios_pos` table with Supabase PostgREST when configured,
 * while keeping local SQLite/Room as reliable offline source of truth.
 */
class SupabaseUsersSyncService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    fun isConfigured(settings: StoreSettingsEntity): Boolean =
        SupabaseConfigResolver.resolve(settings) != null

    suspend fun pullUsers(settings: StoreSettingsEntity): SupabaseSyncResult = withContext(Dispatchers.IO) {
        if (SupabaseConfigResolver.disableNetworkForTests) {
            return@withContext SupabaseSyncResult(synced = false, message = "Modo prueba local")
        }
        val creds = SupabaseConfigResolver.resolve(settings)
        if (creds == null) {
            return@withContext SupabaseSyncResult(
                synced = false,
                message = "Modo offline local (configura Supabase para sincronizar con Web)"
            )
        }
        val baseUrl = creds.baseUrl
        val anonKey = creds.anonKey

        try {
            val request = Request.Builder()
                .url("$baseUrl/rest/v1/usuarios_pos?select=uuid,username,display_name,role,password_hash,is_active,updated_at&order=updated_at.asc&limit=2")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $anonKey")
                .addHeader("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext SupabaseSyncResult(
                        synced = false,
                        message = "Supabase respondió HTTP ${resp.code}. Usando respaldo local.",
                        errorDetail = "HTTP ${resp.code}: ${body.take(180)}"
                    )
                }
                val arr = JSONArray(body)
                val users = mutableListOf<PosUserEntity>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val uuid = obj.optString("uuid").trim()
                    val username = obj.optString("username").trim()
                    val hash = obj.optString("password_hash").trim()
                    if (uuid.isNotEmpty() && username.isNotEmpty() && hash.isNotEmpty()) {
                        users.add(
                            PosUserEntity(
                                uuid = uuid,
                                username = username,
                                displayName = obj.optString("display_name", username).trim(),
                                role = obj.optString("role", "CAJERO").uppercase(),
                                passwordHash = hash,
                                isActive = obj.optBoolean("is_active", true),
                                updatedAtMillis = obj.optLong("updated_at", System.currentTimeMillis())
                            )
                        )
                    }
                }
                SupabaseSyncResult(
                    synced = true,
                    message = "Sincronizado con Supabase (${users.size} usuario(s))",
                    remoteUsers = users
                )
            }
        } catch (e: Exception) {
            val detail = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "sin conexión"}"
            SupabaseSyncResult(
                synced = false,
                message = "Sin conexión a Supabase (${e.localizedMessage ?: "offline"}). Usando respaldo local.",
                errorDetail = detail
            )
        }
    }

    suspend fun pushUpsertUser(user: PosUserEntity, settings: StoreSettingsEntity): SupabaseSyncResult =
        withContext(Dispatchers.IO) {
            if (SupabaseConfigResolver.disableNetworkForTests) {
                return@withContext SupabaseSyncResult(synced = false, message = "Modo prueba local")
            }
            val creds = SupabaseConfigResolver.resolve(settings)
                ?: return@withContext SupabaseSyncResult(synced = false, message = "Guardado localmente (offline)")
            val baseUrl = creds.baseUrl
            val anonKey = creds.anonKey

            try {
                val payload = JSONObject().apply {
                    put("uuid", user.uuid)
                    put("username", user.username)
                    put("display_name", user.displayName)
                    put("role", user.role)
                    put("password_hash", user.passwordHash)
                    put("is_active", user.isActive)
                    put("updated_at", user.updatedAtMillis)
                }
                val request = Request.Builder()
                    .url("$baseUrl/rest/v1/usuarios_pos?on_conflict=uuid")
                    .addHeader("apikey", anonKey)
                    .addHeader("Authorization", "Bearer $anonKey")
                    .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                client.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        SupabaseSyncResult(true, "Usuario sincronizado en Supabase")
                    } else {
                        SupabaseSyncResult(false, "Guardado local; error Supabase HTTP ${resp.code}")
                    }
                }
            } catch (_: Exception) {
                SupabaseSyncResult(false, "Guardado local (sin conexión a Supabase)")
            }
        }

    suspend fun pushDeleteUser(userUuid: String, settings: StoreSettingsEntity): SupabaseSyncResult =
        withContext(Dispatchers.IO) {
            if (SupabaseConfigResolver.disableNetworkForTests) {
                return@withContext SupabaseSyncResult(synced = false, message = "Modo prueba local")
            }
            val creds = SupabaseConfigResolver.resolve(settings)
                ?: return@withContext SupabaseSyncResult(synced = false, message = "Eliminado localmente")
            val baseUrl = creds.baseUrl
            val anonKey = creds.anonKey

            try {
                val encodedUuid = URLEncoder.encode(userUuid, "UTF-8")
                val request = Request.Builder()
                    .url("$baseUrl/rest/v1/usuarios_pos?uuid=eq.$encodedUuid")
                    .addHeader("apikey", anonKey)
                    .addHeader("Authorization", "Bearer $anonKey")
                    .delete()
                    .build()

                client.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        SupabaseSyncResult(true, "Usuario eliminado en Supabase")
                    } else {
                        SupabaseSyncResult(false, "Eliminado localmente; Supabase HTTP ${resp.code}")
                    }
                }
            } catch (_: Exception) {
                SupabaseSyncResult(false, "Eliminado localmente (sin conexión a Supabase)")
            }
        }

    suspend fun pullCustomerByDoc(
        docNumber: String,
        settings: StoreSettingsEntity
    ): CustomerCacheEntity? = withContext(Dispatchers.IO) {
        if (SupabaseConfigResolver.disableNetworkForTests) return@withContext null
        val creds = SupabaseConfigResolver.resolve(settings) ?: return@withContext null
        val baseUrl = creds.baseUrl
        val anonKey = creds.anonKey
        val cleanDoc = docNumber.filter { it.isDigit() }
        if (cleanDoc.isEmpty()) return@withContext null

        try {
            val encodedDoc = URLEncoder.encode(cleanDoc, "UTF-8")
            val request = Request.Builder()
                .url("$baseUrl/rest/v1/clientes?doc_number=eq.$encodedDoc&select=doc_type,doc_number,full_name,address,sunat_estado,sunat_condicion,whatsapp,updated_at&limit=1")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $anonKey")
                .addHeader("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val arr = JSONArray(resp.body?.string().orEmpty())
                if (arr.length() == 0) return@withContext null
                val obj = arr.getJSONObject(0)
                val fullName = obj.optString("full_name").trim()
                if (fullName.isEmpty()) return@withContext null
                CustomerCacheEntity(
                    docType = obj.optString("doc_type", if (cleanDoc.length == 11) "RUC" else "DNI"),
                    docNumber = cleanDoc,
                    fullName = fullName,
                    address = obj.optString("address").trim(),
                    sunatEstado = obj.optString("sunat_estado").trim(),
                    sunatCondicion = obj.optString("sunat_condicion").trim(),
                    whatsapp = obj.optString("whatsapp").trim(),
                    updatedAtMillis = obj.optLong("updated_at", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun pushUpsertCustomer(
        customer: CustomerCacheEntity,
        settings: StoreSettingsEntity
    ): Boolean = withContext(Dispatchers.IO) {
        if (SupabaseConfigResolver.disableNetworkForTests) return@withContext false
        val creds = SupabaseConfigResolver.resolve(settings) ?: return@withContext false
        val baseUrl = creds.baseUrl
        val anonKey = creds.anonKey
        try {
            val payload = JSONObject().apply {
                put("doc_type", customer.docType)
                put("doc_number", customer.docNumber)
                put("full_name", customer.fullName)
                put("address", customer.address)
                put("sunat_estado", customer.sunatEstado)
                put("sunat_condicion", customer.sunatCondicion)
                put("whatsapp", customer.whatsapp)
                put("updated_at", customer.updatedAtMillis)
            }
            val request = Request.Builder()
                .url("$baseUrl/rest/v1/clientes?on_conflict=doc_number")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $anonKey")
                .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }
}
