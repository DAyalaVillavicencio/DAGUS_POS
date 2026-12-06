package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.ShoppingCartCheckout
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.CartItem
import com.example.dagus.data.model.CustomerDocType
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.model.formatQty
import com.example.dagus.ui.viewmodel.PosCartUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSky
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PosCartPanel(
    cartState: PosCartUiState,
    settings: StoreSettingsEntity,
    onStepQty: (String, Double) -> Unit,
    onSetQty: (String, Double) -> Unit,
    onSetPrice: (String, Double) -> Unit,
    onSwitchVariant: (String, ProductVariantEntity) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearCart: () -> Unit,
    onDocTypeChange: (CustomerDocType) -> Unit,
    onDocNumberChange: (String) -> Unit,
    onLookupCustomer: (Boolean) -> Unit,
    onCustomerNameChange: (String) -> Unit,
    onCustomerAddressChange: (String) -> Unit,
    onCustomerWhatsappChange: (String) -> Unit,
    onPaymentMethodChange: (PaymentMethod) -> Unit,
    onAmountReceivedChange: (String) -> Unit,
    onConfirmSale: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingPriceItem by remember { mutableStateOf<CartItem?>(null) }
    var editingQtyItem by remember { mutableStateOf<CartItem?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Cart header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Cesta de Venta (${cartState.itemCount})",
                style = MaterialTheme.typography.titleMedium,
                color = DagusNavy
            )
            if (cartState.items.isNotEmpty()) {
                TextButton(
                    onClick = onClearCart,
                    modifier = Modifier.testTag("clear_cart_button")
                ) {
                    Text("Vaciar", color = RedCritical)
                }
            }
        }

        if (cartState.items.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DagusSkySoft,
                border = BorderStroke(1.dp, DagusSky.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ShoppingCartCheckout,
                        contentDescription = null,
                        tint = DagusSky,
                        modifier = Modifier.size(38.dp)
                    )
                    Text("Tu cesta está vacía", style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                    Text(
                        "Toca un producto del catálogo o usa \"+ Venta Libre\" para comenzar a cobrar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Cart items
            cartState.items.forEach { item ->
                CartItemCard(
                    item = item,
                    currency = settings.currencySymbol,
                    onStepQty = { delta -> onStepQty(item.cartKey, delta) },
                    onOpenQtyEditor = { editingQtyItem = item },
                    onOpenPriceEditor = { editingPriceItem = item },
                    onSwitchVariant = { newVar -> onSwitchVariant(item.cartKey, newVar) },
                    onRemove = { onRemoveItem(item.cartKey) }
                )
            }

            HorizontalDivider()

            // Customer Identification Card (APIsPeru DNI/RUC + Smart Cache)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Identificación del Cliente", style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                        Text(
                            text = "Auto DNI (8) / RUC (11)",
                            style = MaterialTheme.typography.labelSmall,
                            color = DagusSky
                        )
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        CustomerDocType.entries.forEachIndexed { idx, type ->
                            SegmentedButton(
                                selected = cartState.docType == type,
                                onClick = { onDocTypeChange(type) },
                                shape = SegmentedButtonDefaults.itemShape(idx, CustomerDocType.entries.size),
                                modifier = Modifier.testTag("doc_type_${type.name}")
                            ) {
                                Text(type.label, maxLines = 1)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = cartState.docNumber,
                            onValueChange = onDocNumberChange,
                            label = {
                                Text(
                                    when (cartState.docType) {
                                        CustomerDocType.DNI -> "N° DNI (8 dígitos)"
                                        CustomerDocType.RUC -> "N° RUC (11 dígitos)"
                                        CustomerDocType.SIN_DOCUMENTO -> "DNI (8) o RUC (11)"
                                    }
                                )
                            },
                            placeholder = { Text("Ej. 45891234 o 20601234567") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(
                                onSearch = { onLookupCustomer(false) }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("customer_doc_input")
                        )
                        Button(
                            onClick = { onLookupCustomer(false) },
                            enabled = !cartState.isLookingUpCustomer && cartState.docNumber.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = DagusNavy),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("lookup_customer_api_button")
                        ) {
                            if (cartState.isLookingUpCustomer) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Consultando...", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            } else {
                                Icon(Icons.Rounded.PersonSearch, contentDescription = "Consultar DNI o RUC", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Consultar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }

                    // SUNAT Status Badge (ACTIVO / HABIDO in emerald, BAJA / NO HABIDO in red/amber)
                    if (cartState.sunatEstado.isNotBlank() || cartState.sunatCondicion.isNotBlank()) {
                        val estado = cartState.sunatEstado.uppercase()
                        val condicion = cartState.sunatCondicion.uppercase()
                        val isHealthy = (estado.isBlank() || estado == "ACTIVO") &&
                            (condicion.isBlank() || condicion == "HABIDO")
                        val isCritical = estado.contains("BAJA") ||
                            estado.contains("SUSPENSION") ||
                            condicion.contains("NO HABIDO") ||
                            condicion.contains("NO HALLADO")

                        val badgeBg = when {
                            isHealthy -> EmeraldContainer
                            isCritical -> RedContainer
                            else -> AmberContainer
                        }
                        val badgeFg = when {
                            isHealthy -> EmeraldOnContainer
                            isCritical -> RedCritical
                            else -> AmberOnContainer
                        }
                        val badgeLabel = listOf(cartState.sunatEstado, cartState.sunatCondicion)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = badgeBg,
                            border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sunat_status_badge")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isHealthy) Icons.Rounded.VerifiedUser else Icons.Rounded.WarningAmber,
                                    contentDescription = "Estado SUNAT",
                                    tint = badgeFg,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "SUNAT: $badgeLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeFg
                                )
                            }
                        }
                    }

                    // Cache / Live Lookup Feedback + "Actualizar datos" button when served from cache
                    cartState.lookupFeedback?.let { feedback ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = feedback,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (cartState.customerFromCache) DagusNavy else EmeraldPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (cartState.customerFromCache) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = DagusSkySoft,
                                    border = BorderStroke(1.dp, DagusSky.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .clickable(enabled = !cartState.isLookingUpCustomer) {
                                            onLookupCustomer(true)
                                        }
                                        .testTag("refresh_customer_api_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Refresh,
                                            contentDescription = "Actualizar datos desde SUNAT",
                                            tint = DagusNavy,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Actualizar datos",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = DagusNavy
                                        )
                                    }
                                }
                            }
                        }
                    }

                    cartState.lookupError?.let { errorMsg ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = RedContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("customer_lookup_error")
                        ) {
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.labelSmall,
                                color = RedCritical,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = cartState.customerName,
                        onValueChange = onCustomerNameChange,
                        label = { Text("Nombre o Razón Social") },
                        placeholder = { Text("CLIENTE VARIOS") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_name_input")
                    )

                    if (cartState.docType != CustomerDocType.SIN_DOCUMENTO || cartState.customerAddress.isNotBlank()) {
                        OutlinedTextField(
                            value = cartState.customerAddress,
                            onValueChange = onCustomerAddressChange,
                            label = { Text("Dirección (opcional)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("customer_address_input")
                        )
                    }

                    OutlinedTextField(
                        value = cartState.customerWhatsapp,
                        onValueChange = onCustomerWhatsappChange,
                        label = { Text("WhatsApp cliente (opcional, ej. 948123456)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_whatsapp_input")
                    )
                }
            }

            // Payment Method & Cash Change
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Método de Pago", style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PaymentMethod.entries.forEach { method ->
                            FilterChip(
                                selected = cartState.paymentMethod == method,
                                onClick = { onPaymentMethodChange(method) },
                                label = { Text(method.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DagusNavy,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.testTag("pay_method_${method.name}")
                            )
                        }
                    }

                    if (cartState.paymentMethod == PaymentMethod.EFECTIVO) {
                        OutlinedTextField(
                            value = cartState.amountReceivedInput,
                            onValueChange = onAmountReceivedChange,
                            label = { Text("Monto recibido (${settings.currencySymbol})") },
                            placeholder = { Text(formatMoney(cartState.totalAmount)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cash_received_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "Exacto" to cartState.totalAmount,
                                "S/ 20" to 20.0,
                                "S/ 50" to 50.0,
                                "S/ 100" to 100.0
                            ).forEach { (label, amount) ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = DagusSkySoft,
                                    border = BorderStroke(1.dp, DagusSky.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onAmountReceivedChange(formatMoney(amount)) }
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = DagusNavy,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Vuelto a entregar:", style = MaterialTheme.typography.labelLarge, color = EmeraldOnContainer)
                                Text(
                                    text = "${settings.currencySymbol} ${formatMoney(cartState.changeDue)}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                    color = EmeraldOnContainer
                                )
                            }
                        }
                    }
                }
            }

            // Total & Confirm Sale CTA
            Button(
                onClick = onConfirmSale,
                enabled = !cartState.isProcessingSale,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("confirm_sale_button")
            ) {
                Icon(Icons.Rounded.Payments, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "COBRAR ${settings.currencySymbol} ${formatMoney(cartState.totalAmount)}",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                )
            }
        }
    }

    // Inline Price Edit Dialog (modifies cart price only, preserves catalog price)
    editingPriceItem?.let { item ->
        var priceText by remember(item.cartKey) { mutableStateOf(formatMoney(item.appliedUnitPrice)) }
        AlertDialog(
            onDismissRequest = { editingPriceItem = null },
            title = { Text("Editar Precio en Cesta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${item.description}${item.variantName?.let { " ($it)" } ?: ""}",
                        style = MaterialTheme.typography.titleSmall,
                        color = DagusNavy
                    )
                    Text(
                        text = "Precio de catálogo: ${settings.currencySymbol} ${formatMoney(item.catalogUnitPrice)} (no se modificará el catálogo)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Nuevo precio unitario (${settings.currencySymbol})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (item.isPriceEdited) {
                        TextButton(
                            onClick = {
                                onSetPrice(item.cartKey, item.catalogUnitPrice)
                                editingPriceItem = null
                            }
                        ) {
                            Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restaurar precio catálogo")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    priceText.replace(",", ".").toDoubleOrNull()?.let { newP ->
                        if (newP >= 0.0) onSetPrice(item.cartKey, newP)
                    }
                    editingPriceItem = null
                }) {
                    Text("Aplicar")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingPriceItem = null }) { Text("Cancelar") }
            }
        )
    }

    // Decimal Quantity Editor Dialog
    editingQtyItem?.let { item ->
        var qtyText by remember(item.cartKey) { mutableStateOf(formatQty(item.quantity)) }
        val unitLabel = SunatUnits.byCode(item.unitCode).name
        AlertDialog(
            onDismissRequest = { editingQtyItem = null },
            title = { Text("Cantidad ($unitLabel)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.description, style = MaterialTheme.typography.titleSmall, color = DagusNavy)
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Cantidad (admite decimales ej. 0.500)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("0.25", "0.5", "1.5", "2.5").forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = { qtyText = preset },
                                label = { Text(preset) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    qtyText.replace(",", ".").toDoubleOrNull()?.let { q ->
                        onSetQty(item.cartKey, q)
                    }
                    editingQtyItem = null
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { editingQtyItem = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun CartItemCard(
    item: CartItem,
    currency: String,
    onStepQty: (Double) -> Unit,
    onOpenQtyEditor: () -> Unit,
    onOpenPriceEditor: () -> Unit,
    onSwitchVariant: (ProductVariantEntity) -> Unit,
    onRemove: () -> Unit
) {
    var showVariantDropdown by remember { mutableStateOf(false) }
    val unitShort = SunatUnits.byCode(item.unitCode).shortLabel

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isPriceEdited) AmberWarning.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 3.dp)
                    ) {
                        // Variant badge (interactive dropdown if product has >1 variants)
                        Box {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (item.isFreeSale) Color(0xFFEDE9FE) else DagusSkySoft,
                                modifier = Modifier.clickable(enabled = item.availableVariants.size > 1) {
                                    showVariantDropdown = true
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = item.variantName ?: unitShort,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DagusNavy,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (item.availableVariants.size > 1) {
                                        Spacer(Modifier.width(3.dp))
                                        Icon(
                                            Icons.Rounded.SwapHoriz,
                                            contentDescription = "Cambiar presentación",
                                            tint = DagusSky,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = showVariantDropdown,
                                onDismissRequest = { showVariantDropdown = false }
                            ) {
                                item.availableVariants.forEach { variant ->
                                    DropdownMenuItem(
                                        text = {
                                            Text("${variant.name} • $currency ${formatMoney(variant.salePrice)}")
                                        },
                                        onClick = {
                                            showVariantDropdown = false
                                            onSwitchVariant(variant)
                                        }
                                    )
                                }
                            }
                        }

                        if (item.isPriceEdited) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = AmberContainer
                            ) {
                                Text(
                                    text = "Precio editado",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberOnContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Quitar ítem", tint = RedCritical, modifier = Modifier.size(20.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Quantity stepper + decimal tap editor
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                ) {
                    IconButton(
                        onClick = { onStepQty(if (item.quantity > 1.0) -1.0 else -0.5) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Disminuir cantidad", modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = "${formatQty(item.quantity)} $unitShort",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                        modifier = Modifier
                            .clickable { onOpenQtyEditor() }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                    IconButton(
                        onClick = { onStepQty(1.0) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Aumentar cantidad", modifier = Modifier.size(16.dp))
                    }
                }

                // Tappable Unit Price editor
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (item.isPriceEdited) AmberContainer.copy(alpha = 0.7f) else DagusSkySoft,
                    modifier = Modifier
                        .clickable { onOpenPriceEditor() }
                        .testTag("edit_price_${item.cartKey}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "$currency ${formatMoney(item.appliedUnitPrice)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = if (item.isPriceEdited) AmberOnContainer else DagusNavy
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Editar precio",
                            tint = if (item.isPriceEdited) AmberOnContainer else DagusSky,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                // Subtotal
                Text(
                    text = "$currency ${formatMoney(item.subtotal)}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                    color = EmeraldPrimary
                )
            }
        }
    }
}
