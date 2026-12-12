package com.example.dagus.data.model

import com.example.dagus.data.local.CategoryEntity
import com.example.dagus.data.local.CustomerCacheEntity
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.ProductEntity
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.local.SaleEntity
import com.example.dagus.data.local.SaleItemEntity
import com.example.dagus.data.local.StockBatchEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.local.SubcategoryEntity
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

data class SunatUnit(
    val code: String,
    val name: String,
    val shortLabel: String
)

object SunatUnits {
    val VALID_SUNAT_CATALOG_03_CODES: Set<String> = setOf(
        "NIU", "ZZ", "KGM", "GRM", "LTR", "MLT", "MTR",
        "BX", "BG", "PK", "DZN", "SET", "GLL", "TNE"
    )

    val all: List<SunatUnit> = listOf(
        SunatUnit("NIU", "Unidad (Bienes)", "und"),
        SunatUnit("KGM", "Kilogramo", "kg"),
        SunatUnit("LTR", "Litro", "L"),
        SunatUnit("BX", "Caja", "caja"),
        SunatUnit("PK", "Paquete", "paq"),
        SunatUnit("BG", "Bolsa", "bolsa"),
        SunatUnit("DZN", "Docena", "doc"),
        SunatUnit("ZZ", "Servicio", "serv"),
        SunatUnit("GRM", "Gramo", "g"),
        SunatUnit("MLT", "Mililitro", "ml"),
        SunatUnit("MTR", "Metro", "m"),
        SunatUnit("GLL", "Galón", "gal"),
        SunatUnit("SET", "Juego / Set", "set"),
        SunatUnit("TNE", "Tonelada", "t")
    )

    private val legacyDisplayLabels: Map<String, SunatUnit> = mapOf(
        "ARR" to SunatUnit("ARR", "Arroba", "arr"),
        "SA" to SunatUnit("SA", "Saco", "saco"),
        "DYP" to SunatUnit("DYP", "Display", "disp"),
        "TIRA" to SunatUnit("TIRA", "Tira", "tira")
    )

    fun byCode(code: String): SunatUnit =
        all.firstOrNull { it.code.equals(code, ignoreCase = true) }
            ?: legacyDisplayLabels[code.trim().uppercase(Locale.ROOT)]
            ?: SunatUnit(code, code, code.lowercase(Locale.ROOT))

    fun normalizeSunatUnitCode(rawUnit: String?, isService: Boolean = false): String {
        if (isService) return "ZZ"
        val clean = rawUnit?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (clean.isEmpty()) return "NIU"
        if (clean in VALID_SUNAT_CATALOG_03_CODES) return clean
        return when (clean) {
            "UND", "UN", "UNID", "UNIDAD", "UNIDADES", "PZA", "PIEZA", "PIEZAS" -> "NIU"
            "KG", "KILO", "KILOS", "KILOGRAMO", "KILOGRAMOS" -> "KGM"
            "GR", "G", "GRAMO", "GRAMOS" -> "GRM"
            "L", "LT", "LTS", "LITRO", "LITROS" -> "LTR"
            "ML", "MILILITRO", "MILILITROS" -> "MLT"
            "M", "MT", "MTS", "METRO", "METROS" -> "MTR"
            "CAJA", "CAJAS" -> "BX"
            "BOLSA", "BOLSAS", "PAQ", "PAQUETE", "PAQUETES" -> "PK"
            "SACO", "SACOS" -> "BG"
            "GALON", "GALÓN", "GALONES" -> "GLL"
            "DOC", "DOCENA", "DOCENAS" -> "DZN"
            "JUEGO", "JUEGOS" -> "SET"
            "TON", "TONELADA", "TONELADAS" -> "TNE"
            "SERV", "SERVICIO", "SERVICIOS" -> "ZZ"
            "ARR", "ARROBA", "ARROBAS", "SA", "DYP", "DISPLAY", "TIRA", "TIRAS" -> "NIU"
            else -> "NIU"
        }
    }
}

