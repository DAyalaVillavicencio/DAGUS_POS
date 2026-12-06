package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.model.ExpiryStatus
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.data.model.ProductWithDetails
import com.example.dagus.data.model.StockStatus
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.model.formatQty
import com.example.dagus.ui.components.DagusGradientHeader
import com.example.dagus.ui.components.ProductThumbnail
import com.example.dagus.ui.components.StockStatusPill
import com.example.dagus.ui.viewmodel.AuthSessionState
import com.example.dagus.ui.viewmodel.DagusViewModel
import com.example.dagus.ui.viewmodel.PosCartUiState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DagusEmeraldGradient
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSky
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedCritical

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosScreen(
    snapshot: PosDashboardSnapshot,
    cartState: PosCartUiState,
    authState: AuthSessionState,
    onLogout: () -> Unit,
    viewModel: DagusViewModel,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }
    var selectedSubcategoryId by remember { mutableStateOf<Long?>(null) }
    var variantPickerProduct by remember { mutableStateOf<ProductWithDetails?>(null) }
    var showFreeSaleDialog by remember { mutableStateOf(false) }
    var showMobileCartSheet by remember { mutableStateOf(false) }

    val activeSubcategories = remember(snapshot.categories, selectedCategoryId) {
        snapshot.categories.firstOrNull { it.category.id == selectedCategoryId }?.subcategories.orEmpty()
    }

    val filteredProducts = remember(snapshot.products, searchQuery, selectedCategoryId, selectedSubcategoryId) {
        val q = searchQuery.trim().lowercase()
        snapshot.products.filter { item ->
            val matchCat = selectedCategoryId == null || item.product.categoryId == selectedCategoryId
            val matchSub = selectedSubcategoryId == null || item.product.subcategoryId == selectedSubcategoryId
            val matchQuery = q.isEmpty() ||
                item.product.name.lowercase().contains(q) ||
                (item.product.barcode?.lowercase()?.contains(q) == true) ||
                item.variants.any { v ->
                    v.name.lowercase().contains(q) || (v.barcode?.lowercase()?.contains(q) == true)
                }
            matchCat && matchSub && matchQuery
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DagusGradientHeader(
            title = "${snapshot.settings.tradeName} POS",
            subtitle = "RUC ${snapshot.settings.ruc} • ${snapshot.settings.address}",
            settings = snapshot.settings,
            currentUser = authState.currentUser,
            onLogout = onLogout,
            trailingContent = {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = EmeraldPrimary,
                    modifier = Modifier
                        .clickable { showFreeSaleDialog = true }
                        .testTag("free_sale_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AddCircle,
                            contentDescription = "Venta libre",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Venta Libre",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }
        )

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isWideLayout = maxWidth >= 720.dp

            Row(modifier = Modifier.fillMaxSize()) {
                // Catalog Pane
                Box(
                    modifier = Modifier
                        .weight(if (isWideLayout) 0.58f else 1f)
                        .fillMaxHeight()
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Search bar
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Buscar producto o código de barras...") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Buscar", tint = DagusNavy) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("pos_search_input")
                        )

                        // Category filter row
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = selectedCategoryId == null,
                                    onClick = {
                                        selectedCategoryId = null
                                        selectedSubcategoryId = null
                                    },
                                    label = { Text("Todos (${snapshot.products.size})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = DagusNavy,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                            items(snapshot.categories, key = { it.category.id }) { catWithSubs ->
                                FilterChip(
                                    selected = selectedCategoryId == catWithSubs.category.id,
                                    onClick = {
                                        selectedCategoryId = catWithSubs.category.id
                                        selectedSubcategoryId = null
                                    },
                                    label = { Text(catWithSubs.category.name) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = DagusNavy,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }

                        // Subcategory filter row
                        if (activeSubcategories.isNotEmpty()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item {
                                    FilterChip(
                                        selected = selectedSubcategoryId == null,
                                        onClick = { selectedSubcategoryId = null },
                                        label = { Text("Todas subcat.") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = DagusSky,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                                items(activeSubcategories, key = { it.id }) { sub ->
                                    FilterChip(
                                        selected = selectedSubcategoryId == sub.id,
                                        onClick = { selectedSubcategoryId = sub.id },
                                        label = { Text(sub.name) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = DagusSky,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }
                        }

                        // Product Grid
                        val columns = if (isWideLayout) 3 else 2
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = 8.dp,
                                bottom = if (!isWideLayout && cartState.items.isNotEmpty()) 96.dp else 18.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(filteredProducts, key = { it.product.id }) { product ->
                                PosProductCard(
                                    item = product,
                                    currency = snapshot.settings.currencySymbol,
                                    onClick = {
                                        if (product.variants.size > 1) {
                                            variantPickerProduct = product
                                        } else {
                                            product.variants.firstOrNull()?.let { v ->
                                                viewModel.addProductVariantToCart(product, v)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Mobile Floating Cart Bar
                    if (!isWideLayout) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            shadowElevation = 8.dp,
                            color = Color.Transparent,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .clickable { showMobileCartSheet = true }
                                .testTag("open_mobile_cart_bar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .background(
                                        if (cartState.items.isNotEmpty()) DagusEmeraldGradient
                                        else com.example.ui.theme.DagusHeaderGradient
                                    )
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.White.copy(alpha = 0.22f)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        ) {
                                            Icon(Icons.Rounded.ShoppingCart, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                "${cartState.itemCount}",
                                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                                color = Color.White
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = if (cartState.items.isEmpty()) "Ver Cesta" else "Cobrar / Ver Cesta",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White
                                    )
                                }
                                Text(
                                    text = "${snapshot.settings.currencySymbol} ${formatMoney(cartState.totalAmount)}",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // Tablet / Desktop Side-by-Side Cart Panel
                if (isWideLayout) {
                    Surface(
                        color = Color.White,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight()
                    ) {
                        PosCartPanel(
                            cartState = cartState,
                            settings = snapshot.settings,
                            onStepQty = viewModel::stepCartItemQuantity,
                            onSetQty = viewModel::updateCartItemQuantity,
                            onSetPrice = viewModel::updateCartItemUnitPrice,
                            onSwitchVariant = viewModel::switchCartItemVariant,
                            onRemoveItem = viewModel::removeCartItem,
                            onClearCart = viewModel::clearCart,
                            onDocTypeChange = viewModel::updateCustomerDocType,
                            onDocNumberChange = viewModel::updateCustomerDocNumber,
                            onLookupCustomer = { force -> viewModel.lookupCustomerApi(force) },
                            onCustomerNameChange = viewModel::updateCustomerName,
                            onCustomerAddressChange = viewModel::updateCustomerAddress,
                            onCustomerWhatsappChange = viewModel::updateCustomerWhatsapp,
                            onPaymentMethodChange = viewModel::updatePaymentMethod,
                            onAmountReceivedChange = viewModel::updateAmountReceived,
                            onConfirmSale = { viewModel.confirmSale() }
                        )
                    }
                }
            }
        }
    }

    // Mobile Cart ModalBottomSheet
    if (showMobileCartSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMobileCartSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background
        ) {
            PosCartPanel(
                cartState = cartState,
                settings = snapshot.settings,
                onStepQty = viewModel::stepCartItemQuantity,
                onSetQty = viewModel::updateCartItemQuantity,
                onSetPrice = viewModel::updateCartItemUnitPrice,
                onSwitchVariant = viewModel::switchCartItemVariant,
                onRemoveItem = viewModel::removeCartItem,
                onClearCart = viewModel::clearCart,
                onDocTypeChange = viewModel::updateCustomerDocType,
                onDocNumberChange = viewModel::updateCustomerDocNumber,
                onLookupCustomer = { force -> viewModel.lookupCustomerApi(force) },
                onCustomerNameChange = viewModel::updateCustomerName,
                onCustomerAddressChange = viewModel::updateCustomerAddress,
                onCustomerWhatsappChange = viewModel::updateCustomerWhatsapp,
                onPaymentMethodChange = viewModel::updatePaymentMethod,
                onAmountReceivedChange = viewModel::updateAmountReceived,
                onConfirmSale = {
                    viewModel.confirmSale { showMobileCartSheet = false }
                }
            )
        }
    }

    // Quick Variant / Presentation Selector ModalBottomSheet
    variantPickerProduct?.let { product ->
        ModalBottomSheet(
            onDismissRequest = { variantPickerProduct = null },
            containerColor = Color.White
        ) {
            VariantQuickPickerSheet(
                product = product,
                currency = snapshot.settings.currencySymbol,
                onSelectVariant = { variant ->
                    viewModel.addProductVariantToCart(product, variant)
                    variantPickerProduct = null
                },
                onDismiss = { variantPickerProduct = null }
            )
        }
    }

    // "+ Venta Libre" Dialog
    if (showFreeSaleDialog) {
        FreeSaleDialog(
            currency = snapshot.settings.currencySymbol,
            onAdd = { desc, unitCode, qty, price ->
                viewModel.addFreeSaleToCart(desc, unitCode, qty, price)
                showFreeSaleDialog = false
            },
            onDismiss = { showFreeSaleDialog = false }
        )
    }
}

@Composable
private fun PosProductCard(
    item: ProductWithDetails,
    currency: String,
    onClick: () -> Unit
) {
    val baseUnitShort = SunatUnits.byCode(item.product.baseUnitCode).shortLabel
    val stockLabel = when (item.stockStatus) {
        StockStatus.OUT_OF_STOCK -> "Agotado"
        else -> "${formatQty(item.totalBaseStock)} $baseUnitShort"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        border = BorderStroke(
            width = 1.dp,
            color = when (item.stockStatus) {
                StockStatus.OUT_OF_STOCK -> RedCritical.copy(alpha = 0.35f)
                StockStatus.LOW -> AmberWarning.copy(alpha = 0.45f)
                StockStatus.OPTIMAL -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("pos_product_card_${item.product.id}")
    ) {
        Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
            ) {
                ProductThumbnail(
                    imageUri = item.product.imageUri,
                    drawableKey = item.product.drawableKey,
                    productName = item.product.name,
                    modifier = Modifier.fillMaxSize()
                )
                StockStatusPill(
                    status = item.stockStatus,
                    label = stockLabel,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
                if (item.expiryStatus == ExpiryStatus.EXPIRED || item.expiryStatus == ExpiryStatus.EXPIRING_SOON) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (item.expiryStatus == ExpiryStatus.EXPIRED) RedCritical else AmberWarning,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = Color.White, modifier = Modifier.size(11.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = if (item.expiryStatus == ExpiryStatus.EXPIRED) "Vencido" else "Por vencer",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            Text(
                text = item.product.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.priceRangeLabel(currency),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        ),
                        color = DagusNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (item.variants.size > 1) "${item.variants.size} presentaciones" else baseUnitShort,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.variants.size > 1) DagusSky else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DagusSkySoft,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "Agregar",
                            tint = DagusNavy,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VariantQuickPickerSheet(
    product: ProductWithDetails,
    currency: String,
    onSelectVariant: (ProductVariantEntity) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProductThumbnail(
                imageUri = product.product.imageUri,
                drawableKey = product.product.drawableKey,
                productName = product.product.name,
                modifier = Modifier.size(56.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(product.product.name, style = MaterialTheme.typography.titleMedium, color = DagusNavy)
                Text(
                    "Selecciona presentación o variante para agregar",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        product.variants.forEach { variant ->
            val avail = product.availableStockForVariant(variant)
            val unitObj = SunatUnits.byCode(variant.unitCode)
            val status = when {
                avail <= 0.0001 -> StockStatus.OUT_OF_STOCK
                avail <= 5.0 -> StockStatus.LOW
                else -> StockStatus.OPTIMAL
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DagusSkySoft,
                border = BorderStroke(1.5.dp, DagusSky.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectVariant(variant) }
                    .testTag("variant_option_${variant.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = variant.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = DagusNavy
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${unitObj.name} (${unitObj.code})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            StockStatusPill(
                                status = status,
                                label = "Disp: ${formatQty(avail)} ${unitObj.shortLabel}"
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldPrimary
                    ) {
                        Text(
                            text = "$currency ${formatMoney(variant.salePrice)}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Cancelar")
        }
    }
}

@Composable
private fun FreeSaleDialog(
    currency: String,
    onAdd: (String, String, Double, Double) -> Unit,
    onDismiss: () -> Unit
) {
    var description by remember { mutableStateOf("") }
    var unitCode by remember { mutableStateOf("NIU") }
    var quantityText by remember { mutableStateOf("1") }
    var priceText by remember { mutableStateOf("") }
    var unitMenuExpanded by remember { mutableStateOf(false) }

    val selectedUnit = SunatUnits.byCode(unitCode)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("+ Venta Libre", color = DagusNavy, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Agrega un producto o servicio no registrado en el catálogo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descripción del producto / servicio") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("free_sale_desc_input")
                )
                Box {
                    OutlinedButton(
                        onClick = { unitMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Unidad: ${selectedUnit.name} (${selectedUnit.code})")
                    }
                    DropdownMenu(
                        expanded = unitMenuExpanded,
                        onDismissRequest = { unitMenuExpanded = false }
                    ) {
                        SunatUnits.all.forEach { u ->
                            DropdownMenuItem(
                                text = { Text("${u.name} (${u.code})") },
                                onClick = {
                                    unitCode = u.code
                                    unitMenuExpanded = false
                                }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text("Cantidad") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Precio ($currency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val q = quantityText.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val p = priceText.replace(",", ".").toDoubleOrNull() ?: -1.0
                    if (description.isNotBlank() && q > 0.0 && p >= 0.0) {
                        onAdd(description, unitCode, q, p)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                modifier = Modifier.testTag("confirm_free_sale_button")
            ) {
                Text("Agregar a Cesta")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
