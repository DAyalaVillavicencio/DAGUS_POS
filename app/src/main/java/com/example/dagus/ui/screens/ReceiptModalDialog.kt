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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDocumentType
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.TaxAffectation
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.model.formatQty
import com.example.dagus.data.service.ApisPeruBillingService
import com.example.dagus.data.service.ExternalIntegrationService
import com.example.dagus.data.service.ReceiptPdfResult
import com.example.dagus.data.service.ReceiptPrintFormat
import com.example.dagus.data.service.ReceiptPrintService
import com.example.dagus.data.service.SupabaseGlobalSettingsService
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DagusHeaderGradient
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
fun ReceiptModalDialog(
    saleWithItems: SaleWithItems,
    settings: StoreSettingsEntity,
    integrations: ExternalIntegrationService,
    onSendWebhook: (String, SaleWithItems, (String) -> Unit) -> Unit,
    isSendingSunat: Boolean = false,
    onRetrySunat: (SaleWithItems) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var previewMode by remember { mutableStateOf(ReceiptPrintFormat.THERMAL_80MM) }
    var whatsappPhone by remember(saleWithItems.sale.id) {
        mutableStateOf(
            saleWithItems.sale.customerWhatsapp.ifBlank { settings.whatsappDefaultCountryCode }
        )
    }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var lastExportedPdf by remember(saleWithItems.sale.id) { mutableStateOf<ReceiptPdfResult?>(null) }
    var isExportingPdf by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .imePadding()
                .padding(vertical = 12.dp)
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
                    // Format toggle preview (80mm vs A4) — controls Imprimir, Descargar PDF & Compartir/RawBT
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = previewMode == ReceiptPrintFormat.THERMAL_80MM,
                            onClick = { previewMode = ReceiptPrintFormat.THERMAL_80MM },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = { Icon(Icons.Rounded.ReceiptLong, null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("receipt_format_80mm")
                        ) {
                            Text("Ticket 80mm")
                        }
                        SegmentedButton(
                            selected = previewMode == ReceiptPrintFormat.SHEET_A4,
                            onClick = { previewMode = ReceiptPrintFormat.SHEET_A4 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = { Icon(Icons.Rounded.Description, null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("receipt_format_a4")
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

                    // SUNAT / CDR Electronic Billing Status Card
                    SunatReceiptStatusCard(
                        saleWithItems = saleWithItems,
                        isSendingSunat = isSendingSunat,
                        onRetrySunat = { onRetrySunat(saleWithItems) }
                    )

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
                            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("receipt_status_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DagusNavy,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                lastExportedPdf?.let { pdf ->
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(ReceiptPrintService.buildOpenPdfIntent(pdf.shareUri))
                                            }.onFailure {
                                                Toast.makeText(
                                                    context,
                                                    "No se encontró un visor PDF instalado.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        border = BorderStroke(1.dp, DagusNavy),
                                        modifier = Modifier.testTag("open_downloaded_pdf_button")
                                    ) {
                                        Icon(
                                            Icons.Rounded.OpenInNew,
                                            contentDescription = "Abrir PDF",
                                            tint = DagusNavy,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Abrir PDF", color = DagusNavy, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }

                    // Row 1: Native Android PrintManager (80mm 3150 mils / ISO A4) + Descargar PDF
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                ReceiptPrintService.printReceipt(
                                    context = context,
                                    saleWithItems = saleWithItems,
                                    settings = settings,
                                    format = previewMode
                                ).onSuccess { info ->
                                    statusBanner = info
                                }.onFailure { err ->
                                    val msg = err.localizedMessage ?: "No se pudo iniciar la impresión nativa."
                                    statusBanner = msg
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DagusNavy),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("print_receipt_button")
                        ) {
                            Icon(Icons.Rounded.Print, contentDescription = "Imprimir", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (previewMode == ReceiptPrintFormat.THERMAL_80MM) "Imprimir 80mm" else "Imprimir A4",
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (isExportingPdf) return@OutlinedButton
                                isExportingPdf = true
                                coroutineScope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        runCatching {
                                            ReceiptPrintService.exportReceiptPdf(
                                                context = context,
                                                saleWithItems = saleWithItems,
                                                settings = settings,
                                                format = previewMode
                                            )
                                        }
                                    }
                                    isExportingPdf = false
                                    res.onSuccess { pdf ->
                                        lastExportedPdf = pdf
                                        val msg = "PDF guardado en ${pdf.savedLocationLabel} (${pdf.format.label})"
                                        statusBanner = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }.onFailure { err ->
                                        val msg = "Error al generar PDF: ${err.localizedMessage ?: "intenta de nuevo"}"
                                        statusBanner = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = !isExportingPdf,
                            border = BorderStroke(1.5.dp, DagusSky),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("download_pdf_button")
                        ) {
                            if (isExportingPdf) {
                                CircularProgressIndicator(
                                    color = DagusNavy,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = "Descargar PDF",
                                    tint = DagusNavy,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Descargar PDF", color = DagusNavy, maxLines = 1)
                        }
                    }

                    // Row 2: Compartir / Enviar a Ticketera (RawBT / WhatsApp PDF)
                    OutlinedButton(
                        onClick = {
                            if (isExportingPdf) return@OutlinedButton
                            isExportingPdf = true
                            coroutineScope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        ReceiptPrintService.exportReceiptPdf(
                                            context = context,
                                            saleWithItems = saleWithItems,
                                            settings = settings,
                                            format = previewMode
                                        )
                                    }
                                }
                                isExportingPdf = false
                                res.onSuccess { pdf ->
                                    lastExportedPdf = pdf
                                    statusBanner = "PDF (${pdf.format.label}) listo para enviar a RawBT / WhatsApp."
                                    runCatching {
                                        context.startActivity(
                                            ReceiptPrintService.buildSharePdfIntent(
                                                uri = pdf.shareUri,
                                                saleWithItems = saleWithItems,
                                                format = previewMode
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
                                    val msg = "Error al preparar PDF: ${err.localizedMessage ?: "intenta de nuevo"}"
                                    statusBanner = msg
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = !isExportingPdf,
                        border = BorderStroke(1.5.dp, DagusNavy),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("share_rawbt_pdf_button")
                    ) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = "Compartir o enviar a RawBT",
                            tint = DagusNavy,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Compartir / RawBT (${previewMode.label} PDF)",
                            color = DagusNavy,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    // Row 3: WhatsApp text / webhook deep-link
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
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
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
private fun resolveStoreLogoModel(settings: StoreSettingsEntity): Any? {
    val context = LocalContext.current
    val localFile = remember(settings.logoUri) { ReceiptPrintService.localLogoFile(context) }
    val fileStamp = if (localFile.exists()) "${localFile.lastModified()}_${localFile.length()}" else "none"
    return remember(settings.logoUri, fileStamp) {
        val rawUri = settings.logoUri.trim()
        when {
            localFile.exists() && localFile.length() > 0L -> {
                ImageRequest.Builder(context)
                    .data(localFile)
                    .memoryCacheKey("dagus_logo_${rawUri}_$fileStamp")
                    .diskCacheKey("dagus_logo_${rawUri}_$fileStamp")
                    .build()
            }
            rawUri.startsWith("data:image", ignoreCase = true) -> {
                SupabaseGlobalSettingsService.decodeLogoBase64ToBytes(rawUri)
            }
            rawUri.isNotBlank() -> {
                ImageRequest.Builder(context)
                    .data(rawUri)
                    .memoryCacheKey("dagus_logo_$rawUri")
                    .diskCacheKey("dagus_logo_$rawUri")
                    .build()
            }
            else -> null
        }
    }
}

@Composable
private fun Thermal80mmPreviewCard(
    saleWithItems: SaleWithItems,
    settings: StoreSettingsEntity
) {
    val s = saleWithItems.sale
    val docType = saleWithItems.documentType
    val notesMeta = remember(s.notes, s.id) { saleWithItems.notesMetadata }
    val breakdown = remember(saleWithItems.items) { saleWithItems.taxBreakdown }
    val logoModel = resolveStoreLogoModel(settings)
    val grayscaleFilter = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    val dateStr = remember(s.createdAtMillis) {
        SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(s.createdAtMillis))
    }
    val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

    // Crisp pure-black (#000000) Sans-Serif typography matching 80mm thermal print & PDF
    val pureBlack = Color.Black
    val ticketBaseStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = pureBlack
    )
    val ticketLabelBoldStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Bold,
        color = pureBlack
    )
    val ticketTitleStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        color = pureBlack
    )
    val ticketDocNumberStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold,
        color = pureBlack
    )

    @Composable
    fun LabeledInfoRow(label: String, value: String) {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = pureBlack)) {
                    append("$label ")
                }
                withStyle(SpanStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = pureBlack)) {
                    append(value)
                }
            },
            style = ticketBaseStyle
        )
    }

    // Centered 74mm-proportion thermal roll preview inside 80mm frame
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.White,
            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 330.dp)
                .testTag("thermal_80mm_preview_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (logoModel != null) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = logoModel,
                            contentDescription = "Logo del comercio",
                            contentScale = ContentScale.Fit,
                            colorFilter = grayscaleFilter,
                            modifier = Modifier
                                .height(54.dp)
                                .fillMaxWidth(0.6f)
                                .padding(bottom = 4.dp)
                        )
                    }
                }
                Text(
                    text = settings.tradeName,
                    style = ticketTitleStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (settings.razonSocial.isNotBlank() && !settings.razonSocial.equals(settings.tradeName, ignoreCase = true)) {
                    Text(
                        text = settings.razonSocial,
                        style = ticketLabelBoldStyle,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    text = "RUC: ${settings.ruc}",
                    style = ticketLabelBoldStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = settings.address,
                    style = ticketBaseStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), thickness = 1.dp, color = pureBlack)

                Text(
                    text = s.documentTypeLabel,
                    style = ticketLabelBoldStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = s.fullNumber,
                    style = ticketDocNumberStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (docType == PosDocumentType.COTIZACION && notesMeta.validityDays != null) {
                    Text(
                        text = "VALIDEZ: ${notesMeta.validityDays} DÍA(S)",
                        style = ticketLabelBoldStyle,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), thickness = 1.dp, color = pureBlack)

                LabeledInfoRow("FECHA:", dateStr)
                LabeledInfoRow("ATENDIDO POR:", s.attendedBy)
                LabeledInfoRow("CLIENTE:", s.customerName)
                if (s.customerDocNumber.isNotBlank()) {
                    LabeledInfoRow("${s.customerDocType}:", s.customerDocNumber)
                }
                if (s.customerAddress.isNotBlank()) {
                    LabeledInfoRow("DIR:", s.customerAddress)
                }

                notesMeta.dispatchGuide?.let { dg ->
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 1.dp, color = pureBlack)
                    Text("DATOS DE TRASLADO:", style = ticketLabelBoldStyle)
                    LabeledInfoRow("MOTIVO:", dg.motivoTraslado)
                    if (dg.puntoPartida.isNotBlank()) LabeledInfoRow("PARTIDA:", dg.puntoPartida)
                    if (dg.puntoLlegada.isNotBlank()) LabeledInfoRow("LLEGADA:", dg.puntoLlegada)
                    if (dg.placaVehiculo.isNotBlank()) LabeledInfoRow("PLACA:", dg.placaVehiculo)
                    if (dg.conductorDocLicencia.isNotBlank()) LabeledInfoRow("CONDUCTOR:", dg.conductorDocLicencia)
                    if (dg.pesoBrutoTotalKgm.isNotBlank()) LabeledInfoRow("PESO BRUTO:", "${dg.pesoBrutoTotalKgm} KGM")
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), thickness = 1.dp, color = pureBlack)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("CANT / DETALLE", style = ticketLabelBoldStyle)
                    Text("SUBTOT", style = ticketLabelBoldStyle)
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), thickness = 1.dp, color = pureBlack)

                saleWithItems.items.forEach { item ->
                    val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
                    val varLabel = if (!item.variantName.isNullOrBlank()) " (${item.variantName})" else ""
                    val itemTax = TaxAffectation.fromCode(item.taxType)
                    val taxSuffix = if (itemTax != TaxAffectation.GRAVADO) " [${itemTax.shortLabel}]" else ""
                    Text(
                        text = "${item.description}$varLabel$taxSuffix",
                        style = ticketLabelBoldStyle
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatQty(item.quantity)} $unitShort x ${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)}",
                            style = ticketBaseStyle
                        )
                        Text(
                            text = "${settings.currencySymbol} ${formatMoney(item.subtotal)}",
                            style = ticketLabelBoldStyle
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), thickness = 1.dp, color = pureBlack)

                if (breakdown.opGravada > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("OP. GRAVADA:", style = ticketLabelBoldStyle)
                        Text("${settings.currencySymbol} ${formatMoney(breakdown.opGravada)}", style = ticketLabelBoldStyle)
                    }
                }
                if (breakdown.opExonerada > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("OP. EXONERADA:", style = ticketLabelBoldStyle)
                        Text("${settings.currencySymbol} ${formatMoney(breakdown.opExonerada)}", style = ticketLabelBoldStyle)
                    }
                }
                if (breakdown.opInafecta > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("OP. INAFECTA:", style = ticketLabelBoldStyle)
                        Text("${settings.currencySymbol} ${formatMoney(breakdown.opInafecta)}", style = ticketLabelBoldStyle)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("I.G.V. (18%):", style = ticketLabelBoldStyle)
                    Text("${settings.currencySymbol} ${formatMoney(breakdown.igvAmount)}", style = ticketLabelBoldStyle)
                }
                Spacer(Modifier.height(2.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("TOTAL:", style = ticketTitleStyle)
                    Text(
                        text = "${settings.currencySymbol} ${formatMoney(s.totalAmount)}",
                        style = ticketTitleStyle
                    )
                }

                if (docType != PosDocumentType.COTIZACION && docType != PosDocumentType.GUIA_REMISION) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("PAGO:", style = ticketLabelBoldStyle)
                        Text(payLabel, style = ticketBaseStyle)
                    }
                    if (s.paymentMethod == PaymentMethod.EFECTIVO.name) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("RECIBIDO / VUELTO:", style = ticketLabelBoldStyle)
                            Text(
                                text = "${settings.currencySymbol} ${formatMoney(s.amountReceived)} / ${settings.currencySymbol} ${formatMoney(s.changeGiven)}",
                                style = ticketLabelBoldStyle
                            )
                        }
                    }
                }

                val manualObs = remember(s.notes, s.id) { saleWithItems.manualObservation }
                if (manualObs.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Obs: $manualObs",
                        style = ticketBaseStyle,
                        softWrap = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("thermal_obs_text")
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), thickness = 1.dp, color = pureBlack)

                notesMeta.sunatBilling?.takeIf { it.sunatAccepted }?.let { sb ->
                    if (sb.cdrDescription.isNotBlank()) {
                        Text(
                            text = sb.cdrDescription,
                            style = ticketLabelBoldStyle,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (sb.hash.isNotBlank()) {
                        Text(
                            text = "HASH: ${sb.hash}",
                            style = ticketBaseStyle.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text = when (docType) {
                        PosDocumentType.COTIZACION -> "Cotización informativa — no válida como comprobante tributario"
                        PosDocumentType.GUIA_REMISION -> "Documento de control de traslado — ${settings.tradeName}"
                        else -> "Documento emitido por ${settings.tradeName} POS"
                    },
                    style = ticketBaseStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "¡Gracias por su preferencia!",
                    style = ticketLabelBoldStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SunatReceiptStatusCard(
    saleWithItems: SaleWithItems,
    isSendingSunat: Boolean,
    onRetrySunat: () -> Unit
) {
    val docType = saleWithItems.documentType
    val sunatBilling = remember(saleWithItems.sale.notes, saleWithItems.sale.id) {
        saleWithItems.notesMetadata.sunatBilling
    }

    if (!ApisPeruBillingService.shouldSendToSunat(docType)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = DagusSkySoft,
            border = BorderStroke(1.dp, DagusNavy.copy(alpha = 0.15f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sunat_status_internal_card")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = DagusNavy, modifier = Modifier.size(18.dp))
                Text(
                    text = "Documento de control interno — no se envía electrónicamente a SUNAT.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DagusNavy
                )
            }
        }
        return
    }

    when {
        isSendingSunat -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DagusSkySoft,
                border = BorderStroke(1.dp, DagusSky),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sunat_status_sending_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = DagusNavy,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Enviando comprobante a SUNAT (APIsPeru)...",
                            style = MaterialTheme.typography.labelLarge,
                            color = DagusNavy,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Generando XML firmado y esperando CDR...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        sunatBilling?.sunatAccepted == true -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = EmeraldContainer,
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sunat_status_accepted_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Verified,
                            contentDescription = "Aceptado por SUNAT",
                            tint = EmeraldOnContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "ACEPTADO POR SUNAT (CDR)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldOnContainer
                        )
                    }
                    if (sunatBilling.cdrDescription.isNotBlank()) {
                        Text(
                            text = sunatBilling.cdrDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldOnContainer
                        )
                    }
                    if (sunatBilling.hash.isNotBlank()) {
                        Text(
                            text = "Hash: ${sunatBilling.hash}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = EmeraldOnContainer
                        )
                    }
                }
            }
        }

        sunatBilling != null && sunatBilling.attempted -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = RedContainer,
                border = BorderStroke(1.dp, RedCritical.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sunat_status_error_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = "Error envío SUNAT",
                            tint = RedCritical,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Pendiente / Error en envío SUNAT",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = RedCritical
                        )
                    }
                    val detail = sunatBilling.errorMessage?.takeIf { it.isNotBlank() }
                        ?: sunatBilling.cdrDescription.takeIf { it.isNotBlank() }
                        ?: "No se pudo obtener respuesta CDR de SUNAT."
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = RedCritical
                    )
                    Button(
                        onClick = onRetrySunat,
                        colors = ButtonDefaults.buttonColors(containerColor = RedCritical),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("retry_sunat_receipt_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reintentar envío a SUNAT", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        else -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AmberContainer,
                border = BorderStroke(1.dp, AmberOnContainer.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sunat_status_pending_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CloudDone,
                            contentDescription = "Pendiente envío SUNAT",
                            tint = AmberOnContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Comprobante guardado localmente — pendiente envío a SUNAT",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AmberOnContainer
                        )
                    }
                    Button(
                        onClick = onRetrySunat,
                        colors = ButtonDefaults.buttonColors(containerColor = DagusNavy),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("send_sunat_receipt_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Enviar a SUNAT (APIsPeru)", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun A4SheetPreviewCard(
    saleWithItems: SaleWithItems,
    settings: StoreSettingsEntity
) {
    val s = saleWithItems.sale
    val docType = saleWithItems.documentType
    val notesMeta = remember(s.notes, s.id) { saleWithItems.notesMetadata }
    val breakdown = remember(saleWithItems.items) { saleWithItems.taxBreakdown }
    val logoModel = resolveStoreLogoModel(settings)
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
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (logoModel != null) {
                        AsyncImage(
                            model = logoModel,
                            contentDescription = "Logo del comercio",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(46.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(settings.tradeName, style = MaterialTheme.typography.titleLarge, color = DagusNavy)
                        if (settings.razonSocial.isNotBlank() && !settings.razonSocial.equals(settings.tradeName, ignoreCase = true)) {
                            Text(settings.razonSocial, style = MaterialTheme.typography.labelSmall, color = DagusNavy, fontWeight = FontWeight.SemiBold)
                        }
                        Text("RUC: ${settings.ruc}", style = MaterialTheme.typography.labelMedium, color = DagusSky)
                        Text(settings.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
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
                    if (docType == PosDocumentType.COTIZACION && notesMeta.validityDays != null) {
                        Text("Vigencia de Cotización: ${notesMeta.validityDays} día(s)", style = MaterialTheme.typography.bodySmall, color = AmberOnContainer, fontWeight = FontWeight.SemiBold)
                    }
                    notesMeta.dispatchGuide?.let { dg ->
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Motivo traslado: ${dg.motivoTraslado}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        if (dg.puntoPartida.isNotBlank()) Text("Partida: ${dg.puntoPartida}", style = MaterialTheme.typography.bodySmall)
                        if (dg.puntoLlegada.isNotBlank()) Text("Llegada: ${dg.puntoLlegada}", style = MaterialTheme.typography.bodySmall)
                        if (dg.placaVehiculo.isNotBlank() || dg.conductorDocLicencia.isNotBlank()) {
                            Text("Vehículo/Conductor: ${dg.placaVehiculo.ifBlank { "-" }} • ${dg.conductorDocLicencia.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (dg.pesoBrutoTotalKgm.isNotBlank()) {
                            Text("Peso Bruto: ${dg.pesoBrutoTotalKgm} KGM", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DagusNavy, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text("Producto / Servicio", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1.7f))
                    Text("Cant.", color = Color.White, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                    Text("Importe", color = Color.White, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                }
                saleWithItems.items.forEach { item ->
                    val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
                    val itemTax = TaxAffectation.fromCode(item.taxType)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.7f)) {
                            Text(item.description, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            val subInfo = listOfNotNull(
                                item.variantName?.takeIf { it.isNotBlank() },
                                itemTax.shortLabel.takeIf { itemTax != TaxAffectation.GRAVADO }
                            ).joinToString(" • ")
                            if (subInfo.isNotBlank()) {
                                Text(subInfo, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DagusNavy.copy(alpha = 0.05f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (breakdown.opGravada > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Op. Gravada", style = MaterialTheme.typography.bodySmall)
                        Text("${settings.currencySymbol} ${formatMoney(breakdown.opGravada)}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
                    }
                }
                if (breakdown.opExonerada > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Op. Exonerada", style = MaterialTheme.typography.bodySmall)
                        Text("${settings.currencySymbol} ${formatMoney(breakdown.opExonerada)}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
                    }
                }
                if (breakdown.opInafecta > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Op. Inafecta", style = MaterialTheme.typography.bodySmall)
                        Text("${settings.currencySymbol} ${formatMoney(breakdown.opInafecta)}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("I.G.V. (18%)", style = MaterialTheme.typography.bodySmall)
                    Text("${settings.currencySymbol} ${formatMoney(breakdown.igvAmount)}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono))
                }
            }

            val manualObsA4 = remember(s.notes, s.id) { saleWithItems.manualObservation }
            if (manualObsA4.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = DagusSkySoft,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Obs: $manualObsA4",
                        style = MaterialTheme.typography.bodySmall,
                        color = DagusNavy,
                        softWrap = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("a4_obs_text")
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmeraldPrimary, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("TOTAL", color = Color.White, style = MaterialTheme.typography.labelLarge)
                Text(
                    "${settings.currencySymbol} ${formatMoney(s.totalAmount)}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}
