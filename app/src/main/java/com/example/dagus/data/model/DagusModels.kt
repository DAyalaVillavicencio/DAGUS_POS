package com.example.dagus.data.model

import com.example.dagus.data.local.CategoryEntity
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
    val all: List<SunatUnit> = listOf(
        SunatUnit("NIU", "Unidad", "und"),
        SunatUnit("KGM", "Kilogramo", "kg"),
        SunatUnit("ARR", "Arroba", "arr"),
        SunatUnit("LTR", "Litro", "L"),
        SunatUnit("SA", "Saco", "saco"),
        SunatUnit("BG", "Bolsa", "bolsa"),
        SunatUnit("GLL", "Galón", "gal"),
        SunatUnit("BX", "Caja", "caja"),
        SunatUnit("DYP", "Display", "disp"),
        SunatUnit("TIRA", "Tira", "tira"),
        SunatUnit("PK", "Paquete", "paq"),
        SunatUnit("DZN", "Docena", "doc")
    )

    fun byCode(code: String): SunatUnit =
        all.firstOrNull { it.code.equals(code, ignoreCase = true) }
            ?: SunatUnit(code, code, code.lowercase(Locale.ROOT))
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
        fun fromCode(code: String): UserRole =
            if (code.equals("ADMINISTRADOR", ignoreCase = true)) ADMINISTRADOR else CAJERO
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
    val availableVariants: List<ProductVariantEntity> = emptyList()
) {
    val isPriceEdited: Boolean
        get() = !isFreeSale && kotlin.math.abs(appliedUnitPrice - catalogUnitPrice) >= 0.005

    val subtotal: Double
        get() = (quantity * appliedUnitPrice).coerceAtLeast(0.0)
}

data class SaleWithItems(
    val sale: SaleEntity,
    val items: List<SaleItemEntity>
)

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
    val users: List<PosUserEntity> = emptyList()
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
