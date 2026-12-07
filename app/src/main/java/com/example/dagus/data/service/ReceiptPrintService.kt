package com.example.dagus.data.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.TextUtils
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDocumentType
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.TaxAffectation
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.model.formatQty
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReceiptPrintFormat {
    THERMAL_80MM,
    SHEET_A4
}

object ReceiptPrintService {
    private var activeWebView: WebView? = null

    fun localLogoFile(context: Context): File =
        File(File(context.filesDir, "store_logo").apply { mkdirs() }, "logo-comercio.png")

    fun loadStoreLogoDataUri(context: Context, settings: StoreSettingsEntity): String? {
        val candidateFiles = buildList {
            val uri = settings.logoUri.trim()
            if (uri.isNotEmpty() && !uri.startsWith("http", ignoreCase = true)) {
                add(File(uri))
            }
            add(localLogoFile(context))
        }
        val file = candidateFiles.firstOrNull { it.exists() && it.length() > 0L } ?: return null
        return runCatching {
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val maxDim = maxOf(bmp.width, bmp.height)
            val scaled = if (maxDim > 320) {
                val scale = 320f / maxDim.toFloat()
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bmp
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
            if (scaled !== bmp) scaled.recycle()
            bmp.recycle()
            "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    fun printReceipt(
        context: Context,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        format: ReceiptPrintFormat
    ) {
        val logoDataUri = loadStoreLogoDataUri(context, settings)
        val html = when (format) {
            ReceiptPrintFormat.THERMAL_80MM -> buildThermal80mmHtml(saleWithItems, settings, logoDataUri)
            ReceiptPrintFormat.SHEET_A4 -> buildA4Html(saleWithItems, settings, logoDataUri)
        }

        val webView = WebView(context)
        activeWebView = webView
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false

            override fun onPageFinished(view: WebView?, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                val jobName = "${settings.tradeName}_${saleWithItems.sale.fullNumber}_${format.name}"
                val adapter = view?.createPrintDocumentAdapter(jobName) ?: return

                val attributesBuilder = PrintAttributes.Builder()
                if (format == ReceiptPrintFormat.THERMAL_80MM) {
                    val thermalMedia = PrintAttributes.MediaSize(
                        "THERMAL_80MM",
                        "Ticket 80mm",
                        3150,
                        11000
                    )
                    attributesBuilder.setMediaSize(thermalMedia)
                    attributesBuilder.setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                } else {
                    attributesBuilder.setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                }

                printManager.print(jobName, adapter, attributesBuilder.build())
                activeWebView = null
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }

    private fun esc(text: String?): String = TextUtils.htmlEncode(text.orEmpty())

    private fun buildThermal80mmHtml(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        logoDataUri: String?
    ): String {
        val s = saleWithItems.sale
        val docType = saleWithItems.documentType
        val meta = saleWithItems.notesMetadata
        val tax = saleWithItems.taxBreakdown
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(s.createdAtMillis))
        val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

        val logoHtml = if (!logoDataUri.isNullOrBlank()) {
            """<img src="$logoDataUri" alt="Logo" class="logo" />"""
        } else ""

        val rows = saleWithItems.items.joinToString("\n") { item ->
            val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
            val variant = if (!item.variantName.isNullOrBlank()) " (${esc(item.variantName)})" else ""
            val editedTag = if (item.isPriceEdited) " [P.Mod]" else ""
            val taxTag = when (TaxAffectation.fromCode(item.taxType)) {
                TaxAffectation.EXONERADO -> " [EXO]"
                TaxAffectation.INAFECTO -> " [INA]"
                TaxAffectation.GRAVADO -> ""
            }
            """
            <tr>
              <td colspan="3" class="item-name">${esc(item.description)}$variant$editedTag$taxTag</td>
            </tr>
            <tr class="item-detail">
              <td>${formatQty(item.quantity)} $unitShort</td>
              <td class="right">${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)}</td>
              <td class="right bold">${settings.currencySymbol} ${formatMoney(item.subtotal)}</td>
            </tr>
            """.trimIndent()
        }

        val quoteBlock = if (docType == PosDocumentType.COTIZACION && meta.validityDays != null) {
            """<div><b>VIGENCIA:</b> ${meta.validityDays} días (No descuenta stock)</div>"""
        } else ""

        val dispatchBlock = meta.dispatchGuide?.let { dg ->
            """
            <div class="hr"></div>
            <div class="bold">DATOS DE TRASLADO:</div>
            <div><b>MOTIVO:</b> ${esc(dg.motivoTraslado)}</div>
            <div><b>PARTIDA:</b> ${esc(dg.puntoPartida)}</div>
            <div><b>LLEGADA:</b> ${esc(dg.puntoLlegada)}</div>
            ${if (dg.placaVehiculo.isNotBlank()) "<div><b>PLACA:</b> ${esc(dg.placaVehiculo)}</div>" else ""}
            ${if (dg.conductorDocLicencia.isNotBlank()) "<div><b>CONDUCTOR:</b> ${esc(dg.conductorDocLicencia)}</div>" else ""}
            ${if (dg.pesoBrutoTotalKgm.isNotBlank()) "<div><b>PESO BRUTO:</b> ${esc(dg.pesoBrutoTotalKgm)} KGM</div>" else ""}
            """.trimIndent()
        }.orEmpty()

        val taxBreakdownRows = buildString {
            if (tax.opGravada > 0.0) {
                append("""<div class="row"><span>OP. GRAVADA:</span><span>${settings.currencySymbol} ${formatMoney(tax.opGravada)}</span></div>""")
                append("""<div class="row"><span>I.G.V. (18%):</span><span>${settings.currencySymbol} ${formatMoney(tax.igvAmount)}</span></div>""")
            }
            if (tax.opExonerada > 0.0) {
                append("""<div class="row"><span>OP. EXONERADA:</span><span>${settings.currencySymbol} ${formatMoney(tax.opExonerada)}</span></div>""")
            }
            if (tax.opInafecta > 0.0) {
                append("""<div class="row"><span>OP. INAFECTA:</span><span>${settings.currencySymbol} ${formatMoney(tax.opInafecta)}</span></div>""")
            }
        }

        val cashRows = if (docType != PosDocumentType.COTIZACION &&
            docType != PosDocumentType.GUIA_REMISION &&
            s.paymentMethod == PaymentMethod.EFECTIVO.name
        ) {
            """
            <div class="row"><span>RECIBIDO:</span><span>${settings.currencySymbol} ${formatMoney(s.amountReceived)}</span></div>
            <div class="row"><span>VUELTO:</span><span>${settings.currencySymbol} ${formatMoney(s.changeGiven)}</span></div>
            """.trimIndent()
        } else ""

        return """
        <!DOCTYPE html>
        <html lang="es">
        <head>
          <meta charset="UTF-8">
          <style>
            @page { size: 80mm auto; margin: 2mm; }
            body {
              font-family: 'Courier New', monospace;
              width: 74mm;
              margin: 0 auto;
              color: #000;
              font-size: 11px;
              line-height: 1.3;
            }
            .center { text-align: center; }
            .right { text-align: right; }
            .bold { font-weight: bold; }
            .logo {
              max-width: 180px;
              max-height: 60px;
              object-fit: contain;
              display: block;
              margin: 0 auto 6px auto;
              filter: grayscale(100%) contrast(140%);
            }
            .title { font-size: 16px; font-weight: bold; letter-spacing: 1px; }
            .hr { border-top: 1px dashed #000; margin: 6px 0; }
            table { width: 100%; border-collapse: collapse; }
            .item-name { padding-top: 4px; font-weight: bold; }
            .item-detail td { padding-bottom: 4px; }
            .row { display: flex; justify-content: space-between; margin: 2px 0; }
            .total { font-size: 14px; font-weight: bold; margin-top: 4px; }
            .footer { margin-top: 10px; font-size: 10px; text-align: center; }
          </style>
        </head>
        <body>
          <div class="center">
            $logoHtml
            <div class="title">${esc(settings.tradeName)}</div>
            ${if (settings.razonSocial.isNotBlank() && !settings.razonSocial.equals(settings.tradeName, ignoreCase = true)) "<div class='bold' style='font-size:10px'>${esc(settings.razonSocial)}</div>" else ""}
            <div>RUC: ${esc(settings.ruc)}</div>
            <div>${esc(settings.address)}</div>
          </div>
          <div class="hr"></div>
          <div class="center bold">
            <div>${esc(s.documentTypeLabel)}</div>
            <div style="font-size:13px">${esc(s.fullNumber)}</div>
          </div>
          <div class="hr"></div>
          <div><b>FECHA:</b> $dateStr</div>
          <div><b>ATENDIDO POR:</b> ${esc(s.attendedBy)}</div>
          <div><b>CLIENTE:</b> ${esc(s.customerName)}</div>
          ${if (s.customerDocNumber.isNotBlank()) "<div><b>${esc(s.customerDocType)}:</b> ${esc(s.customerDocNumber)}</div>" else ""}
          ${if (s.customerAddress.isNotBlank()) "<div><b>DIR:</b> ${esc(s.customerAddress)}</div>" else ""}
          $quoteBlock
          $dispatchBlock
          <div class="hr"></div>
          <table>
            <thead>
              <tr style="border-bottom:1px solid #000;">
                <th align="left">CANT</th>
                <th align="right">P.UNIT</th>
                <th align="right">SUBTOT</th>
              </tr>
            </thead>
            <tbody>$rows</tbody>
          </table>
          <div class="hr"></div>
          $taxBreakdownRows
          <div class="row total"><span>TOTAL:</span><span>${settings.currencySymbol} ${formatMoney(s.totalAmount)}</span></div>
          ${if (docType != PosDocumentType.COTIZACION && docType != PosDocumentType.GUIA_REMISION) "<div class='row'><span>MÉTODO PAGO:</span><span>${esc(payLabel)}</span></div>" else ""}
          $cashRows
          <div class="hr"></div>
          ${if (meta.sunatBilling?.sunatAccepted == true) {
            "<div class='center' style='font-size:9.5px;margin-bottom:4px'>" +
                (if (meta.sunatBilling.cdrDescription.isNotBlank()) "<div><b>${esc(meta.sunatBilling.cdrDescription)}</b></div>" else "<div><b>ACEPTADO POR SUNAT</b></div>") +
                (if (meta.sunatBilling.hash.isNotBlank()) "<div>HASH: ${esc(meta.sunatBilling.hash)}</div>" else "") +
                "</div>"
        } else ""}
          <div class="footer">
            <div>${if (docType == PosDocumentType.COTIZACION) "Cotización referencial — Precios sujetos a confirmación" else "Documento emitido por ${esc(settings.tradeName)} POS"}</div>
            <div>¡Gracias por su preferencia!</div>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    private fun buildA4Html(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        logoDataUri: String?
    ): String {
        val s = saleWithItems.sale
        val docType = saleWithItems.documentType
        val meta = saleWithItems.notesMetadata
        val tax = saleWithItems.taxBreakdown
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(s.createdAtMillis))
        val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

        val logoHtml = if (!logoDataUri.isNullOrBlank()) {
            """<img src="$logoDataUri" alt="Logo Comercio" class="brand-logo" />"""
        } else ""

        val rows = saleWithItems.items.mapIndexed { idx, item ->
            val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
            val variant = if (!item.variantName.isNullOrBlank()) "<br><small style='color:#475569'>Presentación: ${esc(item.variantName)}</small>" else ""
            val editedTag = if (item.isPriceEdited) "<span style='color:#D97706;font-size:10px'> (Precio ajustado)</span>" else ""
            val taxLabel = TaxAffectation.fromCode(item.taxType).shortLabel
            """
            <tr>
              <td class="center">${idx + 1}</td>
              <td><b>${esc(item.description)}</b>$variant$editedTag</td>
              <td class="center">${esc(unitShort.uppercase(Locale.ROOT))}</td>
              <td class="center" style="font-size:10px;color:#334155">${esc(taxLabel)}</td>
              <td class="right">${formatQty(item.quantity)}</td>
              <td class="right">${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)}</td>
              <td class="right"><b>${settings.currencySymbol} ${formatMoney(item.subtotal)}</b></td>
            </tr>
            """.trimIndent()
        }.joinToString("\n")

        val extraBanner = when (docType) {
            PosDocumentType.COTIZACION -> """
                <div class="meta" style="background:#EEF6FF;border-color:#93C5FD;">
                  <b>COTIZACIÓN:</b> Vigencia válida por <b>${meta.validityDays ?: 7} días</b> desde la fecha de emisión. No genera descuento automático de inventario hasta su conversión a Boleta, Factura o Nota de Venta.
                </div>
            """.trimIndent()
            PosDocumentType.GUIA_REMISION -> meta.dispatchGuide?.let { dg ->
                """
                <div class="meta" style="background:#F0FDF4;border-color:#86EFAC;">
                  <div style="font-weight:bold;color:#0F4C81;margin-bottom:6px">DATOS DE TRASLADO Y TRANSPORTE</div>
                  <div class="meta-grid">
                    <div>
                      <div><b>Motivo de Traslado:</b> ${esc(dg.motivoTraslado)}</div>
                      <div><b>Punto de Partida:</b> ${esc(dg.puntoPartida)}</div>
                      <div><b>Punto de Llegada:</b> ${esc(dg.puntoLlegada)}</div>
                    </div>
                    <div style="text-align:right">
                      <div><b>Placa Vehículo:</b> ${esc(dg.placaVehiculo.ifBlank { "-" })}</div>
                      <div><b>Conductor (DNI/Lic):</b> ${esc(dg.conductorDocLicencia.ifBlank { "-" })}</div>
                      <div><b>Peso Bruto Total:</b> ${esc(dg.pesoBrutoTotalKgm.ifBlank { "-" })} KGM</div>
                    </div>
                  </div>
                </div>
                """.trimIndent()
            }.orEmpty()
            else -> ""
        }

        return """
        <!DOCTYPE html>
        <html lang="es">
        <head>
          <meta charset="UTF-8">
          <style>
            @page { size: A4; margin: 14mm; }
            body { font-family: Arial, Helvetica, sans-serif; color: #0D1B2A; margin: 0; font-size: 12px; }
            .header {
              display: flex; justify-content: space-between; align-items: stretch;
              border-bottom: 3px solid #0F4C81; padding-bottom: 14px; margin-bottom: 16px;
            }
            .brand {
              background: linear-gradient(135deg, #0F4C81, #00A8E8);
              color: #fff; padding: 14px 18px; border-radius: 10px; width: 58%;
              display: flex; align-items: center; gap: 14px;
            }
            .brand-logo {
              max-width: 110px; max-height: 68px; object-fit: contain;
              background: #fff; border-radius: 8px; padding: 4px;
            }
            .brand h1 { margin: 0 0 4px 0; font-size: 22px; letter-spacing: 1px; }
            .doc-box { border: 2px solid #0F4C81; border-radius: 10px; padding: 12px 16px; width: 34%; text-align: center; }
            .doc-box .ruc { font-weight: bold; font-size: 13px; color: #0F4C81; }
            .doc-box .type { background: #0F4C81; color: #fff; padding: 5px; margin: 8px 0; font-weight: bold; border-radius: 5px; font-size: 11px; }
            .doc-box .num { font-family: monospace; font-size: 16px; font-weight: bold; }
            .meta { background: #F3F6FA; border: 1px solid #D0DCE7; border-radius: 8px; padding: 12px; margin-bottom: 12px; }
            .meta-grid { display: flex; justify-content: space-between; gap: 16px; }
            table { width: 100%; border-collapse: collapse; margin-bottom: 16px; }
            th { background: #0F4C81; color: #fff; padding: 8px; text-align: left; font-size: 11px; }
            td { border-bottom: 1px solid #E2E8F0; padding: 8px; vertical-align: top; }
            .center { text-align: center; }
            .right { text-align: right; }
            .summary { width: 280px; margin-left: auto; border: 1px solid #D0DCE7; border-radius: 8px; overflow: hidden; }
            .summary-row { display: flex; justify-content: space-between; padding: 6px 12px; border-bottom: 1px solid #E2E8F0; }
            .summary-total { background: #059669; color: #fff; font-weight: bold; font-size: 15px; }
            .footer { margin-top: 24px; text-align: center; color: #52657A; font-size: 11px; border-top: 1px dashed #CBD5E1; padding-top: 10px; }
          </style>
        </head>
        <body>
          <div class="header">
            <div class="brand">
              $logoHtml
              <div>
                <h1>${esc(settings.tradeName)}</h1>
                ${if (settings.razonSocial.isNotBlank() && !settings.razonSocial.equals(settings.tradeName, ignoreCase = true)) "<div style='font-size:12px;font-weight:bold'>${esc(settings.razonSocial)}</div>" else ""}
                <div style="font-size:11px">Comercio Minorista, Abarrotes, Ferretería y Servicios</div>
                <div style="margin-top:4px;font-size:11px">${esc(settings.address)}</div>
              </div>
            </div>
            <div class="doc-box">
              <div class="ruc">R.U.C. ${esc(settings.ruc)}</div>
              <div class="type">${esc(s.documentTypeLabel)}</div>
              <div class="num">${esc(s.fullNumber)}</div>
            </div>
          </div>

          <div class="meta">
            <div class="meta-grid">
              <div>
                <div><b>Cliente:</b> ${esc(s.customerName)}</div>
                <div><b>Documento:</b> ${esc(s.customerDocType)} ${esc(s.customerDocNumber.ifBlank { "-" })}</div>
                <div><b>Dirección:</b> ${esc(s.customerAddress.ifBlank { "-" })}</div>
              </div>
              <div style="text-align:right">
                <div><b>Fecha de Emisión:</b> $dateStr</div>
                <div><b>Atendido por:</b> ${esc(s.attendedBy)}</div>
                <div><b>Forma de Pago:</b> ${esc(payLabel)}</div>
                <div><b>Moneda:</b> Soles (${esc(settings.currencySymbol)})</div>
              </div>
            </div>
          </div>

          $extraBanner

          <table>
            <thead>
              <tr>
                <th class="center" style="width:28px">#</th>
                <th>DESCRIPCIÓN / SERVICIO / VARIANTE</th>
                <th class="center" style="width:55px">UNID.</th>
                <th class="center" style="width:65px">IGV</th>
                <th class="right" style="width:60px">CANT.</th>
                <th class="right" style="width:85px">P. UNIT.</th>
                <th class="right" style="width:95px">SUBTOTAL</th>
              </tr>
            </thead>
            <tbody>$rows</tbody>
          </table>

          <div class="summary">
            <div class="summary-row"><span>Op. Gravada</span><span>${settings.currencySymbol} ${formatMoney(tax.opGravada)}</span></div>
            <div class="summary-row"><span>Op. Exonerada</span><span>${settings.currencySymbol} ${formatMoney(tax.opExonerada)}</span></div>
            <div class="summary-row"><span>Op. Inafecta</span><span>${settings.currencySymbol} ${formatMoney(tax.opInafecta)}</span></div>
            <div class="summary-row"><span>I.G.V. (18%)</span><span>${settings.currencySymbol} ${formatMoney(tax.igvAmount)}</span></div>
            ${if (docType != PosDocumentType.COTIZACION && docType != PosDocumentType.GUIA_REMISION) "<div class='summary-row'><span>Método de Pago</span><span>${esc(payLabel)}</span></div>" else ""}
            ${if (docType != PosDocumentType.COTIZACION && docType != PosDocumentType.GUIA_REMISION && s.paymentMethod == PaymentMethod.EFECTIVO.name) "<div class='summary-row'><span>Recibido / Vuelto</span><span>${settings.currencySymbol} ${formatMoney(s.amountReceived)} / ${settings.currencySymbol} ${formatMoney(s.changeGiven)}</span></div>" else ""}
            <div class="summary-row summary-total"><span>IMPORTE TOTAL</span><span>${settings.currencySymbol} ${formatMoney(s.totalAmount)}</span></div>
          </div>

          <div class="footer">
            ${if (meta.sunatBilling?.sunatAccepted == true) {
            "<div style='color:#059669;font-weight:bold;margin-bottom:4px'>${esc(meta.sunatBilling.cdrDescription.ifBlank { "ACEPTADO POR SUNAT" })}${if (meta.sunatBilling.hash.isNotBlank()) " • Hash: ${esc(meta.sunatBilling.hash)}" else ""}</div>"
        } else ""}
            Comprobante generado por ${esc(settings.tradeName)} (${esc(settings.razonSocial)}) • ${esc(settings.address)}<br>
            ${if (!meta.convertedFromQuote.isNullOrBlank()) "Generado desde Cotización ${esc(meta.convertedFromQuote)} • " else ""}${if (settings.sunatEnabled) "Facturación Electrónica SUNAT (APIsPeru) habilitada" else "Gracias por su preferencia"}
          </div>
        </body>
        </html>
        """.trimIndent()
    }
}

