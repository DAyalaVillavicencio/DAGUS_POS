package com.example.dagus.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DagusDao {
    // Categories & Subcategories
    @Query("SELECT * FROM categories ORDER BY name ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM subcategories ORDER BY name ASC")
    fun observeSubcategories(): Flow<List<SubcategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY id ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :categoryId LIMIT 1")
    suspend fun getCategoryById(categoryId: Long): CategoryEntity?

    @Query("SELECT * FROM subcategories ORDER BY id ASC")
    suspend fun getAllSubcategories(): List<SubcategoryEntity>

    @Query("SELECT * FROM subcategories WHERE id = :subcategoryId LIMIT 1")
    suspend fun getSubcategoryById(subcategoryId: Long): SubcategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :categoryId")
    suspend fun deleteCategory(categoryId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubcategory(subcategory: SubcategoryEntity): Long

    @Update
    suspend fun updateSubcategory(subcategory: SubcategoryEntity)

    @Query("DELETE FROM subcategories WHERE id = :subcategoryId")
    suspend fun deleteSubcategory(subcategoryId: Long)

    // Products & Variants
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM product_variants ORDER BY productId ASC, id ASC")
    fun observeAllVariants(): Flow<List<ProductVariantEntity>>

    @Query("SELECT * FROM products ORDER BY id ASC")
    suspend fun getAllProducts(): List<ProductEntity>

    @Query("SELECT * FROM product_variants ORDER BY productId ASC, id ASC")
    suspend fun getAllVariants(): List<ProductVariantEntity>

    @Query("SELECT * FROM product_variants WHERE productId = :productId ORDER BY id ASC")
    suspend fun getVariantsForProduct(productId: Long): List<ProductVariantEntity>

    @Query("SELECT * FROM product_variants WHERE id = :variantId LIMIT 1")
    suspend fun getVariantById(variantId: Long): ProductVariantEntity?

    @Query("SELECT * FROM products WHERE id = :productId")
    suspend fun getProductById(productId: Long): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: ProductEntity): Long

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Query("DELETE FROM products WHERE id = :productId")
    suspend fun deleteProduct(productId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVariant(variant: ProductVariantEntity): Long

    @Update
    suspend fun updateVariant(variant: ProductVariantEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVariants(variants: List<ProductVariantEntity>)

    @Query("DELETE FROM product_variants WHERE productId = :productId AND id NOT IN (:keepIds)")
    suspend fun deleteVariantsExcept(productId: Long, keepIds: List<Long>)

    @Query("DELETE FROM product_variants WHERE productId = :productId")
    suspend fun deleteAllVariantsForProduct(productId: Long)

    // Stock Batches (FEFO)
    @Query("SELECT * FROM stock_batches ORDER BY CASE WHEN expiryDateEpochDay IS NULL THEN 1 ELSE 0 END, expiryDateEpochDay ASC, receivedAtMillis ASC")
    fun observeStockBatches(): Flow<List<StockBatchEntity>>

    @Query(
        """
        SELECT * FROM stock_batches
        WHERE productId = :productId AND quantityRemaining > 0
        ORDER BY CASE WHEN expiryDateEpochDay IS NULL THEN 1 ELSE 0 END,
                 expiryDateEpochDay ASC,
                 receivedAtMillis ASC
        """
    )
    suspend fun getActiveBatchesFefo(productId: Long): List<StockBatchEntity>

    @Query(
        """
        SELECT * FROM stock_batches
        WHERE productId = :productId AND variantId = :variantId AND quantityRemaining > 0
        ORDER BY CASE WHEN expiryDateEpochDay IS NULL THEN 1 ELSE 0 END,
                 expiryDateEpochDay ASC,
                 receivedAtMillis ASC
        """
    )
    suspend fun getActiveVariantBatchesFefo(productId: Long, variantId: Long): List<StockBatchEntity>

    @Query("SELECT * FROM stock_batches ORDER BY id ASC")
    suspend fun getAllStockBatches(): List<StockBatchEntity>

    @Query("SELECT * FROM stock_batches WHERE id = :batchId LIMIT 1")
    suspend fun getBatchById(batchId: Long): StockBatchEntity?

    @Query("SELECT * FROM stock_batches WHERE productId = :productId ORDER BY id ASC")
    suspend fun getBatchesForProduct(productId: Long): List<StockBatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(batch: StockBatchEntity): Long

    @Update
    suspend fun updateBatch(batch: StockBatchEntity)

    @Query("DELETE FROM stock_batches WHERE id = :batchId")
    suspend fun deleteBatch(batchId: Long)

    // Sales & Items
    @Query("SELECT * FROM sales ORDER BY createdAtMillis DESC")
    fun observeSales(): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales ORDER BY createdAtMillis DESC")
    suspend fun getAllSales(): List<SaleEntity>

    @Query("SELECT * FROM sales WHERE id = :saleId LIMIT 1")
    suspend fun getSaleById(saleId: Long): SaleEntity?

    @Query("SELECT * FROM sales WHERE fullNumber = :fullNumber LIMIT 1")
    suspend fun getSaleByFullNumber(fullNumber: String): SaleEntity?

    @Query("SELECT * FROM sale_items ORDER BY saleId DESC, id ASC")
    fun observeAllSaleItems(): Flow<List<SaleItemEntity>>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId ORDER BY id ASC")
    suspend fun getSaleItemsForSale(saleId: Long): List<SaleItemEntity>

    @Query("DELETE FROM sale_items WHERE saleId = :saleId")
    suspend fun deleteSaleItemsForSale(saleId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSale(sale: SaleEntity): Long

    @Update
    suspend fun updateSale(sale: SaleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSaleItems(items: List<SaleItemEntity>)

    // Settings
    @Query("SELECT * FROM store_settings WHERE id = 1")
    fun observeSettings(): Flow<StoreSettingsEntity?>

    @Query("SELECT * FROM store_settings WHERE id = 1")
    suspend fun getSettings(): StoreSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: StoreSettingsEntity)

    // Users (usuarios_pos - Max 2 users)
    @Query("SELECT * FROM usuarios_pos ORDER BY id ASC")
    fun observeUsers(): Flow<List<PosUserEntity>>

    @Query("SELECT * FROM usuarios_pos ORDER BY id ASC")
    suspend fun getAllUsers(): List<PosUserEntity>

    @Query("SELECT * FROM usuarios_pos WHERE id = :userId LIMIT 1")
    suspend fun getUserById(userId: Long): PosUserEntity?

    @Query("SELECT * FROM usuarios_pos WHERE LOWER(username) = LOWER(:username) LIMIT 1")
    suspend fun getUserByUsername(username: String): PosUserEntity?

    @Query("SELECT * FROM usuarios_pos WHERE uuid = :uuid LIMIT 1")
    suspend fun getUserByUuid(uuid: String): PosUserEntity?

    @Query("SELECT COUNT(*) FROM usuarios_pos")
    suspend fun countUsers(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: PosUserEntity): Long

    @Update
    suspend fun updateUser(user: PosUserEntity)

    @Query("DELETE FROM usuarios_pos WHERE id = :userId")
    suspend fun deleteUserById(userId: Long)

    // Customer cache (clientes)
    @Query("SELECT * FROM clientes WHERE docNumber = :docNumber LIMIT 1")
    suspend fun getCustomerByDocNumber(docNumber: String): CustomerCacheEntity?

    @Query("SELECT * FROM clientes ORDER BY updatedAtMillis DESC")
    fun observeCustomers(): Flow<List<CustomerCacheEntity>>

    @Query("SELECT * FROM clientes ORDER BY updatedAtMillis DESC")
    suspend fun getAllCustomers(): List<CustomerCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(customer: CustomerCacheEntity): Long

    @Query("DELETE FROM clientes WHERE docNumber = :docNumber")
    suspend fun deleteCustomerByDocNumber(docNumber: String)

    // Pending offline sync queue (pending_sync_ops)
    @Query("SELECT COUNT(*) FROM pending_sync_ops")
    fun observePendingSyncCount(): Flow<Int>

    @Query("SELECT * FROM pending_sync_ops ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getPendingSyncOps(): List<PendingSyncEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueuePendingSync(op: PendingSyncEntity): Long

    @Query("DELETE FROM pending_sync_ops WHERE id = :opId")
    suspend fun deletePendingSyncById(opId: Long)

    @Query("DELETE FROM pending_sync_ops WHERE tableName = :tableName AND recordKey = :recordKey")
    suspend fun deletePendingSyncByKey(tableName: String, recordKey: String)

    @Query("SELECT COUNT(*) FROM products")
    suspend fun countProducts(): Int

    @Transaction
    suspend fun saveProductWithVariants(
        product: ProductEntity,
        variants: List<ProductVariantEntity>,
        initialStockQty: Double? = null,
        initialBatchNumber: String? = null,
        initialExpiryEpochDay: Long? = null
    ): Long {
        val productId = if (product.id == 0L) {
            insertProduct(product)
        } else {
            updateProduct(product)
            product.id
        }

        val existingIdsToKeep = variants.filter { it.id > 0L }.map { it.id }
        if (existingIdsToKeep.isEmpty()) {
            deleteAllVariantsForProduct(productId)
        } else {
            deleteVariantsExcept(productId, existingIdsToKeep)
        }

        val savedVariantIds = mutableListOf<Long>()
        variants.forEachIndexed { index, variant ->
            val vId = insertVariant(
                variant.copy(
                    productId = productId,
                    isDefault = index == 0
                )
            )
            savedVariantIds.add(vId)
        }

        if (product.id == 0L && initialStockQty != null && initialStockQty > 0.0) {
            val batchNum = initialBatchNumber?.takeIf { it.isNotBlank() } ?: "LOT-INI-${productId}"
            if (product.hasIndependentVariantStock && savedVariantIds.isNotEmpty()) {
                savedVariantIds.forEachIndexed { idx, vId ->
                    insertBatch(
                        StockBatchEntity(
                            productId = productId,
                            variantId = vId,
                            batchNumber = "$batchNum-${idx + 1}",
                            quantityRemaining = initialStockQty,
                            expiryDateEpochDay = initialExpiryEpochDay,
                            notes = "Stock inicial"
                        )
                    )
                }
            } else {
                insertBatch(
                    StockBatchEntity(
                        productId = productId,
                        variantId = null,
                        batchNumber = batchNum,
                        quantityRemaining = initialStockQty,
                        expiryDateEpochDay = initialExpiryEpochDay,
                        notes = "Stock inicial"
                    )
                )
            }
        }
        return productId
    }

    @Transaction
    suspend fun deductStockFefo(productId: Long, variantId: Long?, baseQtyToDeduct: Double) {
        val product = getProductById(productId) ?: return
        var remainingToDeduct = baseQtyToDeduct.coerceAtLeast(0.0)
        if (remainingToDeduct <= 0.0) return

        val batches = if (product.hasIndependentVariantStock && variantId != null) {
            getActiveVariantBatchesFefo(productId, variantId)
        } else {
            getActiveBatchesFefo(productId)
        }

        for (batch in batches) {
            if (remainingToDeduct <= 0.0001) break
            val take = minOf(batch.quantityRemaining, remainingToDeduct)
            val newQty = (batch.quantityRemaining - take).coerceAtLeast(0.0)
            updateBatch(batch.copy(quantityRemaining = newQty))
            remainingToDeduct -= take
        }
    }
}
