package com.example.dagus.data.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.CustomerDocType
import com.example.dagus.data.model.CustomerLookupResult
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDocumentType
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.TaxAffectation
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.model.formatQty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class ExternalIntegrationService {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    fun resolveApisPeruToken(settings: StoreSettingsEntity): String {
        val custom = settings.dniRucApiToken.trim()
        if (custom.isNotEmpty()) return custom
        val buildToken = BuildConfig.APISPERU_TOKEN.trim()
        return if (buildToken.isNotEmpty() && buildToken != "MY_APISPERU_TOKEN") buildToken else ""
    }

    fun hasConfiguredApisPeruToken(settings: StoreSettingsEntity): Boolean =
        resolveApisPeruToken(settings).isNotEmpty()

    /**
     * Queries the official APIsPeru REST API in real time for DNI (8 digits) and RUC (11 digits):
     * - DNI: GET https://dniruc.apisperu.com/api/v1/dni/{numero_dni}?token={APISPERU_TOKEN}
     * - RUC: GET https://dniruc.apisperu.com/api/v1/ruc/{numero_ruc}?token={APISPERU_TOKEN}
     */
    suspend fun lookupCustomerLive(
        docType: CustomerDocType,
        docNumber: String,
        settings: StoreSettingsEntity
    ): CustomerLookupResult = withContext(Dispatchers.IO) {
        val clean = docNumber.filter { it.isDigit() }
        val resolvedType = when {
            clean.length == 8 -> CustomerDocType.DNI
            clean.length == 11 -> CustomerDocType.RUC
            else -> docType
        }

        if (resolvedType == CustomerDocType.DNI && clean.length != 8) {
            return@withContext CustomerLookupResult(
                success = false,
                errorMessage = "El DNI debe tener exactamente 8 dígitos."
            )
        }
        if (resolvedType == CustomerDocType.RUC && clean.length != 11) {
            return@withContext CustomerLookupResult(
                success = false,
                errorMessage = "El RUC debe tener exactamente 11 dígitos."
            )
        }

        val token = resolveApisPeruToken(settings)
        val customBaseUrl = settings.dniRucApiUrl.trim()

        if (token.isEmpty() && customBaseUrl.isEmpty()) {
            return@withContext CustomerLookupResult(
                success = false,
                errorMessage = "Configura APISPERU_TOKEN en Configuración o en Secrets — también puedes escribir el nombre manualmente."
            )
        }

        val url = buildLookupUrl(customBaseUrl, resolvedType, clean, token)
            ?: return@withContext CustomerLookupResult(
                success = false,
                errorMessage = "URL de consulta API inválida. Revisa Configuración → Integraciones API."
            )

        try {
            val reqBuilder = Request.Builder()
                .url(url)
                .get()
                .addHeader("Accept", "application/json")

            // If a custom non-APIsPeru URL is configured without ?token=, also pass Bearer header
            if (customBaseUrl.isNotEmpty() && !url.contains("token=") && token.isNotEmpty()) {
                reqBuilder.addHeader("Authorization", "Bearer $token")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext CustomerLookupResult(
                        success = false,
                        errorMessage = "Token APIsPeru inválido o sin cuota — revisa APISPERU_TOKEN en Configuración."
                    )
                }
                if (resp.code == 404) {
                    return@withContext CustomerLookupResult(
                        success = false,
                        errorMessage = "${resolvedType.label} no encontrado"
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext CustomerLookupResult(
                        success = false,
                        errorMessage = "Error al consultar APIsPeru (HTTP ${resp.code}) — ingrese el nombre manualmente."
                    )
                }

                parseApisPeruResponse(bodyStr, resolvedType)
            }
        } catch (_: UnknownHostException) {
            CustomerLookupResult(
                success = false,
                errorMessage = "Sin conexión a internet — ingrese el nombre manualmente"
            )
        } catch (_: ConnectException) {
            CustomerLookupResult(
                success = false,
                errorMessage = "Sin conexión a internet — ingrese el nombre manualmente"
            )
        } catch (_: SocketTimeoutException) {
            CustomerLookupResult(
                success = false,
                errorMessage = "Tiempo de espera agotado — ingrese el nombre manualmente"
            )
        } catch (_: IOException) {
            CustomerLookupResult(
                success = false,
                errorMessage = "Sin conexión a internet — ingrese el nombre manualmente"
            )
        } catch (_: Exception) {
            CustomerLookupResult(
                success = false,
                errorMessage = "DNI/RUC no encontrado — ingrese el nombre manualmente"
            )
        }
    }

    internal fun buildLookupUrl(
        customBaseUrl: String,
        docType: CustomerDocType,
        cleanDocNumber: String,
        token: String
    ): String? {
        val typeSeg = if (docType == CustomerDocType.RUC) "ruc" else "dni"
        val encodedToken = URLEncoder.encode(token, "UTF-8")

        val rawUrl = if (customBaseUrl.isBlank()) {
            "https://dniruc.apisperu.com/api/v1/$typeSeg/$cleanDocNumber?token=$encodedToken"
        } else {
            val base = customBaseUrl.trim()
            val withDoc = when {
                base.contains("{numero}") -> base
                    .replace("{tipo}", typeSeg)
                    .replace("{numero}", cleanDocNumber)
                base.endsWith("/") -> "$base$typeSeg/$cleanDocNumber"
                else -> "$base/$typeSeg/$cleanDocNumber"
            }
            if (token.isNotEmpty() && withDoc.contains("apisperu.com", ignoreCase = true) && !withDoc.contains("token=")) {
                val sep = if (withDoc.contains("?")) "&" else "?"
                "$withDoc${sep}token=$encodedToken"
            } else {
                withDoc
            }
        }

        val parsed = rawUrl.toHttpUrlOrNull() ?: return null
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
        return rawUrl
    }

    private fun sanitizeApisPeruText(raw: String): String {
        val trimmed = raw.trim()
        return if (
            trimmed.isEmpty() ||
            trimmed.equals("null", ignoreCase = true) ||
            trimmed.all { it == '-' }
        ) {
            ""
        } else {
            trimmed
        }
    }

    internal fun buildRucFiscalAddress(
        direccionRaw: String,
        distritoRaw: String,
        provinciaRaw: String,
        departamentoRaw: String
    ): String {
        val baseDir = sanitizeApisPeruText(direccionRaw)
        if (baseDir.isEmpty()) return ""

        val ubigeoParts = listOf(
            sanitizeApisPeruText(distritoRaw),
            sanitizeApisPeruText(provinciaRaw),
            sanitizeApisPeruText(departamentoRaw)
        )
            .filter { part -> part.isNotEmpty() && !baseDir.contains(part, ignoreCase = true) }
            .distinctBy { it.lowercase(Locale.ROOT) }

        return if (ubigeoParts.isEmpty()) {
            baseDir
        } else {
            "$baseDir - ${ubigeoParts.joinToString(", ")}"
        }
    }

    internal fun parseApisPeruResponse(jsonStr: String, docType: CustomerDocType): CustomerLookupResult {
        if (jsonStr.isBlank()) {
            return CustomerLookupResult(success = false, errorMessage = "DNI/RUC no encontrado")
        }
        val root = JSONObject(jsonStr)
        if (root.has("success") && !root.optBoolean("success", true)) {
            val apiMsg = root.optString("message").trim()
            return CustomerLookupResult(
                success = false,
                errorMessage = apiMsg.ifBlank { "${docType.label} no encontrado" }
            )
        }
        val obj = root.optJSONObject("data") ?: root

        if (docType == CustomerDocType.DNI) {
            val nombres = sanitizeApisPeruText(obj.optString("nombres"))
            val pat = sanitizeApisPeruText(obj.optString("apellidoPaterno"))
            val mat = sanitizeApisPeruText(obj.optString("apellidoMaterno"))
            val fullName = listOf(nombres, pat, mat)
                .filter { it.isNotEmpty() }
                .joinToString(" ")
                .ifBlank { sanitizeApisPeruText(obj.optString("nombreCompleto")) }
                .ifBlank { sanitizeApisPeruText(obj.optString("nombre")) }

            if (fullName.isBlank()) {
                return CustomerLookupResult(success = false, errorMessage = "DNI no encontrado")
            }
            return CustomerLookupResult(
                success = true,
                name = fullName,
                // En DNI se mantiene el campo dirección libre para ingreso manual opcional
                address = "",
                fromCache = false,
                sourceLabel = "Consultado en vivo (APIsPeru RENIEC)"
            )
        } else {
            val razonSocial = sanitizeApisPeruText(obj.optString("razonSocial"))
                .ifBlank { sanitizeApisPeruText(obj.optString("nombre_o_razon_social")) }
                .ifBlank { sanitizeApisPeruText(obj.optString("nombre")) }

            if (razonSocial.isBlank()) {
                return CustomerLookupResult(success = false, errorMessage = "RUC no encontrado")
            }

            val fullAddress = buildRucFiscalAddress(
                direccionRaw = obj.optString("direccion"),
                distritoRaw = obj.optString("distrito"),
                provinciaRaw = obj.optString("provincia"),
                departamentoRaw = obj.optString("departamento")
            )

            val estado = sanitizeApisPeruText(obj.optString("estado"))
            val condicion = sanitizeApisPeruText(obj.optString("condicion"))

            return CustomerLookupResult(
                success = true,
                name = razonSocial,
                address = fullAddress,
                sunatEstado = estado,
                sunatCondicion = condicion,
                fromCache = false,
                sourceLabel = "Consultado en vivo (APIsPeru SUNAT)"
            )
        }
    }

    fun buildWhatsAppMessage(saleWithItems: SaleWithItems, settings: StoreSettingsEntity): String {
        val s = saleWithItems.sale
        val docType = saleWithItems.documentType
        val meta = saleWithItems.notesMetadata
        val tax = saleWithItems.taxBreakdown
        val fmtDate = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
            .format(Date(s.createdAtMillis))
        val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

        val sb = StringBuilder()
        sb.appendLine("*${settings.tradeName}*")
        sb.appendLine("RUC: ${settings.ruc}")
        sb.appendLine(settings.address)
        sb.appendLine("------------------------")
        sb.appendLine("*${s.documentTypeLabel}: ${s.fullNumber}*")
        sb.appendLine("Fecha: $fmtDate")
        sb.appendLine("Atendido por: ${s.attendedBy}")
        sb.appendLine("Cliente: ${s.customerName}")
        if (s.customerDocNumber.isNotBlank()) {
            sb.appendLine("Doc: ${s.customerDocType} ${s.customerDocNumber}")
        }
        if (docType == PosDocumentType.COTIZACION && meta.validityDays != null) {
            sb.appendLine("Vigencia: ${meta.validityDays} días")
        }
        meta.dispatchGuide?.let { dg ->
            sb.appendLine("Motivo traslado: ${dg.motivoTraslado}")
            if (dg.puntoPartida.isNotBlank()) sb.appendLine("Partida: ${dg.puntoPartida}")
            if (dg.puntoLlegada.isNotBlank()) sb.appendLine("Llegada: ${dg.puntoLlegada}")
            if (dg.placaVehiculo.isNotBlank()) sb.appendLine("Placa: ${dg.placaVehiculo}")
        }
        sb.appendLine("------------------------")
        saleWithItems.items.forEach { item ->
            val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
            val variantTag = if (!item.variantName.isNullOrBlank()) " (${item.variantName})" else ""
            val taxTag = when (TaxAffectation.fromCode(item.taxType)) {
                TaxAffectation.EXONERADO -> " [Exon.]"
                TaxAffectation.INAFECTO -> " [Inaf.]"
                TaxAffectation.GRAVADO -> ""
            }
            sb.appendLine("• ${formatQty(item.quantity)} $unitShort ${item.description}$variantTag$taxTag")
            sb.appendLine("  ${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)} c/u = *${settings.currencySymbol} ${formatMoney(item.subtotal)}*")
        }
        sb.appendLine("------------------------")
        if (tax.opGravada > 0.0) {
            sb.appendLine("Op. Gravada: ${settings.currencySymbol} ${formatMoney(tax.opGravada)}")
            sb.appendLine("I.G.V. (18%): ${settings.currencySymbol} ${formatMoney(tax.igvAmount)}")
        }
        if (tax.opExonerada > 0.0) {
            sb.appendLine("Op. Exonerada: ${settings.currencySymbol} ${formatMoney(tax.opExonerada)}")
        }
        if (tax.opInafecta > 0.0) {
            sb.appendLine("Op. Inafecta: ${settings.currencySymbol} ${formatMoney(tax.opInafecta)}")
        }
        sb.appendLine("*TOTAL: ${settings.currencySymbol} ${formatMoney(s.totalAmount)}*")
        if (docType != PosDocumentType.COTIZACION && docType != PosDocumentType.GUIA_REMISION) {
            sb.appendLine("Pago: $payLabel")
            if (s.paymentMethod == PaymentMethod.EFECTIVO.name) {
                sb.appendLine("Recibido: ${settings.currencySymbol} ${formatMoney(s.amountReceived)} | Vuelto: ${settings.currencySymbol} ${formatMoney(s.changeGiven)}")
            }
        }
        sb.appendLine()
        sb.append("¡Gracias por su preferencia en ${settings.tradeName}!")
        return sb.toString()
    }

    fun openWhatsAppDeepLink(
        context: Context,
        phoneInput: String,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity
    ): Result<Unit> {
        return try {
            val normalizedPhone = normalizePeruvianPhone(phoneInput, settings.whatsappDefaultCountryCode)
            val message = buildWhatsAppMessage(saleWithItems, settings)
            val encoded = URLEncoder.encode(message, "UTF-8")
            val url = if (normalizedPhone.isNotBlank()) {
                "https://wa.me/$normalizedPhone?text=$encoded"
            } else {
                "https://wa.me/?text=$encoded"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendViaWhatsAppWebhookIfConfigured(
        phoneInput: String,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity
    ): Result<String> = withContext(Dispatchers.IO) {
        val url = settings.whatsappApiUrl.trim()
        if (url.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Webhook WhatsApp no configurado"))
        }
        try {
            val normalizedPhone = normalizePeruvianPhone(phoneInput, settings.whatsappDefaultCountryCode)
            val payload = JSONObject().apply {
                put("to", normalizedPhone)
                put("documentNumber", saleWithItems.sale.fullNumber)
                put("total", saleWithItems.sale.totalAmount)
                put("message", buildWhatsAppMessage(saleWithItems, settings))
            }
            val reqBuilder = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            if (settings.whatsappApiToken.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer ${settings.whatsappApiToken.trim()}")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success("Comprobante enviado por API WhatsApp (HTTP ${resp.code})")
                } else {
                    Result.failure(Exception("API WhatsApp devolvió HTTP ${resp.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun normalizePeruvianPhone(raw: String, defaultCountryCode: String): String {
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        val cc = defaultCountryCode.filter { it.isDigit() }.ifEmpty { "51" }
        return if (digits.length == 9 && digits.startsWith("9")) {
            "$cc$digits"
        } else {
            digits
        }
    }
}