enum class TaxAffectation(val label: String, val shortLabel: String) {
    GRAVADO("Gravado (18% IGV)", "Grav. 18%"),
    EXONERADO("Exonerado (0% IGV)", "Exon. 0%"),
    INAFECTO("Inafecto (0% IGV)", "Inaf. 0%");

    companion object {
        fun fromCode(raw: String?): TaxAffectation = when (raw?.trim()?.uppercase(Locale.ROOT)) {
            "EXONERADO", "EXO" -> EXONERADO
            "INAFECTO", "INA" -> INAFECTO
            else -> GRAVADO
        }
    }
}

enum class PosDocumentType(
    val shortLabel: String,
    val documentTypeLabel: String,
    val defaultSeries: String,
    val deductsStock: Boolean
) {
    NOTA_VENTA("Nota de Venta", "NOTA DE VENTA", "NV01", true),
    BOLETA("Boleta", "BOLETA DE VENTA", "B001", true),
    FACTURA("Factura", "FACTURA", "F001", true),
    COTIZACION("Cotización", "COTIZACIÓN", "COT1", false),
    GUIA_REMISION("Guía Remisión", "GUÍA DE REMISIÓN REMITENTE", "T001", true);

    fun resolveSeries(settings: StoreSettingsEntity): String = when (this) {
        NOTA_VENTA -> settings.internalSeries.ifBlank { defaultSeries }
        BOLETA -> settings.boletaSeries.ifBlank { defaultSeries }
        FACTURA -> settings.facturaSeries.ifBlank { defaultSeries }
        COTIZACION -> settings.quoteSeries.ifBlank { defaultSeries }
        GUIA_REMISION -> settings.guiaSeries.ifBlank { defaultSeries }
    }

    companion object {
        fun fromSale(sale: SaleEntity): PosDocumentType {
            val label = sale.documentTypeLabel.uppercase(Locale.ROOT)
            val s = sale.series.uppercase(Locale.ROOT)
            return when {
                label.contains("FACTURA") || s.startsWith("F") -> FACTURA
                label.contains("BOLETA") || s.startsWith("B") -> BOLETA
                label.contains("COTIZACI") || s.startsWith("COT") -> COTIZACION
                label.contains("GUÍA") || label.contains("GUIA") || s.startsWith("T") -> GUIA_REMISION
                else -> NOTA_VENTA
            }
        }
    }
}

object TransferReasons {
    val all = listOf(
        "Venta",
        "Traslado entre establecimientos",
        "Compra",
        "Devolución",
        "Consignación",
        "Otros"
    )
}

data class DispatchGuideInfo(
    val motivoTraslado: String = "Venta",
    val puntoPartida: String = "",
    val puntoLlegada: String = "",
    val placaVehiculo: String = "",
    val conductorDocLicencia: String = "",
    val pesoBrutoTotalKgm: String = ""
)

data class SunatTaxBreakdown(
    val opGravada: Double = 0.0,
    val opExonerada: Double = 0.0,
    val opInafecta: Double = 0.0,
    val igvAmount: Double = 0.0,
    val totalAmount: Double = 0.0
)

