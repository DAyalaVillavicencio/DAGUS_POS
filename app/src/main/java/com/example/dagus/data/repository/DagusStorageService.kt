package com.example.dagus.data.repository

import com.example.dagus.data.local.CategoryEntity
import com.example.dagus.data.local.CustomerCacheEntity
import com.example.dagus.data.local.DagusDao
import com.example.dagus.data.local.DagusDemoSeeder
import com.example.dagus.data.local.PendingSyncEntity
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.ProductEntity
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.local.SaleEntity
import com.example.dagus.data.local.SaleItemEntity
import com.example.dagus.data.local.StockBatchEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.local.SubcategoryEntity
import com.example.dagus.data.model.CartItem
import com.example.dagus.data.model.CategoryWithSubs
import com.example.dagus.data.model.CustomerDocType
import com.example.dagus.data.model.ExpiryStatus
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.data.model.ProductWithDetails
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.StockAlertSummary
import com.example.dagus.data.model.StockStatus
import com.example.dagus.data.model.UserRole
import com.example.dagus.data.model.computeExpiryStatus
import com.example.dagus.data.model.epochDayToday
import com.example.dagus.data.service.FullCloudSyncResult
import com.example.dagus.data.service.PasswordSecurity
import com.example.dagus.data.service.SupabaseCloudService
import com.example.dagus.data.service.SupabaseSyncResult
import com.example.dagus.data.service.SupabaseUsersSyncService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

const val MAX_POS_USERS = 2

/**
 * Decoupled persistence contract backed locally by Room SQLite and synchronized
 * with Supabase (`usuarios_pos`) when cloud credentials are configured.
 */
interface DagusStorageService {
    suspend fun initializeIfNeeded()
    fun observeSnapshot(): Flow<PosDashboardSnapshot>

    // Auth & Users (Max 2 users)
    suspend fun authenticateUser(username: String, plainPassword: String): Result<PosUserEntity>
    suspend fun getUserById(userId: Long): PosUserEntity?
    suspend fun createUser(
        username: String,
        displayName: String,
        role: UserRole,
        plainPassword: String
    ): Result<Pair<PosUserEntity, String>>

    suspend fun updateUser(
        userId: Long,
        username: String,
        displayName: String,
        role: UserRole,
        isActive: Boolean,
        newPlainPassword: String?
    ): Result<Pair<PosUserEntity, String>>

    suspend fun deleteUser(userId: Long, currentUserId: Long): Result<String>
    suspend fun syncUsersWithSupabase(): SupabaseSyncResult
    suspend fun syncAllWithSupabase(): FullCloudSyncResult
    fun observePendingSyncCount(): Flow<Int>

    // Customers smart cache (clientes - local Room + Supabase sync)
    suspend fun getCachedCustomer(docNumber: String): Pair<CustomerCacheEntity, String>?
    suspend fun saveCachedCustomer(
        docType: CustomerDocType,
        docNumber: String,
        fullName: String,
        address: String,
        sunatEstado: String,
        sunatCondicion: String,
        whatsapp: String
    )

    // Catalog & Inventory
    suspend fun saveCategory(name: String, iconKey: String = "store"): Long
    suspend fun deleteCategory(categoryId: Long)
    suspend fun saveSubcategory(categoryId: Long, name: String): Long
    suspend fun deleteSubcategory(subcategoryId: Long)

    suspend fun saveProduct(
        product: ProductEntity,
        variants: List<ProductVariantEntity>,
        initialStockQty: Double? = null,
        initialBatchNumber: String? = null,
        initialExpiryEpochDay: Long? = null
    ): Long

    suspend fun deleteProduct(productId: Long)

    suspend fun registerStockEntry(
        productId: Long,
        variantId: Long?,
        batchNumber: String,
        quantity: Double,
        expiryDateEpochDay: Long?,
        notes: String
    )

    suspend fun adjustBatchQuantity(batch: StockBatchEntity, newQuantity: Double, notes: String)
    suspend fun deleteBatch(batchId: Long)

