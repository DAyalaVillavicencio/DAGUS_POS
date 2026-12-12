package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.dagus.data.local.CustomerCacheEntity
import com.example.dagus.data.model.CustomerLookupResult
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.ui.components.DagusGradientHeader
import com.example.dagus.ui.viewmodel.AuthSessionState
import com.example.dagus.ui.viewmodel.DagusViewModel
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSky
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical
import kotlinx.coroutines.delay

private enum class CustomerTypeFilter(val label: String) {
    ALL("Todos"),
    DNI("DNI"),
    RUC("RUC")
}

@Composable
fun CustomersScreen(
    snapshot: PosDashboardSnapshot,
    authState: AuthSessionState,
    onLogout: () -> Unit,
    onUseCustomerInPos: (CustomerCacheEntity) -> Unit,
    viewModel: DagusViewModel,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf(CustomerTypeFilter.ALL) }
    var editingCustomer by remember { mutableStateOf<CustomerCacheEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var prefillDocForCreate by remember { mutableStateOf("") }
    var deletingCustomer by remember { mutableStateOf<CustomerCacheEntity?>(null) }

    val filteredCustomers = remember(snapshot.customers, search, typeFilter) {
        val q = search.trim().lowercase()
        snapshot.customers.filter { c ->
            val digits = c.docNumber.filter { it.isDigit() }
            val matchesType = when (typeFilter) {
                CustomerTypeFilter.ALL -> true
                CustomerTypeFilter.DNI -> digits.length == 8 || c.docType.equals("DNI", ignoreCase = true)
                CustomerTypeFilter.RUC -> digits.length == 11 || c.docType.equals("RUC", ignoreCase = true)
            }
            val matchesSearch = q.isEmpty() ||
                c.docNumber.contains(q) ||
                c.fullName.lowercase().contains(q) ||
                c.address.lowercase().contains(q) ||
                c.whatsapp.contains(q)
            matchesType && matchesSearch
        }
    }

    val searchDigits = remember(search) { search.filter { it.isDigit() } }
    val canQuickConsultSearch = (searchDigits.length == 8 || searchDigits.length == 11) &&
        snapshot.customers.none { it.docNumber == searchDigits }

    Column(modifier = modifier.fillMaxSize()) {
        DagusGradientHeader(
            title = "Clientes",
            subtitle = "${snapshot.customers.size} cliente(s) • DNI/RUC sincronizados con Supabase",
            settings = snapshot.settings,
            currentUser = authState.currentUser,
            onLogout = onLogout
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Buscar por DNI (8), RUC (11) o nombre...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DagusSky) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }) {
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
                        .weight(1f)
                        .testTag("customers_search_input")
                )

                Button(
                    onClick = {
                        prefillDocForCreate = if (searchDigits.length == 8 || searchDigits.length == 11) searchDigits else ""
                        showCreateDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DagusNavy,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("new_customer_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Nuevo cliente", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Nuevo")
                }
            }

            // Quick filter chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CustomerTypeFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = typeFilter == filter,
                        onClick = { typeFilter = filter },
                        label = { Text(filter.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DagusNavy,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("customers_filter_${filter.name}")
                    )
                }
            }

            // Quick APIsPeru lookup banner when user types an unregistered 8-digit DNI or 11-digit RUC
            if (canQuickConsultSearch) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DagusSkySoft,
                    border = BorderStroke(1.dp, DagusSky.copy(alpha = 0.5f)),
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
                                text = "${if (searchDigits.length == 11) "RUC" else "DNI"} $searchDigits no registrado",
                                style = MaterialTheme.typography.titleSmall,
                                color = DagusNavy
                            )
                            Text(
                                text = "Consúltalo automáticamente en APIsPeru y guárdalo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                prefillDocForCreate = searchDigits
                                showCreateDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DagusNavy),
                            modifier = Modifier.testTag("quick_consult_apisperu_button")
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Consultar")
                        }
                    }
                }
            }
        }

        if (filteredCustomers.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.People,
                        contentDescription = null,
                        tint = DagusSky,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (snapshot.customers.isEmpty()) {
                            "Aún no hay clientes registrados"
                        } else {
                            "Sin coincidencias para \"$search\""
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = DagusNavy
                    )
                    Text(
                        text = "Pulsa \"Nuevo\" e ingresa un DNI (8) o RUC (11) para autocompletar desde APIsPeru.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (maxWidth >= 680.dp) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItems(filteredCustomers, key = { it.docNumber }) { customer ->
                            CustomerDirectoryCard(
                                customer = customer,
                                onUseInPos = { onUseCustomerInPos(customer) },
                                onEdit = { editingCustomer = customer },
                                onDelete = { deletingCustomer = customer }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredCustomers, key = { it.docNumber }) { customer ->
                            CustomerDirectoryCard(
                                customer = customer,
                                onUseInPos = { onUseCustomerInPos(customer) },
                                onEdit = { editingCustomer = customer },
                                onDelete = { deletingCustomer = customer }
                            )
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CustomerFormDialog(
            initialCustomer = null,
            initialDocNumber = prefillDocForCreate,
            onLookup = { doc, force, cb ->
                viewModel.lookupCustomerForDirectory(doc, force, cb)
            },
            onSave = { doc, name, address, estado, condicion, whatsapp, onDone ->
                viewModel.saveCustomerRecord(
                    docNumber = doc,
                    fullName = name,
                    address = address,
                    sunatEstado = estado,
                    sunatCondicion = condicion,
                    whatsapp = whatsapp,
                    onComplete = { ok, _ ->
                        onDone(ok)
                        if (ok) {
                            showCreateDialog = false
                            prefillDocForCreate = ""
                        }
                    }
                )
            },
            onDismiss = {
                showCreateDialog = false
                prefillDocForCreate = ""
            }
        )
    }

    editingCustomer?.let { existing ->
        CustomerFormDialog(
            initialCustomer = existing,
            initialDocNumber = existing.docNumber,
            onLookup = { doc, force, cb ->
                viewModel.lookupCustomerForDirectory(doc, force, cb)
            },
            onSave = { doc, name, address, estado, condicion, whatsapp, onDone ->
                viewModel.saveCustomerRecord(
                    docNumber = doc,
                    fullName = name,
                    address = address,
                    sunatEstado = estado,
                    sunatCondicion = condicion,
                    whatsapp = whatsapp,
                    onComplete = { ok, _ ->
                        onDone(ok)
                        if (ok) editingCustomer = null
                    }
                )
            },
            onDismiss = { editingCustomer = null }
        )
    }

    deletingCustomer?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingCustomer = null },
            modifier = Modifier.widthIn(max = 560.dp),
            title = { Text("Eliminar cliente") },
            text = {
                Text("¿Eliminar a ${target.fullName} (${target.docType} ${target.docNumber}) del registro local y Supabase?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCustomerRecord(target.docNumber)
                        deletingCustomer = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RedCritical)
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingCustomer = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun CustomerDirectoryCard(
    customer: CustomerCacheEntity,
    onUseInPos: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isRuc = customer.docNumber.filter { it.isDigit() }.length == 11 ||
        customer.docType.equals("RUC", ignoreCase = true)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_card_${customer.docNumber}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isRuc) DagusNavy else DagusSkySoft
                        ) {
                            Text(
                                text = if (isRuc) "RUC" else "DNI",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isRuc) Color.White else DagusNavy,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = customer.docNumber,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Bold
                            ),
                            color = DagusNavy
                        )
                        if (customer.sunatEstado.isNotBlank()) {
                            val active = customer.sunatEstado.equals("ACTIVO", ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (active) EmeraldContainer else AmberContainer
                            ) {
                                Text(
                                    text = buildString {
                                        append(customer.sunatEstado)
                                        if (customer.sunatCondicion.isNotBlank()) {
                                            append(" • ")
                                            append(customer.sunatCondicion)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) EmeraldOnContainer else AmberOnContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = customer.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        color = DagusNavy,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (customer.address.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = customer.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (customer.whatsapp.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Phone,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = customer.whatsapp,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                color = EmeraldPrimary
                            )
                        }
                    }
                }

                Row {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("edit_customer_${customer.docNumber}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Editar cliente", tint = DagusNavy)
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_customer_${customer.docNumber}")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar cliente", tint = RedCritical)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onUseInPos,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("use_customer_in_pos_${customer.docNumber}")
                ) {
                    Icon(Icons.Rounded.PointOfSale, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Usar en POS")
                }
            }
        }
    }
}

