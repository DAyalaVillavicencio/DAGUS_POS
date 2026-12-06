package com.example.dagus.data.service

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.TextUtils
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.formatMoney
import com.example.dagus.data.model.formatQty
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReceiptPrintFormat {
    THERMAL_80MM,
    SHEET_A4
}

object ReceiptPrintService {
    private var activeWebView: WebView? = null

    fun printReceipt(
        context: Context,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        format: ReceiptPrintFormat
    ) {
        val html = when (format) {
            ReceiptPrintFormat.THERMAL_80MM -> buildThermal80mmHtml(saleWithItems, settings)
            ReceiptPrintFormat.SHEET_A4 -> buildA4Html(saleWithItems, settings)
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
                    // 80mm thermal width (~3150 mils) x long roll height (11000 mils)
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

    private fun buildThermal80mmHtml(saleWithItems: SaleWithItems, settings: StoreSettingsEntity): String {
        val s = saleWithItems.sale
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(s.createdAtMillis))
        val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

        val rows = saleWithItems.items.joinToString("\n") { item ->
            val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
            val variant = if (!item.variantName.isNullOrBlank()) " (${esc(item.variantName)})" else ""
            val editedTag = if (item.isPriceEdited) " [P.Mod]" else ""
            """
            <tr>
              <td colspan="3" class="item-name">${esc(item.description)}$variant$editedTag</td>
            </tr>
            <tr class="item-detail">
              <td>${formatQty(item.quantity)} $unitShort</td>
              <td class="right">${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)}</td>
              <td class="right bold">${settings.currencySymbol} ${formatMoney(item.subtotal)}</td>
            </tr>
            """.trimIndent()
        }

        val cashRows = if (s.paymentMethod == PaymentMethod.EFECTIVO.name) {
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
            <div class="title">${esc(settings.tradeName)}</div>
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
          <div class="row total"><span>TOTAL A PAGAR:</span><span>${settings.currencySymbol} ${formatMoney(s.totalAmount)}</span></div>
          <div class="row"><span>MÉTODO PAGO:</span><span>${esc(payLabel)}</span></div>
          $cashRows
          <div class="hr"></div>
          <div class="footer">
            <div>Documento de control interno</div>
            <div>¡Gracias por su compra en ${esc(settings.tradeName)}!</div>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    private fun buildA4Html(saleWithItems: SaleWithItems, settings: StoreSettingsEntity): String {
        val s = saleWithItems.sale
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(s.createdAtMillis))
        val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

        val rows = saleWithItems.items.mapIndexed { idx, item ->
            val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
            val variant = if (!item.variantName.isNullOrBlank()) "<br><small style='color:#475569'>Presentación: ${esc(item.variantName)}</small>" else ""
            val editedTag = if (item.isPriceEdited) "<span style='color:#D97706;font-size:10px'> (Precio ajustado)</span>" else ""
            """
            <tr>
              <td class="center">${idx + 1}</td>
              <td><b>${esc(item.description)}</b>$variant$editedTag</td>
              <td class="center">${esc(unitShort.uppercase(Locale.ROOT))}</td>
              <td class="right">${formatQty(item.quantity)}</td>
              <td class="right">${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)}</td>
              <td class="right"><b>${settings.currencySymbol} ${formatMoney(item.subtotal)}</b></td>
            </tr>
            """.trimIndent()
        }.joinToString("\n")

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
            .brand { background: linear-gradient(135deg, #0F4C81, #00A8E8); color: #fff; padding: 14px 18px; border-radius: 10px; width: 58%; }
            .brand h1 { margin: 0 0 4px 0; font-size: 24px; letter-spacing: 1px; }
            .doc-box { border: 2px solid #0F4C81; border-radius: 10px; padding: 12px 16px; width: 34%; text-align: center; }
            .doc-box .ruc { font-weight: bold; font-size: 13px; color: #0F4C81; }
            .doc-box .type { background: #0F4C81; color: #fff; padding: 5px; margin: 8px 0; font-weight: bold; border-radius: 5px; }
            .doc-box .num { font-family: monospace; font-size: 16px; font-weight: bold; }
            .meta { background: #F3F6FA; border: 1px solid #D0DCE7; border-radius: 8px; padding: 12px; margin-bottom: 16px; }
            .meta-grid { display: flex; justify-content: space-between; gap: 16px; }
            table { width: 100%; border-collapse: collapse; margin-bottom: 16px; }
            th { background: #0F4C81; color: #fff; padding: 8px; text-align: left; font-size: 11px; }
            td { border-bottom: 1px solid #E2E8F0; padding: 8px; vertical-align: top; }
            .center { text-align: center; }
            .right { text-align: right; }
            .summary { width: 260px; margin-left: auto; border: 1px solid #D0DCE7; border-radius: 8px; overflow: hidden; }
            .summary-row { display: flex; justify-content: space-between; padding: 7px 12px; border-bottom: 1px solid #E2E8F0; }
            .summary-total { background: #059669; color: #fff; font-weight: bold; font-size: 15px; }
            .footer { margin-top: 28px; text-align: center; color: #52657A; font-size: 11px; border-top: 1px dashed #CBD5E1; padding-top: 10px; }
          </style>
        </head>
        <body>
          <div class="header">
            <div class="brand">
              <h1>${esc(settings.tradeName)}</h1>
              <div>Comercio Minorista, Abarrotes y Ferretería</div>
              <div style="margin-top:6px;font-size:11px">${esc(settings.address)}</div>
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

          <table>
            <thead>
              <tr>
                <th class="center" style="width:32px">#</th>
                <th>DESCRIPCIÓN / VARIANTES</th>
                <th class="center" style="width:65px">UNID.</th>
                <th class="right" style="width:70px">CANT.</th>
                <th class="right" style="width:95px">P. UNIT.</th>
                <th class="right" style="width:105px">SUBTOTAL</th>
              </tr>
            </thead>
            <tbody>$rows</tbody>
          </table>

          <div class="summary">
            <div class="summary-row"><span>Método de Pago</span><span>${esc(payLabel)}</span></div>
            ${if (s.paymentMethod == PaymentMethod.EFECTIVO.name) "<div class='summary-row'><span>Recibido / Vuelto</span><span>${settings.currencySymbol} ${formatMoney(s.amountReceived)} / ${settings.currencySymbol} ${formatMoney(s.changeGiven)}</span></div>" else ""}
            <div class="summary-row summary-total"><span>TOTAL</span><span>${settings.currencySymbol} ${formatMoney(s.totalAmount)}</span></div>
          </div>

          <div class="footer">
            Comprobante generado por ${esc(settings.tradeName)} POS • ${esc(settings.address)}<br>
            ${if (settings.sunatEnabled) "Modo Facturación Electrónica SUNAT habilitado" else "Comprobante de Control Interno — Gracias por su preferencia"}
          </div>
        </body>
        </html>
        """.trimIndent()
    }
}