    suspend fun completeSale(
        cartItems: List<CartItem>,
        customerDocType: CustomerDocType,
        customerDocNumber: String,
        customerName: String,
        customerAddress: String,
        customerWhatsapp: String,
        paymentMethod: PaymentMethod,
        amountReceived: Double,
        attendedBy: String,
        notes: String = ""
    ): SaleWithItems

    suspend fun saveSettings(settings: StoreSettingsEntity)
}

class RoomDagusStorageService(
    private val dao: DagusDao,
    private val supabaseUsersSync: SupabaseUsersSyncService = SupabaseUsersSyncService(),
    private val cloudSync: SupabaseCloudService = SupabaseCloudService()
) : DagusStorageService {

    override fun observePendingSyncCount(): Flow<Int> = dao.observePendingSyncCount()

    private suspend fun pushOrQueueUpsert(
        table: String,
        conflictColumn: String,
        recordKey: String,
        payloadJson: String
    ) {
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val ok = cloudSync.upsertRecord(table, conflictColumn, payloadJson, settings)
        if (ok) {
            dao.deletePendingSyncByKey(table, recordKey)
        } else if (cloudSync.isConfigured(settings)) {
            dao.enqueuePendingSync(
                PendingSyncEntity(
                    tableName = table,
                    operation = SupabaseCloudService.OP_UPSERT,
                    recordKey = recordKey,
                    payloadJson = payloadJson
                )
            )
        }
    }

    private suspend fun pushOrQueueDelete(
        table: String,
        keyColumn: String,
        recordKey: String
    ) {
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val ok = cloudSync.deleteRecord(table, keyColumn, recordKey, settings)
        if (ok) {
            dao.deletePendingSyncByKey(table, recordKey)
        } else if (cloudSync.isConfigured(settings)) {
            dao.enqueuePendingSync(
                PendingSyncEntity(
                    tableName = table,
                    operation = SupabaseCloudService.OP_DELETE,
                    recordKey = recordKey,
                    payloadJson = "{}"
                )
            )
        }
    }

    override suspend fun syncAllWithSupabase(): FullCloudSyncResult {
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        if (!cloudSync.isConfigured(settings)) {
            return FullCloudSyncResult(
                synced = false,
                message = "Modo offline local (configura Supabase para sincronizar con Web)",
                pendingRemaining = dao.getPendingSyncOps().size
            )
        }
        runCatching { syncUsersWithSupabase() }
        return cloudSync.fullSync(dao, settings)
    }

    override suspend fun initializeIfNeeded() {
        DagusDemoSeeder.seedIfEmpty(dao)
    }

    override fun observeSnapshot(): Flow<PosDashboardSnapshot> {
        val catalogFlow = combine(
            dao.observeCategories(),
            dao.observeSubcategories(),
            dao.observeProducts(),
            dao.observeAllVariants(),
            dao.observeStockBatches()
        ) { categories, subcategories, products, variants, batches ->
            val subMap = subcategories.groupBy { it.categoryId }
            val catById = categories.associateBy { it.id }
            val subById = subcategories.associateBy { it.id }
            val variantsByProduct = variants.groupBy { it.productId }
            val batchesByProduct = batches.groupBy { it.productId }
            val today = epochDayToday()

            val categoryWithSubs = categories.map { cat ->
                CategoryWithSubs(cat, subMap[cat.id].orEmpty())
            }

            val detailedProducts = products.map { product ->
                val pVariants = variantsByProduct[product.id].orEmpty()
                val pBatches = batchesByProduct[product.id].orEmpty()
                val totalStock = pBatches.sumOf { it.quantityRemaining }
                val stockStatus = when {
                    totalStock <= 0.0001 -> StockStatus.OUT_OF_STOCK
                    totalStock <= product.minStockAlert -> StockStatus.LOW
                    else -> StockStatus.OPTIMAL
                }
                val activeDatedBatches = pBatches.filter {
                    it.quantityRemaining > 0.0001 && it.expiryDateEpochDay != null
                }
                val earliestExpiry = activeDatedBatches.minOfOrNull { it.expiryDateEpochDay!! }
                val expiryStatus = computeExpiryStatus(earliestExpiry, today)

                ProductWithDetails(
                    product = product,
                    categoryName = catById[product.categoryId]?.name ?: "General",
                    subcategoryName = product.subcategoryId?.let { subById[it]?.name },
                    variants = pVariants,
                    batches = pBatches,
                    totalBaseStock = totalStock,
                    stockStatus = stockStatus,
                    earliestExpiryEpochDay = earliestExpiry,
                    expiryStatus = expiryStatus
                )
            }

            val activeBatches = batches.filter { it.quantityRemaining > 0.0001 }
            val expiringSoonCount = activeBatches.count {
                computeExpiryStatus(it.expiryDateEpochDay, today) == ExpiryStatus.EXPIRING_SOON
            }
            val expiredCount = activeBatches.count {
                computeExpiryStatus(it.expiryDateEpochDay, today) == ExpiryStatus.EXPIRED
            }
            val alerts = StockAlertSummary(
                outOfStockCount = detailedProducts.count { it.stockStatus == StockStatus.OUT_OF_STOCK },
                lowStockCount = detailedProducts.count { it.stockStatus == StockStatus.LOW },
                expiringSoonCount = expiringSoonCount,
                expiredCount = expiredCount
            )

            Triple(categoryWithSubs, detailedProducts, alerts)
        }

        val salesFlow = combine(
            dao.observeSales(),
            dao.observeAllSaleItems()
        ) { sales, items ->
            val itemsBySale = items.groupBy { it.saleId }
            sales.map { sale ->
                SaleWithItems(sale = sale, items = itemsBySale[sale.id].orEmpty())
            }
        }

        return combine(
            dao.observeSettings(),
            catalogFlow,
            salesFlow,
            dao.observeUsers()
        ) { settings, catalogTriple, sales, users ->
            PosDashboardSnapshot(
                settings = settings ?: StoreSettingsEntity(),
                categories = catalogTriple.first,
                products = catalogTriple.second,
                sales = sales,
                alerts = catalogTriple.third,
                users = users
            )
        }
    }

    override suspend fun authenticateUser(username: String, plainPassword: String): Result<PosUserEntity> {
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || plainPassword.isEmpty()) {
            return Result.failure(IllegalArgumentException("Ingresa tu usuario y contraseña."))
        }
        val found = dao.getUserByUsername(cleanUser)
            ?: return Result.failure(IllegalArgumentException("Usuario o contraseña incorrectos."))

        if (!PasswordSecurity.verifyPassword(plainPassword, found.passwordHash)) {
            return Result.failure(IllegalArgumentException("Usuario o contraseña incorrectos."))
        }
        if (!found.isActive) {
            return Result.failure(IllegalStateException("Este usuario está desactivado. Contacta al Administrador."))
        }
        return Result.success(found)
    }

    override suspend fun getUserById(userId: Long): PosUserEntity? = dao.getUserById(userId)

    override suspend fun createUser(
        username: String,
        displayName: String,
        role: UserRole,
        plainPassword: String
    ): Result<Pair<PosUserEntity, String>> {
        val cleanUsername = username.trim().lowercase(Locale.ROOT)
        val cleanDisplay = displayName.trim()
        if (cleanUsername.length < 3 || cleanUsername.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("El usuario debe tener al menos 3 caracteres sin espacios."))
        }
        if (cleanDisplay.isEmpty()) {
            return Result.failure(IllegalArgumentException("Ingresa el nombre para mostrar."))
        }
        if (plainPassword.length < 4) {
            return Result.failure(IllegalArgumentException("La contraseña debe tener al menos 4 caracteres."))
        }
        if (dao.countUsers() >= MAX_POS_USERS) {
            return Result.failure(IllegalStateException("Límite máximo de 2 usuarios alcanzado."))
        }
        if (dao.getUserByUsername(cleanUsername) != null) {
            return Result.failure(IllegalArgumentException("El nombre de usuario '$cleanUsername' ya existe."))
        }

        val entity = PosUserEntity(
            uuid = UUID.randomUUID().toString(),
            username = cleanUsername,
            displayName = cleanDisplay,
            role = role.name,
            passwordHash = PasswordSecurity.hashPassword(plainPassword),
            isActive = true,
            updatedAtMillis = System.currentTimeMillis()
        )
        val id = dao.insertUser(entity)
        val saved = entity.copy(id = id)
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val syncRes = supabaseUsersSync.pushUpsertUser(saved, settings)
        if (!syncRes.synced && cloudSync.isConfigured(settings)) {
            dao.enqueuePendingSync(
                PendingSyncEntity(
                    tableName = SupabaseCloudService.TABLE_USERS,
                    operation = SupabaseCloudService.OP_UPSERT,
                    recordKey = saved.uuid,
                    payloadJson = cloudSync.userToJson(saved).toString()
                )
            )
        }
        val msg = if (syncRes.synced) "Usuario creado y sincronizado con Supabase" else "Usuario creado localmente"
        return Result.success(saved to msg)
    }

    override suspend fun updateUser(
        userId: Long,
        username: String,
        displayName: String,
        role: UserRole,
        isActive: Boolean,
        newPlainPassword: String?
    ): Result<Pair<PosUserEntity, String>> {
        val existing = dao.getUserById(userId)
            ?: return Result.failure(IllegalArgumentException("Usuario no encontrado."))

        val cleanUsername = username.trim().lowercase(Locale.ROOT)
        val cleanDisplay = displayName.trim()
        if (cleanUsername.length < 3 || cleanUsername.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("El usuario debe tener al menos 3 caracteres sin espacios."))
        }
        if (cleanDisplay.isEmpty()) {
            return Result.failure(IllegalArgumentException("El nombre no puede estar vacío."))
        }
        if (!newPlainPassword.isNullOrEmpty() && newPlainPassword.length < 4) {
            return Result.failure(IllegalArgumentException("La nueva contraseña debe tener al menos 4 caracteres."))
        }

        val duplicate = dao.getUserByUsername(cleanUsername)
        if (duplicate != null && duplicate.id != userId) {
            return Result.failure(IllegalArgumentException("El usuario '$cleanUsername' ya está en uso."))
        }

        val allUsers = dao.getAllUsers()
        val otherActiveAdmins = allUsers.count {
            it.id != userId && it.isActive && UserRole.fromCode(it.role) == UserRole.ADMINISTRADOR
        }
        val willRemainActiveAdmin = isActive && role == UserRole.ADMINISTRADOR
        if (!willRemainActiveAdmin && otherActiveAdmins == 0) {
            return Result.failure(IllegalStateException("Debe existir al menos 1 Administrador activo en el sistema."))
        }

        val updated = existing.copy(
            username = cleanUsername,
            displayName = cleanDisplay,
            role = role.name,
            isActive = isActive,
            passwordHash = if (!newPlainPassword.isNullOrEmpty()) {
                PasswordSecurity.hashPassword(newPlainPassword)
            } else {
                existing.passwordHash
            },
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.updateUser(updated)

        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val syncRes = supabaseUsersSync.pushUpsertUser(updated, settings)
        if (!syncRes.synced && cloudSync.isConfigured(settings)) {
            dao.enqueuePendingSync(
                PendingSyncEntity(
                    tableName = SupabaseCloudService.TABLE_USERS,
                    operation = SupabaseCloudService.OP_UPSERT,
                    recordKey = updated.uuid,
                    payloadJson = cloudSync.userToJson(updated).toString()
                )
            )
        }
        val msg = if (syncRes.synced) "Usuario actualizado y sincronizado con Supabase" else "Usuario actualizado localmente"
        return Result.success(updated to msg)
    }

    override suspend fun deleteUser(userId: Long, currentUserId: Long): Result<String> {
        val target = dao.getUserById(userId)
            ?: return Result.failure(IllegalArgumentException("Usuario no encontrado."))
        if (userId == currentUserId) {
            return Result.failure(IllegalStateException("No puedes eliminar tu propia sesión activa."))
        }
        val allUsers = dao.getAllUsers()
        val remainingActiveAdmins = allUsers.count {
            it.id != userId && it.isActive && UserRole.fromCode(it.role) == UserRole.ADMINISTRADOR
        }
        if (remainingActiveAdmins == 0) {
            return Result.failure(IllegalStateException("Debe quedar al menos 1 Administrador activo."))
        }

        dao.deleteUserById(userId)
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val syncRes = supabaseUsersSync.pushDeleteUser(target.uuid, settings)
        if (!syncRes.synced && cloudSync.isConfigured(settings)) {
            dao.enqueuePendingSync(
                PendingSyncEntity(
                    tableName = SupabaseCloudService.TABLE_USERS,
                    operation = SupabaseCloudService.OP_DELETE,
                    recordKey = target.uuid,
                    payloadJson = "{}"
                )
            )
        }
        return Result.success(
            if (syncRes.synced) "Usuario eliminado y sincronizado con Supabase"
            else "Usuario eliminado. Cupo liberado."
        )
    }

    override suspend fun syncUsersWithSupabase(): SupabaseSyncResult {
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val pullResult = supabaseUsersSync.pullUsers(settings)
        if (!pullResult.synced) return pullResult

        val localUsers = dao.getAllUsers()
        val localByUuid = localUsers.associateBy { it.uuid }
        val remoteByUuid = pullResult.remoteUsers.associateBy { it.uuid }

        // Merge remote -> local respecting newer timestamp and max 2 users
        for (remote in pullResult.remoteUsers.take(MAX_POS_USERS)) {
            val localMatch = localByUuid[remote.uuid] ?: dao.getUserByUsername(remote.username)
            if (localMatch == null) {
                if (dao.countUsers() < MAX_POS_USERS) {
                    dao.insertUser(remote)
                }
            } else if (remote.updatedAtMillis > localMatch.updatedAtMillis) {
                dao.updateUser(
                    localMatch.copy(
                        uuid = remote.uuid,
                        username = remote.username,
                        displayName = remote.displayName,
                        role = remote.role,
                        passwordHash = remote.passwordHash,
                        isActive = remote.isActive,
                        updatedAtMillis = remote.updatedAtMillis
                    )
                )
            }
        }

        // Push any local users that are newer or missing remotely
        val refreshedLocal = dao.getAllUsers().take(MAX_POS_USERS)
        for (local in refreshedLocal) {
            val remote = remoteByUuid[local.uuid]
            if (remote == null || local.updatedAtMillis > remote.updatedAtMillis) {
                supabaseUsersSync.pushUpsertUser(local, settings)
            }
        }

        return SupabaseSyncResult(
            synced = true,
            message = "Usuarios sincronizados con Supabase (${dao.countUsers()}/$MAX_POS_USERS)",
            remoteUsers = dao.getAllUsers()
        )
    }

    override suspend fun getCachedCustomer(docNumber: String): Pair<CustomerCacheEntity, String>? {
        val clean = docNumber.filter { it.isDigit() }
        if (clean.length != 8 && clean.length != 11) return null

        val local = dao.getCustomerByDocNumber(clean)
        if (local != null) {
            return local to "Cargado desde caché local (sin consumo API)"
        }

        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val remote = supabaseUsersSync.pullCustomerByDoc(clean, settings)
        if (remote != null) {
            dao.upsertCustomer(remote)
            return remote to "Cargado desde Supabase clientes (sin consumo API)"
        }
        return null
    }

    override suspend fun saveCachedCustomer(
        docType: CustomerDocType,
        docNumber: String,
        fullName: String,
        address: String,
        sunatEstado: String,
        sunatCondicion: String,
        whatsapp: String
    ) {
        val clean = docNumber.filter { it.isDigit() }
        val cleanName = fullName.trim()
        if ((clean.length != 8 && clean.length != 11) || cleanName.isEmpty()) return

        val existing = dao.getCustomerByDocNumber(clean)
        val merged = CustomerCacheEntity(
            id = existing?.id ?: 0L,
            docType = if (clean.length == 11) CustomerDocType.RUC.name else docType.name,
            docNumber = clean,
            fullName = cleanName,
            address = address.trim().ifEmpty { existing?.address.orEmpty() },
            sunatEstado = sunatEstado.trim().ifEmpty { existing?.sunatEstado.orEmpty() },
            sunatCondicion = sunatCondicion.trim().ifEmpty { existing?.sunatCondicion.orEmpty() },
            whatsapp = whatsapp.trim().ifEmpty { existing?.whatsapp.orEmpty() },
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertCustomer(merged)
        pushOrQueueUpsert(
            table = SupabaseCloudService.TABLE_CUSTOMERS,
            conflictColumn = "doc_number",
            recordKey = merged.docNumber,
            payloadJson = cloudSync.customerToJson(merged).toString()
        )
    }

    override suspend fun saveCategory(name: String, iconKey: String): Long {
        val entity = CategoryEntity(name = name.trim(), iconKey = iconKey)
        val id = dao.insertCategory(entity)
        val saved = entity.copy(id = id)
        pushOrQueueUpsert(
            table = SupabaseCloudService.TABLE_CATEGORIES,
            conflictColumn = "id",
            recordKey = id.toString(),
            payloadJson = cloudSync.categoryToJson(saved).toString()
        )
        return id
    }

    override suspend fun deleteCategory(categoryId: Long) {
        dao.deleteCategory(categoryId)
        pushOrQueueDelete(SupabaseCloudService.TABLE_CATEGORIES, "id", categoryId.toString())
    }

    override suspend fun saveSubcategory(categoryId: Long, name: String): Long {
        val entity = SubcategoryEntity(categoryId = categoryId, name = name.trim())
        val id = dao.insertSubcategory(entity)
        val saved = entity.copy(id = id)
        pushOrQueueUpsert(
            table = SupabaseCloudService.TABLE_SUBCATEGORIES,
            conflictColumn = "id",
            recordKey = id.toString(),
            payloadJson = cloudSync.subcategoryToJson(saved).toString()
        )
        return id
    }

    override suspend fun deleteSubcategory(subcategoryId: Long) {
        dao.deleteSubcategory(subcategoryId)
        pushOrQueueDelete(SupabaseCloudService.TABLE_SUBCATEGORIES, "id", subcategoryId.toString())
    }

    override suspend fun saveProduct(
        product: ProductEntity,
        variants: List<ProductVariantEntity>,
        initialStockQty: Double?,
        initialBatchNumber: String?,
        initialExpiryEpochDay: Long?
    ): Long {
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        var resolvedImageUri = product.imageUri
        var pendingLocalImagePath: String? = null

        // Upload local product photo to Supabase Storage (bucket: productos-imagenes) when online
        if (!resolvedImageUri.isNullOrBlank() && !resolvedImageUri.startsWith("https://", ignoreCase = true)) {
            val localFile = File(resolvedImageUri)
            if (localFile.exists() && cloudSync.isConfigured(settings)) {
                val uploadedUrl = cloudSync.uploadProductImage(localFile, settings).getOrNull()
                if (uploadedUrl != null) {
                    resolvedImageUri = uploadedUrl
                } else {
                    pendingLocalImagePath = localFile.absolutePath
                }
            }
        }

        val productId = dao.saveProductWithVariants(
            product = product.copy(imageUri = resolvedImageUri),
            variants = variants,
            initialStockQty = initialStockQty,
            initialBatchNumber = initialBatchNumber,
            initialExpiryEpochDay = initialExpiryEpochDay
        )

        val savedProduct = dao.getProductById(productId)
        val savedVariants = dao.getVariantsForProduct(productId)
        if (savedProduct != null) {
            pushOrQueueUpsert(
                table = SupabaseCloudService.TABLE_PRODUCTS,
                conflictColumn = "id",
                recordKey = productId.toString(),
                payloadJson = cloudSync.productToJson(savedProduct, savedVariants).toString()
            )
            if (pendingLocalImagePath != null) {
                dao.enqueuePendingSync(
                    PendingSyncEntity(
                        tableName = SupabaseCloudService.STORAGE_BUCKET,
                        operation = SupabaseCloudService.OP_UPLOAD_IMAGE,
                        recordKey = productId.toString(),
                        payloadJson = JSONObject().put("local_path", pendingLocalImagePath).toString()
                    )
                )
            }
        }

        // Sync any newly created initial stock batches
        if (product.id == 0L && initialStockQty != null && initialStockQty > 0.0) {
            dao.getBatchesForProduct(productId).forEach { batch ->
                pushOrQueueUpsert(
                    table = SupabaseCloudService.TABLE_STOCK_BATCHES,
                    conflictColumn = "id",
                    recordKey = batch.id.toString(),
                    payloadJson = cloudSync.batchToJson(batch).toString()
                )
            }
        }
        return productId
    }

    override suspend fun deleteProduct(productId: Long) {
        dao.deleteProduct(productId)
        pushOrQueueDelete(SupabaseCloudService.TABLE_PRODUCTS, "id", productId.toString())
    }

    override suspend fun registerStockEntry(
        productId: Long,
        variantId: Long?,
        batchNumber: String,
        quantity: Double,
        expiryDateEpochDay: Long?,
        notes: String
    ) {
        val entity = StockBatchEntity(
            productId = productId,
            variantId = variantId,
            batchNumber = batchNumber.trim().ifEmpty { "LOT-${System.currentTimeMillis() % 100000}" },
            quantityRemaining = quantity.coerceAtLeast(0.0),
            expiryDateEpochDay = expiryDateEpochDay,
            notes = notes.trim()
        )
        val batchId = dao.insertBatch(entity)
        pushOrQueueUpsert(
            table = SupabaseCloudService.TABLE_STOCK_BATCHES,
            conflictColumn = "id",
            recordKey = batchId.toString(),
            payloadJson = cloudSync.batchToJson(entity.copy(id = batchId)).toString()
        )
    }

    override suspend fun adjustBatchQuantity(batch: StockBatchEntity, newQuantity: Double, notes: String) {
        val updated = batch.copy(
            quantityRemaining = newQuantity.coerceAtLeast(0.0),
            notes = notes.ifBlank { batch.notes }
        )
        dao.updateBatch(updated)
        pushOrQueueUpsert(
            table = SupabaseCloudService.TABLE_STOCK_BATCHES,
            conflictColumn = "id",
            recordKey = updated.id.toString(),
            payloadJson = cloudSync.batchToJson(updated).toString()
        )
    }

    override suspend fun deleteBatch(batchId: Long) {
        dao.deleteBatch(batchId)
        pushOrQueueDelete(SupabaseCloudService.TABLE_STOCK_BATCHES, "id", batchId.toString())
    }

    override suspend fun completeSale(
        cartItems: List<CartItem>,
        customerDocType: CustomerDocType,
        customerDocNumber: String,
        customerName: String,
        customerAddress: String,
        customerWhatsapp: String,
        paymentMethod: PaymentMethod,
        amountReceived: Double,
        attendedBy: String,
        notes: String
    ): SaleWithItems {
        val currentSettings = dao.getSettings() ?: StoreSettingsEntity()

        val (series, correlative, docTypeLabel, updatedSettings) = when {
            currentSettings.sunatEnabled && customerDocType == CustomerDocType.RUC -> {
                val c = currentSettings.nextFacturaCorrelative
                Quad(
                    currentSettings.facturaSeries,
                    c,
                    "FACTURA ELECTRÓNICA",
                    currentSettings.copy(nextFacturaCorrelative = c + 1)
                )
            }
            currentSettings.sunatEnabled -> {
                val c = currentSettings.nextBoletaCorrelative
                Quad(
                    currentSettings.boletaSeries,
                    c,
                    "BOLETA DE VENTA ELECTRÓNICA",
                    currentSettings.copy(nextBoletaCorrelative = c + 1)
                )
            }
            else -> {
                val c = currentSettings.nextInternalCorrelative
                Quad(
                    currentSettings.internalSeries,
                    c,
                    "NOTA DE VENTA",
                    currentSettings.copy(nextInternalCorrelative = c + 1)
                )
            }
        }

        val fullNumber = "$series-${String.format(Locale.US, "%06d", correlative)}"
        val total = cartItems.sumOf { it.subtotal }
        val received = if (paymentMethod == PaymentMethod.EFECTIVO) amountReceived else total
        val change = if (paymentMethod == PaymentMethod.EFECTIVO) (received - total).coerceAtLeast(0.0) else 0.0

        val saleEntity = SaleEntity(
            series = series,
            correlative = correlative,
            fullNumber = fullNumber,
            documentTypeLabel = docTypeLabel,
            createdAtMillis = System.currentTimeMillis(),
            customerDocType = customerDocType.name,
            customerDocNumber = customerDocNumber.trim(),
            customerName = customerName.trim().ifEmpty { "CLIENTE VARIOS" },
            customerAddress = customerAddress.trim(),
            customerWhatsapp = customerWhatsapp.trim(),
            paymentMethod = paymentMethod.name,
            totalAmount = total,
            amountReceived = received,
            changeGiven = change,
            attendedBy = attendedBy.trim().ifEmpty { "Administrador DAGUS" },
            notes = notes.trim()
        )

        val saleId = dao.insertSale(saleEntity)
        val itemEntities = cartItems.map { item ->
            SaleItemEntity(
                saleId = saleId,
                productId = item.productId,
                variantId = item.variantId,
                description = item.description,
                variantName = item.variantName,
                unitCode = item.unitCode,
                quantity = item.quantity,
                catalogUnitPrice = item.catalogUnitPrice,
                appliedUnitPrice = item.appliedUnitPrice,
                isPriceEdited = item.isPriceEdited,
                isFreeSale = item.isFreeSale,
                conversionFactor = item.conversionFactor,
                subtotal = item.subtotal
            )
        }
        dao.insertSaleItems(itemEntities)
        dao.upsertSettings(updatedSettings)

        val affectedProductIds = mutableSetOf<Long>()
        cartItems.filter { !it.isFreeSale && it.productId != null }.forEach { item ->
            val pid = item.productId!!
            affectedProductIds.add(pid)
            val baseQtyToDeduct = item.quantity * item.conversionFactor
            dao.deductStockFefo(
                productId = pid,
                variantId = item.variantId,
                baseQtyToDeduct = baseQtyToDeduct
            )
        }

        val savedSale = saleEntity.copy(id = saleId)
        // Push sale + deducted stock batches to Supabase (or queue automatically if offline)
        pushOrQueueUpsert(
            table = SupabaseCloudService.TABLE_SALES,
            conflictColumn = "full_number",
            recordKey = savedSale.fullNumber,
            payloadJson = cloudSync.saleToJson(savedSale, itemEntities).toString()
        )
        affectedProductIds.forEach { pid ->
            dao.getBatchesForProduct(pid).forEach { batch ->
                pushOrQueueUpsert(
                    table = SupabaseCloudService.TABLE_STOCK_BATCHES,
                    conflictColumn = "id",
                    recordKey = batch.id.toString(),
                    payloadJson = cloudSync.batchToJson(batch).toString()
                )
            }
        }

        return SaleWithItems(sale = savedSale, items = itemEntities)
    }

    override suspend fun saveSettings(settings: StoreSettingsEntity) {
        dao.upsertSettings(settings.copy(id = 1))
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
