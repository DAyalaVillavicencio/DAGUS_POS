package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.data.model.PosDocumentType
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.service.ApisPeruBillingService
import com.example.dagus.data.service.ReceiptPdfResult
import com.example.dagus.data.service.ReceiptPrintFormat
import com.example.dagus.data.service.ReceiptPrintService
import com.example.dagus.ui.components.DagusGradientHeader
import com.example.dagus.ui.viewmodel.AuthSessionState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.DagusCardGradient
import com.example.ui.theme.DagusEmeraldGradient
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSky
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SalesHistoryScreen(
    snapshot: PosDashboardSnapshot,
    authState: AuthSessionState,
    onLogout: () -> Unit,
    onOpenReceipt: (SaleWithItems) -> Unit,
    onConvertQuote: (SaleWithItems, PosDocumentType) -> Unit = { _, _ -> },
    sendingSunatSaleIds: Set<Long> = emptySet(),
    onRetrySunat: (SaleWithItems) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    var selectedDocFilter by remember { mutableStateOf<PosDocumentType?>(null) }
    var pdfFormat by remember { mutableStateOf(ReceiptPrintFormat.THERMAL_80MM) }
    var busyPdfSaleId by remember { mutableStateOf<Long?>(null) }
    var lastDownloadedPdf by remember { mutableStateOf<ReceiptPdfResult?>(null) }

    val filteredSales = remember(snapshot.sales, search, selectedDocFilter) {
        val q = search.trim().lowercase()
        snapshot.sales.filter { sw ->
            val matchesDoc = selectedDocFilter == null || sw.documentType == selectedDocFilter
            val matchesSearch = q.isEmpty() ||
                sw.sale.fullNumber.lowercase().contains(q) ||
                sw.sale.customerName.lowercase().contains(q) ||
                sw.sale.customerDocNumber.contains(q) ||
                sw.sale.attendedBy.lowercase().contains(q)
            matchesDoc && matchesSearch
        }
    }

    val totalVolume = remember(snapshot.sales) {
        snapshot.sales
            .filter {
                it.documentType == PosDocumentType.NOTA_VENTA ||
                    it.documentType == PosDocumentType.BOLETA ||
                    it.documentType == PosDocumentType.FACTURA
            }
            .sumOf { it.sale.totalAmount }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DagusGradientHeader(
            title = "Historial de Documentos",
            subtitle = "Notas de Venta, Boletas, Facturas, Cotizaciones y Guías",
            settings = snapshot.settings,
            currentUser = authState.currentUser,
            onLogout = onLogout
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 960.dp)
        ) {

        // KPI Summary Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Transparent,
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .background(DagusCardGradient)
                        .padding(14.dp)
                ) {
                    Text("Documentos", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                    Text(
                        "${filteredSales.size}",
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                        color = Color.White
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Transparent,
                modifier = Modifier.weight(1.3f)
            ) {
                Column(
                    modifier = Modifier
                        .background(DagusEmeraldGradient)
                        .padding(14.dp)
                ) {
                    Text("Total Vendido (sin Cot./Guía)", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                    Text(
                        "${snapshot.settings.currencySymbol} ${formatMoney(totalVolume)}",
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                        color = Color.White
                    )
                }
            }
        }

        // Document Type Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedDocFilter == null,
                    onClick = { selectedDocFilter = null },
                    label = { Text("Todos") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DagusNavy,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.testTag("history_filter_ALL")
                )
            }
            val filterOptions = listOf(
                PosDocumentType.NOTA_VENTA to "Notas de Venta",
                PosDocumentType.BOLETA to "Boletas",
                PosDocumentType.FACTURA to "Facturas",
                PosDocumentType.COTIZACION to "Cotizaciones",
                PosDocumentType.GUIA_REMISION to "Guías de Remisión"
            )
            items(filterOptions, key = { it.first.name }) { (type, label) ->
                FilterChip(
                    selected = selectedDocFilter == type,
                    onClick = { selectedDocFilter = if (selectedDocFilter == type) null else type },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DagusNavy,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.testTag("history_filter_${type.name}")
                )
            }
        }

        // PDF / Print Size Selector (Ticket 80mm vs Hoja A4) for quick exports from History
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Formato PDF:",
                style = MaterialTheme.typography.labelMedium,
                color = DagusNavy,
                fontWeight = FontWeight.SemiBold
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                SegmentedButton(
                    selected = pdfFormat == ReceiptPrintFormat.THERMAL_80MM,
                    onClick = { pdfFormat = ReceiptPrintFormat.THERMAL_80MM },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Rounded.ReceiptLong, null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("history_pdf_format_80mm")
                ) {
                    Text("Ticket 80mm", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                SegmentedButton(
                    selected = pdfFormat == ReceiptPrintFormat.SHEET_A4,
                    onClick = { pdfFormat = ReceiptPrintFormat.SHEET_A4 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Rounded.Description, null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("history_pdf_format_a4")
                ) {
                    Text("Hoja A4", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }

        // Confirmation banner with "Abrir PDF" action after downloading
        lastDownloadedPdf?.let { pdf ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = EmeraldContainer,
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .testTag("history_pdf_saved_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PDF guardado (${pdf.format.label})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldOnContainer
                        )
                        Text(
                            text = pdf.savedLocationLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = DagusNavy
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(ReceiptPrintService.buildOpenPdfIntent(pdf.shareUri))
                            }.onFailure {
                                Toast.makeText(context, "No se encontró un visor PDF instalado.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        border = BorderStroke(1.dp, DagusNavy),
                        modifier = Modifier.testTag("history_open_pdf_button")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Abrir PDF", tint = DagusNavy, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Abrir", color = DagusNavy, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(
                        onClick = { lastDownloadedPdf = null },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar aviso", tint = DagusNavy, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Buscar por comprobante, cliente, DNI/RUC o cajero...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = DagusNavy) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )

        if (filteredSales.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp)
            ) {
                Icon(Icons.Rounded.ReceiptLong, null, tint = DagusNavy.copy(alpha = 0.4f), modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(10.dp))
                Text("No se encontraron comprobantes", style = MaterialTheme.typography.titleMedium, color = DagusNavy)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filteredSales, key = { it.sale.id }) { saleWithItems ->
                    SaleHistoryCard(
                        saleWithItems = saleWithItems,
                        currency = snapshot.settings.currencySymbol,
                        isSendingSunat = saleWithItems.sale.id in sendingSunatSaleIds,
                        isBusyPdf = busyPdfSaleId == saleWithItems.sale.id,
                        onOpen = { onOpenReceipt(saleWithItems) },
                        onDownloadPdf = {
                            if (busyPdfSaleId != null) return@SaleHistoryCard
                            busyPdfSaleId = saleWithItems.sale.id
                            coroutineScope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        ReceiptPrintService.exportReceiptPdf(
                                            context = context,
                                            saleWithItems = saleWithItems,
                                            settings = snapshot.settings,
                                            format = pdfFormat
                                        )
                                    }
                                }
                                busyPdfSaleId = null
                                res.onSuccess { pdf ->
                                    lastDownloadedPdf = pdf
                                    Toast.makeText(
                                        context,
                                        "PDF guardado en ${pdf.savedLocationLabel}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        "Error al generar PDF: ${err.localizedMessage ?: "intenta de nuevo"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        onSharePdfRawBt = {
                            if (busyPdfSaleId != null) return@SaleHistoryCard
                            busyPdfSaleId = saleWithItems.sale.id
                            coroutineScope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        ReceiptPrintService.exportReceiptPdf(
                                            context = context,
                                            saleWithItems = saleWithItems,
                                            settings = snapshot.settings,
                                            format = pdfFormat
                                        )
                                    }
                                }
                                busyPdfSaleId = null
                                res.onSuccess { pdf ->
                                    lastDownloadedPdf = pdf
                                    runCatching {
                                        context.startActivity(
                                            ReceiptPrintService.buildSharePdfIntent(
                                                uri = pdf.shareUri,
                                                saleWithItems = saleWithItems,
                                                format = pdfFormat
                                            )
                                        )
                                    }.onFailure {
                                        Toast.makeText(
                                            context,
                                            "No se pudo abrir el selector para compartir PDF.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        "Error al preparar PDF: ${err.localizedMessage ?: "intenta de nuevo"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        onConvertQuote = { targetDoc -> onConvertQuote(saleWithItems, targetDoc) },
                        onRetrySunat = { onRetrySunat(saleWithItems) }
                    )
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
        }
    }
}

@Composable
private fun SaleHistoryCard(
    saleWithItems: SaleWithItems,
    currency: String,
    isSendingSunat: Boolean,
    isBusyPdf: Boolean,
    onOpen: () -> Unit,
    onDownloadPdf: () -> Unit,
    onSharePdfRawBt: () -> Unit,
    onConvertQuote: (PosDocumentType) -> Unit,
    onRetrySunat: () -> Unit
) {
    val s = saleWithItems.sale
    val docType = saleWithItems.documentType
    val notesMeta = remember(s.notes, s.id) { saleWithItems.notesMetadata }
    val dateStr = remember(s.createdAtMillis) {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(s.createdAtMillis))
    }
    val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)
    var convertMenuExpanded by remember { mutableStateOf(false) }

    val (badgeBg, badgeFg) = when (docType) {
        PosDocumentType.FACTURA -> DagusNavy to Color.White
        PosDocumentType.BOLETA -> EmeraldContainer to EmeraldOnContainer
        PosDocumentType.COTIZACION -> AmberContainer to AmberOnContainer
        PosDocumentType.GUIA_REMISION -> Color(0xFFE0E7FF) to Color(0xFF3730A3)
        PosDocumentType.NOTA_VENTA -> DagusSkySoft to DagusNavy
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("sale_history_card_${s.fullNumber}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                        Text(
                            text = docType.shortLabel.uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(8.dp), color = DagusSkySoft) {
                        Text(
                            text = s.fullNumber,
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = DagusNavy,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Text(dateStr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = "$currency ${formatMoney(s.totalAmount)}",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                    color = if (docType == PosDocumentType.COTIZACION) AmberOnContainer else EmeraldPrimary
                )
            }

            // Extra metadata badges for Quote / Guía / Converted
            if (docType == PosDocumentType.COTIZACION && notesMeta.validityDays != null) {
                Text(
                    text = "Cotización válida por ${notesMeta.validityDays} día(s) • No descuenta stock",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberOnContainer,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (!notesMeta.convertedFromQuote.isNullOrBlank()) {
                Text(
                    text = "Convertido de Cotización ${notesMeta.convertedFromQuote}",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            notesMeta.dispatchGuide?.let { dg ->
                if (dg.puntoPartida.isNotBlank() || dg.puntoLlegada.isNotBlank()) {
                    Text(
                        text = "Traslado (${dg.motivoTraslado}): ${dg.puntoPartida.ifBlank { "-" }} → ${dg.puntoLlegada.ifBlank { "-" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = DagusNavy
                    )
                }
            }

            if (ApisPeruBillingService.shouldSendToSunat(docType)) {
                val sunatBilling = notesMeta.sunatBilling
                when {
                    isSendingSunat -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = DagusSkySoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sale_history_sunat_status_${s.fullNumber}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp), color = DagusNavy)
                                Text("Enviando comprobante a SUNAT...", style = MaterialTheme.typography.labelSmall, color = DagusNavy, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    sunatBilling?.sunatAccepted == true -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sale_history_sunat_status_${s.fullNumber}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Icon(Icons.Rounded.Verified, contentDescription = "Aceptado por SUNAT", tint = EmeraldOnContainer, modifier = Modifier.size(15.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sunatBilling.cdrDescription.ifBlank { "SUNAT: Aceptado (CDR)" },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = EmeraldOnContainer
                                    )
                                    if (sunatBilling.hash.isNotBlank()) {
                                        Text(
                                            text = "Hash: ${sunatBilling.hash}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                            color = EmeraldOnContainer,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    sunatBilling != null && sunatBilling.attempted -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = RedContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sale_history_sunat_status_${s.fullNumber}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = "Error SUNAT", tint = RedCritical, modifier = Modifier.size(16.dp))
                                Text(
                                    text = sunatBilling.errorMessage?.takeIf { it.isNotBlank() }
                                        ?: sunatBilling.cdrDescription.ifBlank { "Error al enviar a SUNAT" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RedCritical,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = RedCritical,
                                    modifier = Modifier
                                        .clickable(onClick = onRetrySunat)
                                        .testTag("retry_sunat_history_button_${s.fullNumber}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reintentar SUNAT", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AmberContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sale_history_sunat_status_${s.fullNumber}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Pendiente de envío electrónico a SUNAT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberOnContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = DagusNavy,
                                    modifier = Modifier
                                        .clickable(onClick = onRetrySunat)
                                        .testTag("retry_sunat_history_button_${s.fullNumber}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Enviar SUNAT", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.customerName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (docType == PosDocumentType.COTIZACION || docType == PosDocumentType.GUIA_REMISION) {
                            "${saleWithItems.items.size} ítem(s) • Atendido por: ${s.attendedBy}"
                        } else {
                            "${saleWithItems.items.size} ítem(s) • $payLabel • ${s.attendedBy}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (docType == PosDocumentType.COTIZACION) {
                        Box {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = EmeraldPrimary,
                                modifier = Modifier
                                    .clickable { convertMenuExpanded = true }
                                    .testTag("convert_quote_button_${s.fullNumber}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Icon(Icons.Rounded.SwapHoriz, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Convertir", style = MaterialTheme.typography.labelMedium, color = Color.White)
                                }
                            }
                            DropdownMenu(
                                expanded = convertMenuExpanded,
                                onDismissRequest = { convertMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Convertir a Nota de Venta (NV01)") },
                                    onClick = {
                                        convertMenuExpanded = false
                                        onConvertQuote(PosDocumentType.NOTA_VENTA)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Convertir a Boleta (B001)") },
                                    onClick = {
                                        convertMenuExpanded = false
                                        onConvertQuote(PosDocumentType.BOLETA)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Convertir a Factura (F001)") },
                                    onClick = {
                                        convertMenuExpanded = false
                                        onConvertQuote(PosDocumentType.FACTURA)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Convertir a Guía de Remisión (T001)") },
                                    onClick = {
                                        convertMenuExpanded = false
                                        onConvertQuote(PosDocumentType.GUIA_REMISION)
                                    }
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DagusSkySoft,
                        border = BorderStroke(1.dp, DagusSky.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .clickable(enabled = !isBusyPdf, onClick = onDownloadPdf)
                            .testTag("history_download_pdf_${s.fullNumber}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                        ) {
                            if (isBusyPdf) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp), color = DagusNavy)
                            } else {
                                Icon(Icons.Rounded.Download, contentDescription = "Descargar PDF", tint = DagusNavy, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("PDF", style = MaterialTheme.typography.labelMedium, color = DagusNavy, fontWeight = FontWeight.Bold)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmeraldContainer,
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clickable(enabled = !isBusyPdf, onClick = onSharePdfRawBt)
                            .testTag("history_share_pdf_${s.fullNumber}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Compartir o RawBT", tint = EmeraldOnContainer, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("RawBT", style = MaterialTheme.typography.labelMedium, color = EmeraldOnContainer, fontWeight = FontWeight.Bold)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DagusNavy,
                        modifier = Modifier
                            .clickable(onClick = onOpen)
                            .testTag("history_open_receipt_${s.fullNumber}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Icon(Icons.Rounded.Print, contentDescription = "Ver e imprimir", tint = Color.White, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Ver / Imp.", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