object ApisPeruBillingDefaults {
    const val DEFAULT_RUC = "10324862281"
    const val DEFAULT_RAZON_SOCIAL = "AYALA LOPEZ GERMAN NILO"
    const val DEFAULT_TRADE_NAME = "DAGUS"
    const val DEFAULT_ADDRESS = "Plaza de armas s/n - Lucma"
    const val DEFAULT_SUNAT_API_URL = "https://facturacion.apisperu.com/api/v1"
    const val DEFAULT_SUNAT_API_TOKEN =
        "eyJ0eXAiOiJKV1QiLCJhbGciOiJSUzI1NiJ9.eyJ1c2VybmFtZSI6ImF5YWxhdmlsbGEzMDJAZ21haWwuY29tIiwiY29tcGFueSI6IjEwMzI0ODYyMjgxIiwiaWF0IjoxNzk2NjY4Njg5LCJleHAiOjgxMDM4Njg2ODl9.tBVgENsPm-ADwZP36QBbIycZnq3doqwn91HkXSb7pHpMVxudgpPYxDv-SHfpYWT-IafU2eqvrSCKVzmezKdmIqCb7gB-ECEmks6onRrz4PK09E2mQJHzmRDZFPiJZre1-v8KIv9MxLjBcmFJnVywSuLA_KbY8Wspy0v7rLobLZWq5ra1_ofNuhQKyCw4ckCBNkZ2EOmxSzaSv7kt9ZLs_rVoI9Q3xh59xn8FRSPMxNIBIg2qd-t104zh0YD5HnFHRyhPzxGdAQu7NDwv-LdCbldXDD3waqbOmJUbwyqV09uGqKHjF635LpRR4CjB98yBy1QbSMLW26JEh7Paj76vOo83DMAvwwnQe1siyE-IVs40fD1X2cbNyFZYtf1ECmAfE5CKxlfbnHwv5Onmrf6IqwSwnsKjq-JgON1HUnHp4tSP4l-WaEd2qNb4iragZ0qKXD9nRECZYeC2tF1lKjGLYnS9hktlM7HehtRPvvJs2Ymx_rtvXVDPO_ZDOlrfM8O7q7_gkJiDo_DqjYyEN7npP62x3iretDXKxdN2J6_YwZptNMMx5eV4KmO9Syjhomhpgx9gorlXyUNv0SkhHrjDq2QpLnHUUeX_bfInAqMsDQCqcwZUUNZqvJ3FPlXpT3do0yE-OahAstVRvWOi-576mXKupjMKJI6bsxAGsWtHPI0"
}

data class SunatBillingResult(
    val attempted: Boolean = false,
    val sunatAccepted: Boolean = false,
    val cdrDescription: String = "",
    val hash: String = "",
    val errorMessage: String = "",
    val sentAtMillis: Long? = null
)

data class DocumentNotesMetadata(
    val docKind: String = PosDocumentType.NOTA_VENTA.name,
    val validityDays: Int? = null,
    val convertedFromQuote: String? = null,
    val dispatchGuide: DispatchGuideInfo? = null,
    val deductStockOnDispatch: Boolean = true,
    val sunatBilling: SunatBillingResult? = null,
    val userNotes: String = ""
)

object SunatTaxCalculator {
    fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0

    fun computeItemIgv(subtotal: Double, taxType: TaxAffectation): Double {
        if (taxType != TaxAffectation.GRAVADO || subtotal <= 0.0) return 0.0
        val base = round2(subtotal / 1.18)
        return round2((subtotal - base).coerceAtLeast(0.0))
    }

    fun computeItemBase(subtotal: Double, taxType: TaxAffectation): Double {
        if (taxType != TaxAffectation.GRAVADO) return round2(subtotal.coerceAtLeast(0.0))
        val igv = computeItemIgv(subtotal, taxType)
        return round2((subtotal - igv).coerceAtLeast(0.0))
    }

    fun breakdownFromCart(items: List<CartItem>): SunatTaxBreakdown {
        var gravadaTotal = 0.0
        var exonerada = 0.0
        var inafecta = 0.0
        items.forEach { item ->
            when (item.taxType) {
                TaxAffectation.GRAVADO -> gravadaTotal += item.subtotal
                TaxAffectation.EXONERADO -> exonerada += item.subtotal
                TaxAffectation.INAFECTO -> inafecta += item.subtotal
            }
        }
        val opGravada = round2(gravadaTotal / 1.18)
        val igv = round2((gravadaTotal - opGravada).coerceAtLeast(0.0))
        val total = round2(gravadaTotal + exonerada + inafecta)
        return SunatTaxBreakdown(
            opGravada = opGravada,
            opExonerada = round2(exonerada),
            opInafecta = round2(inafecta),
            igvAmount = igv,
            totalAmount = total
        )
    }

