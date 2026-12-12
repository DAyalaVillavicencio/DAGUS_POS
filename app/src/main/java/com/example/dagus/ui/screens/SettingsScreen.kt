package com.example.dagus.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.BuildConfig
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.ApisPeruBillingDefaults
import com.example.dagus.data.model.UserRole
import com.example.dagus.data.repository.MAX_POS_USERS
import com.example.dagus.data.service.AppUpdateUiState
import com.example.dagus.data.service.GitHubReleaseInfo
import com.example.dagus.data.service.RealtimeConnectionState
import com.example.dagus.data.service.ReceiptPrintService
import com.example.dagus.data.service.SupabaseConfigResolver
import com.example.dagus.data.service.SupabaseGlobalSettingsService
import com.example.dagus.data.service.YapeDetectorPreferences
import com.example.dagus.data.service.YapeLastSendStatus
import com.example.dagus.data.service.YapePaymentAlert
import com.example.dagus.data.service.YapeVoiceAnnouncer
import com.example.dagus.ui.components.DagusGradientHeader
import com.example.dagus.ui.viewmodel.AuthSessionState
import com.example.dagus.ui.viewmodel.CloudSyncUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical
import com.example.ui.theme.RedOnContainer
import com.example.ui.theme.YapeContainer
import com.example.ui.theme.YapeOnContainer
import com.example.ui.theme.YapePurple

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: StoreSettingsEntity,
    users: List<PosUserEntity>,
    authState: AuthSessionState,
    cloudSyncState: CloudSyncUiState,
    recentYapeAlerts: List<YapePaymentAlert> = emptyList(),
    yapeLastSendStatus: YapeLastSendStatus? = null,
    isSimulatingYape: Boolean = false,
    onSimulateTestYape: () -> Unit = {},
    appUpdateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckForUpdates: () -> Unit = {},
    onDownloadAndInstallUpdate: (GitHubReleaseInfo) -> Unit = {},
    onSaveSettings: (StoreSettingsEntity) -> Unit,
    onSaveCloudAndSyncNow: (String, String) -> Unit,
    onCreateUser: (String, String, UserRole, String, (Boolean, String) -> Unit) -> Unit,
    onUpdateUser: (Long, String, String, UserRole, Boolean, String?, (Boolean, String) -> Unit) -> Unit,
    onDeleteUser: (Long) -> Unit,
    onSyncUsersNow: () -> Unit,
    onPickStoreLogo: (Uri) -> Unit = {},
    onRemoveStoreLogo: () -> Unit = {},
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedSection by remember { mutableIntStateOf(0) }

    var yapePermissionGranted by remember {
        mutableStateOf(YapeDetectorPreferences.isNotificationAccessGranted(context))
    }
    var yapeUserEnabled by remember {
        mutableStateOf(YapeDetectorPreferences.isUserEnabled(context))
    }
    var yapeVoiceEnabled by remember {
        mutableStateOf(YapeDetectorPreferences.isVoiceReadoutEnabled(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                yapePermissionGranted = YapeDetectorPreferences.isNotificationAccessGranted(context)
                yapeUserEnabled = YapeDetectorPreferences.isUserEnabled(context)
                yapeVoiceEnabled = YapeDetectorPreferences.isVoiceReadoutEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openNotificationListenerSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickStoreLogo(uri)
        }
    }

    var tradeName by remember(settings) { mutableStateOf(settings.tradeName) }
    var razonSocial by remember(settings) { mutableStateOf(settings.razonSocial) }
    var ruc by remember(settings) { mutableStateOf(settings.ruc) }
    var address by remember(settings) { mutableStateOf(settings.address) }
    var currencySymbol by remember(settings) { mutableStateOf(settings.currencySymbol) }
    var internalSeries by remember(settings) { mutableStateOf(settings.internalSeries) }
    var quoteSeries by remember(settings) { mutableStateOf(settings.quoteSeries) }
    var guiaSeries by remember(settings) { mutableStateOf(settings.guiaSeries) }

    var dniRucApiUrl by remember(settings) { mutableStateOf(settings.dniRucApiUrl) }
    var dniRucApiToken by remember(settings) { mutableStateOf(settings.dniRucApiToken) }
    var showApisPeruToken by remember { mutableStateOf(false) }
    val hasEnvApisPeruToken = remember {
        BuildConfig.APISPERU_TOKEN.trim().let { it.isNotEmpty() && it != "MY_APISPERU_TOKEN" }
    }

    var whatsappCountryCode by remember(settings) { mutableStateOf(settings.whatsappDefaultCountryCode) }
    var whatsappApiUrl by remember(settings) { mutableStateOf(settings.whatsappApiUrl) }
    var whatsappApiToken by remember(settings) { mutableStateOf(settings.whatsappApiToken) }

    var supabaseUrl by remember(settings) {
        mutableStateOf(SupabaseConfigResolver.defaultDisplayUrl(settings))
    }
    var supabaseAnonKey by remember(settings) {
        mutableStateOf(SupabaseConfigResolver.defaultDisplayAnonKey(settings))
    }
    var showSupabaseKey by remember { mutableStateOf(false) }
    val hasEnvSupabase = remember { SupabaseConfigResolver.hasEnvCredentials() }
    val resolvedSupabase = remember(settings) { SupabaseConfigResolver.resolve(settings) }

    var sunatEnabled by remember(settings) { mutableStateOf(settings.sunatEnabled) }
    var sunatApiUrl by remember(settings) { mutableStateOf(settings.sunatApiUrl) }
    var sunatApiToken by remember(settings) { mutableStateOf(settings.sunatApiToken) }
    var showSunatToken by remember { mutableStateOf(false) }
    var boletaSeries by remember(settings) { mutableStateOf(settings.boletaSeries) }
    var facturaSeries by remember(settings) { mutableStateOf(settings.facturaSeries) }

    Column(modifier = modifier.fillMaxSize()) {
        DagusGradientHeader(
            title = "Configuración y APIs",
            subtitle = "Negocio, Usuarios (Máx. $MAX_POS_USERS), Supabase, DNI/RUC y SUNAT",
            settings = settings,
            currentUser = authState.currentUser,
            onLogout = onLogout
        )

        if (!authState.isAdmin) {
            // Cashier read-only / access blocked view
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(20.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AmberContainer,
                    border = BorderStroke(1.dp, AmberOnContainer.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "Acceso restringido",
                            tint = AmberOnContainer,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Acceso Restringido (Rol Cajero)",
                            style = MaterialTheme.typography.titleMedium,
                            color = AmberOnContainer,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Solo un usuario con rol Administrador puede editar la configuración de la tienda, credenciales API o gestionar los usuarios de acceso.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AmberOnContainer
                        )
                    }
                }
            }
            return
        }

        // Admin Sub-tabs: Negocio y APIs | Usuarios y Acceso (X/2)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                SegmentedButton(
                    selected = selectedSection == 0,
                    onClick = { selectedSection = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Rounded.Storefront, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("settings_tab_general")
                ) {
                    Text("Negocio y APIs")
                }
                SegmentedButton(
                    selected = selectedSection == 1,
                    onClick = { selectedSection = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Rounded.ManageAccounts, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("settings_tab_users")
                ) {
                    Text("Usuarios (${users.size}/$MAX_POS_USERS)")
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectedSection == 1) {
                UserManagementSection(
                    users = users,
                    authState = authState,
                    onCreateUser = onCreateUser,
                    onUpdateUser = onUpdateUser,
                    onDeleteUser = onDeleteUser,
                    onSyncNow = onSyncUsersNow
                )
            } else {
                // 1. Business Data Card
                SettingsSectionCard(
                    title = "Datos del Negocio",
                    icon = Icons.Rounded.Storefront
                ) {
                    OutlinedTextField(
                        value = tradeName,
                        onValueChange = { tradeName = it },
                        label = { Text("Nombre Comercial") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_trade_name_input")
                    )
                    OutlinedTextField(
                        value = razonSocial,
                        onValueChange = { razonSocial = it },
                        label = { Text("Razón Social (SUNAT)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_razon_social_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ruc,
                            onValueChange = { ruc = it.filter { ch -> ch.isDigit() }.take(11) },
                            label = { Text("RUC") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("settings_ruc_input")
                        )
                        OutlinedTextField(
                            value = currencySymbol,
                            onValueChange = { currencySymbol = it.take(4) },
                            label = { Text("Moneda") },
                            singleLine = true,
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Dirección Fiscal") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_address_input")
                    )
                    OutlinedTextField(
                        value = internalSeries,
                        onValueChange = { internalSeries = it.uppercase().take(6) },
                        label = { Text("Serie Nota de Venta (Control Interno)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Logo del Comercio (<=260px Base64 sincronizado bidireccionalmente Web <-> Android)
                    val localLogo = remember(settings.logoUri) { ReceiptPrintService.localLogoFile(context) }
                    val localLogoStamp = if (localLogo.exists()) "${localLogo.lastModified()}_${localLogo.length()}" else "none"
                    val logoModel: Any? = remember(settings.logoUri, localLogoStamp) {
                        val rawUri = settings.logoUri.trim()
                        when {
                            localLogo.exists() && localLogo.length() > 0L -> {
                                ImageRequest.Builder(context)
                                    .data(localLogo)
                                    .memoryCacheKey("settings_logo_${rawUri}_$localLogoStamp")
                                    .diskCacheKey("settings_logo_${rawUri}_$localLogoStamp")
                                    .build()
                            }
                            rawUri.startsWith("data:image", ignoreCase = true) -> {
                                SupabaseGlobalSettingsService.decodeLogoBase64ToBytes(rawUri)
                            }
                            rawUri.isNotBlank() -> {
                                ImageRequest.Builder(context)
                                    .data(rawUri)
                                    .memoryCacheKey("settings_logo_$rawUri")
                                    .diskCacheKey("settings_logo_$rawUri")
                                    .build()
                            }
                            else -> null
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DagusSkySoft.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.size(64.dp)
                            ) {
                                if (logoModel != null) {
                                    AsyncImage(
                                        model = logoModel,
                                        contentDescription = "Logo del comercio",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .padding(4.dp)
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Icon(
                                            Icons.Rounded.Image,
                                            contentDescription = "Sin logo",
                                            tint = DagusNavy.copy(alpha = 0.45f),
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Logo del Comercio", style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                                Text(
                                    text = "Se imprime en Ticket 80mm, Hoja A4 y PDFs, y se sincroniza bidireccionalmente (Web ↔ Android) en Supabase.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            logoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier.testTag("pick_store_logo_button")
                                    ) {
                                        Icon(Icons.Rounded.Image, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (logoModel != null) "Cambiar Logo" else "Subir Logo")
                                    }
                                    if (logoModel != null) {
                                        IconButton(
                                            onClick = onRemoveStoreLogo,
                                            modifier = Modifier.testTag("remove_store_logo_button")
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Quitar logo", tint = RedCritical)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Sincronización Nube (Supabase Realtime + Storage + Offline Queue)
                SettingsSectionCard(
                    title = "Sincronización Nube (Supabase)",
                    icon = Icons.Rounded.CloudSync
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val rtConnected = cloudSyncState.realtimeState == RealtimeConnectionState.CONNECTED
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (rtConnected) EmeraldContainer else if (cloudSyncState.isConfigured) AmberContainer else DagusSkySoft
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = if (rtConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                    contentDescription = "Estado Realtime",
                                    tint = if (rtConnected) EmeraldOnContainer else if (cloudSyncState.isConfigured) AmberOnContainer else DagusNavy,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (cloudSyncState.isConfigured) cloudSyncState.realtimeState.label else "Modo Local",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (rtConnected) EmeraldOnContainer else if (cloudSyncState.isConfigured) AmberOnContainer else DagusNavy
                                )
                            }
                        }

                        if (!cloudSyncState.isOnline) {
                            Surface(shape = RoundedCornerShape(8.dp), color = RedContainer) {
                                Text(
                                    text = "Sin internet (Respaldo local activo)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RedCritical,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (cloudSyncState.pendingOpsCount > 0) {
                            Surface(shape = RoundedCornerShape(8.dp), color = AmberContainer) {
                                Text(
                                    text = "${cloudSyncState.pendingOpsCount} cambio(s) pendiente(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberOnContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    val cloudCaption = when {
                        resolvedSupabase?.fromDefaultFallback == true ->
                            "Credenciales de Supabase precargadas por defecto (respaldo activo para APK). Sincronizando las 7 tablas y bucket productos-imagenes. Puedes sobrescribirlas abajo si deseas."
                        hasEnvSupabase && settings.supabaseUrl.isBlank() ->
                            "Credenciales Supabase activas desde Secrets (VITE_SUPABASE_URL / VITE_SUPABASE_ANON_KEY). Puedes sobrescribirlas abajo si deseas."
                        supabaseUrl.isNotBlank() && supabaseAnonKey.isNotBlank() ->
                            "Sincronizando en tiempo real: usuarios_pos, categorias, subcategorias, productos, lotes_stock, clientes, ventas y bucket productos-imagenes."
                        else ->
                            "Pega la URL y Anon Key de tu proyecto Supabase para sincronizar Web y Android en tiempo real. Si se va el internet, tus datos siguen operando localmente."
                    }
                    Text(
                        text = cloudCaption,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (resolvedSupabase != null) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    cloudSyncState.lastSyncMessage?.let { msg ->
                        Text(
                            text = "Último estado: $msg",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (cloudSyncState.lastErrorDetail.isNullOrBlank()) DagusNavy else RedCritical,
                            modifier = Modifier.testTag("supabase_last_status_text")
                        )
                    }
                    cloudSyncState.lastErrorDetail?.takeIf { it.isNotBlank() }?.let { detail ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = RedContainer,
                            border = BorderStroke(1.dp, RedCritical.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("supabase_error_detail")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Diagnóstico Supabase (HTTP / SQL / Red):",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RedOnContainer
                                )
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                    color = RedOnContainer
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = supabaseUrl,
                        onValueChange = { supabaseUrl = it },
                        label = { Text("VITE_SUPABASE_URL (https://xxxx.supabase.co)") },
                        placeholder = {
                            Text(if (hasEnvSupabase) "Usando URL de Secrets (opcional sobrescribir)" else "https://tu-proyecto.supabase.co")
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("supabase_url_input")
                    )
                    OutlinedTextField(
                        value = supabaseAnonKey,
                        onValueChange = { supabaseAnonKey = it },
                        label = { Text("VITE_SUPABASE_ANON_KEY") },
                        placeholder = {
                            Text(if (hasEnvSupabase) "Usando Anon Key de Secrets (opcional sobrescribir)" else "Pega tu Supabase Anon Key")
                        },
                        visualTransformation = if (showSupabaseKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showSupabaseKey = !showSupabaseKey }) {
                                Icon(
                                    imageVector = if (showSupabaseKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showSupabaseKey) "Ocultar clave" else "Mostrar clave"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("supabase_anon_key_input")
                    )

                    Button(
                        onClick = { onSaveCloudAndSyncNow(supabaseUrl, supabaseAnonKey) },
                        enabled = !cloudSyncState.isSyncing,
                        colors = ButtonDefaults.buttonColors(containerColor = DagusNavy),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_and_sync_cloud_button")
                    ) {
                        if (cloudSyncState.isSyncing) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Sincronizando con Supabase...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Guardar y Sincronizar Ahora", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // 2.5 Detector de Pagos Yape (NotificationListenerService + Supabase Realtime)
                SettingsSectionCard(
                    title = "Detector de Pagos Yape",
                    icon = Icons.Rounded.NotificationsActive
                ) {
                    val yapeDetectorActive = yapePermissionGranted && yapeUserEnabled
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (yapePermissionGranted) EmeraldContainer else RedContainer,
                            modifier = Modifier.testTag("yape_permission_status_badge")
                        ) {
                            Text(
                                text = if (yapePermissionGranted) "Permiso: Activo" else "Permiso: Inactivo",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (yapePermissionGranted) EmeraldOnContainer else RedOnContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        if (yapePermissionGranted) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (yapeDetectorActive) EmeraldContainer else AmberContainer
                            ) {
                                Text(
                                    text = if (yapeDetectorActive) "Escuchando pagos Yape en vivo" else "Pausado manualmente",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (yapeDetectorActive) EmeraldOnContainer else AmberOnContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Activar Detector de Notificaciones Yape",
                                style = MaterialTheme.typography.titleSmall,
                                color = DagusNavy,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Escucha únicamente notificaciones de Yape (com.bcp.innovacxion.yapeapp), registra el monto y remitente en Supabase y emite alerta visual + sonora en todos tus dispositivos.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = yapeDetectorActive,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    YapeDetectorPreferences.setUserEnabled(context, true)
                                    yapeUserEnabled = true
                                    val granted = YapeDetectorPreferences.isNotificationAccessGranted(context)
                                    yapePermissionGranted = granted
                                    if (!granted) {
                                        openNotificationListenerSettings()
                                    }
                                } else {
                                    YapeDetectorPreferences.setUserEnabled(context, false)
                                    yapeUserEnabled = false
                                }
                            },
                            modifier = Modifier.testTag("yape_detector_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Leer Yapes en voz alta",
                                style = MaterialTheme.typography.titleSmall,
                                color = DagusNavy,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Pronuncia en español el remitente y monto recibido en soles, incluso con la pantalla bloqueada.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = yapeVoiceEnabled,
                            onCheckedChange = { enable ->
                                YapeDetectorPreferences.setVoiceReadoutEnabled(context, enable)
                                yapeVoiceEnabled = enable
                                if (enable) {
                                    YapeVoiceAnnouncer.warmUp(context)
                                }
                            },
                            modifier = Modifier.testTag("yape_voice_readout_switch")
                        )
                    }

                    Button(
                        onClick = { openNotificationListenerSettings() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (yapePermissionGranted) DagusNavy else YapePurple,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_yape_listener_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Abrir acceso a notificaciones",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (yapePermissionGranted) {
                                "Gestionar Permiso de Notificaciones"
                            } else {
                                "Activar Permiso de Notificaciones"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Diagnóstico visual del último envío a Supabase (`public.movimientos_caja`)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            yapeLastSendStatus == null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            yapeLastSendStatus.isSuccess -> EmeraldContainer.copy(alpha = 0.7f)
                            else -> RedContainer.copy(alpha = 0.85f)
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                yapeLastSendStatus == null -> MaterialTheme.colorScheme.outlineVariant
                                yapeLastSendStatus.isSuccess -> EmeraldPrimary.copy(alpha = 0.35f)
                                else -> RedCritical.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("yape_last_send_status_box")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (yapeLastSendStatus == null) {
                                Text(
                                    text = "Último envío: Sin envíos registrados aún",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Pulsa el botón de prueba para verificar el guardado inmediato en movimientos_caja.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = yapeLastSendStatus.summary,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (yapeLastSendStatus.isSuccess) EmeraldOnContainer else RedOnContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (yapeLastSendStatus.timestampLabel.isNotBlank()) {
                                        Text(
                                            text = yapeLastSendStatus.timestampLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMono,
                                            color = if (yapeLastSendStatus.isSuccess) EmeraldOnContainer else RedOnContainer
                                        )
                                    }
                                }
                                if (!yapeLastSendStatus.isSuccess && !yapeLastSendStatus.errorDetail.isNullOrBlank()) {
                                    Text(
                                        text = yapeLastSendStatus.errorDetail,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMono,
                                        color = RedOnContainer
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onSimulateTestYape,
                        enabled = !isSimulatingYape,
                        border = BorderStroke(1.2.dp, YapePurple),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("simulate_yape_test_button")
                    ) {
                        if (isSimulatingYape) {
                            CircularProgressIndicator(
                                color = YapePurple,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Enviando Yape de prueba...",
                                fontWeight = FontWeight.Bold,
                                color = YapePurple
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Simular Yape de prueba",
                                tint = YapePurple,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Simular Yape de Prueba (S/ 0.10)",
                                fontWeight = FontWeight.Bold,
                                color = YapePurple
                            )
                        }
                    }

                    if (recentYapeAlerts.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = YapeContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, YapePurple.copy(alpha = 0.2f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Últimos pagos Yape detectados:",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = YapeOnContainer
                                )
                                recentYapeAlerts.take(3).forEach { alert ->
                                    Text(
                                        text = "• S/ ${alert.formattedAmount()} — ${alert.sender} (${alert.formattedDateTime})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = YapeOnContainer
                                    )
                                }
                            }
                        }
                    }
                }

                // 2.6 Actualización de Aplicación (GitHub Releases)
                SettingsSectionCard(
                    title = "Actualización de Aplicación",
                    icon = Icons.Rounded.SystemUpdate
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Versión instalada: ${appUpdateState.installedVersionLabel}",
                                style = MaterialTheme.typography.titleSmall,
                                color = DagusNavy,
                                fontWeight = FontWeight.Bold
                            )
                            if (appUpdateState.installedDateLabel.isNotBlank()) {
                                Text(
                                    text = "Instalada/actualizada: ${appUpdateState.installedDateLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (appUpdateState.availableRelease != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (appUpdateState.isUpdateAvailable) AmberContainer else EmeraldContainer
                            ) {
                                Text(
                                    text = if (appUpdateState.isUpdateAvailable) "Nueva versión" else "Al día",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (appUpdateState.isUpdateAvailable) AmberOnContainer else EmeraldOnContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = "Consulta la compilación más reciente publicada en GitHub Releases (DAyalaVillavicencio/DAGUS_POS) e instala la actualización directamente en tu dispositivo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    appUpdateState.statusMessage?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (appUpdateState.errorDetail.isNullOrBlank()) DagusNavy else RedCritical,
                            modifier = Modifier.testTag("app_update_status_text")
                        )
                    }

                    appUpdateState.errorDetail?.takeIf { it.isNotBlank() }?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = RedContainer,
                            border = BorderStroke(1.dp, RedCritical.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = RedOnContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (appUpdateState.isDownloading) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { appUpdateState.downloadProgress.coerceIn(0f, 1f) },
                                color = EmeraldPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Text(
                                text = "Descargando APK: ${(appUpdateState.downloadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Button(
                        onClick = onCheckForUpdates,
                        enabled = !appUpdateState.isChecking && !appUpdateState.isDownloading,
                        colors = ButtonDefaults.buttonColors(containerColor = DagusNavy),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("check_app_updates_button")
                    ) {
                        if (appUpdateState.isChecking) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Buscando actualizaciones...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Buscar Actualizaciones", fontWeight = FontWeight.Bold)
                        }
                    }

                    appUpdateState.availableRelease?.let { release ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DagusSkySoft.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${release.releaseName} (${release.tagName})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = DagusNavy,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = buildString {
                                        append("Publicado: ${release.formattedBuildDate()}")
                                        val sz = release.formattedSizeMb()
                                        if (sz.isNotEmpty()) append(" • ${release.assetName} ($sz)")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (release.body.isNotBlank()) {
                                    Text(
                                        text = release.body.take(240),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(
                                    onClick = { onDownloadAndInstallUpdate(release) },
                                    enabled = !appUpdateState.isDownloading && !appUpdateState.isChecking,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (appUpdateState.isUpdateAvailable) EmeraldPrimary else DagusNavy
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("install_app_update_button")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (appUpdateState.isUpdateAvailable) {
                                            "Descargar e Instalar Actualización"
                                        } else {
                                            "Descargar y Reinstalar APK"
                                        },
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. APIsPeru DNI / RUC Integration
                SettingsSectionCard(
                    title = "Integraciones API — APIsPeru (DNI / RUC)",
                    icon = Icons.Rounded.Api
                ) {
                    val tokenStatusText = when {
                        dniRucApiToken.isNotBlank() ->
                            "Token APISPERU_TOKEN personalizado activo. Consultas en tiempo real a dniruc.apisperu.com con caché inteligente en clientes."
                        hasEnvApisPeruToken ->
                            "Token APISPERU_TOKEN por defecto activo (desde Secrets). Puedes pegar otro token aquí si deseas sobrescribirlo."
                        else ->
                            "Ingresa tu token APISPERU_TOKEN (o configúralo en Secrets) para consultar DNI (8) y RUC (11) en tiempo real."
                    }
                    Text(
                        text = tokenStatusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (dniRucApiToken.isNotBlank() || hasEnvApisPeruToken) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = dniRucApiToken,
                        onValueChange = { dniRucApiToken = it },
                        label = { Text("APISPERU_TOKEN") },
                        placeholder = {
                            Text(
                                if (hasEnvApisPeruToken) "Usando token de Secrets (opcional sobrescribir)"
                                else "Pega aquí tu token JWT de APIsPeru"
                            )
                        },
                        visualTransformation = if (showApisPeruToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApisPeruToken = !showApisPeruToken }) {
                                Icon(
                                    imageVector = if (showApisPeruToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showApisPeruToken) "Ocultar token" else "Mostrar token"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apisperu_token_input")
                    )
                    OutlinedTextField(
                        value = dniRucApiUrl,
                        onValueChange = { dniRucApiUrl = it },
                        label = { Text("Endpoint personalizado (opcional)") },
                        placeholder = { Text("Por defecto: https://dniruc.apisperu.com/api/v1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 4. WhatsApp API & Direct Link
                SettingsSectionCard(
                    title = "Integración WhatsApp",
                    icon = Icons.AutoMirrored.Rounded.Send
                ) {
                    OutlinedTextField(
                        value = whatsappCountryCode,
                        onValueChange = { whatsappCountryCode = it.take(5) },
                        label = { Text("Código país por defecto (ej. +51)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = whatsappApiUrl,
                        onValueChange = { whatsappApiUrl = it },
                        label = { Text("Endpoint Webhook API WhatsApp (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = whatsappApiToken,
                        onValueChange = { whatsappApiToken = it },
                        label = { Text("Token API WhatsApp (opcional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 5. SUNAT Electronic Invoicing Module (APIsPeru)
                SettingsSectionCard(
                    title = "Facturación Electrónica SUNAT (APIsPeru)",
                    icon = Icons.Rounded.Receipt
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (sunatEnabled) EmeraldContainer else DagusSkySoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (sunatEnabled) {
                                        "Envío Automático a SUNAT Activo"
                                    } else {
                                        "Envío Automático Desactivado (Solo Local)"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (sunatEnabled) EmeraldOnContainer else DagusNavy
                                )
                                Text(
                                    text = "Boletas (B001), Facturas (F001) y Guías (T001) se envían a APIsPeru. Notas de Venta (NV01) y Cotizaciones (COT1) son internas.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = sunatEnabled,
                                onCheckedChange = { sunatEnabled = it },
                                modifier = Modifier.testTag("sunat_mode_switch")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = sunatApiUrl,
                        onValueChange = { sunatApiUrl = it },
                        label = { Text("URL API Facturación (APIsPeru)") },
                        placeholder = { Text(ApisPeruBillingDefaults.DEFAULT_SUNAT_API_URL) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sunat_api_url_input")
                    )
                    OutlinedTextField(
                        value = sunatApiToken,
                        onValueChange = { sunatApiToken = it },
                        label = { Text("Token de Facturación APIsPeru") },
                        visualTransformation = if (showSunatToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { showSunatToken = !showSunatToken },
                                modifier = Modifier.testTag("toggle_sunat_token_visibility")
                            ) {
                                Icon(
                                    imageVector = if (showSunatToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showSunatToken) "Ocultar token SUNAT" else "Mostrar token SUNAT"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sunat_api_token_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = boletaSeries,
                            onValueChange = { boletaSeries = it.uppercase().take(6) },
                            label = { Text("Serie Boleta") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = facturaSeries,
                            onValueChange = { facturaSeries = it.uppercase().take(6) },
                            label = { Text("Serie Factura") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quoteSeries,
                            onValueChange = { quoteSeries = it.uppercase().take(6) },
                            label = { Text("Serie Cotización") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = guiaSeries,
                            onValueChange = { guiaSeries = it.uppercase().take(6) },
                            label = { Text("Serie Guía Remisión") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Button(
                    onClick = {
                        onSaveSettings(
                            settings.copy(
                                tradeName = tradeName.trim().ifEmpty { ApisPeruBillingDefaults.DEFAULT_TRADE_NAME },
                                razonSocial = razonSocial.trim().ifEmpty { ApisPeruBillingDefaults.DEFAULT_RAZON_SOCIAL },
                                ruc = ruc.trim().ifEmpty { ApisPeruBillingDefaults.DEFAULT_RUC },
                                address = address.trim().ifEmpty { ApisPeruBillingDefaults.DEFAULT_ADDRESS },
                                currencySymbol = currencySymbol.trim().ifEmpty { "S/" },
                                internalSeries = internalSeries.trim().ifEmpty { "NV01" },
                                quoteSeries = quoteSeries.trim().ifEmpty { "COT1" },
                                guiaSeries = guiaSeries.trim().ifEmpty { "T001" },
                                dniRucApiUrl = dniRucApiUrl.trim(),
                                dniRucApiToken = dniRucApiToken.trim(),
                                whatsappDefaultCountryCode = whatsappCountryCode.trim().ifEmpty { "+51" },
                                whatsappApiUrl = whatsappApiUrl.trim(),
                                whatsappApiToken = whatsappApiToken.trim(),
                                supabaseUrl = supabaseUrl.trim(),
                                supabaseAnonKey = supabaseAnonKey.trim(),
                                sunatEnabled = sunatEnabled,
                                sunatApiUrl = sunatApiUrl.trim().ifEmpty { ApisPeruBillingDefaults.DEFAULT_SUNAT_API_URL },
                                sunatApiToken = sunatApiToken.trim().ifEmpty { ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN },
                                boletaSeries = boletaSeries.trim().ifEmpty { "B001" },
                                facturaSeries = facturaSeries.trim().ifEmpty { "F001" }
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("save_settings_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Guardar Configuración", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(20.dp))
        }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = DagusNavy, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = DagusNavy)
            }
            content()
        }
    }
}
