package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import com.example.BuildConfig
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.UserRole
import com.example.dagus.data.repository.MAX_POS_USERS
import com.example.dagus.data.service.RealtimeConnectionState
import com.example.dagus.data.service.SupabaseConfigResolver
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
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: StoreSettingsEntity,
    users: List<PosUserEntity>,
    authState: AuthSessionState,
    cloudSyncState: CloudSyncUiState,
    onSaveSettings: (StoreSettingsEntity) -> Unit,
    onSaveCloudAndSyncNow: (String, String) -> Unit,
    onCreateUser: (String, String, UserRole, String, (Boolean, String) -> Unit) -> Unit,
    onUpdateUser: (Long, String, String, UserRole, Boolean, String?, (Boolean, String) -> Unit) -> Unit,
    onDeleteUser: (Long) -> Unit,
    onSyncUsersNow: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSection by remember { mutableIntStateOf(0) }

    var tradeName by remember(settings) { mutableStateOf(settings.tradeName) }
    var ruc by remember(settings) { mutableStateOf(settings.ruc) }
    var address by remember(settings) { mutableStateOf(settings.address) }
    var currencySymbol by remember(settings) { mutableStateOf(settings.currencySymbol) }
    var internalSeries by remember(settings) { mutableStateOf(settings.internalSeries) }

    var dniRucApiUrl by remember(settings) { mutableStateOf(settings.dniRucApiUrl) }
    var dniRucApiToken by remember(settings) { mutableStateOf(settings.dniRucApiToken) }
    var showApisPeruToken by remember { mutableStateOf(false) }
    val hasEnvApisPeruToken = remember {
        BuildConfig.APISPERU_TOKEN.trim().let { it.isNotEmpty() && it != "MY_APISPERU_TOKEN" }
    }

    var whatsappCountryCode by remember(settings) { mutableStateOf(settings.whatsappDefaultCountryCode) }
    var whatsappApiUrl by remember(settings) { mutableStateOf(settings.whatsappApiUrl) }
    var whatsappApiToken by remember(settings) { mutableStateOf(settings.whatsappApiToken) }

    var supabaseUrl by remember(settings) { mutableStateOf(settings.supabaseUrl) }
    var supabaseAnonKey by remember(settings) { mutableStateOf(settings.supabaseAnonKey) }
    var showSupabaseKey by remember { mutableStateOf(false) }
    val hasEnvSupabase = remember { SupabaseConfigResolver.hasEnvCredentials() }

    var sunatEnabled by remember(settings) { mutableStateOf(settings.sunatEnabled) }
    var sunatApiUrl by remember(settings) { mutableStateOf(settings.sunatApiUrl) }
    var sunatApiToken by remember(settings) { mutableStateOf(settings.sunatApiToken) }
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
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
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

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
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
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ruc,
                            onValueChange = { ruc = it.filter { ch -> ch.isDigit() }.take(11) },
                            label = { Text("RUC") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f)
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
                        label = { Text("Dirección Comercial") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = internalSeries,
                        onValueChange = { internalSeries = it.uppercase().take(6) },
                        label = { Text("Serie Nota de Venta (Control Interno)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                        supabaseUrl.isNotBlank() && supabaseAnonKey.isNotBlank() ->
                            "Sincronizando en tiempo real: usuarios_pos, categorias, subcategorias, productos, lotes_stock, clientes, ventas y bucket productos-imagenes."
                        hasEnvSupabase ->
                            "Credenciales Supabase activas desde Secrets (VITE_SUPABASE_URL / VITE_SUPABASE_ANON_KEY). Puedes sobrescribirlas abajo si deseas."
                        else ->
                            "Pega la URL y Anon Key de tu proyecto Supabase (o configúralas en Secrets) para sincronizar Web y Android en tiempo real. Si se va el internet, tus datos siguen operando localmente."
                    }
                    Text(
                        text = cloudCaption,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (supabaseUrl.isNotBlank() || hasEnvSupabase) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    cloudSyncState.lastSyncMessage?.let { msg ->
                        Text(
                            text = "Último estado: $msg",
                            style = MaterialTheme.typography.labelSmall,
                            color = DagusNavy
                        )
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
                    icon = Icons.Rounded.Send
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

                // 5. Future SUNAT Electronic Invoicing Module
                SettingsSectionCard(
                    title = "Facturación Electrónica SUNAT",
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
                                    text = if (sunatEnabled) "Modo SUNAT Activo (B001 / F001)" else "Modo Control Interno (Nota de Venta)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (sunatEnabled) EmeraldOnContainer else DagusNavy
                                )
                                Text(
                                    text = "Activa cuando conectes tu proveedor PSE / OSE.",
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
                        label = { Text("URL API PSE / OSE SUNAT") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sunatApiToken,
                        onValueChange = { sunatApiToken = it },
                        label = { Text("Token API SUNAT") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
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
                }

                Button(
                    onClick = {
                        onSaveSettings(
                            settings.copy(
                                tradeName = tradeName.trim().ifEmpty { "DAGUS" },
                                ruc = ruc.trim().ifEmpty { "1032486228" },
                                address = address.trim().ifEmpty { "Plaza de Armas de Lucma s/n" },
                                currencySymbol = currencySymbol.trim().ifEmpty { "S/" },
                                internalSeries = internalSeries.trim().ifEmpty { "NV01" },
                                dniRucApiUrl = dniRucApiUrl.trim(),
                                dniRucApiToken = dniRucApiToken.trim(),
                                whatsappDefaultCountryCode = whatsappCountryCode.trim().ifEmpty { "+51" },
                                whatsappApiUrl = whatsappApiUrl.trim(),
                                whatsappApiToken = whatsappApiToken.trim(),
                                supabaseUrl = supabaseUrl.trim(),
                                supabaseAnonKey = supabaseAnonKey.trim(),
                                sunatEnabled = sunatEnabled,
                                sunatApiUrl = sunatApiUrl.trim(),
                                sunatApiToken = sunatApiToken.trim(),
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