    fun breakdownFromSaleItems(items: List<SaleItemEntity>): SunatTaxBreakdown {
        var gravadaTotal = 0.0
        var exonerada = 0.0
        var inafecta = 0.0
        items.forEach { item ->
            when (TaxAffectation.fromCode(item.taxType)) {
                TaxAffectation.GRAVADO -> gravadaTotal += item.subtotal
                TaxAffectation.EXONERADO -> exonerada += item.subtotal
                TaxAffectation.INAFECTO -> inafecta += item.subtotal
            }
        }
        val opGravada = round2(gravadaTotal / 1.18)
        val igv = round2((gravadaTotal - opGravada).coerceAtLeast(0.0))
        val total = round2(gravadaTotal + exonerada + inafecta)
        return SunatTaxBreakdown(
            opGravada = opGravada,
            opExonerada = round2(exonerada),
            opInafecta = round2(inafecta),
            igvAmount = igv,
            totalAmount = total
        )
    }
}

object DocumentNotesHelper {
    fun encode(meta: DocumentNotesMetadata, breakdown: SunatTaxBreakdown): String {
        return org.json.JSONObject().apply {
            put("doc_kind", meta.docKind)
            if (meta.validityDays != null) put("validity_days", meta.validityDays)
            if (!meta.convertedFromQuote.isNullOrBlank()) put("converted_from_quote", meta.convertedFromQuote)
            meta.dispatchGuide?.let { dg ->
                put(
                    "dispatch_guide",
                    org.json.JSONObject().apply {
                        put("motivo_traslado", dg.motivoTraslado)
                        put("punto_partida", dg.puntoPartida)
                        put("punto_llegada", dg.puntoLlegada)
                        put("placa_vehiculo", dg.placaVehiculo)
                        put("conductor_doc_licencia", dg.conductorDocLicencia)
                        put("peso_bruto_kgm", dg.pesoBrutoTotalKgm)
                    }
                )
            }
            put("deduct_stock_on_dispatch", meta.deductStockOnDispatch)
            put(
                "sunat_totals",
                org.json.JSONObject().apply {
                    put("op_gravada", breakdown.opGravada)
                    put("op_exonerada", breakdown.opExonerada)
                    put("op_inafecta", breakdown.opInafecta)
                    put("igv_18", breakdown.igvAmount)
                    put("total", breakdown.totalAmount)
                }
            )
            meta.sunatBilling?.let { sb ->
                put("sunat_accepted", sb.sunatAccepted)
                if (sb.cdrDescription.isNotBlank()) put("cdr_description", sb.cdrDescription)
                if (sb.hash.isNotBlank()) put("hash", sb.hash)
                if (sb.errorMessage.isNotBlank()) put("error_message", sb.errorMessage)
                put(
                    "sunat_billing",
                    org.json.JSONObject().apply {
                        put("attempted", sb.attempted)
                        put("sunat_accepted", sb.sunatAccepted)
                        put("cdr_description", sb.cdrDescription)
                        put("hash", sb.hash)
                        put("error_message", sb.errorMessage)
                        if (sb.sentAtMillis != null) put("sent_at", sb.sentAtMillis)
                    }
                )
            }
            if (meta.userNotes.isNotBlank()) put("user_notes", meta.userNotes)
        }.toString()
    }

    private val TECHNICAL_NOTE_MARKERS = listOf(
        "doc_kind",
        "sunat_totals",
        "sunat_accepted",
        "deduct_stock_on_dispatch",
        "sunat_billing",
        "dispatch_guide",
        "cdr_description"
    )

    private val MANUAL_NOTE_KEYS = listOf(
        "user_note",
        "user_notes",
        "observacion",
        "observaciones",
        "userNote",
        "manual_note"
    )

