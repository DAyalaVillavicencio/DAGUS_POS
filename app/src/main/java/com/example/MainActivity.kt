package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Warehouse
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dagus.data.model.UserRole
import com.example.dagus.ui.components.LocalIsSettingsTabActive
import com.example.dagus.ui.components.LocalIsTabletLayout
import com.example.dagus.ui.components.LocalTabletSettingsAction
import com.example.dagus.ui.components.YapeAlertBanner
import com.example.dagus.ui.screens.CatalogScreen
import com.example.dagus.ui.screens.CustomersScreen
import com.example.dagus.ui.screens.LoginScreen
import com.example.dagus.ui.screens.PosScreen
import com.example.dagus.ui.screens.ReceiptModalDialog
import com.example.dagus.ui.screens.SalesHistoryScreen
import com.example.dagus.ui.screens.SettingsScreen
import com.example.dagus.ui.screens.StockExpiryScreen
import com.example.dagus.ui.viewmodel.DagusViewModel
import com.example.ui.theme.DagusHeaderGradient
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusPosTheme
import com.example.ui.theme.DagusSkyLight
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical

enum class DagusTab(
    val routeId: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val adminOnly: Boolean = false
) {
    POS("pos_screen", "POS", Icons.Rounded.PointOfSale, Icons.Outlined.PointOfSale),
    CATALOG("catalog_screen", "Catálogo", Icons.Rounded.Inventory2, Icons.Outlined.Inventory2),
    STOCK("stock_screen", "Stock", Icons.Rounded.Warehouse, Icons.Outlined.Warehouse),
    HISTORY("history_screen", "Ventas", Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong),
    CUSTOMERS("customers_screen", "Clientes", Icons.Rounded.People, Icons.Outlined.People),
    SETTINGS("settings_screen", "Ajustes", Icons.Rounded.Settings, Icons.Outlined.Settings, adminOnly = true)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DagusPosTheme {
                DagusPosApp()
            }
        }
    }
}

