package com.example.dagus.ui.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.dagus.data.local.DagusDatabase
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.ProductEntity
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.local.StockBatchEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.CartItem
import com.example.dagus.data.model.CustomerDocType
import com.example.dagus.data.model.CustomerLookupResult
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.data.model.ProductWithDetails
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.StockAlertSummary
import com.example.dagus.data.model.UserRole
import com.example.dagus.data.repository.DagusStorageService
import com.example.dagus.data.repository.RoomDagusStorageService
import com.example.dagus.data.service.ExternalIntegrationService
import com.example.dagus.data.service.RealtimeConnectionState
import com.example.dagus.data.service.SupabaseConfigResolver
import com.example.dagus.data.service.SupabaseRealtimeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class AuthSessionState(
    val isInitializing: Boolean = true,
    val currentUser: PosUserEntity? = null,
    val isAuthenticating: Boolean = false,
    val loginError: String? = null,
    val isSyncingUsers: Boolean = false,
    val syncStatusMessage: String? = null
) {
    val isAuthenticated: Boolean
        get() = currentUser != null

    val currentUserRole: UserRole
        get() = currentUser?.let { UserRole.fromCode(it.role) } ?: UserRole.CAJERO

    val isAdmin: Boolean
        get() = currentUserRole == UserRole.ADMINISTRADOR
}

data class CloudSyncUiState(
    val isConfigured: Boolean = false,
    val isSyncing: Boolean = false,
    val isOnline: Boolean = true,
    val realtimeState: RealtimeConnectionState = RealtimeConnectionState.DISCONNECTED,
    val pendingOpsCount: Int = 0,
    val lastSyncMessage: String? = null
)

data class PosCartUiState(
    val items: List<CartItem> = emptyList(),
    val docType: CustomerDocType = CustomerDocType.SIN_DOCUMENTO,
    val docNumber: String = "",
    val customerName: String = "",
    val customerAddress: String = "",
    val customerWhatsapp: String = "",
    val sunatEstado: String = "",
    val sunatCondicion: String = "",
    val customerFromCache: Boolean = false,
    val isLookingUpCustomer: Boolean = false,
    val lookupFeedback: String? = null,
    val lookupError: String? = null,
    val paymentMethod: PaymentMethod = PaymentMethod.EFECTIVO,
    val amountReceivedInput: String = "",
    val isProcessingSale: Boolean = false
) {
    val totalAmount: Double
        get() = items.sumOf { it.subtotal }

    val itemCount: Int
        get() = items.size

    val parsedAmountReceived: Double
        get() = amountReceivedInput.replace(",", ".").toDoubleOrNull() ?: totalAmount

    val changeDue: Double
        get() = if (paymentMethod == PaymentMethod.EFECTIVO) {
            (parsedAmountReceived - totalAmount).coerceAtLeast(0.0)
        } else 0.0
}

class DagusViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DagusDatabase.getInstance(application)
    private val storage: DagusStorageService = RoomDagusStorageService(database.dagusDao())
    val integrations = ExternalIntegrationService()

    private val sessionPrefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val snapshot: StateFlow<PosDashboardSnapshot> = storage.observeSnapshot()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PosDashboardSnapshot(
                settings = StoreSettingsEntity(),
                categories = emptyList(),
                products = emptyList(),
                sales = emptyList(),
                alerts = StockAlertSummary(),
                users = emptyList()
            )
        )

    private val _authState = MutableStateFlow(AuthSessionState())
    val authState: StateFlow<AuthSessionState> = _authState.asStateFlow()

    private val _cartState = MutableStateFlow(PosCartUiState())
    val cartState: StateFlow<PosCartUiState> = _cartState.asStateFlow()

    private val _activeReceipt = MutableStateFlow<SaleWithItems?>(null)
    val activeReceipt: StateFlow<SaleWithItems?> = _activeReceipt.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _cloudSyncState = MutableStateFlow(CloudSyncUiState())
    val cloudSyncState: StateFlow<CloudSyncUiState> = _cloudSyncState.asStateFlow()

    private var autoLookupJob: Job? = null
    private var realtimePullJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val realtimeClient = SupabaseRealtimeClient(viewModelScope) { _ ->
        scheduleRealtimePull()
    }

    init {
        observeRealtimeAndPendingQueue()
        registerNetworkMonitor(application)

        viewModelScope.launch {
            try {
                val (restoredUser, syncMsg, loadedSettings) = withContext(Dispatchers.IO) {
                    storage.initializeIfNeeded()
                    val currentSettings = database.dagusDao().getSettings() ?: StoreSettingsEntity()
                    val syncRes = runCatching { storage.syncUsersWithSupabase() }.getOrNull()
                    val rememberMe = sessionPrefs.getBoolean(KEY_REMEMBER_ME, false)
                    val savedUserId = sessionPrefs.getLong(KEY_USER_ID, -1L)
                    val restored = if (rememberMe && savedUserId > 0L) {
                        storage.getUserById(savedUserId)?.takeIf { it.isActive }
                    } else null

                    if (rememberMe && restored == null) {
                        clearSavedSession()
                    }
                    Triple(
                        restored,
                        if (syncRes?.synced == true) syncRes.message else null,
                        currentSettings
                    )
                }

                _authState.update {
                    it.copy(
                        isInitializing = false,
                        currentUser = restoredUser,
                        syncStatusMessage = syncMsg
                    )
                }

                val configured = SupabaseConfigResolver.resolve(loadedSettings) != null
                _cloudSyncState.update { it.copy(isConfigured = configured) }
                if (configured) {
                    realtimeClient.connect(loadedSettings)
                    syncCloudNow(silent = true)
                }
            } catch (t: Throwable) {
                clearSavedSession()
                _authState.update {
                    it.copy(
                        isInitializing = false,
                        currentUser = null,
                        loginError = "No se pudo restaurar la sesión anterior. Inicia sesión nuevamente."
                    )
                }
            }
        }
    }

    private fun observeRealtimeAndPendingQueue() {
        viewModelScope.launch {
            realtimeClient.state.collect { rtState ->
                _cloudSyncState.update { it.copy(realtimeState = rtState) }
            }
        }
        viewModelScope.launch {
            storage.observePendingSyncCount().collect { count ->
                _cloudSyncState.update { it.copy(pendingOpsCount = count) }
            }
        }
    }

    private fun registerNetworkMonitor(application: Application) {
        runCatching {
            val cm = application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val activeCaps = cm.getNetworkCapabilities(cm.activeNetwork)
            val initiallyOnline = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            _cloudSyncState.update { it.copy(isOnline = initiallyOnline) }

            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _cloudSyncState.update { it.copy(isOnline = true) }
                    val currentSettings = snapshot.value.settings
                    if (SupabaseConfigResolver.resolve(currentSettings) != null) {
                        realtimeClient.connect(currentSettings)
                        syncCloudNow(silent = true)
                    }
                }

                override fun onLost(network: Network) {
                    _cloudSyncState.update { it.copy(isOnline = false) }
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        }
    }

    private fun scheduleRealtimePull() {
        realtimePullJob?.cancel()
        realtimePullJob = viewModelScope.launch {
            delay(450L)
            syncCloudNow(silent = true)
        }
    }

    override fun onCleared() {
        super.onCleared()
        autoLookupJob?.cancel()
        realtimePullJob?.cancel()
        realtimeClient.disconnect()
        networkCallback?.let { cb ->
            runCatching {
                val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            }
        }
    }

    fun syncCloudNow(silent: Boolean = false) {
        if (_cloudSyncState.value.isSyncing) return
        viewModelScope.launch {
            val currentSettings = withContext(Dispatchers.IO) {
                database.dagusDao().getSettings() ?: snapshot.value.settings
            }
            val configured = SupabaseConfigResolver.resolve(currentSettings) != null
            _cloudSyncState.update { it.copy(isConfigured = configured, isSyncing = true) }

            val res = withContext(Dispatchers.IO) {
                storage.syncAllWithSupabase()
            }
            _cloudSyncState.update {
                it.copy(
                    isConfigured = configured,
                    isSyncing = false,
                    pendingOpsCount = res.pendingRemaining,
                    lastSyncMessage = res.message
                )
            }
            if (configured) {
                realtimeClient.connect(currentSettings)
            } else {
                realtimeClient.disconnect()
            }
            if (!silent) {
                showToast(res.message)
            }
        }
    }

    fun saveCloudSyncAndSyncNow(supabaseUrl: String, supabaseAnonKey: String) {
        if (!requireAdmin("configurar la sincronización en la nube")) return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                val current = database.dagusDao().getSettings() ?: snapshot.value.settings
                val next = current.copy(
                    supabaseUrl = supabaseUrl.trim(),
                    supabaseAnonKey = supabaseAnonKey.trim()
                )
                storage.saveSettings(next)
                next
            }
            val configured = SupabaseConfigResolver.resolve(updated) != null
            _cloudSyncState.update { it.copy(isConfigured = configured) }
            if (configured) {
                realtimeClient.connect(updated)
                syncCloudNow(silent = false)
            } else {
                realtimeClient.disconnect()
                showToast("Credenciales inválidas o vacías. Ingresa una URL HTTPS y Anon Key de Supabase.")
            }
        }
    }

    private fun savePersistedSession(userId: Long, rememberMe: Boolean) {
        sessionPrefs.edit()
            .putBoolean(KEY_REMEMBER_ME, rememberMe)
            .putLong(KEY_USER_ID, if (rememberMe) userId else -1L)
            .apply()
    }

    private fun clearSavedSession() {
        sessionPrefs.edit()
            .remove(KEY_REMEMBER_ME)
            .remove(KEY_USER_ID)
            .apply()
    }

    // --- Authentication & User Management ---

    fun clearLoginError() {
        _authState.update { it.copy(loginError = null) }
    }

    fun login(username: String, password: String, rememberMe: Boolean) {
        if (_authState.value.isAuthenticating) return
        viewModelScope.launch {
            _authState.update { it.copy(isAuthenticating = true, loginError = null) }
            try {
                val result = withContext(Dispatchers.IO) {
                    storage.initializeIfNeeded()
                    runCatching { storage.syncUsersWithSupabase() }
                    storage.authenticateUser(username, password)
                }
                result.onSuccess { user ->
                    savePersistedSession(user.id, rememberMe)
                    _authState.update {
                        it.copy(
                            isAuthenticating = false,
                            currentUser = user,
                            loginError = null
                        )
                    }
                    showToast("Bienvenido, ${user.displayName}")
                }.onFailure { err ->
                    _authState.update {
                        it.copy(
                            isAuthenticating = false,
                            loginError = err.message ?: "Credenciales inválidas"
                        )
                    }
                }
            } catch (t: Throwable) {
                _authState.update {
                    it.copy(
                        isAuthenticating = false,
                        loginError = "Error al iniciar sesión: ${t.localizedMessage ?: "intenta nuevamente"}"
                    )
                }
            }
        }
    }

    fun logout() {
        autoLookupJob?.cancel()
        clearSavedSession()
        _cartState.value = PosCartUiState()
        _activeReceipt.value = null
        _authState.update {
            it.copy(
                currentUser = null,
                loginError = null
            )
        }
        showToast("Sesión cerrada correctamente")
    }

    fun syncUsersNow() {
        if (_authState.value.isSyncingUsers) return
        viewModelScope.launch {
            _authState.update { it.copy(isSyncingUsers = true) }
            val result = storage.syncUsersWithSupabase()
            // Re-validate current active user in case deactivated remotely
            val currentId = _authState.value.currentUser?.id
            val refreshedUser = currentId?.let { storage.getUserById(it) }
            if (currentId != null && (refreshedUser == null || !refreshedUser.isActive)) {
                clearSavedSession()
                _authState.update {
                    it.copy(
                        isSyncingUsers = false,
                        currentUser = null,
                        syncStatusMessage = result.message,
                        loginError = "Tu usuario fue desactivado o eliminado remotamente."
                    )
                }
            } else {
                _authState.update {
                    it.copy(
                        isSyncingUsers = false,
                        currentUser = refreshedUser ?: it.currentUser,
                        syncStatusMessage = result.message
                    )
                }
                showToast(result.message)
            }
        }
    }

    private fun requireAdmin(actionLabel: String): Boolean {
        if (!_authState.value.isAdmin) {
            showToast("Acceso restringido: solo Administrador puede $actionLabel.")
            return false
        }
        return true
    }

    fun createPosUser(
        username: String,
        displayName: String,
        role: UserRole,
        plainPassword: String,
        onResult: (Boolean, String) -> Unit
    ) {
        if (!requireAdmin("crear usuarios")) {
            onResult(false, "Solo un Administrador puede crear usuarios.")
            return
        }
        viewModelScope.launch {
            storage.createUser(username, displayName, role, plainPassword)
                .onSuccess { (_, msg) ->
                    showToast(msg)
                    onResult(true, msg)
                }
                .onFailure { err ->
                    val m = err.message ?: "No se pudo crear el usuario"
                    showToast(m)
                    onResult(false, m)
                }
        }
    }

    fun updatePosUser(
        userId: Long,
        username: String,
        displayName: String,
        role: UserRole,
        isActive: Boolean,
        newPlainPassword: String?,
        onResult: (Boolean, String) -> Unit
    ) {
        if (!requireAdmin("editar usuarios")) {
            onResult(false, "Solo un Administrador puede editar usuarios.")
            return
        }
        viewModelScope.launch {
            storage.updateUser(userId, username, displayName, role, isActive, newPlainPassword)
                .onSuccess { (updatedUser, msg) ->
                    if (_authState.value.currentUser?.id == updatedUser.id) {
                        _authState.update { it.copy(currentUser = updatedUser) }
                    }
                    showToast(msg)
                    onResult(true, msg)
                }
                .onFailure { err ->
                    val m = err.message ?: "No se pudo actualizar el usuario"
                    showToast(m)
                    onResult(false, m)
                }
        }
    }

    fun deletePosUser(userId: Long) {
        if (!requireAdmin("eliminar usuarios")) return
        val currentId = _authState.value.currentUser?.id ?: return
        viewModelScope.launch {
            storage.deleteUser(userId, currentId)
                .onSuccess { msg -> showToast(msg) }
                .onFailure { err -> showToast(err.message ?: "No se pudo eliminar el usuario") }
        }
    }

    // --- Toast & Receipt ---

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun openReceipt(sale: SaleWithItems) {
        _activeReceipt.value = sale
    }

    fun closeReceipt() {
        _activeReceipt.value = null
    }

    // --- Cart Operations ---

    fun addProductVariantToCart(product: ProductWithDetails, variant: ProductVariantEntity) {
        val key = "P_${product.product.id}_V_${variant.id}"
        _cartState.update { state ->
            val existingIdx = state.items.indexOfFirst { it.cartKey == key }
            val updated = if (existingIdx >= 0) {
                state.items.toMutableList().apply {
                    val item = this[existingIdx]
                    this[existingIdx] = item.copy(quantity = item.quantity + 1.0)
                }
            } else {
                state.items + CartItem(
                    cartKey = key,
                    productId = product.product.id,
                    variantId = variant.id,
                    description = product.product.name,
                    variantName = variant.name,
                    unitCode = variant.unitCode,
                    quantity = 1.0,
                    catalogUnitPrice = variant.salePrice,
                    appliedUnitPrice = variant.salePrice,
                    conversionFactor = variant.conversionFactor,
                    isFreeSale = false,
                    availableVariants = product.variants
                )
            }
            state.copy(items = updated)
        }
        showToast("Agregado: ${product.product.name} (${variant.name})")
    }

    fun addFreeSaleToCart(
        description: String,
        unitCode: String,
        quantity: Double,
        unitPrice: Double
    ) {
        val cleanDesc = description.trim()
        if (cleanDesc.isEmpty() || quantity <= 0.0 || unitPrice < 0.0) return
        val key = "FREE_${UUID.randomUUID()}"
        _cartState.update { state ->
            state.copy(
                items = state.items + CartItem(
                    cartKey = key,
                    productId = null,
                    variantId = null,
                    description = cleanDesc,
                    variantName = "Venta Libre",
                    unitCode = unitCode,
                    quantity = quantity,
                    catalogUnitPrice = unitPrice,
                    appliedUnitPrice = unitPrice,
                    conversionFactor = 1.0,
                    isFreeSale = true,
                    availableVariants = emptyList()
                )
            )
        }
        showToast("Venta libre agregada a la cesta")
    }

    fun updateCartItemQuantity(cartKey: String, newQty: Double) {
        _cartState.update { state ->
            if (newQty <= 0.0) {
                state.copy(items = state.items.filterNot { it.cartKey == cartKey })
            } else {
                state.copy(
                    items = state.items.map {
                        if (it.cartKey == cartKey) it.copy(quantity = newQty) else it
                    }
                )
            }
        }
    }

    fun stepCartItemQuantity(cartKey: String, delta: Double) {
        val current = _cartState.value.items.firstOrNull { it.cartKey == cartKey } ?: return
        val next = ((current.quantity + delta) * 1000.0).toLong() / 1000.0
        updateCartItemQuantity(cartKey, next)
    }

    fun updateCartItemUnitPrice(cartKey: String, newPrice: Double) {
        if (newPrice < 0.0) return
        _cartState.update { state ->
            state.copy(
                items = state.items.map {
                    if (it.cartKey == cartKey) it.copy(appliedUnitPrice = newPrice) else it
                }
            )
        }
    }

    fun switchCartItemVariant(cartKey: String, newVariant: ProductVariantEntity) {
        _cartState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.cartKey == cartKey) {
                        item.copy(
                            cartKey = "P_${item.productId}_V_${newVariant.id}_${System.nanoTime()}",
                            variantId = newVariant.id,
                            variantName = newVariant.name,
                            unitCode = newVariant.unitCode,
                            catalogUnitPrice = newVariant.salePrice,
                            appliedUnitPrice = newVariant.salePrice,
                            conversionFactor = newVariant.conversionFactor
                        )
                    } else item
                }
            )
        }
    }

    fun removeCartItem(cartKey: String) {
        _cartState.update { state ->
            state.copy(items = state.items.filterNot { it.cartKey == cartKey })
        }
    }

    fun clearCart() {
        autoLookupJob?.cancel()
        _cartState.value = PosCartUiState()
    }

    // --- Customer Identification (APIsPeru DNI/RUC + Smart Cache) ---

    fun updateCustomerDocType(docType: CustomerDocType) {
        autoLookupJob?.cancel()
        _cartState.update {
            it.copy(
                docType = docType,
                docNumber = if (docType == CustomerDocType.SIN_DOCUMENTO) "" else it.docNumber,
                sunatEstado = "",
                sunatCondicion = "",
                customerFromCache = false,
                lookupFeedback = null,
                lookupError = null
            )
        }
    }

    fun updateCustomerDocNumber(value: String) {
        val clean = value.filter { ch -> ch.isDigit() }.take(11)
        _cartState.update { current ->
            val detectedType = when {
                clean.isEmpty() -> CustomerDocType.SIN_DOCUMENTO
                clean.length == 8 -> CustomerDocType.DNI
                clean.length == 11 -> CustomerDocType.RUC
                clean.length > 8 -> CustomerDocType.RUC
                current.docType == CustomerDocType.SIN_DOCUMENTO -> CustomerDocType.DNI
                else -> current.docType
            }
            current.copy(
                docType = detectedType,
                docNumber = clean,
                sunatEstado = "",
                sunatCondicion = "",
                customerFromCache = false,
                lookupFeedback = null,
                lookupError = null
            )
        }

        autoLookupJob?.cancel()
        if (clean.length == 8 || clean.length == 11) {
            // Brief debounce at 8 digits allows continuing to type an 11-digit RUC without firing a premature DNI lookup
            val delayMs = if (clean.length == 8) 650L else 220L
            autoLookupJob = viewModelScope.launch {
                delay(delayMs)
                if (_cartState.value.docNumber == clean && !_cartState.value.isLookingUpCustomer) {
                    lookupCustomerApi(forceRefresh = false)
                }
            }
        }
    }

    fun updateCustomerName(value: String) {
        _cartState.update { it.copy(customerName = value) }
    }

    fun updateCustomerAddress(value: String) {
        _cartState.update { it.copy(customerAddress = value) }
    }

    fun updateCustomerWhatsapp(value: String) {
        _cartState.update { it.copy(customerWhatsapp = value.filter { ch -> ch.isDigit() || ch == '+' }.take(15)) }
    }

    fun lookupCustomerApi(forceRefresh: Boolean = false) {
        autoLookupJob?.cancel()
        val state = _cartState.value
        val clean = state.docNumber.filter { it.isDigit() }
        val resolvedType = when {
            clean.length == 8 -> CustomerDocType.DNI
            clean.length == 11 -> CustomerDocType.RUC
            else -> state.docType
        }

        if (clean.isEmpty() || resolvedType == CustomerDocType.SIN_DOCUMENTO) {
            _cartState.update {
                it.copy(
                    lookupError = "Ingresa un DNI (8 dígitos) o RUC (11 dígitos) para consultar.",
                    lookupFeedback = null
                )
            }
            return
        }
        if (resolvedType == CustomerDocType.DNI && clean.length != 8) {
            _cartState.update {
                it.copy(
                    lookupError = "El DNI debe tener exactamente 8 dígitos.",
                    lookupFeedback = null
                )
            }
            return
        }
        if (resolvedType == CustomerDocType.RUC && clean.length != 11) {
            _cartState.update {
                it.copy(
                    lookupError = "El RUC debe tener exactamente 11 dígitos.",
                    lookupFeedback = null
                )
            }
            return
        }

        viewModelScope.launch {
            _cartState.update {
                it.copy(
                    docType = resolvedType,
                    isLookingUpCustomer = true,
                    lookupError = null,
                    lookupFeedback = null
                )
            }

            val result = withContext(Dispatchers.IO) {
                if (!forceRefresh) {
                    val cachedPair = runCatching { storage.getCachedCustomer(clean) }.getOrNull()
                    if (cachedPair != null) {
                        val (cached, sourceLabel) = cachedPair
                        return@withContext CustomerLookupResult(
                            success = true,
                            name = cached.fullName,
                            address = cached.address,
                            sunatEstado = cached.sunatEstado,
                            sunatCondicion = cached.sunatCondicion,
                            whatsapp = cached.whatsapp,
                            fromCache = true,
                            sourceLabel = sourceLabel
                        )
                    }
                }

                val liveResult = integrations.lookupCustomerLive(
                    docType = resolvedType,
                    docNumber = clean,
                    settings = snapshot.value.settings
                )
                if (liveResult.success) {
                    runCatching {
                        storage.saveCachedCustomer(
                            docType = resolvedType,
                            docNumber = clean,
                            fullName = liveResult.name,
                            address = liveResult.address,
                            sunatEstado = liveResult.sunatEstado,
                            sunatCondicion = liveResult.sunatCondicion,
                            whatsapp = state.customerWhatsapp
                        )
                    }
                }
                liveResult
            }

            _cartState.update { current ->
                if (result.success) {
                    current.copy(
                        isLookingUpCustomer = false,
                        docType = resolvedType,
                        customerName = result.name,
                        customerAddress = result.address,
                        sunatEstado = result.sunatEstado,
                        sunatCondicion = result.sunatCondicion,
                        customerWhatsapp = current.customerWhatsapp.ifBlank { result.whatsapp },
                        customerFromCache = result.fromCache,
                        lookupFeedback = result.sourceLabel,
                        lookupError = null
                    )
                } else {
                    current.copy(
                        isLookingUpCustomer = false,
                        sunatEstado = "",
                        sunatCondicion = "",
                        customerFromCache = false,
                        lookupError = result.errorMessage ?: "DNI/RUC no encontrado",
                        lookupFeedback = null
                    )
                }
            }
        }
    }

    fun updatePaymentMethod(method: PaymentMethod) {
        _cartState.update { it.copy(paymentMethod = method) }
    }

    fun updateAmountReceived(value: String) {
        _cartState.update { it.copy(amountReceivedInput = value) }
    }

    fun confirmSale(onSuccess: () -> Unit = {}) {
        val currentUser = _authState.value.currentUser
        if (currentUser == null) {
            showToast("Inicia sesión para registrar una venta")
            return
        }
        val state = _cartState.value
        if (state.items.isEmpty() || state.isProcessingSale) return
        val total = state.totalAmount
        val received = if (state.paymentMethod == PaymentMethod.EFECTIVO) {
            state.amountReceivedInput.replace(",", ".").toDoubleOrNull() ?: total
        } else total

        if (state.paymentMethod == PaymentMethod.EFECTIVO && received + 0.001 < total) {
            showToast("El monto recibido es menor al total a cobrar")
            return
        }

        viewModelScope.launch {
            _cartState.update { it.copy(isProcessingSale = true) }
            try {
                val saleWithItems = storage.completeSale(
                    cartItems = state.items,
                    customerDocType = state.docType,
                    customerDocNumber = state.docNumber,
                    customerName = state.customerName,
                    customerAddress = state.customerAddress,
                    customerWhatsapp = state.customerWhatsapp,
                    paymentMethod = state.paymentMethod,
                    amountReceived = received,
                    attendedBy = currentUser.displayName
                )
                val cleanDoc = state.docNumber.filter { it.isDigit() }
                if ((cleanDoc.length == 8 || cleanDoc.length == 11) && state.customerName.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            storage.saveCachedCustomer(
                                docType = if (cleanDoc.length == 11) CustomerDocType.RUC else CustomerDocType.DNI,
                                docNumber = cleanDoc,
                                fullName = state.customerName,
                                address = state.customerAddress,
                                sunatEstado = state.sunatEstado,
                                sunatCondicion = state.sunatCondicion,
                                whatsapp = state.customerWhatsapp
                            )
                        }
                    }
                }
                autoLookupJob?.cancel()
                _cartState.value = PosCartUiState()
                _activeReceipt.value = saleWithItems
                onSuccess()
            } catch (e: Exception) {
                _cartState.update { it.copy(isProcessingSale = false) }
                showToast("Error al registrar venta: ${e.localizedMessage}")
            }
        }
    }

    // --- Catalog & Category Management (Admin-protected destructive/config operations) ---

    fun saveCategory(name: String, iconKey: String = "store") {
        if (!requireAdmin("administrar categorías")) return
        if (name.isBlank()) return
        viewModelScope.launch {
            storage.saveCategory(name, iconKey)
            showToast("Categoría '$name' guardada")
        }
    }

    fun deleteCategory(categoryId: Long) {
        if (!requireAdmin("eliminar categorías")) return
        viewModelScope.launch {
            storage.deleteCategory(categoryId)
            showToast("Categoría eliminada")
        }
    }

    fun saveSubcategory(categoryId: Long, name: String) {
        if (!requireAdmin("administrar subcategorías")) return
        if (name.isBlank()) return
        viewModelScope.launch {
            storage.saveSubcategory(categoryId, name)
            showToast("Subcategoría '$name' agregada")
        }
    }

    fun deleteSubcategory(subcategoryId: Long) {
        if (!requireAdmin("eliminar subcategorías")) return
        viewModelScope.launch {
            storage.deleteSubcategory(subcategoryId)
            showToast("Subcategoría eliminada")
        }
    }

    fun saveProduct(
        product: ProductEntity,
        variants: List<ProductVariantEntity>,
        initialStockQty: Double?,
        initialBatchNumber: String?,
        initialExpiryEpochDay: Long?
    ) {
        if (!requireAdmin("crear o editar productos")) return
        viewModelScope.launch {
            storage.saveProduct(
                product = product,
                variants = variants,
                initialStockQty = initialStockQty,
                initialBatchNumber = initialBatchNumber,
                initialExpiryEpochDay = initialExpiryEpochDay
            )
            showToast(if (product.id == 0L) "Producto registrado" else "Producto actualizado")
        }
    }

    fun deleteProduct(productId: Long) {
        if (!requireAdmin("eliminar productos")) return
        viewModelScope.launch {
            storage.deleteProduct(productId)
            showToast("Producto eliminado")
        }
    }

    // --- Stock Batches (Admin-protected critical inventory adjustments) ---

    fun registerStockEntry(
        productId: Long,
        variantId: Long?,
        batchNumber: String,
        quantity: Double,
        expiryDateEpochDay: Long?,
        notes: String
    ) {
        if (!requireAdmin("registrar ingresos de mercadería")) return
        if (quantity <= 0.0) return
        viewModelScope.launch {
            storage.registerStockEntry(
                productId = productId,
                variantId = variantId,
                batchNumber = batchNumber,
                quantity = quantity,
                expiryDateEpochDay = expiryDateEpochDay,
                notes = notes
            )
            showToast("Ingreso de mercadería registrado")
        }
    }

    fun adjustBatchQuantity(batch: StockBatchEntity, newQuantity: Double, notes: String) {
        if (!requireAdmin("realizar ajustes críticos de inventario")) return
        viewModelScope.launch {
            storage.adjustBatchQuantity(batch, newQuantity, notes)
            showToast("Stock de lote ajustado")
        }
    }

    fun deleteBatch(batchId: Long) {
        if (!requireAdmin("eliminar lotes de inventario")) return
        viewModelScope.launch {
            storage.deleteBatch(batchId)
            showToast("Lote eliminado")
        }
    }

    // --- Settings (Admin only) ---

    fun saveSettings(settings: StoreSettingsEntity) {
        if (!requireAdmin("modificar la configuración")) return
        viewModelScope.launch {
            storage.saveSettings(settings)
            val configured = SupabaseConfigResolver.resolve(settings) != null
            _cloudSyncState.update { it.copy(isConfigured = configured) }
            if (configured) {
                realtimeClient.connect(settings)
                val res = withContext(Dispatchers.IO) { storage.syncAllWithSupabase() }
                _cloudSyncState.update {
                    it.copy(
                        pendingOpsCount = res.pendingRemaining,
                        lastSyncMessage = res.message
                    )
                }
                showToast("Configuración guardada • ${res.message}")
            } else {
                realtimeClient.disconnect()
                showToast("Configuración guardada")
            }
        }
    }

    // --- WhatsApp Webhook Helper ---

    fun sendReceiptViaWebhook(phone: String, sale: SaleWithItems, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val res = integrations.sendViaWhatsAppWebhookIfConfigured(phone, sale, snapshot.value.settings)
            onDone(res.getOrElse { it.localizedMessage ?: "Error en webhook WhatsApp" })
        }
    }

    // --- Persistent Local Product Image Helpers ---

    suspend fun copyImageUriToInternalStorage(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val dir = File(getApplication<Application>().filesDir, "product_images").apply { mkdirs() }
            val outFile = File(dir, "prod_${System.currentTimeMillis()}.jpg")
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveBitmapToInternalStorage(bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
        try {
            val dir = File(getApplication<Application>().filesDir, "product_images").apply { mkdirs() }
            val outFile = File(dir, "cam_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "dagus_pos_session"
        private const val KEY_REMEMBER_ME = "remember_me"
        private const val KEY_USER_ID = "logged_user_id"
    }
}