    /**
     * Extracts ONLY a user-authored manual observation from `sale.notes`.
     * If `notes` contains technical JSON metadata (`doc_kind`, `sunat_totals`,
     * `sunat_accepted`, `deduct_stock_on_dispatch`, etc.), extracts only `user_note` /
     * `user_notes` / `observacion` if present; otherwise returns an empty string so
     * technical JSON is never rendered on receipts or PDFs.
     */
    fun extractManualObservation(rawNotes: String?): String {
        val clean = rawNotes?.trim().orEmpty()
        if (clean.isEmpty()) return ""

        val lower = clean.lowercase(Locale.ROOT)
        val hasTechnicalMarkers = TECHNICAL_NOTE_MARKERS.any { marker ->
            lower.contains("\"$marker\"") || lower.contains(marker)
        }
        val looksLikeJson = (clean.startsWith("{") && clean.endsWith("}")) ||
            (clean.startsWith("[") && clean.endsWith("]")) ||
            (clean.startsWith("{") && hasTechnicalMarkers)

        if (looksLikeJson) {
            val parsedObj = runCatching { org.json.JSONObject(clean) }.getOrNull()
            if (parsedObj != null) {
                for (key in MANUAL_NOTE_KEYS) {
                    if (!parsedObj.has(key) || parsedObj.isNull(key)) continue
                    val value = parsedObj.optString(key, "").trim()
                    if (value.isNotEmpty() && !value.equals("null", ignoreCase = true)) {
                        // Guard against nested technical JSON inside a note field
                        val nested = extractManualObservation(value)
                        if (nested.isNotEmpty()) return nested
                    }
                }
                return ""
            }
            // Malformed/truncated JSON with technical metadata: try regex rescue of manual note, never leak raw JSON
            if (hasTechnicalMarkers) {
                val rescueRegex = Regex(
                    "\"(?:user_note|user_notes|observacion|observaciones|userNote|manual_note)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"",
                    RegexOption.IGNORE_CASE
                )
                val rescued = rescueRegex.find(clean)?.groupValues?.getOrNull(1)
                    ?.replace("\\\"", "\"")
                    ?.replace("\\n", "\n")
                    ?.trim()
                    .orEmpty()
                return if (rescued.isNotEmpty() && !rescued.equals("null", ignoreCase = true)) rescued else ""
            }
            return ""
        }

        if (hasTechnicalMarkers) {
            return ""
        }

        return clean
    }

    fun decode(notes: String, sale: SaleEntity): DocumentNotesMetadata {
        val clean = notes.trim()
        val inferredKind = PosDocumentType.fromSale(sale).name
        val safeManualNote = extractManualObservation(clean)
        if (!clean.startsWith("{")) {
            return DocumentNotesMetadata(docKind = inferredKind, userNotes = safeManualNote)
        }
        return runCatching {
            val obj = org.json.JSONObject(clean)
            val dgObj = obj.optJSONObject("dispatch_guide")
            val dispatch = dgObj?.let {
                DispatchGuideInfo(
                    motivoTraslado = it.optString("motivo_traslado", "Venta"),
                    puntoPartida = it.optString("punto_partida"),
                    puntoLlegada = it.optString("punto_llegada"),
                    placaVehiculo = it.optString("placa_vehiculo"),
                    conductorDocLicencia = it.optString("conductor_doc_licencia"),
                    pesoBrutoTotalKgm = it.optString("peso_bruto_kgm")
                )
            }
            val sbObj = obj.optJSONObject("sunat_billing")
            val sunatBilling = if (sbObj != null) {
                SunatBillingResult(
                    attempted = sbObj.optBoolean("attempted", true),
                    sunatAccepted = sbObj.optBoolean("sunat_accepted", false),
                    cdrDescription = sbObj.optString("cdr_description"),
                    hash = sbObj.optString("hash"),
                    errorMessage = sbObj.optString("error_message"),
                    sentAtMillis = if (sbObj.has("sent_at") && !sbObj.isNull("sent_at")) sbObj.optLong("sent_at") else null
                )
            } else if (obj.has("sunat_accepted") || obj.has("cdr_description") || obj.has("error_message") || obj.has("hash")) {
                SunatBillingResult(
                    attempted = true,
                    sunatAccepted = obj.optBoolean("sunat_accepted", false),
                    cdrDescription = obj.optString("cdr_description"),
                    hash = obj.optString("hash"),
                    errorMessage = obj.optString("error_message"),
                    sentAtMillis = null
                )
            } else {
                null
            }
            DocumentNotesMetadata(
                docKind = obj.optString("doc_kind", inferredKind).ifBlank { inferredKind },
                validityDays = if (obj.has("validity_days") && !obj.isNull("validity_days")) obj.optInt("validity_days") else null,
                convertedFromQuote = obj.optString("converted_from_quote").takeIf { it.isNotBlank() && !it.equals("null", true) },
                dispatchGuide = dispatch,
                deductStockOnDispatch = obj.optBoolean("deduct_stock_on_dispatch", true),
                sunatBilling = sunatBilling,
                userNotes = safeManualNote
            )
        }.getOrElse {
            DocumentNotesMetadata(docKind = inferredKind, userNotes = safeManualNote)
        }
    }
}