@Composable
fun DagusPosApp(
    viewModel: DagusViewModel = viewModel()
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val cartState by viewModel.cartState.collectAsStateWithLifecycle()
    val activeReceipt by viewModel.activeReceipt.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()
    val sendingSunatSaleIds by viewModel.sendingSunatSaleIds.collectAsStateWithLifecycle()
    val activeYapeAlert by viewModel.activeYapeAlert.collectAsStateWithLifecycle()
    val recentYapeAlerts by viewModel.recentYapeAlerts.collectAsStateWithLifecycle()
    val yapeLastSendStatus by viewModel.yapeLastSendStatus.collectAsStateWithLifecycle()
    val isSimulatingYape by viewModel.isSimulatingYape.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(DagusTab.POS) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    // Ensure non-admin users never stay on Settings tab
    LaunchedEffect(authState.isAdmin, selectedTab) {
        if (!authState.isAdmin && selectedTab == DagusTab.SETTINGS) {
            selectedTab = DagusTab.POS
        }
    }

    // 1. Initializing splash while restoring session / seeding DB
    if (authState.isInitializing) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DagusHeaderGradient),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = Color.White)
                Text(
                    text = "Cargando DAGUS POS...",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
        }
        return
    }

    // 2. Authentication Gate — Login screen shown before any POS module
    if (!authState.isAuthenticated) {
        LaunchedEffect(Unit) {
            viewModel.syncUsersBeforeLogin(silent = true)
        }
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            LoginScreen(
                settings = snapshot.settings,
                authState = authState,
                onLogin = viewModel::login,
                onClearError = viewModel::clearLoginError,
                onSyncUsersFromCloud = { viewModel.syncUsersBeforeLogin(silent = false) },
                modifier = Modifier.padding(innerPadding)
            )
        }
        return
    }

    // 3. Authenticated POS Workspace
    BackHandler(enabled = selectedTab != DagusTab.POS) {
        selectedTab = DagusTab.POS
    }

    val visibleTabs = remember(authState.isAdmin) {
        DagusTab.entries.filter { !it.adminOnly || authState.isAdmin }
    }

    val urgentStockAlerts = snapshot.alerts.outOfStockCount +
        snapshot.alerts.expiredCount +
        snapshot.alerts.expiringSoonCount

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenWidthDp = maxWidth
        val isTablet = screenWidthDp >= 600.dp
        val useSideRail = isTablet
        val tabletSettingsAction: (() -> Unit)? = if (isTablet && authState.isAdmin) {
            { selectedTab = DagusTab.SETTINGS }
        } else {
            null
        }

        CompositionLocalProvider(
            LocalIsTabletLayout provides isTablet,
            LocalTabletSettingsAction provides tabletSettingsAction,
            LocalIsSettingsTabActive provides (selectedTab == DagusTab.SETTINGS)
        ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                if (!useSideRail) {
                    SnackbarHost(hostState = snackbarHostState)
                }
            },
            bottomBar = {
                if (!useSideRail) {
                    val useScrollFallback = screenWidthDp < 340.dp
                    Surface(
                        color = Color.White,
                        tonalElevation = 4.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.navigationBarsPadding()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            val rowModifier = if (useScrollFallback) {
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp, vertical = 5.dp)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 5.dp)
                            }
                            Row(
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = rowModifier
                            ) {
                                visibleTabs.forEach { tab ->
                                    val isSelected = selectedTab == tab
                                    val itemModifier = if (useScrollFallback) {
                                        Modifier.widthIn(min = 58.dp)
                                    } else {
                                        Modifier.weight(1f)
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = itemModifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { selectedTab = tab }
                                            .padding(horizontal = 2.dp, vertical = 4.dp)
                                            .testTag("nav_${tab.routeId}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isSelected) DagusSkyLight else Color.Transparent)
                                                .padding(horizontal = 10.dp, vertical = 3.dp)
                                        ) {
                                            TabIconWithBadge(
                                                tab = tab,
                                                selected = isSelected,
                                                urgentStockAlerts = urgentStockAlerts,
                                                tint = if (isSelected) DagusNavy else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Visible,
                                            textAlign = TextAlign.Center,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                lineHeight = 12.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (isSelected) DagusNavy else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useSideRail) {
                    val user = authState.currentUser
                    val role = authState.currentUserRole
                    NavigationRail(
                        containerColor = Color.White,
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 4.dp)
                        ) {
                            visibleTabs.forEach { tab ->
                                val isSelected = selectedTab == tab
                                NavigationRailItem(
                                    selected = isSelected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        TabIconWithBadge(
                                            tab = tab,
                                            selected = isSelected,
                                            urgentStockAlerts = urgentStockAlerts
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = DagusNavy,
                                        selectedTextColor = DagusNavy,
                                        indicatorColor = DagusSkyLight
                                    ),
                                    modifier = Modifier.testTag("rail_${tab.routeId}")
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.width(56.dp))
                        Spacer(Modifier.height(4.dp))

                        // User info + Logout in side rail
                        if (user != null) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = DagusSkySoft,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (role == UserRole.ADMINISTRADOR) Icons.Rounded.AdminPanelSettings else Icons.Rounded.Person,
                                            contentDescription = role.label,
                                            tint = DagusNavy,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = user.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DagusNavy,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(72.dp)
                                )
                                Text(
                                    text = role.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = RedContainer,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                .clickable { viewModel.logout() }
                                .testTag("rail_logout_button")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = "Cerrar Sesión",
                                    tint = RedCritical,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Salir",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RedCritical,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (selectedTab) {
                        DagusTab.POS -> PosScreen(
                            snapshot = snapshot,
                            cartState = cartState,
                            authState = authState,
                            onLogout = viewModel::logout,
                            onNavigateToCatalog = { selectedTab = DagusTab.CATALOG },
                            viewModel = viewModel
                        )
                        DagusTab.CATALOG -> CatalogScreen(
                            snapshot = snapshot,
                            authState = authState,
                            onLogout = viewModel::logout,
                            viewModel = viewModel
                        )
                        DagusTab.STOCK -> StockExpiryScreen(
                            snapshot = snapshot,
                            authState = authState,
                            onLogout = viewModel::logout,
                            viewModel = viewModel
                        )
                        DagusTab.HISTORY -> SalesHistoryScreen(
                            snapshot = snapshot,
                            authState = authState,
                            onLogout = viewModel::logout,
                            onOpenReceipt = { viewModel.openReceipt(it) },
                            onConvertQuote = { quote, targetDoc ->
                                viewModel.loadQuoteIntoCart(quote, targetDoc)
                                selectedTab = DagusTab.POS
                            },
                            sendingSunatSaleIds = sendingSunatSaleIds,
                            onRetrySunat = viewModel::retrySunatSend
                        )
                        DagusTab.CUSTOMERS -> CustomersScreen(
                            snapshot = snapshot,
                            authState = authState,
                            onLogout = viewModel::logout,
                            onUseCustomerInPos = { customer ->
                                viewModel.selectCustomerForPos(customer)
                                selectedTab = DagusTab.POS
                            },
                            viewModel = viewModel
                        )
                        DagusTab.SETTINGS -> SettingsScreen(
                            settings = snapshot.settings,
                            users = snapshot.users,
                            authState = authState,
                            cloudSyncState = cloudSyncState,
                            recentYapeAlerts = recentYapeAlerts,
                            yapeLastSendStatus = yapeLastSendStatus,
                            isSimulatingYape = isSimulatingYape,
                            onSimulateTestYape = viewModel::simulateTestYapeAlert,
                            appUpdateState = appUpdateState,
                            onCheckForUpdates = viewModel::checkForAppUpdates,
                            onDownloadAndInstallUpdate = viewModel::downloadAndInstallAppUpdate,
                            onSaveSettings = { viewModel.saveSettings(it) },
                            onSaveCloudAndSyncNow = viewModel::saveCloudSyncAndSyncNow,
                            onCreateUser = viewModel::createPosUser,
                            onUpdateUser = viewModel::updatePosUser,
                            onDeleteUser = viewModel::deletePosUser,
                            onSyncUsersNow = viewModel::syncUsersNow,
                            onPickStoreLogo = viewModel::updateStoreLogoFromUri,
                            onRemoveStoreLogo = viewModel::removeStoreLogo,
                            onLogout = viewModel::logout
                        )
                    }
                    if (useSideRail) {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                        )
                    }
                }
            }
        }
        }

        // Top floating real-time Yape payment alert banner across all tabs (phone & tablet)
        YapeAlertBanner(
            alert = activeYapeAlert,
            onDismiss = viewModel::dismissYapeAlert,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }

    activeReceipt?.let { saleWithItems ->
        ReceiptModalDialog(
            saleWithItems = saleWithItems,
            settings = snapshot.settings,
            integrations = viewModel.integrations,
            onSendWebhook = { phone, sale, cb ->
                viewModel.sendReceiptViaWebhook(phone, sale, cb)
            },
            isSendingSunat = saleWithItems.sale.id in sendingSunatSaleIds,
            onRetrySunat = viewModel::retrySunatSend,
            onDismiss = { viewModel.closeReceipt() }
        )
    }
}

@Composable
private fun TabIconWithBadge(
    tab: DagusTab,
    selected: Boolean,
    urgentStockAlerts: Int,
    tint: Color = Color.Unspecified
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == DagusTab.STOCK && urgentStockAlerts > 0) {
        BadgedBox(
            badge = {
                Badge(containerColor = RedCritical, contentColor = Color.White) {
                    Text("$urgentStockAlerts")
                }
            }
        ) {
            if (tint == Color.Unspecified) {
                Icon(imageVector = icon, contentDescription = tab.label)
            } else {
                Icon(imageVector = icon, contentDescription = tab.label, tint = tint)
            }
        }
    } else {
        if (tint == Color.Unspecified) {
            Icon(imageVector = icon, contentDescription = tab.label)
        } else {
            Icon(imageVector = icon, contentDescription = tab.label, tint = tint)
        }
    }
}
