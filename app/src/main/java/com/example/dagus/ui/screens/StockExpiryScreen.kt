package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.dagus.data.local.StockBatchEntity
import com.example.dagus.data.model.ExpiryStatus
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.data.model.ProductWithDetails
import com.example.dagus.data.model.StockStatus
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.computeExpiryStatus
import com.example.dagus.data.model.formatEpochDay
import com.example.dagus.data.model.formatQty
import com.example.dagus.data.model.parseDateToEpochDay
import com.example.dagus.ui.components.DagusGradientHeader
import com.example.dagus.ui.components.ExpiryStatusPill
import com.example.dagus.ui.components.StockStatusPill
import com.example.dagus.ui.viewmodel.AuthSessionState
import com.example.dagus.ui.viewmodel.DagusViewModel
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical
import com.example.ui.theme.RedOnContainer

private enum class StockFilterMode {
    ALL, OUT_OF_STOCK, LOW_STOCK, EXPIRING_SOON, EXPIRED
}

@Composable
fun StockExpiryScreen(
    snapshot: PosDashboardSnapshot,
    authState: AuthSessionState,
    onLogout: () -> Unit,
    viewModel: DagusViewModel,
    modifier: Modifier = Modifier
) {
    var filterMode by remember { mutableStateOf(StockFilterMode.ALL) }
    var showRestockDialog by remember { mutableStateOf(false) }
    var preselectedProductForRestock by remember { mutableStateOf<ProductWithDetails?>(null) }
    var adjustingBatch by remember { mutableStateOf<Pair<ProductWithDetails, StockBatchEntity>?>(null) }

    val physicalProducts = remember(snapshot.products) {
        snapshot.products.filter { !it.product.isService }
    }

    val filteredProducts = remember(physicalProducts, filterMode) {
        when (filterMode) {
            StockFilterMode.ALL -> physicalProducts
            StockFilterMode.OUT_OF_STOCK -> physicalProducts.filter { it.stockStatus == StockStatus.OUT_OF_STOCK }
            StockFilterMode.LOW_STOCK -> physicalProducts.filter { it.stockStatus == StockStatus.LOW }
            StockFilterMode.EXPIRING_SOON -> physicalProducts.filter { p ->
                p.batches.any { it.quantityRemaining > 0.0001 && computeExpiryStatus(it.expiryDateEpochDay) == ExpiryStatus.EXPIRING_SOON }
            }
            StockFilterMode.EXPIRED -> physicalProducts.filter { p ->
                p.batches.any { it.quantityRemaining > 0.0001 && computeExpiryStatus(it.expiryDateEpochDay) == ExpiryStatus.EXPIRED }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DagusGradientHeader(
            title = "Stock y Vencimientos",
            subtitle = "Control por lotes FEFO (primero en vencer, primero en salir)",
            settings = snapshot.settings,
            currentUser = authState.currentUser,
            onLogout = onLogout,
            trailingContent = if (authState.isAdmin) {
                {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmeraldPrimary,
                        modifier = Modifier
                            .clickable {
                                preselectedProductForRestock = null
                                showRestockDialog = true
                            }
                            .testTag("register_stock_entry_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ingreso", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                    }
                }
            } else null
        )

        if (!authState.isAdmin) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AmberContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Modo consulta (Rol Cajero): puedes revisar existencias y vencimientos. Los ingresos y ajustes críticos requieren rol Administrador.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberOnContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val isWide = maxWidth >= 680.dp
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 960.dp)
                ) {
                    // 4 Visual Alert Summary Cards (4-in-a-row on wide tablets, 2x2 on phones/portrait tablets)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isWide) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AlertSummaryCard(
                                        title = "Agotados",
                                        count = snapshot.alerts.outOfStockCount,
                                        icon = Icons.Rounded.Inventory2,
                                        bg = RedContainer,
                                        fg = RedOnContainer,
                                        selected = filterMode == StockFilterMode.OUT_OF_STOCK,
                                        onClick = {
                                            filterMode = if (filterMode == StockFilterMode.OUT_OF_STOCK) StockFilterMode.ALL else StockFilterMode.OUT_OF_STOCK
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    AlertSummaryCard(
                                        title = "Stock Bajo",
                                        count = snapshot.alerts.lowStockCount,
                                        icon = Icons.Rounded.WarningAmber,
                                        bg = AmberContainer,
                                        fg = AmberOnContainer,
                                        selected = filterMode == StockFilterMode.LOW_STOCK,
                                        onClick = {
                                            filterMode = if (filterMode == StockFilterMode.LOW_STOCK) StockFilterMode.ALL else StockFilterMode.LOW_STOCK
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    AlertSummaryCard(
                                        title = "Por Vencer (≤30d)",
                                        count = snapshot.alerts.expiringSoonCount,
                                        icon = Icons.Rounded.HourglassTop,
                                        bg = AmberContainer,
                                        fg = AmberOnContainer,
                                        selected = filterMode == StockFilterMode.EXPIRING_SOON,
                                        onClick = {
                                            filterMode = if (filterMode == StockFilterMode.EXPIRING_SOON) StockFilterMode.ALL else StockFilterMode.EXPIRING_SOON
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    AlertSummaryCard(
                                        title = "Vencidos",
                                        count = snapshot.alerts.expiredCount,
                                        icon = Icons.Rounded.EventBusy,
                                        bg = RedContainer,
                                        fg = RedOnContainer,
                                        selected = filterMode == StockFilterMode.EXPIRED,
                                        onClick = {
                                            filterMode = if (filterMode == StockFilterMode.EXPIRED) StockFilterMode.ALL else StockFilterMode.EXPIRED
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AlertSummaryCard(
                                        title = "Agotados",
                                        count = snapshot.alerts.outOfStockCount,
                                        icon = Icons.Rounded.Inventory2,
                                        bg = RedContainer,
                                        fg = RedOnContainer,
                                        selected = filterMode == StockFilterMode.OUT_OF_STOCK,
                                        onClick = {
                                            filterMode = if (filterMode == StockFilterMode.OUT_OF_STOCK) StockFilterMode.ALL else StockFilterMode.OUT_OF_STOCK
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    AlertSummaryCard(
                                        title = "Stock Bajo",
                                        count = snapshot.alerts.lowStockCount,
                                        icon = Icons.Rounded.WarningAmber,
                                        bg = AmberContainer,
                                        fg = AmberOnContainer,
                                        selected = filterMode == StockFilterMode.LOW_STOCK,
                                        onClick = {
                                            filterMode = if (filterMode == StockFilterMode.LOW_STOCK) StockFilterMode.ALL else StockFilterMode.LOW_STOCK
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AlertSummaryCard(
                                        title = "Por Vencer (≤30d)",
                                        count = snapshot.alerts.expiringSoonCount,
                                        icon = Icons.Rounded.HourglassTop,
                                        bg = AmberContainer,
                                        fg = AmberOnContainer,
                                        selected = filterMode == StockFilterMode.EXPIRING_SOON,
                                        onClick = {
                                            filterMode = if (filterMode == StockFilterMode.EXPIRING_SOON) StockFilterMode.ALL else StockFilterMode.EXPIRING_SOON
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    AlertSummaryCard(
                                        title = "Vencidos",
                                        count = snapshot.alerts.expiredCount,
                                        icon = Icons.Rounded.EventBusy,
                                        bg = RedContainer,
                                        fg = RedOnContainer,
                                        selected = filterMode == StockFilterMode.EXPIRED,
                                        onClick = {
                                            filterMode = if (filterMode == StockFilterMode.EXPIRED) StockFilterMode.ALL else StockFilterMode.EXPIRED
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            if (filterMode != StockFilterMode.ALL) {
                                TextButton(onClick = { filterMode = StockFilterMode.ALL }) {
                                    Text("Mostrar todo el inventario (${snapshot.products.size})")
                                }
                            }
                        }
                    }

                    items(filteredProducts, key = { it.product.id }) { product ->
                        StockProductBatchesCard(
                            item = product,
                            canEditInventory = authState.isAdmin,
                            onQuickRestock = {
                                preselectedProductForRestock = product
                                showRestockDialog = true
                            },
                            onAdjustBatch = { batch -> adjustingBatch = product to batch }
                        )
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }

    if (showRestockDialog && physicalProducts.isNotEmpty()) {
        RegisterStockEntryDialog(
            products = physicalProducts,
            preselected = preselectedProductForRestock,
            onSave = { prodId, varId, batchNum, qty, expiry, notes ->
                viewModel.registerStockEntry(prodId, varId, batchNum, qty, expiry, notes)
                showRestockDialog = false
            },
            onDismiss = { showRestockDialog = false }
        )
    }

    adjustingBatch?.let { (product, batch) ->
        AdjustBatchDialog(
            product = product,
            batch = batch,
            onConfirm = { newQty, notes ->
                viewModel.adjustBatchQuantity(batch, newQty, notes)
                adjustingBatch = null
            },
            onDismiss = { adjustingBatch = null }
        )
    }
}

@Composable
private fun AlertSummaryCard(
    title: String,
    count: Int,
    icon: ImageVector,
    bg: Color,
    fg: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) DagusNavy else fg.copy(alpha = 0.25f)),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                    color = fg
                )
            }
            Icon(icon, contentDescription = title, tint = fg, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun StockProductBatchesCard(
    item: ProductWithDetails,
    canEditInventory: Boolean,
    onQuickRestock: () -> Unit,
    onAdjustBatch: (StockBatchEntity) -> Unit
) {
    val baseUnit = SunatUnits.byCode(item.product.baseUnitCode)
    val variantNameById = remember(item.variants) { item.variants.associate { it.id to it.name } }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.product.name, style = MaterialTheme.typography.titleMedium, color = DagusNavy)
                    Text(
                        text = "${item.categoryName} • Mín alerta: ${formatQty(item.product.minStockAlert)} ${baseUnit.shortLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StockStatusPill(
                    status = item.stockStatus,
                    label = "${formatQty(item.totalBaseStock)} ${baseUnit.shortLabel}"
                )
            }

            if (item.batches.isEmpty()) {
                Text(
                    "Sin lotes registrados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                item.batches.forEach { batch ->
                    val expStatus = computeExpiryStatus(batch.expiryDateEpochDay)
                    val expLabel = when (expStatus) {
                        ExpiryStatus.EXPIRED -> "VENCIDO ${formatEpochDay(batch.expiryDateEpochDay)}"
                        ExpiryStatus.EXPIRING_SOON -> "Vence ${formatEpochDay(batch.expiryDateEpochDay)}"
                        ExpiryStatus.OK -> formatEpochDay(batch.expiryDateEpochDay)
                        ExpiryStatus.NONE -> "No perecible"
                    }
                    val varLabel = batch.variantId?.let { variantNameById[it] }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DagusSkySoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = batch.batchNumber,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                        color = DagusNavy
                                    )
                                    if (!varLabel.isNullOrBlank()) {
                                        Text("($varLabel)", style = MaterialTheme.typography.labelSmall, color = DagusNavy)
                                    }
                                }
                                ExpiryStatusPill(status = expStatus, label = expLabel)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${formatQty(batch.quantityRemaining)} ${baseUnit.shortLabel}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                    color = if (batch.quantityRemaining <= 0.0001) RedCritical else DagusNavy
                                )
                                if (canEditInventory) {
                                    TextButton(onClick = { onAdjustBatch(batch) }) {
                                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("Ajustar")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (canEditInventory) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onQuickRestock) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Registrar Reposición")
                    }
                }
            }
        }
    }
}

@Composable
private fun RegisterStockEntryDialog(
    products: List<ProductWithDetails>,
    preselected: ProductWithDetails?,
    onSave: (Long, Long?, String, Double, Long?, String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedProduct by remember { mutableStateOf(preselected ?: products.first()) }
    var selectedVariantId by remember(selectedProduct) {
        mutableStateOf(
            if (selectedProduct.product.hasIndependentVariantStock) {
                selectedProduct.variants.firstOrNull()?.id
            } else null
        )
    }
    var batchNumber by remember { mutableStateOf("LOT-${(System.currentTimeMillis() / 1000) % 100000}") }
    var qtyText by remember { mutableStateOf("") }
    var expiryText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    var productDrop by remember { mutableStateOf(false) }
    var variantDrop by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 560.dp).imePadding(),
        title = { Text("Ingreso de Mercadería / Lote", color = DagusNavy, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box {
                    OutlinedButton(onClick = { productDrop = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(selectedProduct.product.name, maxLines = 1)
                    }
                    DropdownMenu(expanded = productDrop, onDismissRequest = { productDrop = false }) {
                        products.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.product.name) },
                                onClick = {
                                    selectedProduct = p
                                    productDrop = false
                                }
                            )
                        }
                    }
                }

                if (selectedProduct.product.hasIndependentVariantStock && selectedProduct.variants.isNotEmpty()) {
                    val activeVar = selectedProduct.variants.firstOrNull { it.id == selectedVariantId }
                    Box {
                        OutlinedButton(onClick = { variantDrop = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Variante: ${activeVar?.name ?: "Seleccionar"}")
                        }
                        DropdownMenu(expanded = variantDrop, onDismissRequest = { variantDrop = false }) {
                            selectedProduct.variants.forEach { v ->
                                DropdownMenuItem(
                                    text = { Text(v.name) },
                                    onClick = {
                                        selectedVariantId = v.id
                                        variantDrop = false
                                    }
                                )
                            }
                        }
                    }
                }

                val baseUnit = SunatUnits.byCode(selectedProduct.product.baseUnitCode)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Cant. (${baseUnit.shortLabel})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = batchNumber,
                        onValueChange = { batchNumber = it },
                        label = { Text("N° Lote") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = expiryText,
                    onValueChange = { expiryText = it },
                    label = { Text("Vencimiento DD/MM/AAAA (opcional)") },
                    placeholder = { Text("Dejar vacío si no vence") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Nota / Proveedor (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val q = qtyText.replace(",", ".").toDoubleOrNull() ?: 0.0
                    if (q > 0.0) {
                        onSave(
                            selectedProduct.product.id,
                            selectedVariantId,
                            batchNumber,
                            q,
                            parseDateToEpochDay(expiryText),
                            notes
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                Text("Registrar Ingreso")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun AdjustBatchDialog(
    product: ProductWithDetails,
    batch: StockBatchEntity,
    onConfirm: (Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    val baseUnit = SunatUnits.byCode(product.product.baseUnitCode)
    var newQtyText by remember { mutableStateOf(formatQty(batch.quantityRemaining)) }
    var noteText by remember { mutableStateOf(batch.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 560.dp).imePadding(),
        title = { Text("Ajuste Manual de Inventario") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("${product.product.name} • ${batch.batchNumber}", style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                OutlinedTextField(
                    value = newQtyText,
                    onValueChange = { newQtyText = it },
                    label = { Text("Nuevo stock (${baseUnit.shortLabel})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Motivo del ajuste") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val q = newQtyText.replace(",", ".").toDoubleOrNull()
                    if (q != null && q >= 0.0) onConfirm(q, noteText)
                },
                colors = ButtonDefaults.buttonColors(containerColor = DagusNavy)
            ) { Text("Aplicar Ajuste") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