enum class CustomerDocType(val label: String, val requiredLength: Int?) {
    SIN_DOCUMENTO("Sin Doc.", null),
    DNI("DNI", 8),
    RUC("RUC", 11)
}

enum class PaymentMethod(val label: String) {
    EFECTIVO("Efectivo"),
    YAPE_PLIN("Yape / Plin"),
    TRANSFERENCIA("Transferencia"),
    TARJETA("Tarjeta")
}

enum class UserRole(val label: String) {
    ADMINISTRADOR("Administrador"),
    CAJERO("Cajero");

    companion object {
        fun fromCode(code: String): UserRole {
            val clean = code.trim().uppercase(Locale.ROOT)
            return if (clean == "ADMINISTRADOR" || clean == "ADMIN" || clean == "ADMINISTRATOR") {
                ADMINISTRADOR
            } else {
                CAJERO
            }
        }
    }
}

enum class StockStatus {
    OPTIMAL,
    LOW,
    OUT_OF_STOCK
}

enum class ExpiryStatus {
    NONE,
    OK,
    EXPIRING_SOON,
    EXPIRED
}

data class VariantWithStock(
    val variant: ProductVariantEntity,
    val availableUnitsInVariant: Double,
    val baseStockAvailable: Double,
    val stockStatus: StockStatus
)

data class ProductWithDetails(
    val product: ProductEntity,
    val categoryName: String,
    val subcategoryName: String?,
    val variants: List<ProductVariantEntity>,
    val batches: List<StockBatchEntity>,
    val totalBaseStock: Double,
    val stockStatus: StockStatus,
    val earliestExpiryEpochDay: Long?,
    val expiryStatus: ExpiryStatus
) {
    fun availableStockForVariant(variant: ProductVariantEntity): Double {
        if (product.isService) return Double.POSITIVE_INFINITY
        val relevantBase = if (product.hasIndependentVariantStock) {
            batches.filter { it.variantId == variant.id }.sumOf { it.quantityRemaining }
        } else {
            totalBaseStock
        }
        val factor = variant.conversionFactor.coerceAtLeast(0.0001)
        return (relevantBase / factor).coerceAtLeast(0.0)
    }

    fun priceRangeLabel(currency: String = "S/"): String {
        if (variants.isEmpty()) return "$currency 0.00"
        val min = variants.minOf { it.salePrice }
        val max = variants.maxOf { it.salePrice }
        return if (kotlin.math.abs(max - min) < 0.005) {
            "$currency ${formatMoney(min)}"
        } else {
            "$currency ${formatMoney(min)} - ${formatMoney(max)}"
        }
    }
}

data class CartItem(
    val cartKey: String,
    val productId: Long?,
    val variantId: Long?,
    val description: String,
    val variantName: String?,
    val unitCode: String,
    val quantity: Double,
    val catalogUnitPrice: Double,
    val appliedUnitPrice: Double,
    val conversionFactor: Double,
    val isFreeSale: Boolean = false,
    val isService: Boolean = false,
    val taxType: TaxAffectation = TaxAffectation.GRAVADO,
    val availableVariants: List<ProductVariantEntity> = emptyList()
) {
    val isPriceEdited: Boolean
        get() = !isFreeSale && kotlin.math.abs(appliedUnitPrice - catalogUnitPrice) >= 0.005

    val subtotal: Double
        get() = (quantity * appliedUnitPrice).coerceAtLeast(0.0)

    val igvAmount: Double
        get() = SunatTaxCalculator.computeItemIgv(subtotal, taxType)

    val baseImponible: Double
        get() = SunatTaxCalculator.computeItemBase(subtotal, taxType)
}

