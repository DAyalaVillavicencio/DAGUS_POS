package com.example.dagus.data.service

import com.example.BuildConfig
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.ApisPeruBillingDefaults
import com.example.dagus.data.model.PosDocumentType
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.SunatBillingResult
import com.example.dagus.data.model.SunatTaxCalculator
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.TaxAffectation
import com.example.dagus.data.model.formatMoney
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class ApisPeruBillingService {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun resolveApiBaseUrl(settings: StoreSettingsEntity): String? {
        val raw = settings.sunatApiUrl.trim().ifBlank { ApisPeruBillingDefaults.DEFAULT_SUNAT_API_URL }
            .trimEnd('/')
        val parsed = raw.toHttpUrlOrNull() ?: return null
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
        return raw
    }

    fun resolveBillingToken(settings: StoreSettingsEntity): String {
        val fromSettings = settings.sunatApiToken.trim()
        if (fromSettings.isNotEmpty()) return fromSettings
        val fromBuildConfig = BuildConfig.APISPERU_FACTURACION_TOKEN.trim()
        if (fromBuildConfig.isNotEmpty() && fromBuildConfig != "MY_APISPERU_FACTURACION_TOKEN") {
            return fromBuildConfig
        }
        return ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN
    }

    suspend fun sendDocument(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        serviceProductIds: Set<Long> = emptySet()
    ): SunatBillingResult = withContext(Dispatchers.IO) {
        val docType = saleWithItems.documentType
        if (!shouldSendToSunat(docType)) {
            return@withContext SunatBillingResult(
                attempted = false,
                sunatAccepted = false,
                cdrDescription = "Documento de control interno (no requiere envío a SUNAT)",
                sentAtMillis = System.currentTimeMillis()
            )
        }

        val baseUrl = resolveApiBaseUrl(settings)
            ?: return@withContext SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "URL API de Facturación SUNAT inválida. Revisa Configuración.",
                sentAtMillis = System.currentTimeMillis()
            )

        val token = resolveBillingToken(settings)
        if (token.isEmpty()) {
            return@withContext SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "Falta configurar el Token de Facturación APIsPeru.",
                sentAtMillis = System.currentTimeMillis()
            )
        }

        val (endpointPath, payload) = when (docType) {
            PosDocumentType.GUIA_REMISION -> "/despatch/send" to buildDespatchPayloadJson(saleWithItems, settings, serviceProductIds)
            PosDocumentType.BOLETA, PosDocumentType.FACTURA -> "/invoice/send" to buildInvoicePayloadJson(saleWithItems, settings, serviceProductIds)
            else -> return@withContext SunatBillingResult(attempted = false)
        }

        val url = "$baseUrl$endpointPath"
        try {
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                parseApisPeruBillingResponse(resp.code, bodyStr)
            }
        } catch (_: UnknownHostException) {
            SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "Sin conexión a internet al enviar a SUNAT. Puedes reintentar luego.",
                sentAtMillis = System.currentTimeMillis()
            )
        } catch (_: ConnectException) {
            SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "No se pudo conectar con APIsPeru. Puedes reintentar luego.",
                sentAtMillis = System.currentTimeMillis()
            )
        } catch (_: SocketTimeoutException) {
            SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "Tiempo de espera agotado esperando respuesta CDR de SUNAT.",
                sentAtMillis = System.currentTimeMillis()
            )
        } catch (e: IOException) {
            SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "Error de red al enviar a SUNAT: ${e.localizedMessage ?: "Conexión interrumpida"}",
                sentAtMillis = System.currentTimeMillis()
            )
        } catch (e: Exception) {
            SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "Error procesando envío SUNAT: ${e.localizedMessage ?: "Error inesperado"}",
                sentAtMillis = System.currentTimeMillis()
            )
        }
    }

    internal fun buildInvoicePayloadJson(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        serviceProductIds: Set<Long> = emptySet()
    ): JSONObject {
        val sale = saleWithItems.sale
        val docType = saleWithItems.documentType
        val breakdown = saleWithItems.taxBreakdown
        val sunatTipoDoc = if (docType == PosDocumentType.FACTURA) "01" else "03"

        val cleanDoc = sale.customerDocNumber.filter { it.isDigit() }
        val (clientTipoDoc, clientNumDoc) = when {
            docType == PosDocumentType.FACTURA || cleanDoc.length == 11 -> "6" to cleanDoc
            cleanDoc.length == 8 -> "1" to cleanDoc
            else -> "-" to "00000000"
        }

        val valorVenta = SunatTaxCalculator.round2(
            breakdown.opGravada + breakdown.opExonerada + breakdown.opInafecta
        )

        val detailsArr = JSONArray()
        saleWithItems.items.forEachIndexed { idx, item ->
            val taxType = TaxAffectation.fromCode(item.taxType)
            val subtotal = SunatTaxCalculator.round2(item.subtotal)
            val baseIgv = SunatTaxCalculator.computeItemBase(subtotal, taxType)
            val itemIgv = SunatTaxCalculator.computeItemIgv(subtotal, taxType)
            val qty = item.quantity.coerceAtLeast(0.0001)
            val valorUnitario = if (taxType == TaxAffectation.GRAVADO) {
                SunatTaxCalculator.round2(item.appliedUnitPrice / 1.18)
            } else {
                SunatTaxCalculator.round2(item.appliedUnitPrice)
            }
            val tipAfeIgv = when (taxType) {
                TaxAffectation.GRAVADO -> 10
                TaxAffectation.EXONERADO -> 20
                TaxAffectation.INAFECTO -> 30
            }
            val pctIgv = if (taxType == TaxAffectation.GRAVADO) 18 else 0
            val fullDesc = if (!item.variantName.isNullOrBlank()) {
                "${item.description} (${item.variantName})"
            } else {
                item.description
            }
            val isServiceItem = isSaleItemService(item, serviceProductIds)
            val normalizedUnit = normalizeSunatUnitCode(item.unitCode, isServiceItem)

            detailsArr.put(
                JSONObject().apply {
                    put("codProducto", item.productId?.let { "P$it" } ?: "SERV${idx + 1}")
                    put("unidad", normalizedUnit)
                    put("descripcion", fullDesc)
                    put("cantidad", qty)
                    put("mtoValorUnitario", valorUnitario)
                    put("mtoValorVenta", baseIgv)
                    put("mtoBaseIgv", baseIgv)
                    put("porcentajeIgv", pctIgv)
                    put("igv", itemIgv)
                    put("tipAfeIgv", tipAfeIgv)
                    put("totalImpuestos", itemIgv)
                    put("mtoPrecioUnitario", SunatTaxCalculator.round2(item.appliedUnitPrice))
                }
            )
        }

        return JSONObject().apply {
            put("ublVersion", "2.1")
            put("tipoOperacion", "0101")
            put("tipoDoc", sunatTipoDoc)
            put("serie", sale.series)
            put("correlativo", sale.correlative.toString())
            put("fechaEmision", formatPeruIsoDateTime(sale.createdAtMillis))
            put(
                "formaPago",
                JSONObject().apply {
                    put("moneda", "PEN")
                    put("tipo", "Contado")
                }
            )
            put("tipoMoneda", "PEN")
            put("company", buildCompanyJson(settings))
            put(
                "client",
                JSONObject().apply {
                    put("tipoDoc", clientTipoDoc)
                    put("numDoc", clientNumDoc)
                    put("rznSocial", sale.customerName.ifBlank { "CLIENTE VARIOS" })
                    put(
                        "address",
                        JSONObject().apply {
                            put("direccion", sale.customerAddress.ifBlank { "-" })
                        }
                    )
                }
            )
            put("mtoOperGravadas", breakdown.opGravada)
            put("mtoOperExoneradas", breakdown.opExonerada)
            put("mtoOperInafectas", breakdown.opInafecta)
            put("mtoIGV", breakdown.igvAmount)
            put("totalImpuestos", breakdown.igvAmount)
            put("valorVenta", valorVenta)
            put("subTotal", breakdown.totalAmount)
            put("mtoImpVenta", breakdown.totalAmount)
            put("details", detailsArr)
            put(
                "legends",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("code", "1000")
                            put("value", "SON ${formatMoney(breakdown.totalAmount)} SOLES")
                        }
                    )
                }
            )
        }
    }

    internal fun buildDespatchPayloadJson(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        serviceProductIds: Set<Long> = emptySet()
    ): JSONObject {
        val sale = saleWithItems.sale
        val meta = saleWithItems.notesMetadata
        val dg = meta.dispatchGuide
        val cleanDoc = sale.customerDocNumber.filter { it.isDigit() }
        val (destTipoDoc, destNumDoc) = when {
            cleanDoc.length == 11 -> "6" to cleanDoc
            cleanDoc.length == 8 -> "1" to cleanDoc
            else -> "-" to "00000000"
        }

        val motivo = dg?.motivoTraslado?.ifBlank { "Venta" } ?: "Venta"
        val codTraslado = when {
            motivo.contains("establecimiento", ignoreCase = true) -> "04"
            motivo.contains("compra", ignoreCase = true) -> "02"
            motivo.contains("devoluc", ignoreCase = true) -> "06"
            motivo.contains("consignac", ignoreCase = true) -> "05"
            motivo.contains("otro", ignoreCase = true) -> "13"
            else -> "01"
        }

        val pesoTotal = dg?.pesoBrutoTotalKgm?.replace(",", ".")?.toDoubleOrNull()
            ?.coerceAtLeast(0.1) ?: 1.0
        val isoTimestamp = formatPeruIsoDateTime(sale.createdAtMillis)

        val detailsArr = JSONArray()
        saleWithItems.items.forEachIndexed { idx, item ->
            val fullDesc = if (!item.variantName.isNullOrBlank()) {
                "${item.description} (${item.variantName})"
            } else {
                item.description
            }
            val isServiceItem = isSaleItemService(item, serviceProductIds)
            val normalizedUnit = normalizeSunatUnitCode(item.unitCode, isServiceItem)
            detailsArr.put(
                JSONObject().apply {
                    put("codigo", item.productId?.let { "P$it" } ?: "ITEM${idx + 1}")
                    put("unidad", normalizedUnit)
                    put("descripcion", fullDesc)
                    put("cantidad", item.quantity.coerceAtLeast(0.0001))
                }
            )
        }

        val envioJson = JSONObject().apply {
            put("codTraslado", codTraslado)
            put("desTraslado", motivo.uppercase(Locale.ROOT))
            put("modTraslado", "02")
            put("fecTraslado", isoTimestamp)
            put("pesoTotal", SunatTaxCalculator.round2(pesoTotal))
            put("undPesoTotal", "KGM")
            put(
                "llegada",
                JSONObject().apply {
                    put("ubigueo", "131103")
                    put(
                        "direccion",
                        dg?.puntoLlegada?.ifBlank { sale.customerAddress }?.ifBlank { settings.address }
                            ?: settings.address
                    )
                }
            )
            put(
                "partida",
                JSONObject().apply {
                    put("ubigueo", "131103")
                    put("direccion", dg?.puntoPartida?.ifBlank { settings.address } ?: settings.address)
                }
            )

            val placa = dg?.placaVehiculo?.trim().orEmpty()
            if (placa.isNotEmpty()) {
                put("vehiculo", JSONObject().put("placa", placa))
            }

            val conductorRaw = dg?.conductorDocLicencia?.trim().orEmpty()
            if (conductorRaw.isNotEmpty()) {
                val driverDni = Regex("\\b(\\d{8})\\b").find(conductorRaw)?.groupValues?.getOrNull(1)
                    ?: "00000000"
                val license = conductorRaw.split("/", "-", " ")
                    .map { it.trim() }
                    .firstOrNull { it.length >= 6 && it != driverDni }
                    ?: conductorRaw
                put(
                    "choferes",
                    JSONArray().apply {
                        put(
                            JSONObject().apply {
                                put("tipo", "Principal")
                                put("tipoDoc", "1")
                                put("nroDoc", driverDni)
                                put("licencia", license)
                                put("nombres", "CONDUCTOR")
                                put("apellidos", "AUTORIZADO")
                            }
                        )
                    }
                )
            }
        }

        return JSONObject().apply {
            put("version", "2022")
            put("tipoDoc", "09")
            put("serie", sale.series)
            put("correlativo", sale.correlative.toString())
            put("fechaEmision", isoTimestamp)
            put("company", buildCompanyJson(settings))
            put(
                "destinatario",
                JSONObject().apply {
                    put("tipoDoc", destTipoDoc)
                    put("numDoc", destNumDoc)
                    put("rznSocial", sale.customerName.ifBlank { "CLIENTE VARIOS" })
                }
            )
            put("envio", envioJson)
            put("details", detailsArr)
        }
    }

    private fun buildCompanyJson(settings: StoreSettingsEntity): JSONObject {
        val ruc = settings.ruc.filter { it.isDigit() }.ifBlank { ApisPeruBillingDefaults.DEFAULT_RUC }
        val razonSocial = settings.razonSocial.trim().ifBlank { ApisPeruBillingDefaults.DEFAULT_RAZON_SOCIAL }
        val nombreComercial = settings.tradeName.trim().ifBlank { ApisPeruBillingDefaults.DEFAULT_TRADE_NAME }
        val direccion = settings.address.trim().ifBlank { ApisPeruBillingDefaults.DEFAULT_ADDRESS }

        return JSONObject().apply {
            put("ruc", ruc)
            put("razonSocial", razonSocial)
            put("nombreComercial", nombreComercial)
            put(
                "address",
                JSONObject().apply {
                    put("ubigueo", "131103")
                    put("departamento", "LA LIBERTAD")
                    put("provincia", "GRAN CHIMU")
                    put("distrito", "LUCMA")
                    put("urbanizacion", "-")
                    put("direccion", direccion)
                    put("codLocal", "0000")
                }
            )
        }
    }

    internal fun parseApisPeruBillingResponse(httpCode: Int, bodyStr: String): SunatBillingResult {
        val now = System.currentTimeMillis()
        if (bodyStr.isBlank()) {
            return SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "APIsPeru respondió vacío (HTTP $httpCode).",
                sentAtMillis = now
            )
        }

        return runCatching {
            val root = JSONObject(bodyStr)
            val hash = root.optString("hash").trim()
            val sunatObj = root.optJSONObject("sunatResponse")
            val cdrObj = root.optJSONObject("cdrResponse")
                ?: sunatObj?.optJSONObject("cdrResponse")

            val sunatSuccess = sunatObj?.optBoolean("success", httpCode in 200..299)
                ?: (httpCode in 200..299)
            val cdrAccepted = cdrObj?.optBoolean("accepted", false) ?: false
            val cdrCode = cdrObj?.optString("code").orEmpty().trim()
            val cdrDesc = cdrObj?.optString("description").orEmpty().trim()

            val errObj = sunatObj?.optJSONObject("error")
            val errMsg = buildString {
                val sunatErrMsg = errObj?.optString("message").orEmpty().trim()
                val sunatErrCode = errObj?.optString("code").orEmpty().trim()
                val topMsg = root.optString("message").trim()
                    .ifBlank { root.optString("error").trim() }
                if (sunatErrMsg.isNotEmpty()) {
                    if (sunatErrCode.isNotEmpty()) append("[$sunatErrCode] ")
                    append(sunatErrMsg)
                } else if (topMsg.isNotEmpty()) {
                    append(topMsg)
                } else if (httpCode !in 200..299) {
                    append("APIsPeru devolvió HTTP $httpCode")
                } else if (!cdrAccepted && cdrDesc.isNotEmpty()) {
                    append(cdrDesc)
                }
            }

            val accepted = (httpCode in 200..299) && sunatSuccess && (cdrAccepted || cdrCode == "0")
            val finalCdrDesc = cdrDesc.ifBlank {
                if (accepted) "Comprobante aceptado por SUNAT" else ""
            }
            val finalErr = if (accepted) "" else errMsg.ifBlank { "SUNAT no aceptó el comprobante (HTTP $httpCode)" }

            SunatBillingResult(
                attempted = true,
                sunatAccepted = accepted,
                cdrDescription = finalCdrDesc,
                hash = hash,
                errorMessage = finalErr,
                sentAtMillis = now
            )
        }.getOrElse {
            SunatBillingResult(
                attempted = true,
                sunatAccepted = false,
                errorMessage = "Respuesta inválida de APIsPeru (HTTP $httpCode).",
                sentAtMillis = now
            )
        }
    }

    private fun formatPeruIsoDateTime(epochMillis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'-05:00'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("GMT-5")
        return sdf.format(Date(epochMillis))
    }

    private fun isSaleItemService(
        item: com.example.dagus.data.local.SaleItemEntity,
        serviceProductIds: Set<Long>
    ): Boolean {
        if (item.productId != null && item.productId in serviceProductIds) return true
        val raw = item.unitCode.trim().uppercase(Locale.ROOT)
        if (raw == "ZZ" || raw.startsWith("SERV")) return true
        if (item.variantName?.trim().equals("Servicio", ignoreCase = true)) return true
        return false
    }

    companion object {
        fun normalizeSunatUnitCode(rawUnit: String?, isService: Boolean = false): String =
            SunatUnits.normalizeSunatUnitCode(rawUnit, isService)

        fun shouldSendToSunat(documentType: PosDocumentType): Boolean =
            documentType == PosDocumentType.BOLETA ||
                documentType == PosDocumentType.FACTURA ||
                documentType == PosDocumentType.GUIA_REMISION
    }
}
