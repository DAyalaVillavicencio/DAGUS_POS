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
import com.example.dagus.data.model.DispatchGuideInfo
import com.example.dagus.data.model.DocumentNotesHelper
import com.example.dagus.data.model.DocumentNotesMetadata
import com.example.dagus.data.model.ExpiryStatus
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.data.model.PosDocumentType
import com.example.dagus.data.model.ProductWithDetails
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.StockAlertSummary
import com.example.dagus.data.model.StockStatus
import com.example.dagus.data.model.SunatBillingResult
import com.example.dagus.data.model.SunatTaxCalculator
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.TaxAffectation
import com.example.dagus.data.model.UserRole
import com.example.dagus.data.model.computeExpiryStatus
import com.example.dagus.data.model.epochDayToday
import com.example.dagus.data.model.parseDateToEpochDay
import android.graphics.BitmapFactory
import com.example.dagus.data.service.ApisPeruBillingService
import com.example.dagus.data.service.ExcelImportSummary
import com.example.dagus.data.service.ExcelProductRow
import com.example.dagus.data.service.FullCloudSyncResult
import com.example.dagus.data.service.GlobalSettingsRemoteRecord
import com.example.dagus.data.service.GlobalSettingsUserDto
import com.example.dagus.data.service.PasswordSecurity
import com.example.dagus.data.service.SupabaseCloudService
import com.example.dagus.data.service.SupabaseGlobalSettingsService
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
    suspend fun pullUsersFromCloudForLogin(): SupabaseSyncResult
    suspend fun syncUsersWithSupabase(): SupabaseSyncResult
    suspend fun syncGlobalSettingsWithSupabase(logoCacheFileOverride: File? = null): Boolean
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
    suspend fun deleteCustomer(docNumber: String)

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

    suspend fun importCatalogFromExcelRows(rows: List<ExcelProductRow>): ExcelImportSummary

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
        documentType: PosDocumentType = PosDocumentType.NOTA_VENTA,
        customerDocType: CustomerDocType,
        customerDocNumber: String,
        customerName: String,
        customerAddress: String,
        customerWhatsapp: String,
        paymentMethod: PaymentMethod,
        amountReceived: Double,
        attendedBy: String,
        validityDays: Int? = null,
        dispatchGuide: DispatchGuideInfo? = null,
        deductStockOnDispatch: Boolean = true,
        convertedFromQuote: String? = null,
        notes: String = ""
    ): SaleWithItems

    suspend fun saveSettings(settings: StoreSettingsEntity)
    suspend fun saveAndUploadStoreLogo(localPngPath: String, logoBase64DataUri: String? = null): Result<String>
    suspend fun removeStoreLogo(): Boolean
    suspend fun sendSaleToSunat(saleWithItems: SaleWithItems): SaleWithItems
    suspend fun updateSaleSunatResult(saleId: Long, sunatResult: SunatBillingResult): SaleWithItems?
}