data class SaleWithItems(
    val sale: SaleEntity,
    val items: List<SaleItemEntity>
) {
    val documentType: PosDocumentType
        get() = PosDocumentType.fromSale(sale)

    val notesMetadata: DocumentNotesMetadata
        get() = DocumentNotesHelper.decode(sale.notes, sale)

    val manualObservation: String
        get() = DocumentNotesHelper.extractManualObservation(sale.notes)

    val taxBreakdown: SunatTaxBreakdown
        get() = SunatTaxCalculator.breakdownFromSaleItems(items)
}

data class StockAlertSummary(
    val outOfStockCount: Int = 0,
    val lowStockCount: Int = 0,
    val expiringSoonCount: Int = 0,
    val expiredCount: Int = 0
)

data class CustomerLookupResult(
    val success: Boolean,
    val name: String = "",
    val address: String = "",
    val sunatEstado: String = "",
    val sunatCondicion: String = "",
    val whatsapp: String = "",
    val fromCache: Boolean = false,
    val sourceLabel: String = "",
    val errorMessage: String? = null
)

data class CategoryWithSubs(
    val category: CategoryEntity,
    val subcategories: List<SubcategoryEntity>
)

data class PosDashboardSnapshot(
    val settings: StoreSettingsEntity,
    val categories: List<CategoryWithSubs>,
    val products: List<ProductWithDetails>,
    val sales: List<SaleWithItems>,
    val alerts: StockAlertSummary,
    val users: List<PosUserEntity> = emptyList(),
    val customers: List<CustomerCacheEntity> = emptyList()
)

private val moneySymbols = DecimalFormatSymbols(Locale.US)
private val moneyFormat = DecimalFormat("0.00", moneySymbols)
private val qtyFormat = DecimalFormat("0.###", moneySymbols)

fun formatMoney(amount: Double): String = moneyFormat.format(amount)
fun formatQty(qty: Double): String = qtyFormat.format(qty)

fun epochDayToday(): Long = System.currentTimeMillis() / 86_400_000L

fun computeExpiryStatus(expiryEpochDay: Long?, todayEpochDay: Long = epochDayToday()): ExpiryStatus {
    if (expiryEpochDay == null) return ExpiryStatus.NONE
    val daysLeft = expiryEpochDay - todayEpochDay
    return when {
        daysLeft < 0 -> ExpiryStatus.EXPIRED
        daysLeft <= 30 -> ExpiryStatus.EXPIRING_SOON
        else -> ExpiryStatus.OK
    }
}

fun formatEpochDay(epochDay: Long?): String {
    if (epochDay == null) return "Sin vencimiento"
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.timeInMillis = epochDay * 86_400_000L
    val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
    val m = cal.get(java.util.Calendar.MONTH) + 1
    val y = cal.get(java.util.Calendar.YEAR)
    return String.format(Locale.US, "%02d/%02d/%04d", d, m, y)
}

fun formatEpochDayIso(epochDay: Long?): String {
    if (epochDay == null) return ""
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.timeInMillis = epochDay * 86_400_000L
    val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
    val m = cal.get(java.util.Calendar.MONTH) + 1
    val y = cal.get(java.util.Calendar.YEAR)
    return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
}

fun parseDateToEpochDay(ddMmYyyy: String): Long? {
    val clean = ddMmYyyy.trim()
    if (clean.isEmpty()) return null
    val parts = clean.split("/", "-")
    if (parts.size != 3) return null
    return try {
        val (day, month, year) = if (parts[0].length == 4) {
            Triple(parts[2].toInt(), parts[1].toInt(), parts[0].toInt())
        } else {
            Triple(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
        }
        if (month !in 1..12 || day !in 1..31 || year !in 2000..2100) return null
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        cal.clear()
        cal.set(year, month - 1, day, 0, 0, 0)
        cal.timeInMillis / 86_400_000L
    } catch (_: Exception) {
        null
    }
}
