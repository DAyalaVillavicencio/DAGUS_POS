package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.model.formatQty
import com.example.dagus.data.service.ExternalIntegrationService
import com.example.dagus.data.service.ReceiptPrintFormat
import com.example.dagus.data.service.ReceiptPrintService
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DagusHeaderGradient
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSky
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReceiptModalDialog(
    saleWithItems: SaleWithItems,
    settings: StoreSettingsEntity,
    integrations: ExternalIntegrationService,
    onSendWebhook: (String, SaleWithItems, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var previewMode by remember { mutableStateOf(ReceiptPrintFormat.THERMAL_80MM) }
    var whatsappPhone by remember(saleWithItems.sale.id) {
        mutableStateOf(
            saleWithItems.sale.customerWhatsapp.ifBlank { settings.whatsappDefaultCountryCode }
        )
    }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DagusHeaderGradient)
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Comprobante generado",
                                tint = EmeraldContainer,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Comprobante Generado",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = "${saleWithItems.sale.documentTypeLabel} • ${saleWithItems.sale.fullNumber}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_receipt_modal")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cerrar comprobante",
                                tint = Color.White
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Format toggle preview (80mm vs A4)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = previewMode == ReceiptPrintFormat.THERMAL_80MM,
                            onClick = { previewMode = ReceiptPrintFormat.THERMAL_80MM },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = { Icon(Icons.Rounded.ReceiptLong, null, modifier = Modifier.size(16.dp)) }
                        ) {
                            Text("Ticket 80mm")
                        }
                        SegmentedButton(
                            selected = previewMode == ReceiptPrintFormat.SHEET_A4,
                            onClick = { previewMode = ReceiptPrintFormat.SHEET_A4 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = { Icon(Icons.Rounded.Description, null, modifier = Modifier.size(16.dp)) }
                        ) {
                            Text("Hoja A4")
                        }
                    }

                    // Receipt Preview Card
                    if (previewMode == ReceiptPrintFormat.THERMAL_80MM) {
                        Thermal80mmPreviewCard(saleWithItems, settings)
                    } else {
                        A4SheetPreviewCard(saleWithItems, settings)
                    }

                    // WhatsApp Phone Input
                    OutlinedTextField(
                        value = whatsappPhone,
                        onValueChange = { whatsappPhone = it },
                        label = { Text("WhatsApp del cliente (ej. +51 948123456)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("receipt_whatsapp_input")
                    )

                    statusBanner?.let { msg ->
                        Surface(
                            color = EmeraldContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = DagusNavy,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // 3 Immediate Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                ReceiptPrintService.printReceipt(
                                    context,
                                    saleWithItems,
                                    settings,
                                    ReceiptPrintFormat.THERMAL_80MM
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DagusNavy),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("print_80mm_button")
                        ) {
                            Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ticket 80mm", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                ReceiptPrintService.printReceipt(
                                    context,
                                    saleWithItems,
                                    settings,
                                    ReceiptPrintFormat.SHEET_A4
                                )
                            },
                            border = BorderStroke(1.5.dp, DagusSky),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("print_a4_button")
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, tint = DagusNavy, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Formato A4", color = DagusNavy, maxLines = 1)
                        }
                    }

                    Button(
                        onClick = {
                            if (settings.whatsappApiUrl.isNotBlank()) {
                                onSendWebhook(whatsappPhone, saleWithItems) { msg ->
                                    statusBanner = msg
                                }
                            }
                            integrations.openWhatsAppDeepLink(
                                context = context,
                                phoneInput = whatsappPhone,
                                saleWithItems = saleWithItems,
                                settings = settings
                            ).onFailure {
                                statusBanner = "No se pudo abrir WhatsApp en este dispositivo."
                            }.onSuccess {
                                if (settings.whatsappApiUrl.isBlank()) {
                                    statusBanner = "Enlace WhatsApp generado con resumen del comprobante."
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("send_whatsapp_button")
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (settings.whatsappApiUrl.isNotBlank()) {
                                "Enviar por WhatsApp (API + Enlace)"
                            } else {
                                "Enviar Comprobante por WhatsApp"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Thermal80mmPreviewCard(
    saleWithItems: SaleWithItems,
    settings: StoreSettingsEntity
) {
    val s = saleWithItems.sale
    val dateStr = remember(s.createdAtMillis) {
        SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(s.createdAtMillis))
    }
    val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFFFFEF8),
        border = BorderStroke(1.dp, Color(0xFFD5DCE2)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = settings.tradeName,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "RUC: ${settings.ruc}\n${settings.address}",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFF94A3B8))
            Text(
                text = "${s.documentTypeLabel}\n${s.fullNumber}",
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFF94A3B8))
            Text("FECHA:   $dateStr", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
            Text("CAJERO:  ${s.attendedBy}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
            Text("CLIENTE: ${s.customerName}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
            if (s.customerDocNumber.isNotBlank()) {
                Text("${s.customerDocType}:     ${s.customerDocNumber}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
            }
            if (s.customerAddress.isNotBlank()) {
                Text("DIR:     ${s.customerAddress}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFF94A3B8))

            saleWithItems.items.forEach { item ->
                val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
                val varLabel = if (!item.variantName.isNullOrBlank()) " (${item.variantName})" else ""
                Text(
                    text = "${item.description}$varLabel",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${formatQty(item.quantity)} $unitShort x ${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMono,
                            color = if (item.isPriceEdited) AmberWarning else Color(0xFF334155)
                        )
                    )
                    Text(
                        text = "${settings.currencySymbol} ${formatMoney(item.subtotal)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                    )
                }
                Spacer(Modifier.height(2.dp))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFF94A3B8))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("TOTAL:", style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                Text(
                    "${settings.currencySymbol} ${formatMoney(s.totalAmount)}",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                    color = EmeraldPrimary
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("PAGO:", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
                Text(payLabel, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
            }
            if (s.paymentMethod == PaymentMethod.EFECTIVO.name) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("RECIBIDO / VUELTO:", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
                    Text(
                        "${settings.currencySymbol} ${formatMoney(s.amountReceived)} / ${settings.currencySymbol} ${formatMoney(s.changeGiven)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "¡Gracias por su compra en ${settings.tradeName}!",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun A4SheetPreviewCard(
    saleWithItems: SaleWithItems,
    settings: StoreSettingsEntity
) {
    val s = saleWithItems.sale
    val dateStr = remember(s.createdAtMillis) {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(s.createdAtMillis))
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, DagusNavy.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(settings.tradeName, style = MaterialTheme.typography.titleLarge, color = DagusNavy)
                    Text("RUC: ${settings.ruc}", style = MaterialTheme.typography.labelMedium, color = DagusSky)
                    Text(settings.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DagusNavy.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, DagusNavy)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(s.documentTypeLabel, style = MaterialTheme.typography.labelSmall, color = DagusNavy, fontWeight = FontWeight.Bold)
                        Text(s.fullNumber, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono), color = DagusNavy)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Cliente: ${s.customerName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    if (s.customerDocNumber.isNotBlank()) {
                        Text("${s.customerDocType}: ${s.customerDocNumber}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Fecha: $dateStr", style = MaterialTheme.typography.bodySmall)
                    Text("Atendido por: ${s.attendedBy}", style = MaterialTheme.typography.bodySmall, color = DagusNavy, fontWeight = FontWeight.SemiBold)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DagusNavy, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text("Producto", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1.7f))
                    Text("Cant.", color = Color.White, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                    Text("Importe", color = Color.White, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                }
                saleWithItems.items.forEach { item ->
                    val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.7f)) {
                            Text(item.description, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            if (!item.variantName.isNullOrBlank()) {
                                Text(item.variantName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(
                            "${formatQty(item.quantity)} $unitShort",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.6f)
                        )
                        Text(
                            "${settings.currencySymbol} ${formatMoney(item.subtotal)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.9f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmeraldPrimary, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("TOTAL A PAGAR", color = Color.White, style = MaterialTheme.typography.labelLarge)
                Text(
                    "${settings.currencySymbol} ${formatMoney(s.totalAmount)}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}
