package com.example.dagus.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.dagus.data.local.ProductEntity
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.model.CategoryWithSubs
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.data.model.ProductWithDetails
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.model.formatQty
import com.example.dagus.data.model.parseDateToEpochDay
import com.example.dagus.ui.components.DagusGradientHeader
import com.example.dagus.ui.components.ProductThumbnail
import com.example.dagus.ui.components.StockStatusPill
import com.example.dagus.ui.viewmodel.AuthSessionState
import com.example.dagus.ui.viewmodel.DagusViewModel
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSky
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedCritical
import kotlinx.coroutines.launch

@Composable
fun CatalogScreen(
    snapshot: PosDashboardSnapshot,
    authState: AuthSessionState,
    onLogout: () -> Unit,
    viewModel: DagusViewModel,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }
    var editingProduct by remember { mutableStateOf<ProductWithDetails?>(null) }
    var showCreateProduct by remember { mutableStateOf(false) }
    var showCategoryManager by remember { mutableStateOf(false) }

    val filtered = remember(snapshot.products, search) {
        val q = search.trim().lowercase()
        snapshot.products.filter {
            q.isEmpty() ||
                it.product.name.lowercase().contains(q) ||
                it.categoryName.lowercase().contains(q) ||
                (it.product.barcode?.lowercase()?.contains(q) == true)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DagusGradientHeader(
            title = "Catálogo",
            subtitle = "${snapshot.products.size} productos • ${snapshot.categories.size} categorías",
            settings = snapshot.settings,
            currentUser = authState.currentUser,
            onLogout = onLogout,
            trailingContent = if (authState.isAdmin) {
                {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White.copy(alpha = 0.2f),
                            modifier = Modifier
                                .clickable { showCategoryManager = true }
                                .testTag("manage_categories_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Category, "Categorías", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldPrimary,
                            modifier = Modifier
                                .clickable { showCreateProduct = true }
                                .testTag("add_product_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Nuevo", style = MaterialTheme.typography.labelLarge, color = Color.White)
                            }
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
                    text = "Modo consulta (Rol Cajero): puedes revisar precios y presentaciones. La creación, edición y eliminación requieren rol Administrador.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberOnContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Buscar por nombre, categoría o código...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = DagusNavy) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(filtered, key = { it.product.id }) { item ->
                CatalogProductRow(
                    item = item,
                    currency = snapshot.settings.currencySymbol,
                    canManage = authState.isAdmin,
                    onEdit = { editingProduct = item },
                    onDelete = { viewModel.deleteProduct(item.product.id) }
                )
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    if (showCreateProduct || editingProduct != null) {
        ProductEditorDialog(
            existing = editingProduct,
            categories = snapshot.categories,
            currency = snapshot.settings.currencySymbol,
            viewModel = viewModel,
            onDismiss = {
                showCreateProduct = false
                editingProduct = null
            }
        )
    }

    if (showCategoryManager) {
        CategoryManagerDialog(
            categories = snapshot.categories,
            onAddCategory = { viewModel.saveCategory(it) },
            onDeleteCategory = { viewModel.deleteCategory(it) },
            onAddSubcategory = { catId, name -> viewModel.saveSubcategory(catId, name) },
            onDeleteSubcategory = { viewModel.deleteSubcategory(it) },
            onDismiss = { showCategoryManager = false }
        )
    }
}

@Composable
private fun CatalogProductRow(
    item: ProductWithDetails,
    currency: String,
    canManage: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val baseUnit = SunatUnits.byCode(item.product.baseUnitCode)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProductThumbnail(
                    imageUri = item.product.imageUri,
                    drawableKey = item.product.drawableKey,
                    productName = item.product.name,
                    modifier = Modifier.size(64.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.product.name, style = MaterialTheme.typography.titleMedium, color = DagusNavy)
                    Text(
                        text = buildString {
                            append(item.categoryName)
                            if (!item.subcategoryName.isNullOrBlank()) append(" • ${item.subcategoryName}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        StockStatusPill(
                            status = item.stockStatus,
                            label = "Stock: ${formatQty(item.totalBaseStock)} ${baseUnit.shortLabel}"
                        )
                        Text(
                            text = "Base: ${baseUnit.code}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = DagusSky
                        )
                    }
                }
                if (canManage) {
                    Row {
                        IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_product_${item.product.id}")) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Editar producto", tint = DagusNavy)
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar producto", tint = RedCritical)
                        }
                    }
                }
            }

            // Presentations / Variants table preview
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = DagusSkySoft,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Presentaciones / Variantes (${item.variants.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = DagusNavy,
                        fontWeight = FontWeight.Bold
                    )
                    item.variants.forEach { v ->
                        val u = SunatUnits.byCode(v.unitCode)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "• ${v.name} (${u.code}, eq. ${formatQty(v.conversionFactor)})",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "$currency ${formatMoney(v.salePrice)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                color = EmeraldPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class VariantDraft(
    val id: Long = 0,
    val name: String = "Unidad",
    val unitCode: String = "NIU",
    val conversionFactor: String = "1",
    val salePrice: String = "",
    val barcode: String = ""
)

@Composable
private fun ProductEditorDialog(
    existing: ProductWithDetails?,
    categories: List<CategoryWithSubs>,
    currency: String,
    viewModel: DagusViewModel,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(existing?.product?.name.orEmpty()) }
    var barcode by remember { mutableStateOf(existing?.product?.barcode.orEmpty()) }
    var selectedCategoryId by remember {
        mutableStateOf(existing?.product?.categoryId ?: categories.firstOrNull()?.category?.id ?: 0L)
    }
    var selectedSubcategoryId by remember { mutableStateOf(existing?.product?.subcategoryId) }
    var baseUnitCode by remember { mutableStateOf(existing?.product?.baseUnitCode ?: "NIU") }
    var costPriceText by remember { mutableStateOf(existing?.product?.costPrice?.let { formatMoney(it) } ?: "0.00") }
    var minStockText by remember { mutableStateOf(existing?.product?.minStockAlert?.let { formatQty(it) } ?: "10") }
    var tracksExpiry by remember { mutableStateOf(existing?.product?.tracksExpiry ?: false) }
    var independentVariantStock by remember { mutableStateOf(existing?.product?.hasIndependentVariantStock ?: false) }
    var imageUri by remember { mutableStateOf(existing?.product?.imageUri) }
    val drawableKey = existing?.product?.drawableKey

    var initialStockText by remember { mutableStateOf("") }
    var initialBatchText by remember { mutableStateOf("") }
    var initialExpiryText by remember { mutableStateOf("") }

    val variantDrafts = remember {
        mutableStateListOf<VariantDraft>().apply {
            if (existing != null && existing.variants.isNotEmpty()) {
                existing.variants.forEach { v ->
                    add(
                        VariantDraft(
                            id = v.id,
                            name = v.name,
                            unitCode = v.unitCode,
                            conversionFactor = formatQty(v.conversionFactor),
                            salePrice = formatMoney(v.salePrice),
                            barcode = v.barcode.orEmpty()
                        )
                    )
                }
            } else {
                add(VariantDraft(name = "Estándar", unitCode = "NIU", conversionFactor = "1", salePrice = "0.00"))
            }
        }
    }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val savedPath = viewModel.copyImageUriToInternalStorage(uri)
                if (savedPath != null) imageUri = savedPath
            }
        }
    }

    // Zero-storage-permission Camera Preview Intent
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            scope.launch {
                val savedPath = viewModel.saveBitmapToInternalStorage(bitmap)
                if (savedPath != null) imageUri = savedPath
            }
        }
    }

    var catMenuExpanded by remember { mutableStateOf(false) }
    var subMenuExpanded by remember { mutableStateOf(false) }
    var baseUnitMenuExpanded by remember { mutableStateOf(false) }

    val selectedCatObj = categories.firstOrNull { it.category.id == selectedCategoryId }
    val availableSubs = selectedCatObj?.subcategories.orEmpty()
    val selectedSubObj = availableSubs.firstOrNull { it.id == selectedSubcategoryId }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 14.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (existing == null) "Nuevo Producto" else "Editar Producto",
                        style = MaterialTheme.typography.titleLarge,
                        color = DagusNavy
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Product Image Uploader (Gallery + Camera)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProductThumbnail(
                            imageUri = imageUri,
                            drawableKey = drawableKey,
                            productName = name.ifBlank { "Producto" },
                            modifier = Modifier.size(76.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            Text("Imagen del Producto", style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Galería", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { cameraLauncher.launch(null) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.PhotoCamera, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cámara", maxLines = 1)
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nombre del producto *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("product_name_input")
                    )

                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it },
                        label = { Text("Código de barras principal (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Category & Subcategory dropdowns
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { catMenuExpanded = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(selectedCatObj?.category?.name ?: "Categoría", maxLines = 1)
                            }
                            DropdownMenu(expanded = catMenuExpanded, onDismissRequest = { catMenuExpanded = false }) {
                                categories.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text(c.category.name) },
                                        onClick = {
                                            selectedCategoryId = c.category.id
                                            selectedSubcategoryId = null
                                            catMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { subMenuExpanded = true },
                                enabled = availableSubs.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(selectedSubObj?.name ?: "Subcategoría", maxLines = 1)
                            }
                            DropdownMenu(expanded = subMenuExpanded, onDismissRequest = { subMenuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("Sin subcategoría") },
                                    onClick = {
                                        selectedSubcategoryId = null
                                        subMenuExpanded = false
                                    }
                                )
                                availableSubs.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text(s.name) },
                                        onClick = {
                                            selectedSubcategoryId = s.id
                                            subMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Base Unit SUNAT + Cost + Min Alert
                    Box {
                        val u = SunatUnits.byCode(baseUnitCode)
                        OutlinedButton(
                            onClick = { baseUnitMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Unidad Base Inventario: ${u.name} (${u.code})")
                        }
                        DropdownMenu(expanded = baseUnitMenuExpanded, onDismissRequest = { baseUnitMenuExpanded = false }) {
                            SunatUnits.all.forEach { unit ->
                                DropdownMenuItem(
                                    text = { Text("${unit.name} (${unit.code})") },
                                    onClick = {
                                        baseUnitCode = unit.code
                                        baseUnitMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = costPriceText,
                            onValueChange = { costPriceText = it },
                            label = { Text("Costo compra ($currency)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = minStockText,
                            onValueChange = { minStockText = it },
                            label = { Text("Stock mín. alerta") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Controla fecha de vencimiento", style = MaterialTheme.typography.titleSmall)
                            Text("Para productos perecibles (abarrotes, lácteos)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = tracksExpiry, onCheckedChange = { tracksExpiry = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Stock independiente por variante", style = MaterialTheme.typography.titleSmall)
                            Text("Ej. Codo Simple vs Con Rosca vs Mixto", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = independentVariantStock, onCheckedChange = { independentVariantStock = it })
                    }

                    HorizontalDivider()

                    // Dynamic Variants / Presentations Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Presentaciones / Variantes de Venta",
                            style = MaterialTheme.typography.titleSmall,
                            color = DagusNavy
                        )
                        TextButton(
                            onClick = {
                                variantDrafts.add(
                                    VariantDraft(name = "", unitCode = baseUnitCode, conversionFactor = "1", salePrice = "")
                                )
                            }
                        ) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                            Text("Agregar")
                        }
                    }

                    variantDrafts.forEachIndexed { idx, draft ->
                        var unitDrop by remember(idx) { mutableStateOf(false) }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DagusSkySoft,
                            border = BorderStroke(1.dp, DagusSky.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Opción #${idx + 1}", style = MaterialTheme.typography.labelMedium, color = DagusNavy, fontWeight = FontWeight.Bold)
                                    if (variantDrafts.size > 1) {
                                        IconButton(
                                            onClick = { variantDrafts.removeAt(idx) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, "Quitar variante", tint = RedCritical, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = draft.name,
                                    onValueChange = { variantDrafts[idx] = draft.copy(name = it) },
                                    label = { Text("Nombre (ej. Saco 50 kg, Simple, Con Rosca)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        OutlinedButton(
                                            onClick = { unitDrop = true },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(draft.unitCode, maxLines = 1)
                                        }
                                        DropdownMenu(expanded = unitDrop, onDismissRequest = { unitDrop = false }) {
                                            SunatUnits.all.forEach { u ->
                                                DropdownMenuItem(
                                                    text = { Text("${u.name} (${u.code})") },
                                                    onClick = {
                                                        variantDrafts[idx] = draft.copy(unitCode = u.code)
                                                        unitDrop = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = draft.conversionFactor,
                                        onValueChange = { variantDrafts[idx] = draft.copy(conversionFactor = it) },
                                        label = { Text("Factor eq.") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = draft.salePrice,
                                        onValueChange = { variantDrafts[idx] = draft.copy(salePrice = it) },
                                        label = { Text("Precio $currency") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1.1f)
                                    )
                                }
                                OutlinedTextField(
                                    value = draft.barcode,
                                    onValueChange = { variantDrafts[idx] = draft.copy(barcode = it) },
                                    label = { Text("Código barras variante (opcional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    // Optional initial stock for new products
                    if (existing == null) {
                        HorizontalDivider()
                        Text("Stock Inicial (Opcional)", style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = initialStockText,
                                onValueChange = { initialStockText = it },
                                label = { Text("Cant. base") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = initialBatchText,
                                onValueChange = { initialBatchText = it },
                                label = { Text("N° Lote") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (tracksExpiry) {
                            OutlinedTextField(
                                value = initialExpiryText,
                                onValueChange = { initialExpiryText = it },
                                label = { Text("Fecha vencimiento (DD/MM/AAAA)") },
                                placeholder = { Text("ej. 30/06/2027") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val cleanName = name.trim()
                            val validVariants = variantDrafts.mapNotNull { d ->
                                val price = d.salePrice.replace(",", ".").toDoubleOrNull() ?: return@mapNotNull null
                                val factor = d.conversionFactor.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.001) ?: 1.0
                                ProductVariantEntity(
                                    id = d.id,
                                    productId = existing?.product?.id ?: 0L,
                                    name = d.name.trim().ifEmpty { SunatUnits.byCode(d.unitCode).name },
                                    unitCode = d.unitCode,
                                    conversionFactor = factor,
                                    salePrice = price,
                                    barcode = d.barcode.trim().ifEmpty { null }
                                )
                            }
                            if (cleanName.isNotEmpty() && validVariants.isNotEmpty() && selectedCategoryId > 0L) {
                                val entity = ProductEntity(
                                    id = existing?.product?.id ?: 0L,
                                    name = cleanName,
                                    barcode = barcode.trim().ifEmpty { null },
                                    categoryId = selectedCategoryId,
                                    subcategoryId = selectedSubcategoryId,
                                    baseUnitCode = baseUnitCode,
                                    costPrice = costPriceText.replace(",", ".").toDoubleOrNull() ?: 0.0,
                                    minStockAlert = minStockText.replace(",", ".").toDoubleOrNull() ?: 10.0,
                                    imageUri = imageUri,
                                    drawableKey = drawableKey,
                                    tracksExpiry = tracksExpiry,
                                    hasIndependentVariantStock = independentVariantStock
                                )
                                viewModel.saveProduct(
                                    product = entity,
                                    variants = validVariants,
                                    initialStockQty = initialStockText.replace(",", ".").toDoubleOrNull(),
                                    initialBatchNumber = initialBatchText,
                                    initialExpiryEpochDay = parseDateToEpochDay(initialExpiryText)
                                )
                                onDismiss()
                            } else {
                                viewModel.showToast("Completa el nombre y al menos una presentación con precio válido")
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        modifier = Modifier.testTag("save_product_button")
                    ) {
                        Text("Guardar Producto")
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryManagerDialog(
    categories: List<CategoryWithSubs>,
    onAddCategory: (String) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onAddSubcategory: (Long, String) -> Unit,
    onDeleteSubcategory: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var newCategoryName by remember { mutableStateOf("") }
    var subDrafts by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Categorías y Subcategorías", color = DagusNavy, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it },
                        label = { Text("Nueva categoría") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newCategoryName.isNotBlank()) {
                                onAddCategory(newCategoryName)
                                newCategoryName = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DagusNavy)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Agregar categoría")
                    }
                }

                categories.forEach { catWithSubs ->
                    val cat = catWithSubs.category
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DagusSkySoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(cat.name, style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                                IconButton(onClick = { onDeleteCategory(cat.id) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, "Eliminar categoría", tint = RedCritical, modifier = Modifier.size(18.dp))
                                }
                            }
                            catWithSubs.subcategories.forEach { sub ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("↳ ${sub.name}", style = MaterialTheme.typography.bodySmall)
                                    IconButton(onClick = { onDeleteSubcategory(sub.id) }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Rounded.Close, "Eliminar subcategoría", tint = RedCritical, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = subDrafts[cat.id].orEmpty(),
                                    onValueChange = { subDrafts = subDrafts + (cat.id to it) },
                                    placeholder = { Text("Agregar subcategoría...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        val s = subDrafts[cat.id].orEmpty().trim()
                                        if (s.isNotEmpty()) {
                                            onAddSubcategory(cat.id, s)
                                            subDrafts = subDrafts + (cat.id to "")
                                        }
                                    }
                                ) { Text("Añadir") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Listo") }
        }
    )
}