class RoomDagusStorageService(
    private val dao: DagusDao,
    private val supabaseUsersSync: SupabaseUsersSyncService = SupabaseUsersSyncService(),
    private val cloudSync: SupabaseCloudService = SupabaseCloudService(),
    private val apisPeruBilling: ApisPeruBillingService = ApisPeruBillingService(),
    private val globalSettingsSync: SupabaseGlobalSettingsService = SupabaseGlobalSettingsService(),
    private val logoCacheFile: File? = null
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
        val refreshedSettings = dao.getSettings() ?: settings
        return cloudSync.fullSync(dao, refreshedSettings)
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
                    product.isService -> StockStatus.OPTIMAL
                    totalStock <= 0.0001 -> StockStatus.OUT_OF_STOCK
                    totalStock <= product.minStockAlert -> StockStatus.LOW
                    else -> StockStatus.OPTIMAL
                }
                val activeDatedBatches = pBatches.filter {
                    it.quantityRemaining > 0.0001 && it.expiryDateEpochDay != null
                }
                val earliestExpiry = if (product.isService) null else activeDatedBatches.minOfOrNull { it.expiryDateEpochDay!! }
                val expiryStatus = if (product.isService) ExpiryStatus.NONE else computeExpiryStatus(earliestExpiry, today)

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

            val serviceProductIds = products.filter { it.isService }.map { it.id }.toSet()
            val activeBatches = batches.filter { it.quantityRemaining > 0.0001 && it.productId !in serviceProductIds }
            val expiringSoonCount = activeBatches.count {
                computeExpiryStatus(it.expiryDateEpochDay, today) == ExpiryStatus.EXPIRING_SOON
            }
            val expiredCount = activeBatches.count {
                computeExpiryStatus(it.expiryDateEpochDay, today) == ExpiryStatus.EXPIRED
            }
            val alerts = StockAlertSummary(
                outOfStockCount = detailedProducts.count { !it.product.isService && it.stockStatus == StockStatus.OUT_OF_STOCK },
                lowStockCount = detailedProducts.count { !it.product.isService && it.stockStatus == StockStatus.LOW },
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
            dao.observeUsers(),
            dao.observeCustomers()
        ) { settings, catalogTriple, sales, users, customers ->
            PosDashboardSnapshot(
                settings = settings ?: StoreSettingsEntity(),
                categories = catalogTriple.first,
                products = catalogTriple.second,
                sales = sales,
                alerts = catalogTriple.third,
                users = users,
                customers = customers
            )
        }
    }

    override suspend fun authenticateUser(username: String, plainPassword: String): Result<PosUserEntity> {
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || plainPassword.isEmpty()) {
            return Result.failure(IllegalArgumentException("Ingresa tu usuario y contraseña."))
        }
        val found = dao.getUserByUsername(cleanUser)
            ?: dao.getAllUsers().firstOrNull { it.username.trim().equals(cleanUser, ignoreCase = true) }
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
        val globalSyncOk = pushUsersToGlobalSettings(
            settings = settings,
            plainPasswordsByUuidOrUsername = mapOf(
                saved.uuid to plainPassword,
                saved.username to plainPassword
            )
        )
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
        val msg = if (syncRes.synced || globalSyncOk) {
            "Usuario creado y sincronizado con Supabase"
        } else {
            "Usuario creado localmente"
        }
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
        val plainMap = if (!newPlainPassword.isNullOrEmpty()) {
            mapOf(
                updated.uuid to newPlainPassword,
                updated.username to newPlainPassword
            )
        } else emptyMap()
        val globalSyncOk = pushUsersToGlobalSettings(
            settings = settings,
            plainPasswordsByUuidOrUsername = plainMap
        )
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
        val msg = if (syncRes.synced || globalSyncOk) {
            "Usuario actualizado y sincronizado con Supabase"
        } else {
            "Usuario actualizado localmente"
        }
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
        val globalSyncOk = pushUsersToGlobalSettings(settings = settings)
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
            if (syncRes.synced || globalSyncOk) "Usuario eliminado y sincronizado con Supabase"
            else "Usuario eliminado. Cupo liberado."
        )
    }

    override suspend fun pullUsersFromCloudForLogin(): SupabaseSyncResult {
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        if (!globalSettingsSync.isConfigured(settings)) {
            return SupabaseSyncResult(
                synced = false,
                message = "Modo offline local (Supabase no configurado).",
                remoteUsers = dao.getAllUsers(),
                errorDetail = "Credenciales de Supabase no configuradas."
            )
        }

        val fetchResult = globalSettingsSync.fetchGlobalSettings(settings)
        var syncedFromGlobal = false
        var globalUsersCount = 0
        var globalError: String? = null

        if (fetchResult.isSuccess) {
            val remoteRecord = fetchResult.getOrNull()
            val payload = remoteRecord?.payload
            if (payload != null) {
                val remoteLogo = payload.logoBase64?.trim().orEmpty()
                if (remoteLogo.isNotEmpty()) {
                    applyRemoteLogoToLocalCache(remoteLogo, settings, logoCacheFile)
                }
                if (payload.users.isNotEmpty()) {
                    applyGlobalSettingsUsers(
                        remoteUsers = payload.users,
                        payloadUpdatedAtMillis = payload.usersUpdatedAtMillis,
                        preferRemote = true
                    )
                    globalUsersCount = payload.users.take(MAX_POS_USERS).size
                    syncedFromGlobal = true
                }
            }
        } else {
            globalError = fetchResult.exceptionOrNull()?.let { ex ->
                ex.localizedMessage?.takeIf { it.isNotBlank() } ?: ex.javaClass.simpleName
            } ?: "Error desconocido al consultar DAGUS_GLOBAL_SETTINGS"
        }

        // Secondary pull from `usuarios_pos` table when needed or available
        val pullResult = supabaseUsersSync.pullUsers(settings)
        if (pullResult.synced && pullResult.remoteUsers.isNotEmpty()) {
            val localByUuid = dao.getAllUsers().associateBy { it.uuid }
            for (remote in pullResult.remoteUsers.take(MAX_POS_USERS)) {
                val localMatch = localByUuid[remote.uuid]
                    ?: dao.getAllUsers().firstOrNull { it.username.trim().equals(remote.username.trim(), ignoreCase = true) }
                if (localMatch == null) {
                    if (dao.countUsers() < MAX_POS_USERS) {
                        dao.insertUser(remote)
                    }
                } else if (!syncedFromGlobal || remote.updatedAtMillis > localMatch.updatedAtMillis) {
                    dao.updateUser(
                        localMatch.copy(
                            uuid = remote.uuid,
                            username = remote.username.trim().lowercase(Locale.ROOT),
                            displayName = remote.displayName,
                            role = UserRole.fromCode(remote.role).name,
                            passwordHash = remote.passwordHash,
                            isActive = remote.isActive,
                            updatedAtMillis = maxOf(remote.updatedAtMillis, localMatch.updatedAtMillis)
                        )
                    )
                }
            }
        }

        val finalUsers = dao.getAllUsers()
        return when {
            syncedFromGlobal -> SupabaseSyncResult(
                synced = true,
                message = "Usuarios actualizados desde la nube ($globalUsersCount/$MAX_POS_USERS)",
                remoteUsers = finalUsers
            )
            pullResult.synced -> SupabaseSyncResult(
                synced = true,
                message = "Usuarios sincronizados desde Supabase (${finalUsers.size}/$MAX_POS_USERS)",
                remoteUsers = finalUsers
            )
            fetchResult.isSuccess -> SupabaseSyncResult(
                synced = true,
                message = "Conexión con la nube OK (usando usuarios locales ${finalUsers.size}/$MAX_POS_USERS)",
                remoteUsers = finalUsers
            )
            else -> {
                val combinedDetail = listOfNotNull(
                    globalError?.let { "DAGUS_GLOBAL_SETTINGS: $it" },
                    pullResult.errorDetail?.let { "usuarios_pos: $it" }
                ).joinToString(" | ").ifBlank { pullResult.message }
                SupabaseSyncResult(
                    synced = false,
                    message = "Sin conexión con la nube. Puedes ingresar con tus credenciales locales.",
                    remoteUsers = finalUsers,
                    errorDetail = combinedDetail
                )
            }
        }
    }

    override suspend fun syncUsersWithSupabase(): SupabaseSyncResult {
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val globalOk = runCatching { syncGlobalSettingsWithSupabase() }.getOrDefault(false)
        val pullResult = supabaseUsersSync.pullUsers(settings)
        if (!pullResult.synced) {
            return if (globalOk) {
                SupabaseSyncResult(
                    synced = true,
                    message = "Usuarios y logo sincronizados vía DAGUS_GLOBAL_SETTINGS (${dao.countUsers()}/$MAX_POS_USERS)",
                    remoteUsers = dao.getAllUsers()
                )
            } else {
                pullResult
            }
        }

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
                        role = UserRole.fromCode(remote.role).name,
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

    override suspend fun syncGlobalSettingsWithSupabase(logoCacheFileOverride: File?): Boolean {
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        if (!globalSettingsSync.isConfigured(settings)) return false

        val fetchResult = globalSettingsSync.fetchGlobalSettings(settings)
        if (fetchResult.isFailure) return false

        val remoteRecord = fetchResult.getOrNull()
        val payload = remoteRecord?.payload
        val targetLogoFile = logoCacheFileOverride ?: logoCacheFile

        // 1. Bidirectional Logo Sync (Base64 <= 260px width)
        var shouldPushLogo = false
        var localLogoBase64ToPush: String? = null
        val remoteLogo = payload?.logoBase64?.trim().orEmpty()
        if (remoteLogo.isNotEmpty()) {
            applyRemoteLogoToLocalCache(remoteLogo, settings, targetLogoFile)
        } else if (payload != null && payload.hasExplicitLogoKey &&
            settings.logoUri.isNotBlank() &&
            payload.logoUpdatedAtMillis > (targetLogoFile?.lastModified() ?: 0L)
        ) {
            // Logo was explicitly removed on Web
            runCatching { targetLogoFile?.delete() }
            dao.upsertSettings(settings.copy(id = 1, logoUri = ""))
        } else if (settings.logoUri.isNotBlank()) {
            // Android has a local logo and remote DAGUS_GLOBAL_SETTINGS does not yet have one -> upload it
            localLogoBase64ToPush = encodeLocalLogoAsBase64(settings, targetLogoFile)
            if (!localLogoBase64ToPush.isNullOrBlank()) {
                shouldPushLogo = true
            }
        }

        // 2. Bidirectional Users & Passwords Sync (max 2 accounts)
        var shouldPushUsers = false
        if (payload != null && payload.users.isNotEmpty()) {
            applyGlobalSettingsUsers(payload.users, payload.usersUpdatedAtMillis)
            val currentLocal = dao.getAllUsers().take(MAX_POS_USERS)
            val remoteByUsername = payload.users.associateBy { it.username.lowercase(Locale.ROOT) }
            val localHasNewerOrExtra = currentLocal.any { local ->
                val rem = remoteByUsername[local.username.lowercase(Locale.ROOT)]
                rem == null || local.updatedAtMillis > rem.updatedAtMillis
            }
            if (localHasNewerOrExtra) {
                shouldPushUsers = true
            }
        } else if (dao.countUsers() > 0) {
            shouldPushUsers = true
        }

        if (shouldPushLogo || shouldPushUsers) {
            val merged = SupabaseGlobalSettingsService.buildMergedGlobalSettingsJson(
                existingPayload = payload,
                updateLogo = shouldPushLogo,
                newLogoBase64 = localLogoBase64ToPush,
                updateUsers = shouldPushUsers,
                localUsers = dao.getAllUsers().take(MAX_POS_USERS)
            )
            globalSettingsSync.upsertGlobalSettings(settings, remoteRecord, merged)
        }

        return true
    }

    internal suspend fun applyRemoteLogoToLocalCache(
        remoteLogo: String,
        currentSettings: StoreSettingsEntity,
        targetLogoFile: File?
    ): Boolean {
        val cleanRemote = remoteLogo.trim()
        if (cleanRemote.isEmpty()) return false

        val decodedBytes = SupabaseGlobalSettingsService.decodeLogoBase64ToBytes(cleanRemote)
        if (decodedBytes != null) {
            if (targetLogoFile != null) {
                targetLogoFile.parentFile?.mkdirs()
                val currentPath = currentSettings.logoUri.substringBefore("?")
                val alreadyMatches = targetLogoFile.exists() &&
                    currentPath == targetLogoFile.absolutePath &&
                    runCatching { targetLogoFile.readBytes().contentEquals(decodedBytes) }.getOrDefault(false)
                if (!alreadyMatches) {
                    targetLogoFile.writeBytes(decodedBytes)
                    val versionedUri = "${targetLogoFile.absolutePath}?v=${System.currentTimeMillis()}"
                    dao.upsertSettings(currentSettings.copy(id = 1, logoUri = versionedUri))
                }
                return true
            } else {
                if (currentSettings.logoUri != cleanRemote) {
                    dao.upsertSettings(currentSettings.copy(id = 1, logoUri = cleanRemote))
                }
                return true
            }
        }

        if (cleanRemote.startsWith("https://", ignoreCase = true) && currentSettings.logoUri != cleanRemote) {
            dao.upsertSettings(currentSettings.copy(id = 1, logoUri = cleanRemote))
            return true
        }
        return false
    }

    internal suspend fun applyGlobalSettingsUsers(
        remoteUsers: List<GlobalSettingsUserDto>,
        payloadUpdatedAtMillis: Long = 0L,
        preferRemote: Boolean = false
    ): Boolean {
        val boundedRemote = remoteUsers.take(MAX_POS_USERS)
        if (boundedRemote.isEmpty()) return false
        val remoteUsernamesLower = boundedRemote.map { it.username.trim().lowercase(Locale.ROOT) }.toSet()

        var changed = false
        for (remote in boundedRemote) {
            val cleanUsername = remote.username.trim().lowercase(Locale.ROOT)
            if (cleanUsername.length < 3) continue

            val allLocal = dao.getAllUsers()
            val localMatch = allLocal.firstOrNull { it.uuid == remote.uuid }
                ?: allLocal.firstOrNull { it.username.trim().equals(cleanUsername, ignoreCase = true) }

            val remoteEffectiveTs = maxOf(remote.updatedAtMillis, payloadUpdatedAtMillis)
            val normalizedRole = UserRole.fromCode(remote.role).name

            if (localMatch == null) {
                if (dao.countUsers() >= MAX_POS_USERS) {
                    // Replace untouched default seed account if Web uses different usernames
                    val defaultSeed = allLocal.firstOrNull {
                        it.uuid == "dagus-admin-default-0001" &&
                            it.username.trim().lowercase(Locale.ROOT) !in remoteUsernamesLower &&
                            (it.updatedAtMillis == 0L || PasswordSecurity.verifyPassword("dagus2026", it.passwordHash))
                    }
                    if (defaultSeed != null) {
                        dao.deleteUserById(defaultSeed.id)
                    } else {
                        continue
                    }
                }
                val newHash = when {
                    !remote.plainPassword.isNullOrEmpty() -> PasswordSecurity.hashPassword(remote.plainPassword)
                    !remote.passwordHash.isNullOrBlank() -> remote.passwordHash
                    else -> continue
                }
                dao.insertUser(
                    PosUserEntity(
                        uuid = remote.uuid,
                        username = cleanUsername,
                        displayName = remote.displayName.trim().ifEmpty { cleanUsername },
                        role = normalizedRole,
                        passwordHash = newHash,
                        isActive = remote.isActive,
                        updatedAtMillis = remoteEffectiveTs.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                )
                changed = true
            } else {
                val plainPwd = remote.plainPassword
                val remoteHash = remote.passwordHash
                val passwordChangedRemotely = !plainPwd.isNullOrEmpty() &&
                    !PasswordSecurity.verifyPassword(plainPwd, localMatch.passwordHash)
                val hashChangedRemotely = plainPwd.isNullOrEmpty() &&
                    !remoteHash.isNullOrBlank() &&
                    remoteHash != localMatch.passwordHash
                val metaChangedRemotely = cleanUsername != localMatch.username ||
                    remote.displayName.trim().ifEmpty { cleanUsername } != localMatch.displayName ||
                    normalizedRole != UserRole.fromCode(localMatch.role).name ||
                    remote.isActive != localMatch.isActive

                val isUntouchedDefaultSeed = localMatch.uuid == "dagus-admin-default-0001" &&
                    (localMatch.updatedAtMillis == 0L || PasswordSecurity.verifyPassword("dagus2026", localMatch.passwordHash))

                val hasAnyRemoteDiff = passwordChangedRemotely || hashChangedRemotely || metaChangedRemotely
                val shouldApply = (preferRemote && hasAnyRemoteDiff) ||
                    (isUntouchedDefaultSeed && hasAnyRemoteDiff) ||
                    remoteEffectiveTs > localMatch.updatedAtMillis ||
                    (hasAnyRemoteDiff && (remoteEffectiveTs == 0L || remoteEffectiveTs >= localMatch.updatedAtMillis))

                if (shouldApply) {
                    val resolvedHash = when {
                        passwordChangedRemotely && !plainPwd.isNullOrEmpty() -> PasswordSecurity.hashPassword(plainPwd)
                        hashChangedRemotely && !remoteHash.isNullOrBlank() -> remoteHash
                        else -> localMatch.passwordHash
                    }
                    dao.updateUser(
                        localMatch.copy(
                            uuid = remote.uuid.ifBlank { localMatch.uuid },
                            username = cleanUsername,
                            displayName = remote.displayName.trim().ifEmpty { localMatch.displayName },
                            role = normalizedRole,
                            passwordHash = resolvedHash,
                            isActive = remote.isActive,
                            updatedAtMillis = maxOf(remoteEffectiveTs, localMatch.updatedAtMillis)
                                .takeIf { it > 0L } ?: System.currentTimeMillis()
                        )
                    )
                    changed = true
                }
            }
        }
        return changed
    }

    private suspend fun pushUsersToGlobalSettings(
        settings: StoreSettingsEntity,
        plainPasswordsByUuidOrUsername: Map<String, String> = emptyMap(),
        existingRecordOverride: GlobalSettingsRemoteRecord? = null
    ): Boolean {
        if (!globalSettingsSync.isConfigured(settings)) return false
        val existingRecord = existingRecordOverride
            ?: globalSettingsSync.fetchGlobalSettings(settings).getOrNull()
        val mergedJson = SupabaseGlobalSettingsService.buildMergedGlobalSettingsJson(
            existingPayload = existingRecord?.payload,
            updateUsers = true,
            localUsers = dao.getAllUsers().take(MAX_POS_USERS),
            plainPasswordsByUuidOrUsername = plainPasswordsByUuidOrUsername
        )
        return globalSettingsSync.upsertGlobalSettings(settings, existingRecord, mergedJson)
            .getOrDefault(false)
    }

    private fun encodeLocalLogoAsBase64(
        settings: StoreSettingsEntity,
        targetLogoFile: File?
    ): String? {
        val rawUri = settings.logoUri.trim()
        if (rawUri.startsWith("data:image", ignoreCase = true)) return rawUri
        val candidate = buildList {
            if (rawUri.isNotEmpty() && !rawUri.startsWith("http", ignoreCase = true)) {
                add(File(rawUri.substringBefore("?")))
            }
            if (targetLogoFile != null) add(targetLogoFile)
        }.firstOrNull { it.exists() && it.length() > 0L } ?: return null

        val bmp = runCatching { BitmapFactory.decodeFile(candidate.absolutePath) }.getOrNull() ?: return null
        return try {
            SupabaseGlobalSettingsService.compressLogoBitmapToBase64(bmp).second
        } finally {
            bmp.recycle()
        }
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

    override suspend fun deleteCustomer(docNumber: String) {
        val clean = docNumber.filter { it.isDigit() }
        if (clean.isEmpty()) return
        dao.deleteCustomerByDocNumber(clean)
        pushOrQueueDelete(SupabaseCloudService.TABLE_CUSTOMERS, "doc_number", clean)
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

    override suspend fun importCatalogFromExcelRows(rows: List<ExcelProductRow>): ExcelImportSummary {
        var createdProducts = 0
        var updatedProducts = 0
        var createdCategories = 0
        var createdSubcategories = 0
        var createdStockBatches = 0
        var skippedRows = 0

        val categories = dao.getAllCategories().toMutableList()
        val subcategories = dao.getAllSubcategories().toMutableList()
        val existingProducts = dao.getAllProducts().toMutableList()
        val existingVariants = dao.getAllVariants().toMutableList()

        for ((idx, row) in rows.withIndex()) {
            val cleanName = row.name.trim()
            val cleanBarcode = row.barcode.trim().takeIf { it.isNotEmpty() }
            if (cleanName.isEmpty()) {
                skippedRows++
                continue
            }

            // 1. Find or create Category
            val catName = row.categoryName.trim().ifBlank { "General" }
            var category = categories.firstOrNull { it.name.equals(catName, ignoreCase = true) }
            if (category == null) {
                val newCat = CategoryEntity(name = catName, iconKey = "store")
                val newCatId = dao.insertCategory(newCat)
                category = newCat.copy(id = newCatId)
                categories.add(category)
                createdCategories++
                pushOrQueueUpsert(
                    table = SupabaseCloudService.TABLE_CATEGORIES,
                    conflictColumn = "id",
                    recordKey = category.id.toString(),
                    payloadJson = cloudSync.categoryToJson(category).toString()
                )
            }

            // 2. Find or create Subcategory (if provided)
            val subName = row.subcategoryName.trim()
            var subcategoryId: Long? = null
            if (subName.isNotEmpty()) {
                var sub = subcategories.firstOrNull {
                    it.categoryId == category.id && it.name.equals(subName, ignoreCase = true)
                }
                if (sub == null) {
                    val newSub = SubcategoryEntity(categoryId = category.id, name = subName)
                    val newSubId = dao.insertSubcategory(newSub)
                    sub = newSub.copy(id = newSubId)
                    subcategories.add(sub)
                    createdSubcategories++
                    pushOrQueueUpsert(
                        table = SupabaseCloudService.TABLE_SUBCATEGORIES,
                        conflictColumn = "id",
                        recordKey = sub.id.toString(),
                        payloadJson = cloudSync.subcategoryToJson(sub).toString()
                    )
                }
                subcategoryId = sub.id
            }

            // 3. Match existing product by barcode (product or variant) or by name
            val matchedByBarcode = if (cleanBarcode != null) {
                existingProducts.firstOrNull { it.barcode?.equals(cleanBarcode, ignoreCase = true) == true }
                    ?: existingVariants.firstOrNull { it.barcode?.equals(cleanBarcode, ignoreCase = true) == true }
                        ?.let { v -> existingProducts.firstOrNull { it.id == v.productId } }
            } else null

            val existing = matchedByBarcode
                ?: existingProducts.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }

            val rowIsService = row.baseUnitCode.equals("ZZ", ignoreCase = true)
            val rowTaxType = TaxAffectation.fromCode(row.taxType).name
            val expiryEpochDay = if (rowIsService) null else parseDateToEpochDay(row.expiryDateIso)
            val tracksExpiry = !rowIsService && (expiryEpochDay != null || (existing?.tracksExpiry == true))

            val savedProductId: Long
            if (existing != null) {
                val updatedProduct = existing.copy(
                    name = cleanName,
                    barcode = cleanBarcode ?: existing.barcode,
                    categoryId = category.id,
                    subcategoryId = subcategoryId ?: existing.subcategoryId,
                    baseUnitCode = row.baseUnitCode,
                    costPrice = if (row.costPrice > 0.0) row.costPrice else existing.costPrice,
                    minStockAlert = if (rowIsService) 0.0 else if (row.minStockAlert > 0.0) row.minStockAlert else existing.minStockAlert,
                    tracksExpiry = tracksExpiry,
                    isService = existing.isService || rowIsService,
                    taxType = rowTaxType
                )
                val prodVariants = dao.getVariantsForProduct(existing.id).toMutableList()
                val updatedVariants = if (prodVariants.isEmpty()) {
                    listOf(
                        ProductVariantEntity(
                            productId = existing.id,
                            name = com.example.dagus.data.model.SunatUnits.byCode(row.baseUnitCode).name,
                            unitCode = row.baseUnitCode,
                            conversionFactor = 1.0,
                            salePrice = row.salePrice,
                            barcode = cleanBarcode,
                            isDefault = true
                        )
                    )
                } else {
                    val primaryIdx = prodVariants.indexOfFirst { it.isDefault }.takeIf { it >= 0 } ?: 0
                    prodVariants.mapIndexed { vIdx, v ->
                        if (vIdx == primaryIdx) {
                            v.copy(
                                salePrice = if (row.salePrice > 0.0) row.salePrice else v.salePrice,
                                unitCode = if (prodVariants.size == 1) row.baseUnitCode else v.unitCode,
                                barcode = cleanBarcode ?: v.barcode
                            )
                        } else v
                    }
                }
                savedProductId = dao.saveProductWithVariants(updatedProduct, updatedVariants)
                val idxInCache = existingProducts.indexOfFirst { it.id == existing.id }
                if (idxInCache >= 0) existingProducts[idxInCache] = updatedProduct
                updatedProducts++
            } else {
                val newProduct = ProductEntity(
                    name = cleanName,
                    barcode = cleanBarcode,
                    categoryId = category.id,
                    subcategoryId = subcategoryId,
                    baseUnitCode = row.baseUnitCode,
                    costPrice = row.costPrice,
                    minStockAlert = if (rowIsService) 0.0 else row.minStockAlert,
                    tracksExpiry = tracksExpiry,
                    isService = rowIsService,
                    taxType = rowTaxType
                )
                val defaultVariant = ProductVariantEntity(
                    productId = 0L,
                    name = com.example.dagus.data.model.SunatUnits.byCode(row.baseUnitCode).name,
                    unitCode = row.baseUnitCode,
                    conversionFactor = 1.0,
                    salePrice = row.salePrice,
                    barcode = cleanBarcode,
                    isDefault = true
                )
                savedProductId = dao.saveProductWithVariants(newProduct, listOf(defaultVariant))
                dao.getProductById(savedProductId)?.let { existingProducts.add(it) }
                existingVariants.addAll(dao.getVariantsForProduct(savedProductId))
                createdProducts++
            }

            // Push/queue product to Supabase
            val savedProd = dao.getProductById(savedProductId)
            val savedVars = dao.getVariantsForProduct(savedProductId)
            if (savedProd != null) {
                pushOrQueueUpsert(
                    table = SupabaseCloudService.TABLE_PRODUCTS,
                    conflictColumn = "id",
                    recordKey = savedProductId.toString(),
                    payloadJson = cloudSync.productToJson(savedProd, savedVars).toString()
                )
            }

            // 4. Create Stock Batch in lotes_stock if stock_inicial > 0 and not a service
            if (!rowIsService && row.initialStock > 0.0) {
                val batchEntity = StockBatchEntity(
                    productId = savedProductId,
                    variantId = null,
                    batchNumber = "XLS-${System.currentTimeMillis() % 100000}-${idx + 1}",
                    quantityRemaining = row.initialStock,
                    expiryDateEpochDay = expiryEpochDay,
                    notes = "Importación Excel (.xlsx)"
                )
                val batchId = dao.insertBatch(batchEntity)
                createdStockBatches++
                pushOrQueueUpsert(
                    table = SupabaseCloudService.TABLE_STOCK_BATCHES,
                    conflictColumn = "id",
                    recordKey = batchId.toString(),
                    payloadJson = cloudSync.batchToJson(batchEntity.copy(id = batchId)).toString()
                )
            }
        }

        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val cloudOk = if (cloudSync.isConfigured(settings)) {
            cloudSync.flushPendingOps(dao, settings) == 0
        } else false

        return ExcelImportSummary(
            createdProducts = createdProducts,
            updatedProducts = updatedProducts,
            createdCategories = createdCategories,
            createdSubcategories = createdSubcategories,
            createdStockBatches = createdStockBatches,
            skippedRows = skippedRows,
            syncedToCloud = cloudOk
        )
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
        documentType: PosDocumentType,
        customerDocType: CustomerDocType,
        customerDocNumber: String,
        customerName: String,
        customerAddress: String,
        customerWhatsapp: String,
        paymentMethod: PaymentMethod,
        amountReceived: Double,
        attendedBy: String,
        validityDays: Int?,
        dispatchGuide: DispatchGuideInfo?,
        deductStockOnDispatch: Boolean,
        convertedFromQuote: String?,
        notes: String
    ): SaleWithItems {
        val cleanDocDigits = customerDocNumber.filter { it.isDigit() }
        if (documentType == PosDocumentType.FACTURA) {
            if (cleanDocDigits.length != 11) {
                throw IllegalArgumentException("Para emitir una Factura el cliente debe tener RUC de 11 dígitos.")
            }
            if (customerAddress.trim().isEmpty()) {
                throw IllegalArgumentException("Para emitir una Factura la Dirección Fiscal es obligatoria.")
            }
        }

        val currentSettings = dao.getSettings() ?: StoreSettingsEntity()

        val (series, correlative, docTypeLabel, updatedSettings) = when (documentType) {
            PosDocumentType.BOLETA -> {
                val c = currentSettings.nextBoletaCorrelative
                val s = currentSettings.boletaSeries.ifBlank { "B001" }
                Quad(s, c, PosDocumentType.BOLETA.documentTypeLabel, currentSettings.copy(nextBoletaCorrelative = c + 1))
            }
            PosDocumentType.FACTURA -> {
                val c = currentSettings.nextFacturaCorrelative
                val s = currentSettings.facturaSeries.ifBlank { "F001" }
                Quad(s, c, PosDocumentType.FACTURA.documentTypeLabel, currentSettings.copy(nextFacturaCorrelative = c + 1))
            }
            PosDocumentType.COTIZACION -> {
                val c = currentSettings.nextQuoteCorrelative
                val s = currentSettings.quoteSeries.ifBlank { "COT1" }
                Quad(s, c, PosDocumentType.COTIZACION.documentTypeLabel, currentSettings.copy(nextQuoteCorrelative = c + 1))
            }
            PosDocumentType.GUIA_REMISION -> {
                val c = currentSettings.nextGuiaCorrelative
                val s = currentSettings.guiaSeries.ifBlank { "T001" }
                Quad(s, c, PosDocumentType.GUIA_REMISION.documentTypeLabel, currentSettings.copy(nextGuiaCorrelative = c + 1))
            }
            PosDocumentType.NOTA_VENTA -> {
                val c = currentSettings.nextInternalCorrelative
                val s = currentSettings.internalSeries.ifBlank { "NV01" }
                Quad(s, c, PosDocumentType.NOTA_VENTA.documentTypeLabel, currentSettings.copy(nextInternalCorrelative = c + 1))
            }
        }

        val fullNumber = "$series-${String.format(Locale.US, "%06d", correlative)}"
        val breakdown = SunatTaxCalculator.breakdownFromCart(cartItems)
        val total = breakdown.totalAmount
        val received = if (documentType == PosDocumentType.COTIZACION || documentType == PosDocumentType.GUIA_REMISION) {
            total
        } else if (paymentMethod == PaymentMethod.EFECTIVO) {
            amountReceived
        } else {
            total
        }
        val change = if (documentType != PosDocumentType.COTIZACION &&
            documentType != PosDocumentType.GUIA_REMISION &&
            paymentMethod == PaymentMethod.EFECTIVO
        ) {
            (received - total).coerceAtLeast(0.0)
        } else 0.0

        val notesJson = DocumentNotesHelper.encode(
            meta = DocumentNotesMetadata(
                docKind = documentType.name,
                validityDays = if (documentType == PosDocumentType.COTIZACION) (validityDays ?: 7).coerceAtLeast(1) else null,
                convertedFromQuote = convertedFromQuote?.takeIf { it.isNotBlank() },
                dispatchGuide = if (documentType == PosDocumentType.GUIA_REMISION) dispatchGuide else null,
                deductStockOnDispatch = deductStockOnDispatch,
                userNotes = notes.trim()
            ),
            breakdown = breakdown
        )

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
            notes = notesJson
        )

        val saleId = dao.insertSale(saleEntity)
        val itemEntities = cartItems.map { item ->
            SaleItemEntity(
                saleId = saleId,
                productId = item.productId,
                variantId = item.variantId,
                description = item.description,
                variantName = item.variantName,
                unitCode = SunatUnits.normalizeSunatUnitCode(item.unitCode, item.isService),
                quantity = item.quantity,
                catalogUnitPrice = item.catalogUnitPrice,
                appliedUnitPrice = item.appliedUnitPrice,
                isPriceEdited = item.isPriceEdited,
                isFreeSale = item.isFreeSale,
                conversionFactor = item.conversionFactor,
                subtotal = item.subtotal,
                taxType = item.taxType.name,
                igvAmount = item.igvAmount
            )
        }
        dao.insertSaleItems(itemEntities)
        dao.upsertSettings(updatedSettings)

        val shouldDeductStock = when (documentType) {
            PosDocumentType.COTIZACION -> false
            PosDocumentType.GUIA_REMISION -> deductStockOnDispatch
            else -> true
        }

        val affectedProductIds = mutableSetOf<Long>()
        if (shouldDeductStock) {
            cartItems.filter { !it.isFreeSale && !it.isService && it.productId != null }.forEach { item ->
                val pid = item.productId!!
                affectedProductIds.add(pid)
                val baseQtyToDeduct = item.quantity * item.conversionFactor
                dao.deductStockFefo(
                    productId = pid,
                    variantId = item.variantId,
                    baseQtyToDeduct = baseQtyToDeduct
                )
            }
        }

        val savedSale = saleEntity.copy(id = saleId)

        // Automatically persist & sync customer (DNI 8 / RUC 11) to `clientes` table on sale confirmation
        val trimmedName = customerName.trim()
        if ((cleanDocDigits.length == 8 || cleanDocDigits.length == 11) &&
            trimmedName.isNotEmpty() &&
            !trimmedName.equals("CLIENTE VARIOS", ignoreCase = true)
        ) {
            val existingCustomer = dao.getCustomerByDocNumber(cleanDocDigits)
            val resolvedDocType = if (cleanDocDigits.length == 11) CustomerDocType.RUC else CustomerDocType.DNI
            saveCachedCustomer(
                docType = resolvedDocType,
                docNumber = cleanDocDigits,
                fullName = trimmedName,
                address = customerAddress.trim().ifEmpty { existingCustomer?.address.orEmpty() },
                sunatEstado = existingCustomer?.sunatEstado.orEmpty(),
                sunatCondicion = existingCustomer?.sunatCondicion.orEmpty(),
                whatsapp = customerWhatsapp.trim().ifEmpty { existingCustomer?.whatsapp.orEmpty() }
            )
        }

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

    override suspend fun saveAndUploadStoreLogo(
        localPngPath: String,
        logoBase64DataUri: String?
    ): Result<String> {
        val current = dao.getSettings() ?: StoreSettingsEntity()
        val localFile = File(localPngPath)
        if (!localFile.exists()) {
            return Result.failure(IllegalArgumentException("No se encontró el archivo de logo local"))
        }

        val resolvedBase64 = logoBase64DataUri?.takeIf { it.isNotBlank() }
            ?: runCatching {
                val bmp = BitmapFactory.decodeFile(localFile.absolutePath)
                if (bmp != null) {
                    try {
                        SupabaseGlobalSettingsService.compressLogoBitmapToBase64(bmp).second
                    } finally {
                        bmp.recycle()
                    }
                } else null
            }.getOrNull()

        var syncedGlobal = false
        if (globalSettingsSync.isConfigured(current) && !resolvedBase64.isNullOrBlank()) {
            val existingRecord = globalSettingsSync.fetchGlobalSettings(current).getOrNull()
            val merged = SupabaseGlobalSettingsService.buildMergedGlobalSettingsJson(
                existingPayload = existingRecord?.payload,
                updateLogo = true,
                newLogoBase64 = resolvedBase64
            )
            syncedGlobal = globalSettingsSync.upsertGlobalSettings(current, existingRecord, merged)
                .getOrDefault(false)
        }

        // Also mirror to Storage bucket if configured as secondary compatibility
        val remoteUrl = if (cloudSync.isConfigured(current)) {
            cloudSync.uploadStoreLogo(localFile, current).getOrNull()
        } else null

        val versionedLocalPath = "${localFile.absolutePath}?v=${System.currentTimeMillis()}"
        dao.upsertSettings(current.copy(id = 1, logoUri = versionedLocalPath))

        return when {
            syncedGlobal -> Result.success("Logo guardado y sincronizado con Supabase (Web ↔ Android)")
            remoteUrl != null -> Result.success("Logo guardado y sincronizado con Supabase Storage")
            else -> Result.success("Logo guardado localmente")
        }
    }

    override suspend fun removeStoreLogo(): Boolean {
        val current = dao.getSettings() ?: StoreSettingsEntity()
        if (globalSettingsSync.isConfigured(current)) {
            val existingRecord = globalSettingsSync.fetchGlobalSettings(current).getOrNull()
            if (existingRecord != null) {
                val merged = SupabaseGlobalSettingsService.buildMergedGlobalSettingsJson(
                    existingPayload = existingRecord.payload,
                    updateLogo = true,
                    newLogoBase64 = ""
                )
                globalSettingsSync.upsertGlobalSettings(current, existingRecord, merged)
            }
        }
        if (cloudSync.isConfigured(current)) {
            cloudSync.deleteStoreLogo(current)
        }
        dao.upsertSettings(current.copy(id = 1, logoUri = ""))
        return true
    }

    override suspend fun sendSaleToSunat(saleWithItems: SaleWithItems): SaleWithItems {
        if (!ApisPeruBillingService.shouldSendToSunat(saleWithItems.documentType)) {
            return saleWithItems
        }
        val settings = dao.getSettings() ?: StoreSettingsEntity()
        val serviceProductIds = dao.getAllProducts()
            .asSequence()
            .filter { it.isService }
            .map { it.id }
            .toSet()
        val result = apisPeruBilling.sendDocument(saleWithItems, settings, serviceProductIds)
        return updateSaleSunatResult(saleWithItems.sale.id, result) ?: saleWithItems
    }

    override suspend fun updateSaleSunatResult(saleId: Long, sunatResult: SunatBillingResult): SaleWithItems? {
        val sale = dao.getSaleById(saleId) ?: return null
        val items = dao.getSaleItemsForSale(saleId)
        val existingMeta = DocumentNotesHelper.decode(sale.notes, sale)
        val updatedMeta = existingMeta.copy(sunatBilling = sunatResult)
        val breakdown = SunatTaxCalculator.breakdownFromSaleItems(items)
        val updatedNotes = DocumentNotesHelper.encode(updatedMeta, breakdown)
        val updatedSale = sale.copy(notes = updatedNotes)
        dao.updateSale(updatedSale)
        pushOrQueueUpsert(
            table = SupabaseCloudService.TABLE_SALES,
            conflictColumn = "full_number",
            recordKey = updatedSale.fullNumber,
            payloadJson = cloudSync.saleToJson(updatedSale, items).toString()
        )
        return SaleWithItems(sale = updatedSale, items = items)
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
