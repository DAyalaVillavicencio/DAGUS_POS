package com.example.dagus.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.dagus.data.model.epochDayToday
import com.example.dagus.data.service.PasswordSecurity

@Database(
    entities = [
        CategoryEntity::class,
        SubcategoryEntity::class,
        ProductEntity::class,
        ProductVariantEntity::class,
        StockBatchEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        StoreSettingsEntity::class,
        PosUserEntity::class,
        CustomerCacheEntity::class,
        PendingSyncEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class DagusDatabase : RoomDatabase() {
    abstract fun dagusDao(): DagusDao

    companion object {
        @Volatile
        private var INSTANCE: DagusDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN attendedBy TEXT NOT NULL DEFAULT 'Administrador DAGUS'")
                db.execSQL("ALTER TABLE store_settings ADD COLUMN supabaseUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE store_settings ADD COLUMN supabaseAnonKey TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `usuarios_pos` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `passwordHash` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_usuarios_pos_username` ON `usuarios_pos` (`username`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_usuarios_pos_uuid` ON `usuarios_pos` (`uuid`)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `clientes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `docType` TEXT NOT NULL,
                        `docNumber` TEXT NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `sunatEstado` TEXT NOT NULL,
                        `sunatCondicion` TEXT NOT NULL,
                        `whatsapp` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_clientes_docNumber` ON `clientes` (`docNumber`)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_sync_ops` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `tableName` TEXT NOT NULL,
                        `operation` TEXT NOT NULL,
                        `recordKey` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_pending_sync_ops_tableName_recordKey` ON `pending_sync_ops` (`tableName`, `recordKey`)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN isService INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE products ADD COLUMN taxType TEXT NOT NULL DEFAULT 'GRAVADO'")
                db.execSQL("ALTER TABLE sale_items ADD COLUMN taxType TEXT NOT NULL DEFAULT 'GRAVADO'")
                db.execSQL("ALTER TABLE sale_items ADD COLUMN igvAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE store_settings ADD COLUMN quoteSeries TEXT NOT NULL DEFAULT 'COT1'")
                db.execSQL("ALTER TABLE store_settings ADD COLUMN nextQuoteCorrelative INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE store_settings ADD COLUMN guiaSeries TEXT NOT NULL DEFAULT 'T001'")
                db.execSQL("ALTER TABLE store_settings ADD COLUMN nextGuiaCorrelative INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE store_settings ADD COLUMN logoUri TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE store_settings ADD COLUMN razonSocial TEXT NOT NULL DEFAULT 'AYALA LOPEZ GERMAN NILO'"
                )
                db.execSQL(
                    """
                    UPDATE store_settings
                    SET ruc = CASE WHEN ruc = '1032486228' OR ruc = '' THEN '10324862281' ELSE ruc END,
                        address = CASE WHEN address = 'Plaza de Armas de Lucma s/n' OR address = '' THEN 'Plaza de armas s/n - Lucma' ELSE address END,
                        sunatEnabled = CASE WHEN sunatApiToken = '' THEN 1 ELSE sunatEnabled END,
                        sunatApiUrl = CASE WHEN sunatApiUrl = '' THEN 'https://facturacion.apisperu.com/api/v1' ELSE sunatApiUrl END,
                        sunatApiToken = CASE WHEN sunatApiToken = '' THEN ? ELSE sunatApiToken END
                    WHERE id = 1
                    """.trimIndent(),
                    arrayOf(com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN)
                )
            }
        }

        fun getInstance(context: Context): DagusDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DagusDatabase::class.java,
                    "dagus_pos_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object DagusDemoSeeder {
    suspend fun seedIfEmpty(dao: DagusDao) {
        val existingSettings = dao.getSettings()
        if (existingSettings == null) {
            dao.upsertSettings(
                StoreSettingsEntity(
                    id = 1,
                    tradeName = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_TRADE_NAME,
                    razonSocial = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_RAZON_SOCIAL,
                    ruc = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_RUC,
                    address = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_ADDRESS,
                    currencySymbol = "S/",
                    internalSeries = "NV01",
                    nextInternalCorrelative = 2,
                    sunatEnabled = true,
                    sunatApiUrl = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_SUNAT_API_URL,
                    sunatApiToken = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN,
                    boletaSeries = "B001",
                    facturaSeries = "F001",
                    quoteSeries = "COT1",
                    guiaSeries = "T001",
                    whatsappDefaultCountryCode = "+51"
                )
            )
        } else if (existingSettings.sunatApiToken.isBlank() && existingSettings.sunatApiUrl.isBlank()) {
            dao.upsertSettings(
                existingSettings.copy(
                    ruc = if (existingSettings.ruc == "1032486228" || existingSettings.ruc.isBlank()) {
                        com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_RUC
                    } else existingSettings.ruc,
                    razonSocial = existingSettings.razonSocial.ifBlank {
                        com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_RAZON_SOCIAL
                    },
                    address = if (existingSettings.address == "Plaza de Armas de Lucma s/n" || existingSettings.address.isBlank()) {
                        com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_ADDRESS
                    } else existingSettings.address,
                    sunatEnabled = true,
                    sunatApiUrl = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_SUNAT_API_URL,
                    sunatApiToken = com.example.dagus.data.model.ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN
                )
            )
        }

        if (dao.countUsers() == 0) {
            dao.insertUser(
                PosUserEntity(
                    uuid = "dagus-admin-default-0001",
                    username = "admin",
                    displayName = "Administrador DAGUS",
                    role = "ADMINISTRADOR",
                    passwordHash = PasswordSecurity.hashPassword("dagus2026"),
                    isActive = true,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }

        if (dao.countProducts() > 0) return

        val today = epochDayToday()

        // Categories & Subcategories
        val catAbarrotes = dao.insertCategory(CategoryEntity(name = "Abarrotes", iconKey = "grocery"))
        val catFerreteria = dao.insertCategory(CategoryEntity(name = "Ferretería", iconKey = "hardware"))
        val catLimpieza = dao.insertCategory(CategoryEntity(name = "Limpieza", iconKey = "cleaning"))

        val subGranos = dao.insertSubcategory(SubcategoryEntity(categoryId = catAbarrotes, name = "Granos y Cereales"))
        val subAceites = dao.insertSubcategory(SubcategoryEntity(categoryId = catAbarrotes, name = "Aceites y Grasas"))
        val subEndulzantes = dao.insertSubcategory(SubcategoryEntity(categoryId = catAbarrotes, name = "Endulzantes"))
        val subLacteos = dao.insertSubcategory(SubcategoryEntity(categoryId = catAbarrotes, name = "Lácteos"))

        val subPvc = dao.insertSubcategory(SubcategoryEntity(categoryId = catFerreteria, name = "Gasfitería PVC"))
        val subConstruccion = dao.insertSubcategory(SubcategoryEntity(categoryId = catFerreteria, name = "Construcción"))
        val subFijaciones = dao.insertSubcategory(SubcategoryEntity(categoryId = catFerreteria, name = "Clavos y Fijaciones"))

        val subLavanderia = dao.insertSubcategory(SubcategoryEntity(categoryId = catLimpieza, name = "Lavandería"))

        // 1. Arroz Extra (Saco 50kg, Arroba 11.5kg, Por Kilo) with FEFO batches
        val pArroz = dao.insertProduct(
            ProductEntity(
                name = "Arroz Extra Finca Perú",
                barcode = "7750101000015",
                categoryId = catAbarrotes,
                subcategoryId = subGranos,
                baseUnitCode = "KGM",
                costPrice = 3.60,
                minStockAlert = 25.0,
                drawableKey = "img_arroz_extra",
                tracksExpiry = true,
                hasIndependentVariantStock = false
            )
        )
        val vArrozKilo = dao.insertVariant(
            ProductVariantEntity(
                productId = pArroz, name = "Por Kilo", unitCode = "KGM",
                conversionFactor = 1.0, salePrice = 4.50, barcode = "7750101000015", isDefault = true
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pArroz, name = "Arroba 11.5 kg", unitCode = "ARR",
                conversionFactor = 11.5, salePrice = 48.00, barcode = "7750101000022"
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pArroz, name = "Saco 50 kg", unitCode = "SA",
                conversionFactor = 50.0, salePrice = 195.00, barcode = "7750101000039"
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pArroz, batchNumber = "LOT-ARZ-26A",
                quantityRemaining = 85.0, expiryDateEpochDay = today + 75,
                notes = "Ingreso Molino Lambayeque"
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pArroz, batchNumber = "LOT-ARZ-26B",
                quantityRemaining = 150.0, expiryDateEpochDay = today + 185,
                notes = "Stock reserva almacén"
            )
        )

        // 2. Codo PVC 1/2" (Simple, Con Rosca, Mixto) - independent variant stock, no expiry
        val pCodo = dao.insertProduct(
            ProductEntity(
                name = "Codo PVC 1/2\" Presión",
                barcode = "7750202000104",
                categoryId = catFerreteria,
                subcategoryId = subPvc,
                baseUnitCode = "NIU",
                costPrice = 0.90,
                minStockAlert = 10.0,
                drawableKey = "img_codo_pvc",
                tracksExpiry = false,
                hasIndependentVariantStock = true
            )
        )
        val vCodoSimple = dao.insertVariant(
            ProductVariantEntity(
                productId = pCodo, name = "Simple", unitCode = "NIU",
                conversionFactor = 1.0, salePrice = 1.50, barcode = "7750202000104", isDefault = true
            )
        )
        val vCodoRosca = dao.insertVariant(
            ProductVariantEntity(
                productId = pCodo, name = "Con Rosca", unitCode = "NIU",
                conversionFactor = 1.0, salePrice = 2.80, barcode = "7750202000111"
            )
        )
        val vCodoMixto = dao.insertVariant(
            ProductVariantEntity(
                productId = pCodo, name = "Mixto", unitCode = "NIU",
                conversionFactor = 1.0, salePrice = 2.30, barcode = "7750202000128"
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pCodo, variantId = vCodoSimple, batchNumber = "LOT-PVC-SIM",
                quantityRemaining = 48.0, expiryDateEpochDay = null, notes = "Simple 1/2\""
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pCodo, variantId = vCodoRosca, batchNumber = "LOT-PVC-ROS",
                quantityRemaining = 24.0, expiryDateEpochDay = null, notes = "Con Rosca 1/2\""
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pCodo, variantId = vCodoMixto, batchNumber = "LOT-PVC-MIX",
                quantityRemaining = 9.0, expiryDateEpochDay = null, notes = "Mixto 1/2\""
            )
        )

        // 3. Aceite Vegetal (Botella 1L, Galón 5L, Caja x 12) - near expiry alert!
        val pAceite = dao.insertProduct(
            ProductEntity(
                name = "Aceite Vegetal Dorado",
                barcode = "7750103000501",
                categoryId = catAbarrotes,
                subcategoryId = subAceites,
                baseUnitCode = "LTR",
                costPrice = 7.40,
                minStockAlert = 12.0,
                drawableKey = "img_aceite_vegetal",
                tracksExpiry = true,
                hasIndependentVariantStock = false
            )
        )
        val vAceiteLitro = dao.insertVariant(
            ProductVariantEntity(
                productId = pAceite, name = "Botella 1L", unitCode = "LTR",
                conversionFactor = 1.0, salePrice = 9.50, barcode = "7750103000501", isDefault = true
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pAceite, name = "Galón 5L", unitCode = "GLL",
                conversionFactor = 5.0, salePrice = 44.00, barcode = "7750103000518"
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pAceite, name = "Caja x 12 Bot.", unitCode = "BX",
                conversionFactor = 12.0, salePrice = 106.00, barcode = "7750103000525"
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pAceite, batchNumber = "LOT-ACE-PRX",
                quantityRemaining = 14.0, expiryDateEpochDay = today + 12,
                notes = "Priorizar despacho FEFO"
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pAceite, batchNumber = "LOT-ACE-NEW",
                quantityRemaining = 48.0, expiryDateEpochDay = today + 150,
                notes = "Compra reciente distribuidora"
            )
        )

        // 4. Cemento Portland Tipo I 42.5 kg
        val pCemento = dao.insertProduct(
            ProductEntity(
                name = "Cemento Portland Tipo I 42.5 kg",
                barcode = "7750204000881",
                categoryId = catFerreteria,
                subcategoryId = subConstruccion,
                baseUnitCode = "BG",
                costPrice = 26.80,
                minStockAlert = 15.0,
                drawableKey = "img_cemento_bolsa",
                tracksExpiry = true,
                hasIndependentVariantStock = false
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pCemento, name = "Bolsa 42.5 kg", unitCode = "BG",
                conversionFactor = 1.0, salePrice = 30.50, barcode = "7750204000881", isDefault = true
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pCemento, name = "Granel por Kilo", unitCode = "KGM",
                conversionFactor = 0.024, salePrice = 1.20
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pCemento, batchNumber = "LOT-CEM-01",
                quantityRemaining = 38.0, expiryDateEpochDay = today + 58,
                notes = "Lote obra fresca"
            )
        )

        // 5. Azúcar Rubia Doméstica
        val pAzucar = dao.insertProduct(
            ProductEntity(
                name = "Azúcar Rubia Doméstica",
                barcode = "7750105000210",
                categoryId = catAbarrotes,
                subcategoryId = subEndulzantes,
                baseUnitCode = "KGM",
                costPrice = 3.20,
                minStockAlert = 20.0,
                drawableKey = "icon_azucar",
                tracksExpiry = true,
                hasIndependentVariantStock = false
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pAzucar, name = "Por Kilo", unitCode = "KGM",
                conversionFactor = 1.0, salePrice = 4.00, barcode = "7750105000210", isDefault = true
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pAzucar, name = "Arroba 11.5 kg", unitCode = "ARR",
                conversionFactor = 11.5, salePrice = 43.00
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pAzucar, name = "Saco 50 kg", unitCode = "SA",
                conversionFactor = 50.0, salePrice = 178.00
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pAzucar, batchNumber = "LOT-AZU-26",
                quantityRemaining = 72.0, expiryDateEpochDay = today + 120,
                notes = "Ingenio Laredo"
            )
        )

        // 6. Leche Evaporada 400g (Includes one expired batch to demonstrate expiry alert!)
        val pLeche = dao.insertProduct(
            ProductEntity(
                name = "Leche Evaporada Tarro 400g",
                barcode = "7750106000334",
                categoryId = catAbarrotes,
                subcategoryId = subLacteos,
                baseUnitCode = "NIU",
                costPrice = 3.70,
                minStockAlert = 18.0,
                drawableKey = "icon_leche",
                tracksExpiry = true,
                hasIndependentVariantStock = false
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pLeche, name = "Tarro Individual", unitCode = "NIU",
                conversionFactor = 1.0, salePrice = 4.40, barcode = "7750106000334", isDefault = true
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pLeche, name = "Paquete x 6", unitCode = "PK",
                conversionFactor = 6.0, salePrice = 25.00
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pLeche, name = "Caja x 24", unitCode = "BX",
                conversionFactor = 24.0, salePrice = 96.00
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pLeche, batchNumber = "LOT-LEC-REV",
                quantityRemaining = 4.0, expiryDateEpochDay = today - 3,
                notes = "Revisar merma / retirar de vitrina"
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pLeche, batchNumber = "LOT-LEC-OK",
                quantityRemaining = 44.0, expiryDateEpochDay = today + 95,
                notes = "Ingreso semanal"
            )
        )

        // 7. Clavos de Acero con Cabeza 2" (Low stock demo!)
        val pClavos = dao.insertProduct(
            ProductEntity(
                name = "Clavos de Acero 2\" c/Cabeza",
                barcode = "7750207000772",
                categoryId = catFerreteria,
                subcategoryId = subFijaciones,
                baseUnitCode = "KGM",
                costPrice = 6.40,
                minStockAlert = 8.0,
                drawableKey = "icon_clavos",
                tracksExpiry = false,
                hasIndependentVariantStock = false
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pClavos, name = "Por Kilo", unitCode = "KGM",
                conversionFactor = 1.0, salePrice = 8.50, barcode = "7750207000772", isDefault = true
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pClavos, name = "Cuarto Kilo (250g)", unitCode = "NIU",
                conversionFactor = 0.25, salePrice = 2.50
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pClavos, name = "Caja 25 kg", unitCode = "BX",
                conversionFactor = 25.0, salePrice = 195.00
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pClavos, batchNumber = "LOT-CLV-01",
                quantityRemaining = 5.5, expiryDateEpochDay = null,
                notes = "Stock bajo - pedir reposición"
            )
        )

        // 8. Detergente Floral (Out of stock demo!)
        val pDetergente = dao.insertProduct(
            ProductEntity(
                name = "Detergente Floral Multiuso",
                barcode = "7750308000991",
                categoryId = catLimpieza,
                subcategoryId = subLavanderia,
                baseUnitCode = "NIU",
                costPrice = 5.90,
                minStockAlert = 10.0,
                drawableKey = "icon_detergente",
                tracksExpiry = false,
                hasIndependentVariantStock = false
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pDetergente, name = "Bolsa 750g", unitCode = "BG",
                conversionFactor = 1.0, salePrice = 7.80, barcode = "7750308000991", isDefault = true
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pDetergente, name = "Tira x 12 Sobres", unitCode = "TIRA",
                conversionFactor = 1.5, salePrice = 11.00
            )
        )
        dao.insertVariant(
            ProductVariantEntity(
                productId = pDetergente, name = "Display x 24", unitCode = "DYP",
                conversionFactor = 3.0, salePrice = 21.50
            )
        )
        dao.insertBatch(
            StockBatchEntity(
                productId = pDetergente, batchNumber = "LOT-DET-01",
                quantityRemaining = 0.0, expiryDateEpochDay = null,
                notes = "Agotado - pendiente ingreso"
            )
        )

        // Initial sample receipt NV01-000001 so History & Print/WhatsApp preview work immediately
        val sampleSaleId = dao.insertSale(
            SaleEntity(
                series = "NV01",
                correlative = 1,
                fullNumber = "NV01-000001",
                documentTypeLabel = "NOTA DE VENTA",
                createdAtMillis = System.currentTimeMillis() - 3_600_000L,
                customerDocType = "DNI",
                customerDocNumber = "42851930",
                customerName = "QUISPE HUAMÁN CARLOS ALBERTO",
                customerAddress = "Jr. Bolívar 214 - Lucma",
                customerWhatsapp = "948123456",
                paymentMethod = "EFECTIVO",
                totalAmount = 32.50,
                amountReceived = 50.00,
                changeGiven = 17.50,
                notes = "Venta demostración inicial"
            )
        )
        dao.insertSaleItems(
            listOf(
                SaleItemEntity(
                    saleId = sampleSaleId,
                    productId = pArroz,
                    variantId = vArrozKilo,
                    description = "Arroz Extra Finca Perú",
                    variantName = "Por Kilo",
                    unitCode = "KGM",
                    quantity = 5.0,
                    catalogUnitPrice = 4.50,
                    appliedUnitPrice = 4.30,
                    isPriceEdited = true,
                    isFreeSale = false,
                    conversionFactor = 1.0,
                    subtotal = 21.50
                ),
                SaleItemEntity(
                    saleId = sampleSaleId,
                    productId = pAceite,
                    variantId = vAceiteLitro,
                    description = "Aceite Vegetal Dorado",
                    variantName = "Botella 1L",
                    unitCode = "LTR",
                    quantity = 1.0,
                    catalogUnitPrice = 9.50,
                    appliedUnitPrice = 9.50,
                    isPriceEdited = false,
                    isFreeSale = false,
                    conversionFactor = 1.0,
                    subtotal = 9.50
                ),
                SaleItemEntity(
                    saleId = sampleSaleId,
                    productId = pCodo,
                    variantId = vCodoSimple,
                    description = "Codo PVC 1/2\" Presión",
                    variantName = "Simple",
                    unitCode = "NIU",
                    quantity = 1.0,
                    catalogUnitPrice = 1.50,
                    appliedUnitPrice = 1.50,
                    isPriceEdited = false,
                    isFreeSale = false,
                    conversionFactor = 1.0,
                    subtotal = 1.50
                )
            )
        )
    }
}
