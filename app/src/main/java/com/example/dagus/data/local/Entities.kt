package com.example.dagus.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val iconKey: String = "store"
)

@Entity(
    tableName = "subcategories",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("categoryId")]
)
data class SubcategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val name: String
)

@Entity(
    tableName = "products",
    indices = [Index("categoryId"), Index("subcategoryId"), Index("barcode")]
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val barcode: String? = null,
    val categoryId: Long,
    val subcategoryId: Long? = null,
    val baseUnitCode: String = "NIU",
    val costPrice: Double = 0.0,
    val minStockAlert: Double = 10.0,
    val imageUri: String? = null,
    val drawableKey: String? = null,
    val tracksExpiry: Boolean = false,
    val hasIndependentVariantStock: Boolean = false,
    val isService: Boolean = false,
    val taxType: String = "GRAVADO",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "product_variants",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId"), Index("barcode")]
)
data class ProductVariantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val name: String,
    val unitCode: String = "NIU",
    val conversionFactor: Double = 1.0,
    val salePrice: Double,
    val barcode: String? = null,
    val isDefault: Boolean = false
)

@Entity(
    tableName = "stock_batches",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId"), Index("variantId"), Index("expiryDateEpochDay")]
)
data class StockBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val variantId: Long? = null,
    val batchNumber: String,
    val quantityRemaining: Double,
    val expiryDateEpochDay: Long? = null,
    val receivedAtMillis: Long = System.currentTimeMillis(),
    val notes: String = ""
)

@Entity(tableName = "sales")
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val series: String,
    val correlative: Int,
    val fullNumber: String,
    val documentTypeLabel: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val customerDocType: String = "SIN_DOCUMENTO",
    val customerDocNumber: String = "",
    val customerName: String = "CLIENTE VARIOS",
    val customerAddress: String = "",
    val customerWhatsapp: String = "",
    val paymentMethod: String = "EFECTIVO",
    val totalAmount: Double,
    val amountReceived: Double,
    val changeGiven: Double,
    val attendedBy: String = "Administrador DAGUS",
    val notes: String = ""
)

@Entity(
    tableName = "sale_items",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("saleId")]
)
data class SaleItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val productId: Long?,
    val variantId: Long?,
    val description: String,
    val variantName: String?,
    val unitCode: String,
    val quantity: Double,
    val catalogUnitPrice: Double,
    val appliedUnitPrice: Double,
    val isPriceEdited: Boolean,
    val isFreeSale: Boolean,
    val conversionFactor: Double,
    val subtotal: Double,
    val taxType: String = "GRAVADO",
    val igvAmount: Double = 0.0
)

@Entity(tableName = "store_settings")
data class StoreSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val tradeName: String = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_TRADE_NAME,
    val razonSocial: String = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_RAZON_SOCIAL,
    val ruc: String = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_RUC,
    val address: String = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_ADDRESS,
    val currencySymbol: String = "S/",
    val internalSeries: String = "NV01",
    val nextInternalCorrelative: Int = 1,
    val sunatEnabled: Boolean = true,
    val sunatApiUrl: String = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_SUNAT_API_URL,
    val sunatApiToken: String = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN,
    val boletaSeries: String = "B001",
    val nextBoletaCorrelative: Int = 1,
    val facturaSeries: String = "F001",
    val nextFacturaCorrelative: Int = 1,
    val quoteSeries: String = "COT1",
    val nextQuoteCorrelative: Int = 1,
    val guiaSeries: String = "T001",
    val nextGuiaCorrelative: Int = 1,
    val logoUri: String = "",
    val dniRucApiUrl: String = "",
    val dniRucApiToken: String = "",
    val whatsappApiUrl: String = "",
    val whatsappApiToken: String = "",
    val whatsappDefaultCountryCode: String = "+51",
    val supabaseUrl: String = "",
    val supabaseAnonKey: String = ""
)

@Entity(
    tableName = "usuarios_pos",
    indices = [Index(value = ["username"], unique = true), Index(value = ["uuid"], unique = true)]
)
data class PosUserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val username: String,
    val displayName: String,
    val role: String = "CAJERO",
    val passwordHash: String,
    val isActive: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "clientes",
    indices = [Index(value = ["docNumber"], unique = true)]
)
data class CustomerCacheEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val docType: String,
    val docNumber: String,
    val fullName: String,
    val address: String = "",
    val sunatEstado: String = "",
    val sunatCondicion: String = "",
    val whatsapp: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pending_sync_ops",
    indices = [Index(value = ["tableName", "recordKey"], unique = true)]
)
data class PendingSyncEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tableName: String,
    val operation: String, // "UPSERT", "DELETE", "UPLOAD_IMAGE"
    val recordKey: String,
    val payloadJson: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