@Composable
private fun CustomerFormDialog(
    initialCustomer: CustomerCacheEntity?,
    initialDocNumber: String,
    onLookup: (String, Boolean, (CustomerLookupResult) -> Unit) -> Unit,
    onSave: (String, String, String, String, String, String, (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var docNumber by remember(initialCustomer, initialDocNumber) {
        mutableStateOf(initialCustomer?.docNumber ?: initialDocNumber.filter { it.isDigit() }.take(11))
    }
    var fullName by remember(initialCustomer) { mutableStateOf(initialCustomer?.fullName ?: "") }
    var address by remember(initialCustomer) { mutableStateOf(initialCustomer?.address ?: "") }
    var whatsapp by remember(initialCustomer) { mutableStateOf(initialCustomer?.whatsapp ?: "") }
    var sunatEstado by remember(initialCustomer) { mutableStateOf(initialCustomer?.sunatEstado ?: "") }
    var sunatCondicion by remember(initialCustomer) { mutableStateOf(initialCustomer?.sunatCondicion ?: "") }

    var isLookingUp by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var fromCache by remember { mutableStateOf(false) }
    var lookupFeedback by remember { mutableStateOf<String?>(null) }
    var lookupError by remember { mutableStateOf<String?>(null) }
    var lastLookedUpDoc by remember(initialCustomer) { mutableStateOf(initialCustomer?.docNumber) }

    fun triggerLookup(forceRefresh: Boolean) {
        val clean = docNumber.filter { it.isDigit() }
        if (clean.length != 8 && clean.length != 11) {
            lookupError = "Ingresa exactamente 8 dígitos (DNI) o 11 dígitos (RUC)."
            return
        }
        isLookingUp = true
        lookupError = null
        lookupFeedback = null
        onLookup(clean, forceRefresh) { res ->
            isLookingUp = false
            if (res.success) {
                val isSameDoc = lastLookedUpDoc == clean
                fullName = res.name
                if (clean.length == 11) {
                    if (res.address.isNotBlank()) {
                        address = res.address
                    } else if (!isSameDoc && initialCustomer == null) {
                        address = ""
                    }
                } else {
                    if (res.fromCache && res.address.isNotBlank()) {
                        address = res.address
                    } else if (!isSameDoc && initialCustomer == null) {
                        address = ""
                    }
                }
                lastLookedUpDoc = clean
                if (res.whatsapp.isNotBlank() && whatsapp.isBlank()) whatsapp = res.whatsapp
                sunatEstado = res.sunatEstado
                sunatCondicion = res.sunatCondicion
                fromCache = res.fromCache
                lookupFeedback = res.sourceLabel
                lookupError = null
            } else {
                lookupError = res.errorMessage ?: "No se encontraron datos para $clean."
            }
        }
    }

    // Automatic lookup when entering 8 digits (DNI) or 11 digits (RUC) on new customer
    LaunchedEffect(docNumber, initialCustomer) {
        if (initialCustomer != null) return@LaunchedEffect
        val clean = docNumber.filter { it.isDigit() }
        if (clean.length == 8 || clean.length == 11) {
            delay(if (clean.length == 8) 650L else 220L)
            if (docNumber.filter { it.isDigit() } == clean && !isLookingUp) {
                triggerLookup(forceRefresh = false)
            }
        }
    }

    val cleanDigits = docNumber.filter { it.isDigit() }
    val isRuc = cleanDigits.length == 11

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.widthIn(max = 560.dp).imePadding(),
        title = {
            Text(
                text = if (initialCustomer == null) "Nuevo Cliente (DNI / RUC)" else "Editar Cliente",
                color = DagusNavy,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Ingresa 8 dígitos (DNI) o 11 dígitos (RUC) para buscar en clientes registrados y consultar APIsPeru automáticamente.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = docNumber,
                        onValueChange = { input ->
                            docNumber = input.filter { it.isDigit() }.take(11)
                            lookupError = null
                            lookupFeedback = null
                            fromCache = false
                        },
                        enabled = initialCustomer == null,
                        label = { Text("DNI (8) / RUC (11) *") },
                        placeholder = { Text("Ej. 45678912 o 20100047218") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Search
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = { triggerLookup(forceRefresh = false) }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("customer_dialog_doc_input")
                    )

                    Button(
                        onClick = { triggerLookup(forceRefresh = initialCustomer != null) },
                        enabled = !isLookingUp && (cleanDigits.length == 8 || cleanDigits.length == 11),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DagusNavy,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("customer_dialog_lookup_button")
                    ) {
                        if (isLookingUp) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Consultar DNI o RUC",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (sunatEstado.isNotBlank() || lookupFeedback != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (sunatEstado.isNotBlank()) {
                                val active = sunatEstado.equals("ACTIVO", ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (active) EmeraldContainer else AmberContainer
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VerifiedUser,
                                            contentDescription = null,
                                            tint = if (active) EmeraldOnContainer else AmberOnContainer,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = buildString {
                                                append(sunatEstado)
                                                if (sunatCondicion.isNotBlank()) {
                                                    append(" • ")
                                                    append(sunatCondicion)
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (active) EmeraldOnContainer else AmberOnContainer,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            lookupFeedback?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        if (fromCache && !isLookingUp) {
                            TextButton(onClick = { triggerLookup(forceRefresh = true) }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("APIsPeru", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                lookupError?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = RedContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = RedCritical,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text(if (isRuc) "Razón Social *" else "Nombre Completo *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_dialog_name_input")
                )

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(if (isRuc) "Dirección Fiscal" else "Dirección (opcional)") },
                    placeholder = {
                        Text(
                            if (isRuc) {
                                "Autocompletada por SUNAT o ingresa manualmente"
                            } else {
                                "Dirección del cliente (opcional)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_dialog_address_input")
                )

                OutlinedTextField(
                    value = whatsapp,
                    onValueChange = { whatsapp = it.filter { ch -> ch.isDigit() || ch == '+' }.take(15) },
                    label = { Text("WhatsApp (opcional)") },
                    placeholder = { Text("999888777") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_dialog_whatsapp_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isSaving = true
                    onSave(docNumber, fullName, address, sunatEstado, sunatCondicion, whatsapp) { ok ->
                        isSaving = false
                        if (!ok) {
                            lookupError = "Verifica el DNI/RUC (8 u 11 dígitos) y el Nombre / Razón Social."
                        }
                    }
                },
                enabled = !isSaving && (cleanDigits.length == 8 || cleanDigits.length == 11) && fullName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                modifier = Modifier.testTag("customer_dialog_save_button")
            ) {
                Text(if (isSaving) "Guardando..." else "Guardar Cliente")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancelar")
            }
        }
    )
}
