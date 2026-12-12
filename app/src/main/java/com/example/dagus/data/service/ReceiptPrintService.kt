package com.example.dagus.data.service

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import android.text.TextUtils
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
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
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class ReceiptPrintFormat(val label: String) {
    THERMAL_80MM("Ticket 80mm"),
    SHEET_A4("Hoja A4")
}

data class GeneratedPdfData(
    val bytes: ByteArray,
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val pageCount: Int
)

data class ReceiptPdfResult(
    val fileName: String,
    val format: ReceiptPrintFormat,
    val shareUri: Uri,
    val openUri: Uri,
    val savedLocationLabel: String,
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val byteSize: Int
)

object ReceiptPrintService {
    const val MIME_TYPE_PDF = "application/pdf"
    const val DOWNLOADS_SUBFOLDER = "DAGUS_POS"

    /** 80 mm = 80 / 25.4 * 1000 = 3149.6 mils -> 3150 mils */
    const val THERMAL_80MM_WIDTH_MILS = 3150

    /** 80 mm in PostScript points (72 pt/in): 80 / 25.4 * 72 = 226.77 -> 227 pt */
    const val THERMAL_80MM_WIDTH_PT = 227

    /** Standard ISO A4 in PostScript points (210mm x 297mm at 72 dpi) */
    const val A4_WIDTH_PT = 595
    const val A4_HEIGHT_PT = 842

    // Retained across the active PrintManager preview session so GC does not reclaim the WebView adapter
    private var activeWebView: WebView? = null

    fun localLogoFile(context: Context): File =
        File(File(context.filesDir, "store_logo").apply { mkdirs() }, "logo-comercio.png")

    fun buildPdfFileName(saleWithItems: SaleWithItems): String {
        val raw = saleWithItems.sale.fullNumber.trim().ifBlank { "COMPROBANTE_${saleWithItems.sale.id}" }
        val safe = raw.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "$safe.pdf"
    }

    /**
     * Builds PrintAttributes for Android PrintManager:
     * - Ticket 80mm: custom MediaSize with width = 3150 mils (80mm) and dynamic height, NO_MARGINS, monochrome.
     * - Hoja A4: PrintAttributes.MediaSize.ISO_A4, color.
     */
    fun buildPrintAttributes(
        format: ReceiptPrintFormat,
        thermalHeightMils: Int = 11000
    ): PrintAttributes {
        val builder = PrintAttributes.Builder()
        if (format == ReceiptPrintFormat.THERMAL_80MM) {
            val safeHeightMils = thermalHeightMils.coerceIn(4500, 32000)
            val thermalMedia = PrintAttributes.MediaSize(
                "DAGUS_THERMAL_80MM",
                "Ticket 80mm",
                THERMAL_80MM_WIDTH_MILS,
                safeHeightMils
            )
            builder.setMediaSize(thermalMedia)
            builder.setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            builder.setResolution(PrintAttributes.Resolution("THERMAL_203", "203 dpi", 203, 203))
            builder.setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME)
        } else {
            builder.setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            builder.setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            builder.setResolution(PrintAttributes.Resolution("A4_300", "300 dpi", 300, 300))
            builder.setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        }
        return builder.build()
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun loadStoreLogoBitmap(context: Context, settings: StoreSettingsEntity): Bitmap? {
        val uri = settings.logoUri.trim()

        // 1. Direct Base64 data URI fallback if stored in settings
        if (uri.startsWith("data:image", ignoreCase = true)) {
            val bytes = SupabaseGlobalSettingsService.decodeLogoBase64ToBytes(uri)
            if (bytes != null) {
                val decoded = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                if (decoded != null) return scaleLogoBitmapIfNeeded(decoded)
            }
        }

        // 2. Local cached logo file (synced from DAGUS_GLOBAL_SETTINGS or selected locally)
        val candidateFiles = buildList {
            if (uri.isNotEmpty() &&
                !uri.startsWith("http", ignoreCase = true) &&
                !uri.startsWith("data:", ignoreCase = true)
            ) {
                val cleanPath = uri.substringBefore("?")
                add(File(cleanPath))
            }
            add(localLogoFile(context))
        }
        val file = candidateFiles.firstOrNull { it.exists() && it.length() > 0L } ?: return null
        return runCatching {
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            scaleLogoBitmapIfNeeded(bmp)
        }.getOrNull()
    }

    private fun scaleLogoBitmapIfNeeded(bmp: Bitmap): Bitmap {
        val maxDim = maxOf(bmp.width, bmp.height)
        return if (maxDim > 320) {
            val scale = 320f / maxDim.toFloat()
            val scaled = Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).toInt().coerceAtLeast(1),
                (bmp.height * scale).toInt().coerceAtLeast(1),
                true
            )
            if (scaled !== bmp) bmp.recycle()
            scaled
        } else {
            bmp
        }
    }

    fun loadStoreLogoDataUri(context: Context, settings: StoreSettingsEntity): String? {
        val bmp = loadStoreLogoBitmap(context, settings) ?: return null
        return runCatching {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            bmp.recycle()
            "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    /**
     * Native Android PrintManager dispatch supporting Bluetooth, USB OTG, Wi-Fi and RawBT Print Service.
     * Uses WebView.createPrintDocumentAdapter with custom 80mm (3150 mils) or ISO_A4 PrintAttributes,
     * falling back automatically to a native PdfDocument PrintDocumentAdapter if WebView is unavailable.
     */
    fun printReceipt(
        context: Context,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        format: ReceiptPrintFormat
    ): Result<String> {
        val hostContext = findActivity(context) ?: context
        val printManager = hostContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: return Result.failure(IllegalStateException("Servicio de impresión Android no disponible en este dispositivo."))

        val jobName = "${settings.tradeName}_${saleWithItems.sale.fullNumber}_${format.name}"
        val estimatedThermalHeightMils = if (format == ReceiptPrintFormat.THERMAL_80MM) {
            val measuredPt = measureThermal80mmHeightPt(context, saleWithItems, settings)
            ((measuredPt / 72.0) * 1000.0).roundToInt().coerceIn(4500, 32000)
        } else {
            11693
        }
        val printAttributes = buildPrintAttributes(format, estimatedThermalHeightMils)

        return runCatching {
            val logoDataUri = loadStoreLogoDataUri(hostContext, settings)
            val html = when (format) {
                ReceiptPrintFormat.THERMAL_80MM -> buildThermal80mmHtml(saleWithItems, settings, logoDataUri)
                ReceiptPrintFormat.SHEET_A4 -> buildA4Html(saleWithItems, settings, logoDataUri)
            }

            val webView = WebView(hostContext)
            activeWebView = webView
            var dispatched = false
            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (dispatched) return
                    dispatched = true
                    val adapter = view?.createPrintDocumentAdapter(jobName) ?: return
                    runCatching {
                        printManager.print(jobName, adapter, printAttributes)
                    }
                }
            }
            webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            "Abriendo impresión nativa (${format.label})..."
        }.recoverCatching {
            // Fallback: print native PdfDocument directly via custom PrintDocumentAdapter
            val pdf = generateReceiptPdfBytes(hostContext, saleWithItems, settings, format)
            val adapter = PdfBytesPrintDocumentAdapter(
                fileName = buildPdfFileName(saleWithItems),
                pdfBytes = pdf.bytes,
                pageCount = pdf.pageCount
            )
            printManager.print(jobName, adapter, printAttributes)
            "Abriendo impresión PDF nativa (${format.label})..."
        }
    }

    /**
     * Generates a native Android PDF (PdfDocument) matching the chosen format:
     * - THERMAL_80MM: 80mm width (227 pt) x dynamic height
     * - SHEET_A4: ISO A4 (595 x 842 pt) with multi-page overflow support
     */
    fun generateReceiptPdfBytes(
        context: Context,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        format: ReceiptPrintFormat
    ): GeneratedPdfData {
        val logoBitmap = loadStoreLogoBitmap(context, settings)
        return try {
            when (format) {
                ReceiptPrintFormat.THERMAL_80MM -> renderThermal80mmPdf(saleWithItems, settings, logoBitmap)
                ReceiptPrintFormat.SHEET_A4 -> renderA4Pdf(saleWithItems, settings, logoBitmap)
            }
        } finally {
            logoBitmap?.recycle()
        }
    }

    /**
     * Generates the native PDF, saves it to public Downloads/DAGUS_POS/{SERIE}-{CORRELATIVO}.pdf,
     * and stores a FileProvider-backed copy for instant opening and sharing (WhatsApp / RawBT).
     */
    fun exportReceiptPdf(
        context: Context,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        format: ReceiptPrintFormat
    ): ReceiptPdfResult {
        val fileName = buildPdfFileName(saleWithItems)
        val generated = generateReceiptPdfBytes(context, saleWithItems, settings, format)

        // Always keep a shareable/openable FileProvider copy in cacheDir/exports
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cacheFile = File(exportsDir, fileName)
        FileOutputStream(cacheFile).use { it.write(generated.bytes) }
        val fileProviderUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            cacheFile
        )

        var savedLabel = "Descargas/$DOWNLOADS_SUBFOLDER/$fileName"
        var publicUri: Uri? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBFOLDER"
            // Remove previous copy with same filename in Downloads/DAGUS_POS if owned by this app
            runCatching {
                resolver.delete(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                    arrayOf(fileName, "$relativePath%")
                )
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, MIME_TYPE_PDF)
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val insertedUri = runCatching {
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }.getOrNull()

            if (insertedUri != null) {
                val written = runCatching {
                    resolver.openOutputStream(insertedUri)?.use { out ->
                        out.write(generated.bytes)
                    } ?: error("OutputStream nulo")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)
                if (written) {
                    publicUri = insertedUri
                    savedLabel = "Descargas/$DOWNLOADS_SUBFOLDER/$fileName"
                } else {
                    savedLabel = "Cache/$fileName (listo para abrir/compartir)"
                }
            } else {
                savedLabel = "Cache/$fileName (listo para abrir/compartir)"
            }
        } else {
            val savedLegacy = runCatching {
                @Suppress("DEPRECATION")
                val pubDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    DOWNLOADS_SUBFOLDER
                )
                if (pubDir.exists() || pubDir.mkdirs()) {
                    File(pubDir, fileName).writeBytes(generated.bytes)
                    savedLabel = "Descargas/$DOWNLOADS_SUBFOLDER/$fileName"
                    true
                } else {
                    false
                }
            }.getOrDefault(false)

            if (!savedLegacy) {
                val appDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                if (appDir != null) {
                    runCatching {
                        val sub = File(appDir, DOWNLOADS_SUBFOLDER).apply { mkdirs() }
                        File(sub, fileName).writeBytes(generated.bytes)
                        savedLabel = "Descargas/$DOWNLOADS_SUBFOLDER/$fileName"
                    }
                }
            }
        }

        // FileProvider URI works reliably for both ACTION_VIEW and ACTION_SEND (RawBT / WhatsApp / PDF readers)
        return ReceiptPdfResult(
            fileName = fileName,
            format = format,
            shareUri = fileProviderUri,
            openUri = publicUri ?: fileProviderUri,
            savedLocationLabel = savedLabel,
            pageWidthPt = generated.pageWidthPt,
            pageHeightPt = generated.pageHeightPt,
            byteSize = generated.bytes.size
        )
    }

    fun buildOpenPdfIntent(uri: Uri): Intent {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, MIME_TYPE_PDF)
            clipData = ClipData.newRawUri("Comprobante PDF", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return Intent.createChooser(viewIntent, "Abrir comprobante PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildSharePdfIntent(
        uri: Uri,
        saleWithItems: SaleWithItems,
        format: ReceiptPrintFormat
    ): Intent {
        val s = saleWithItems.sale
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE_PDF
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${s.documentTypeLabel} ${s.fullNumber}")
            putExtra(
                Intent.EXTRA_TEXT,
                "${s.documentTypeLabel} ${s.fullNumber} (${format.label}) — ${s.customerName}"
            )
            clipData = ClipData.newRawUri(s.fullNumber, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Enviar a Ticketera (RawBT) / WhatsApp / Compartir").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    // -------------------------------------------------------------------------
    // Native PdfDocument Rendering — Ticket 80mm (227 pt width, dynamic height)
    // -------------------------------------------------------------------------

    internal fun measureThermal80mmHeightPt(
        context: Context,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity
    ): Int {
        val logoBitmap = loadStoreLogoBitmap(context, settings)
        return try {
            drawThermal80mm(canvas = null, saleWithItems = saleWithItems, settings = settings, logoBitmap = logoBitmap)
                .roundToInt()
                .coerceAtLeast(220)
        } finally {
            logoBitmap?.recycle()
        }
    }

    private fun renderThermal80mmPdf(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        logoBitmap: Bitmap?
    ): GeneratedPdfData {
        val measuredHeight = drawThermal80mm(
            canvas = null,
            saleWithItems = saleWithItems,
            settings = settings,
            logoBitmap = logoBitmap
        ).roundToInt().coerceAtLeast(220)

        return runCatching {
            val pdf = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(THERMAL_80MM_WIDTH_PT, measuredHeight, 1).create()
                val page = pdf.startPage(pageInfo)
                page.canvas.drawColor(Color.WHITE)
                drawThermal80mm(
                    canvas = page.canvas,
                    saleWithItems = saleWithItems,
                    settings = settings,
                    logoBitmap = logoBitmap
                )
                pdf.finishPage(page)

                val out = ByteArrayOutputStream()
                pdf.writeTo(out)
                val bytes = out.toByteArray()
                check(bytes.isNotEmpty()) { "PDF vacío" }
                GeneratedPdfData(
                    bytes = bytes,
                    pageWidthPt = THERMAL_80MM_WIDTH_PT,
                    pageHeightPt = measuredHeight,
                    pageCount = 1
                )
            } finally {
                runCatching { pdf.close() }
            }
        }.getOrElse {
            buildFallbackPdf14(
                saleWithItems = saleWithItems,
                settings = settings,
                pageWidthPt = THERMAL_80MM_WIDTH_PT,
                pageHeightPt = measuredHeight
            )
        }
    }

    private fun drawThermal80mm(
        canvas: Canvas?,
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        logoBitmap: Bitmap?
    ): Float {
        val s = saleWithItems.sale
        val docType = saleWithItems.documentType
        val meta = saleWithItems.notesMetadata
        val tax = saleWithItems.taxBreakdown
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(s.createdAtMillis))
        val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

        // Exact 74mm centered inside 80mm sheet (3mm outer + 2mm inner padding = 5mm ≈ 14.2pt per side)
        val pageW = THERMAL_80MM_WIDTH_PT.toFloat()
        val marginX = 14.2f
        val contentW = pageW - marginX * 2f
        val centerX = pageW / 2f

        val sansNormal = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        // Pure black (#000000) crisp sans-serif typography scaled 1:1 with 13px / 14px / 16-17px
        // (CSS px -> PDF pt = px * 0.75: 13px=9.75pt, 14px=10.5pt, 15px=11.25pt, 17px=12.75pt)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansBold
            textSize = 12.75f // 17px bold
            textAlign = Paint.Align.CENTER
        }
        val docNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansBold
            textSize = 11.25f // 15px bold
            textAlign = Paint.Align.CENTER
        }
        val centerBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansBold
            textSize = 10.5f // 14px bold
            textAlign = Paint.Align.CENTER
        }
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansNormal
            textSize = 9.75f // 13px regular
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansNormal
            textSize = 9.75f // 13px regular
            textAlign = Paint.Align.LEFT
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansBold
            textSize = 10.5f // 14px bold
            textAlign = Paint.Align.LEFT
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansNormal
            textSize = 9.75f // 13px regular
            textAlign = Paint.Align.RIGHT
        }
        val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansBold
            textSize = 10.5f // 14px bold
            textAlign = Paint.Align.RIGHT
        }
        val totalLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansBold
            textSize = 12.75f // 17px bold
            textAlign = Paint.Align.LEFT
        }
        val totalRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansBold
            textSize = 12.75f // 17px bold
            textAlign = Paint.Align.RIGHT
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = sansNormal
            textSize = 9.0f // ~12px readable footer
            textAlign = Paint.Align.CENTER
        }
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = 1.0f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(3.5f, 2.5f), 0f)
        }
        val solidLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = 1.1f
        }

        // 3mm top padding (≈ 8.5pt)
        var y = 8.5f

        fun drawDashedDivider() {
            y += 4.5f
            canvas?.drawLine(marginX, y, pageW - marginX, y, dashPaint)
            y += 6.5f
        }

        fun drawWrappedCenter(text: String, paint: Paint, lineStep: Float) {
            wrapText(text, paint, contentW).forEach { line ->
                y += lineStep
                canvas?.drawText(line, centerX, y, paint)
            }
        }

        fun drawWrappedLeft(text: String, paint: Paint, lineStep: Float) {
            wrapText(text, paint, contentW).forEach { line ->
                y += lineStep
                canvas?.drawText(line, marginX, y, paint)
            }
        }

        fun drawLabeledLine(label: String, value: String) {
            val combined = "$label $value"
            val labelW = bodyBoldPaint.measureText("$label ")
            if (bodyBoldPaint.measureText(label) + bodyPaint.measureText(" $value") <= contentW) {
                y += 13.2f
                canvas?.drawText(label, marginX, y, bodyBoldPaint)
                canvas?.drawText(value, marginX + labelW, y, bodyPaint)
            } else {
                drawWrappedLeft(combined, bodyPaint, 13.2f)
            }
        }

        fun drawKeyValueRow(left: String, right: String, lPaint: Paint, rPaint: Paint, lineStep: Float) {
            y += lineStep
            canvas?.drawText(left, marginX, y, lPaint)
            canvas?.drawText(right, pageW - marginX, y, rPaint)
        }

        // Optional grayscale store logo centered
        if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
            val maxLogoW = 120f
            val maxLogoH = 48f
            val scale = minOf(maxLogoW / logoBitmap.width, maxLogoH / logoBitmap.height, 1f)
            val drawW = logoBitmap.width * scale
            val drawH = logoBitmap.height * scale
            if (canvas != null) {
                val grayPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                }
                val dst = RectF(centerX - drawW / 2f, y, centerX + drawW / 2f, y + drawH)
                canvas.drawBitmap(logoBitmap, null, dst, grayPaint)
            }
            y += drawH + 6f
        }

        // Centered store header (DAGUS, Razón Social, RUC, Dirección)
        drawWrappedCenter(settings.tradeName.uppercase(Locale.ROOT), titlePaint, 16.5f)
        if (settings.razonSocial.isNotBlank() && !settings.razonSocial.equals(settings.tradeName, ignoreCase = true)) {
            drawWrappedCenter(settings.razonSocial, centerBoldPaint, 14.0f)
        }
        drawWrappedCenter("RUC: ${settings.ruc}", centerBoldPaint, 13.8f)
        if (settings.address.isNotBlank()) {
            drawWrappedCenter(settings.address, centerPaint, 13.2f)
        }

        drawDashedDivider()

        // Centered document title & serie-correlativo
        drawWrappedCenter(s.documentTypeLabel, centerBoldPaint, 14.2f)
        drawWrappedCenter(s.fullNumber, docNumberPaint, 15.5f)
        if (docType == PosDocumentType.COTIZACION && meta.validityDays != null) {
            drawWrappedCenter("VALIDEZ: ${meta.validityDays} DÍA(S)", centerBoldPaint, 13.8f)
        }

        drawDashedDivider()

        // Metadata
        drawLabeledLine("FECHA:", dateStr)
        drawLabeledLine("ATENDIDO POR:", s.attendedBy)
        drawLabeledLine("CLIENTE:", s.customerName)
        if (s.customerDocNumber.isNotBlank()) {
            drawLabeledLine("${s.customerDocType}:", s.customerDocNumber)
        }
        if (s.customerAddress.isNotBlank()) {
            drawLabeledLine("DIR:", s.customerAddress)
        }

        // Dispatch guide block
        meta.dispatchGuide?.let { dg ->
            drawDashedDivider()
            drawWrappedLeft("DATOS DE TRASLADO:", bodyBoldPaint, 14.0f)
            drawLabeledLine("MOTIVO:", dg.motivoTraslado)
            if (dg.puntoPartida.isNotBlank()) drawLabeledLine("PARTIDA:", dg.puntoPartida)
            if (dg.puntoLlegada.isNotBlank()) drawLabeledLine("LLEGADA:", dg.puntoLlegada)
            if (dg.placaVehiculo.isNotBlank()) drawLabeledLine("PLACA:", dg.placaVehiculo)
            if (dg.conductorDocLicencia.isNotBlank()) drawLabeledLine("CONDUCTOR:", dg.conductorDocLicencia)
            if (dg.pesoBrutoTotalKgm.isNotBlank()) drawLabeledLine("PESO BRUTO:", "${dg.pesoBrutoTotalKgm} KGM")
        }

        drawDashedDivider()

        // Items table header (14px bold)
        val colUnitPriceX = pageW - marginX - 66f
        y += 11.5f
        canvas?.drawText("CANT", marginX, y, bodyBoldPaint)
        canvas?.drawText("P.UNIT", colUnitPriceX, y, rightBoldPaint)
        canvas?.drawText("SUBTOT", pageW - marginX, y, rightBoldPaint)
        y += 4f
        canvas?.drawLine(marginX, y, pageW - marginX, y, solidLinePaint)
        y += 3f

        // Items
        saleWithItems.items.forEach { item ->
            val unitShort = SunatUnits.byCode(item.unitCode).shortLabel
            val variant = if (!item.variantName.isNullOrBlank()) " (${item.variantName})" else ""
            val editedTag = if (item.isPriceEdited) " [P.Mod]" else ""
            val taxTag = when (TaxAffectation.fromCode(item.taxType)) {
                TaxAffectation.EXONERADO -> " [EXO]"
                TaxAffectation.INAFECTO -> " [INA]"
                TaxAffectation.GRAVADO -> ""
            }
            drawWrappedLeft("${item.description}$variant$editedTag$taxTag", bodyBoldPaint, 13.8f)
            y += 12.6f
            canvas?.drawText("${formatQty(item.quantity)} $unitShort", marginX, y, bodyPaint)
            canvas?.drawText("${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)}", colUnitPriceX, y, rightPaint)
            canvas?.drawText("${settings.currencySymbol} ${formatMoney(item.subtotal)}", pageW - marginX, y, rightBoldPaint)
            y += 3.5f
        }

        drawDashedDivider()

        // Tax breakdown & totals (subtotals 14px bold, TOTAL 17px bold)
        if (tax.opGravada > 0.0) {
            drawKeyValueRow("OP. GRAVADA:", "${settings.currencySymbol} ${formatMoney(tax.opGravada)}", bodyBoldPaint, rightBoldPaint, 14.0f)
            drawKeyValueRow("I.G.V. (18%):", "${settings.currencySymbol} ${formatMoney(tax.igvAmount)}", bodyBoldPaint, rightBoldPaint, 14.0f)
        }
        if (tax.opExonerada > 0.0) {
            drawKeyValueRow("OP. EXONERADA:", "${settings.currencySymbol} ${formatMoney(tax.opExonerada)}", bodyBoldPaint, rightBoldPaint, 14.0f)
        }
        if (tax.opInafecta > 0.0) {
            drawKeyValueRow("OP. INAFECTA:", "${settings.currencySymbol} ${formatMoney(tax.opInafecta)}", bodyBoldPaint, rightBoldPaint, 14.0f)
        }

        y += 3f
        drawKeyValueRow("TOTAL:", "${settings.currencySymbol} ${formatMoney(s.totalAmount)}", totalLeftPaint, totalRightPaint, 17.0f)

        if (docType != PosDocumentType.COTIZACION && docType != PosDocumentType.GUIA_REMISION) {
            drawKeyValueRow("PAGO:", payLabel, bodyBoldPaint, rightPaint, 14.2f)
            if (s.paymentMethod == PaymentMethod.EFECTIVO.name) {
                drawKeyValueRow("RECIBIDO:", "${settings.currencySymbol} ${formatMoney(s.amountReceived)}", bodyPaint, rightPaint, 13.2f)
                drawKeyValueRow("VUELTO:", "${settings.currencySymbol} ${formatMoney(s.changeGiven)}", bodyBoldPaint, rightBoldPaint, 13.8f)
            }
        }

        val manualObs = saleWithItems.manualObservation
        if (manualObs.isNotBlank()) {
            y += 3f
            drawWrappedLeft("Obs: $manualObs", bodyPaint, 13.4f)
        }

        drawDashedDivider()

        // Centered SUNAT CDR / Hash
        if (meta.sunatBilling?.sunatAccepted == true) {
            val cdrText = meta.sunatBilling.cdrDescription.ifBlank { "ACEPTADO POR SUNAT" }
            drawWrappedCenter(cdrText, centerBoldPaint, 13.5f)
            if (meta.sunatBilling.hash.isNotBlank()) {
                drawWrappedCenter("HASH: ${meta.sunatBilling.hash}", footerPaint, 12.0f)
            }
            y += 4f
        }

        // Centered footer
        val footerMsg = when (docType) {
            PosDocumentType.COTIZACION -> "Cotización referencial — Precios sujetos a confirmación"
            PosDocumentType.GUIA_REMISION -> "Documento de control de traslado — ${settings.tradeName}"
            else -> "Documento emitido por ${settings.tradeName} POS"
        }
        drawWrappedCenter(footerMsg, footerPaint, 12.2f)
        drawWrappedCenter("¡Gracias por su preferencia!", centerBoldPaint, 14.0f)

        // Bottom thermal feed margin
        return y + 18f
    }

    // -------------------------------------------------------------------------
    // Native PdfDocument Rendering — ISO A4 (595 x 842 pt, multi-page)
    // -------------------------------------------------------------------------

    private fun renderA4Pdf(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        logoBitmap: Bitmap?
    ): GeneratedPdfData = runCatching {
        renderA4PdfNative(saleWithItems, settings, logoBitmap)
    }.getOrElse {
        buildFallbackPdf14(
            saleWithItems = saleWithItems,
            settings = settings,
            pageWidthPt = A4_WIDTH_PT,
            pageHeightPt = A4_HEIGHT_PT
        )
    }

    private fun renderA4PdfNative(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        logoBitmap: Bitmap?
    ): GeneratedPdfData {
        val s = saleWithItems.sale
        val docType = saleWithItems.documentType
        val meta = saleWithItems.notesMetadata
        val tax = saleWithItems.taxBreakdown
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(s.createdAtMillis))
        val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

        val navy = Color.rgb(15, 76, 129)      // #0F4C81
        val emerald = Color.rgb(5, 150, 105)   // #059669
        val slateBg = Color.rgb(243, 246, 250) // #F3F6FA
        val borderGray = Color.rgb(208, 220, 231)
        val rowDivider = Color.rgb(226, 232, 240)
        val darkText = Color.rgb(13, 27, 42)
        val mutedText = Color.rgb(82, 101, 122)

        val sansNormal = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

        val margin = 36f
        val pageW = A4_WIDTH_PT.toFloat()
        val pageH = A4_HEIGHT_PT.toFloat()
        val contentW = pageW - margin * 2f

        val pdf = PdfDocument()
        var pageNumber = 1
        var currentPage = pdf.startPage(PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, pageNumber).create())
        var canvas = currentPage.canvas
        canvas.drawColor(Color.WHITE)
        var y = margin

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        val whiteTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; typeface = sansBold; textSize = 18f
        }
        val whiteSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; typeface = sansNormal; textSize = 9f
        }
        val whiteBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; typeface = sansBold; textSize = 9.5f
        }
        val navyBoldCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = navy; typeface = sansBold; textSize = 11f; textAlign = Paint.Align.CENTER
        }
        val docNumCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText; typeface = monoBold; textSize = 13f; textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText; typeface = sansNormal; textSize = 9.5f
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText; typeface = sansBold; textSize = 9.5f
        }
        val bodyRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText; typeface = sansNormal; textSize = 9.5f; textAlign = Paint.Align.RIGHT
        }
        val bodyBoldRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText; typeface = sansBold; textSize = 9.5f; textAlign = Paint.Align.RIGHT
        }
        val mutedSmallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedText; typeface = sansNormal; textSize = 8.2f
        }
        val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; typeface = sansBold; textSize = 8.5f
        }
        val tableHeaderRight = Paint(tableHeaderPaint).apply { textAlign = Paint.Align.RIGHT }
        val tableHeaderCenter = Paint(tableHeaderPaint).apply { textAlign = Paint.Align.CENTER }
        val bodyCenterPaint = Paint(bodyPaint).apply { textAlign = Paint.Align.CENTER }

        // 1. Header Brand Box (left 60%) + Document Box (right 37%)
        val headerH = 82f
        val brandW = contentW * 0.60f
        val docBoxX = margin + brandW + 14f
        val docBoxW = pageW - margin - docBoxX

        fillPaint.color = navy
        canvas.drawRoundRect(RectF(margin, y, margin + brandW, y + headerH), 8f, 8f, fillPaint)

        var brandTextX = margin + 14f
        if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
            val boxSize = 58f
            val logoBoxRect = RectF(margin + 12f, y + 12f, margin + 12f + boxSize, y + 12f + boxSize)
            fillPaint.color = Color.WHITE
            canvas.drawRoundRect(logoBoxRect, 6f, 6f, fillPaint)
            val innerPad = 4f
            val avail = boxSize - innerPad * 2f
            val scale = minOf(avail / logoBitmap.width, avail / logoBitmap.height)
            val dw = logoBitmap.width * scale
            val dh = logoBitmap.height * scale
            val dst = RectF(
                logoBoxRect.centerX() - dw / 2f,
                logoBoxRect.centerY() - dh / 2f,
                logoBoxRect.centerX() + dw / 2f,
                logoBoxRect.centerY() + dh / 2f
            )
            canvas.drawBitmap(logoBitmap, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            brandTextX = logoBoxRect.right + 12f
        }

        val brandTextMaxW = (margin + brandW) - brandTextX - 10f
        var by = y + 25f
        canvas.drawText(ellipsize(settings.tradeName, whiteTitlePaint, brandTextMaxW), brandTextX, by, whiteTitlePaint)
        by += 14f
        if (settings.razonSocial.isNotBlank() && !settings.razonSocial.equals(settings.tradeName, ignoreCase = true)) {
            canvas.drawText(ellipsize(settings.razonSocial, whiteBoldPaint, brandTextMaxW), brandTextX, by, whiteBoldPaint)
            by += 12f
        }
        wrapText(settings.address, whiteSubPaint, brandTextMaxW).take(2).forEach { line ->
            canvas.drawText(line, brandTextX, by, whiteSubPaint)
            by += 11f
        }

        // Document RUC / Type / Number box
        val docRect = RectF(docBoxX, y, docBoxX + docBoxW, y + headerH)
        fillPaint.color = Color.WHITE
        canvas.drawRoundRect(docRect, 8f, 8f, fillPaint)
        strokePaint.color = navy
        strokePaint.strokeWidth = 1.6f
        canvas.drawRoundRect(docRect, 8f, 8f, strokePaint)

        val docCenterX = docRect.centerX()
        canvas.drawText("R.U.C. ${settings.ruc}", docCenterX, y + 22f, navyBoldCenter)

        val typeBar = RectF(docBoxX + 10f, y + 30f, docBoxX + docBoxW - 10f, y + 51f)
        fillPaint.color = navy
        canvas.drawRoundRect(typeBar, 4f, 4f, fillPaint)
        val typeLabelPaint = Paint(whiteBoldPaint).apply { textAlign = Paint.Align.CENTER; textSize = 9.2f }
        canvas.drawText(s.documentTypeLabel, docCenterX, y + 44f, typeLabelPaint)

        canvas.drawText(s.fullNumber, docCenterX, y + 70f, docNumCenter)

        y += headerH + 14f

        // 2. Metadata card
        val metaTop = y
        val leftColMaxW = contentW * 0.56f
        val clientLines = wrapText("Cliente: ${s.customerName}", bodyBoldPaint, leftColMaxW)
        val docLine = "Documento: ${s.customerDocType} ${s.customerDocNumber.ifBlank { "-" }}"
        val addrLines = wrapText("Dirección: ${s.customerAddress.ifBlank { "-" }}", bodyPaint, leftColMaxW)
        val leftLineCount = clientLines.size + 1 + addrLines.size
        val metaLinesCount = maxOf(leftLineCount, 4)
        val metaH = 16f + metaLinesCount * 13.5f

        val metaRect = RectF(margin, metaTop, pageW - margin, metaTop + metaH)
        fillPaint.color = slateBg
        canvas.drawRoundRect(metaRect, 6f, 6f, fillPaint)
        strokePaint.color = borderGray
        strokePaint.strokeWidth = 0.8f
        canvas.drawRoundRect(metaRect, 6f, 6f, strokePaint)

        var ly = metaTop + 17f
        clientLines.forEach { line ->
            canvas.drawText(line, margin + 10f, ly, bodyBoldPaint)
            ly += 13.5f
        }
        canvas.drawText(docLine, margin + 10f, ly, bodyPaint)
        ly += 13.5f
        addrLines.forEach { line ->
            canvas.drawText(line, margin + 10f, ly, bodyPaint)
            ly += 13.5f
        }

        var ry = metaTop + 17f
        val rightX = pageW - margin - 10f
        canvas.drawText("Fecha Emisión: $dateStr", rightX, ry, bodyRightPaint); ry += 13.5f
        canvas.drawText("Atendido por: ${s.attendedBy}", rightX, ry, bodyRightPaint); ry += 13.5f
        canvas.drawText("Forma de Pago: $payLabel", rightX, ry, bodyRightPaint); ry += 13.5f
        canvas.drawText("Moneda: Soles (${settings.currencySymbol})", rightX, ry, bodyRightPaint)

        y = metaTop + metaH + 10f

        // Optional Cotización / Guía de Remisión banner
        if (docType == PosDocumentType.COTIZACION) {
            val quoteText = "COTIZACIÓN: Vigencia válida por ${meta.validityDays ?: 7} día(s). No descuenta stock hasta su conversión."
            val qLines = wrapText(quoteText, bodyPaint, contentW - 20f)
            val qH = 14f + qLines.size * 13f
            fillPaint.color = Color.rgb(238, 246, 255)
            canvas.drawRoundRect(RectF(margin, y, pageW - margin, y + qH), 6f, 6f, fillPaint)
            strokePaint.color = Color.rgb(147, 197, 253)
            canvas.drawRoundRect(RectF(margin, y, pageW - margin, y + qH), 6f, 6f, strokePaint)
            var qy = y + 16f
            qLines.forEach { line ->
                canvas.drawText(line, margin + 10f, qy, bodyBoldPaint)
                qy += 13f
            }
            y += qH + 10f
        } else if (docType == PosDocumentType.GUIA_REMISION && meta.dispatchGuide != null) {
            val dg = meta.dispatchGuide
            val dgLines = listOfNotNull(
                "Motivo de Traslado: ${dg.motivoTraslado}",
                "Partida: ${dg.puntoPartida.ifBlank { "-" }}  |  Llegada: ${dg.puntoLlegada.ifBlank { "-" }}",
                "Placa: ${dg.placaVehiculo.ifBlank { "-" }}  |  Conductor: ${dg.conductorDocLicencia.ifBlank { "-" }}  |  Peso: ${dg.pesoBrutoTotalKgm.ifBlank { "-" }} KGM"
            ).flatMap { wrapText(it, bodyPaint, contentW - 20f) }
            val dgH = 16f + dgLines.size * 13f
            fillPaint.color = Color.rgb(240, 253, 244)
            canvas.drawRoundRect(RectF(margin, y, pageW - margin, y + dgH), 6f, 6f, fillPaint)
            strokePaint.color = Color.rgb(134, 239, 172)
            canvas.drawRoundRect(RectF(margin, y, pageW - margin, y + dgH), 6f, 6f, strokePaint)
            var dgy = y + 16f
            dgLines.forEach { line ->
                canvas.drawText(line, margin + 10f, dgy, bodyPaint)
                dgy += 13f
            }
            y += dgH + 10f
        }

        // 3. Items Table
        val colNumX = margin + 14f
        val colDescX = margin + 30f
        val colDescMaxW = 215f
        val colUnitX = margin + 266f
        val colIgvX = margin + 314f
        val colQtyX = margin + 378f
        val colPriceX = margin + 448f
        val colSubX = pageW - margin - 6f

        fun drawTableHeader() {
            fillPaint.color = navy
            canvas.drawRect(margin, y, pageW - margin, y + 22f, fillPaint)
            val ty = y + 14.5f
            canvas.drawText("#", colNumX, ty, tableHeaderCenter)
            canvas.drawText("DESCRIPCIÓN / SERVICIO", colDescX, ty, tableHeaderPaint)
            canvas.drawText("UNID.", colUnitX, ty, tableHeaderCenter)
            canvas.drawText("IGV", colIgvX, ty, tableHeaderCenter)
            canvas.drawText("CANT.", colQtyX, ty, tableHeaderRight)
            canvas.drawText("P. UNIT.", colPriceX, ty, tableHeaderRight)
            canvas.drawText("SUBTOTAL", colSubX, ty, tableHeaderRight)
            y += 24f
        }

        fun startNextPage(withTableHeader: Boolean) {
            pdf.finishPage(currentPage)
            pageNumber += 1
            currentPage = pdf.startPage(PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, pageNumber).create())
            canvas = currentPage.canvas
            canvas.drawColor(Color.WHITE)
            y = margin
            if (withTableHeader) drawTableHeader()
        }

        drawTableHeader()

        saleWithItems.items.forEachIndexed { idx, item ->
            val unitShort = SunatUnits.byCode(item.unitCode).shortLabel.uppercase(Locale.ROOT)
            val taxLabel = TaxAffectation.fromCode(item.taxType).shortLabel
            val descLines = wrapText(item.description, bodyBoldPaint, colDescMaxW)
            val subInfo = listOfNotNull(
                item.variantName?.takeIf { it.isNotBlank() }?.let { "Presentación: $it" },
                if (item.isPriceEdited) "(Precio ajustado)" else null
            ).joinToString(" • ")
            val subLines = if (subInfo.isNotBlank()) wrapText(subInfo, mutedSmallPaint, colDescMaxW) else emptyList()
            val rowH = maxOf(22f, descLines.size * 12f + subLines.size * 10.5f + 8f)

            if (y + rowH > pageH - margin - 30f) {
                startNextPage(withTableHeader = true)
            }

            val baseline = y + 13f
            canvas.drawText("${idx + 1}", colNumX, baseline, bodyCenterPaint)

            var dy = baseline
            descLines.forEach { line ->
                canvas.drawText(line, colDescX, dy, bodyBoldPaint)
                dy += 12f
            }
            subLines.forEach { line ->
                canvas.drawText(line, colDescX, dy, mutedSmallPaint)
                dy += 10.5f
            }

            canvas.drawText(unitShort, colUnitX, baseline, bodyCenterPaint)
            canvas.drawText(taxLabel, colIgvX, baseline, bodyCenterPaint)
            canvas.drawText(formatQty(item.quantity), colQtyX, baseline, bodyRightPaint)
            canvas.drawText("${settings.currencySymbol} ${formatMoney(item.appliedUnitPrice)}", colPriceX, baseline, bodyRightPaint)
            canvas.drawText("${settings.currencySymbol} ${formatMoney(item.subtotal)}", colSubX, baseline, bodyBoldRightPaint)

            y += rowH
            strokePaint.color = rowDivider
            strokePaint.strokeWidth = 0.7f
            canvas.drawLine(margin, y, pageW - margin, y, strokePaint)
        }

        y += 14f

        // 4. Right-aligned SUNAT Totals Summary Box + Footer
        val summaryRows = buildList {
            add("Op. Gravada" to "${settings.currencySymbol} ${formatMoney(tax.opGravada)}")
            add("Op. Exonerada" to "${settings.currencySymbol} ${formatMoney(tax.opExonerada)}")
            add("Op. Inafecta" to "${settings.currencySymbol} ${formatMoney(tax.opInafecta)}")
            add("I.G.V. (18%)" to "${settings.currencySymbol} ${formatMoney(tax.igvAmount)}")
            if (docType != PosDocumentType.COTIZACION && docType != PosDocumentType.GUIA_REMISION) {
                add("Método de Pago" to payLabel)
                if (s.paymentMethod == PaymentMethod.EFECTIVO.name) {
                    add("Recibido / Vuelto" to "${settings.currencySymbol} ${formatMoney(s.amountReceived)} / ${settings.currencySymbol} ${formatMoney(s.changeGiven)}")
                }
            }
        }
        val summaryH = summaryRows.size * 20f + 28f
        val footerNeedH = summaryH + 64f
        if (y + footerNeedH > pageH - margin) {
            startNextPage(withTableHeader = false)
        }

        val summaryW = 240f
        val summaryX = pageW - margin - summaryW
        val summaryRect = RectF(summaryX, y, pageW - margin, y + summaryH)
        fillPaint.color = Color.WHITE
        canvas.drawRoundRect(summaryRect, 6f, 6f, fillPaint)
        strokePaint.color = borderGray
        strokePaint.strokeWidth = 0.9f
        canvas.drawRoundRect(summaryRect, 6f, 6f, strokePaint)

        var sy = y
        summaryRows.forEach { (label, value) ->
            canvas.drawText(label, summaryX + 10f, sy + 13.5f, bodyPaint)
            canvas.drawText(value, pageW - margin - 10f, sy + 13.5f, bodyBoldRightPaint)
            sy += 20f
            strokePaint.color = rowDivider
            canvas.drawLine(summaryX, sy, pageW - margin, sy, strokePaint)
        }

        val totalRect = RectF(summaryX, sy, pageW - margin, sy + 28f)
        fillPaint.color = emerald
        canvas.drawRect(totalRect, fillPaint)
        val totalWhiteLeft = Paint(whiteBoldPaint).apply { textSize = 11f }
        val totalWhiteRight = Paint(whiteBoldPaint).apply { textSize = 12f; textAlign = Paint.Align.RIGHT }
        canvas.drawText("IMPORTE TOTAL", summaryX + 10f, sy + 18f, totalWhiteLeft)
        canvas.drawText("${settings.currencySymbol} ${formatMoney(s.totalAmount)}", pageW - margin - 10f, sy + 18f, totalWhiteRight)

        y = summaryRect.bottom + 14f

        val manualObsA4 = saleWithItems.manualObservation
        if (manualObsA4.isNotBlank()) {
            val obsLines = wrapText("Obs: $manualObsA4", bodyPaint, contentW)
            val obsHeight = obsLines.size * 12f + 10f
            if (y + obsHeight > pageH - margin - 40f) {
                startNextPage(withTableHeader = false)
            }
            obsLines.forEach { line ->
                canvas.drawText(line, margin, y, bodyPaint)
                y += 12f
            }
            y += 6f
        } else {
            y += 6f
        }

        // Footer + SUNAT acceptance note
        strokePaint.color = borderGray
        strokePaint.strokeWidth = 0.8f
        canvas.drawLine(margin, y, pageW - margin, y, strokePaint)
        y += 14f

        val footerCenter = Paint(mutedSmallPaint).apply { textAlign = Paint.Align.CENTER }
        if (meta.sunatBilling?.sunatAccepted == true) {
            val sunatCenter = Paint(bodyBoldPaint).apply {
                color = emerald; textSize = 8.8f; textAlign = Paint.Align.CENTER
            }
            val cdr = meta.sunatBilling.cdrDescription.ifBlank { "ACEPTADO POR SUNAT" }
            val hashSuffix = if (meta.sunatBilling.hash.isNotBlank()) " • Hash: ${meta.sunatBilling.hash}" else ""
            wrapText("$cdr$hashSuffix", sunatCenter, contentW).forEach { line ->
                canvas.drawText(line, pageW / 2f, y, sunatCenter)
                y += 12f
            }
        }
        val footerLine1 = "Comprobante generado por ${settings.tradeName} (${settings.razonSocial}) • ${settings.address}"
        wrapText(footerLine1, footerCenter, contentW).forEach { line ->
            canvas.drawText(line, pageW / 2f, y, footerCenter)
            y += 11f
        }
        val footerLine2 = buildString {
            if (!meta.convertedFromQuote.isNullOrBlank()) {
                append("Generado desde Cotización ${meta.convertedFromQuote} • ")
            }
            append(if (settings.sunatEnabled) "Facturación Electrónica SUNAT (APIsPeru)" else "Gracias por su preferencia")
        }
        canvas.drawText(footerLine2, pageW / 2f, y, footerCenter)

        pdf.finishPage(currentPage)
        val out = ByteArrayOutputStream()
        try {
            pdf.writeTo(out)
        } finally {
            runCatching { pdf.close() }
        }
        val bytes = out.toByteArray()
        check(bytes.isNotEmpty()) { "PDF A4 vacío" }
        return GeneratedPdfData(
            bytes = bytes,
            pageWidthPt = A4_WIDTH_PT,
            pageHeightPt = A4_HEIGHT_PT,
            pageCount = pageNumber
        )
    }

    /**
     * Standards-compliant PDF 1.4 fallback used only when Android's native Skia PdfDocument
     * backend is unavailable (e.g., JVM unit tests or restricted ROMs).
     */
    private fun buildFallbackPdf14(
        saleWithItems: SaleWithItems,
        settings: StoreSettingsEntity,
        pageWidthPt: Int,
        pageHeightPt: Int
    ): GeneratedPdfData {
        val s = saleWithItems.sale
        val lines = buildList {
            add(settings.tradeName)
            if (settings.razonSocial.isNotBlank()) add(settings.razonSocial)
            add("RUC: ${settings.ruc}")
            add("${s.documentTypeLabel} ${s.fullNumber}")
            add("Cliente: ${s.customerName}")
            if (s.customerDocNumber.isNotBlank()) add("${s.customerDocType}: ${s.customerDocNumber}")
            saleWithItems.items.forEach { item ->
                add("${formatQty(item.quantity)} x ${item.description} = ${settings.currencySymbol} ${formatMoney(item.subtotal)}")
            }
            add("TOTAL: ${settings.currencySymbol} ${formatMoney(s.totalAmount)}")
        }
        fun pdfEsc(t: String): String = t
            .replace("\\", "\\\\")
            .replace("(", "\\(")
            .replace(")", "\\)")
            .replace(Regex("[^\\x20-\\x7E]"), " ")

        val contentStream = buildString {
            append("BT\n/F1 9 Tf\n")
            var yPos = pageHeightPt - 24
            lines.forEach { line ->
                if (yPos > 16) {
                    append("12 $yPos Td (${pdfEsc(line)}) Tj\n")
                    append("-12 -$yPos Td\n")
                    yPos -= 12
                }
            }
            append("ET\n")
        }.toByteArray(Charsets.US_ASCII)

        val objects = listOf(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageWidthPt $pageHeightPt] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n",
            "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
            "5 0 obj\n<< /Length ${contentStream.size} >>\nstream\n${String(contentStream, Charsets.US_ASCII)}endstream\nendobj\n"
        )
        val baos = ByteArrayOutputStream()
        fun writeAscii(str: String) = baos.write(str.toByteArray(Charsets.US_ASCII))
        writeAscii("%PDF-1.4\n")
        val offsets = mutableListOf(0)
        objects.forEach { obj ->
            offsets.add(baos.size())
            writeAscii(obj)
        }
        val xrefOffset = baos.size()
        writeAscii("xref\n0 ${objects.size + 1}\n")
        writeAscii("0000000000 65535 f \n")
        offsets.drop(1).forEach { off ->
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", off))
        }
        writeAscii("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return GeneratedPdfData(
            bytes = baos.toByteArray(),
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
            pageCount = 1
        )
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return listOf("")
        val result = mutableListOf<String>()
        clean.split("\n").forEach { paragraph ->
            val words = paragraph.trim().split(Regex("\\s+"))
            var currentLine = ""
            for (word in words) {
                if (word.isEmpty()) continue
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    currentLine = candidate
                } else {
                    if (currentLine.isNotEmpty()) {
                        result.add(currentLine)
                        currentLine = ""
                    }
                    if (paint.measureText(word) <= maxWidth) {
                        currentLine = word
                    } else {
                        // Break long token (e.g. long hash or SKU)
                        var idx = 0
                        while (idx < word.length) {
                            val count = paint.breakText(word, idx, word.length, true, maxWidth, null)
                                .coerceAtLeast(1)
                            result.add(word.substring(idx, idx + count))
                            idx += count
                        }
                    }
                }
            }
            if (currentLine.isNotEmpty()) result.add(currentLine)
        }
        return if (result.isEmpty()) listOf("") else result
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val avail = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(10f)
        val count = paint.breakText(text, true, avail, null).coerceAtLeast(1)
        return text.substring(0, count) + ellipsis
    }

    /**
     * Fallback PrintDocumentAdapter that streams pre-generated native PdfDocument bytes directly
     * to Android PrintManager (Bluetooth, USB OTG, Wi-Fi, RawBT Print Service).
     */
    private class PdfBytesPrintDocumentAdapter(
        private val fileName: String,
        private val pdfBytes: ByteArray,
        private val pageCount: Int
    ) : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(fileName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(pageCount)
                .build()
            callback?.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onWriteCancelled()
                return
            }
            try {
                FileOutputStream(destination?.fileDescriptor).use { out ->
                    out.write(pdfBytes)
                }
                callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback?.onWriteFailed(e.localizedMessage ?: "Error al escribir PDF de impresión")
            }
        }
    }

    // -------------------------------------------------------------------------
    // HTML Templates for WebView.createPrintDocumentAdapter
    // -------------------------------------------------------------------------

    private fun esc(text: String?): String = TextUtils.htmlEncode(text.orEmpty())

    internal fun buildThermal80mmHtml(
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
              <td class="right subtotal">${settings.currencySymbol} ${formatMoney(item.subtotal)}</td>
            </tr>
            """.trimIndent()
        }

        val quoteBlock = if (docType == PosDocumentType.COTIZACION && meta.validityDays != null) {
            """<div><span class="label">VIGENCIA:</span> ${meta.validityDays} días (No descuenta stock)</div>"""
        } else ""

        val dispatchBlock = meta.dispatchGuide?.let { dg ->
            """
            <div class="hr"></div>
            <div class="label">DATOS DE TRASLADO:</div>
            <div><span class="label">MOTIVO:</span> ${esc(dg.motivoTraslado)}</div>
            <div><span class="label">PARTIDA:</span> ${esc(dg.puntoPartida)}</div>
            <div><span class="label">LLEGADA:</span> ${esc(dg.puntoLlegada)}</div>
            ${if (dg.placaVehiculo.isNotBlank()) "<div><span class='label'>PLACA:</span> ${esc(dg.placaVehiculo)}</div>" else ""}
            ${if (dg.conductorDocLicencia.isNotBlank()) "<div><span class='label'>CONDUCTOR:</span> ${esc(dg.conductorDocLicencia)}</div>" else ""}
            ${if (dg.pesoBrutoTotalKgm.isNotBlank()) "<div><span class='label'>PESO BRUTO:</span> ${esc(dg.pesoBrutoTotalKgm)} KGM</div>" else ""}
            """.trimIndent()
        }.orEmpty()

        val taxBreakdownRows = buildString {
            if (tax.opGravada > 0.0) {
                append("""<div class="row subtotal-row"><span>OP. GRAVADA:</span><span>${settings.currencySymbol} ${formatMoney(tax.opGravada)}</span></div>""")
                append("""<div class="row subtotal-row"><span>I.G.V. (18%):</span><span>${settings.currencySymbol} ${formatMoney(tax.igvAmount)}</span></div>""")
            }
            if (tax.opExonerada > 0.0) {
                append("""<div class="row subtotal-row"><span>OP. EXONERADA:</span><span>${settings.currencySymbol} ${formatMoney(tax.opExonerada)}</span></div>""")
            }
            if (tax.opInafecta > 0.0) {
                append("""<div class="row subtotal-row"><span>OP. INAFECTA:</span><span>${settings.currencySymbol} ${formatMoney(tax.opInafecta)}</span></div>""")
            }
        }

        val cashRows = if (docType != PosDocumentType.COTIZACION &&
            docType != PosDocumentType.GUIA_REMISION &&
            s.paymentMethod == PaymentMethod.EFECTIVO.name
        ) {
            """
            <div class="row"><span>RECIBIDO:</span><span>${settings.currencySymbol} ${formatMoney(s.amountReceived)}</span></div>
            <div class="row subtotal-row"><span>VUELTO:</span><span>${settings.currencySymbol} ${formatMoney(s.changeGiven)}</span></div>
            """.trimIndent()
        } else ""

        return """
        <!DOCTYPE html>
        <html lang="es">
        <head>
          <meta charset="UTF-8">
          <style>
            @page { size: 80mm auto; margin: 0; }
            html {
              margin: 0;
              padding: 0;
              width: 80mm;
              background: #FFFFFF;
            }
            body {
              font-family: Arial, Roboto, sans-serif;
              width: 74mm;
              margin: 0 auto;
              padding: 3mm 2mm;
              box-sizing: border-box;
              color: #000000;
              background: #FFFFFF;
              font-size: 13px;
              line-height: 1.35;
              -webkit-print-color-adjust: exact;
            }
            .center { text-align: center; }
            .right { text-align: right; }
            .bold { font-weight: bold; }
            .label { font-size: 14px; font-weight: bold; color: #000000; }
            .logo {
              max-width: 170px;
              max-height: 60px;
              object-fit: contain;
              display: block;
              margin: 0 auto 6px auto;
              filter: grayscale(100%) contrast(150%);
            }
            .title {
              font-size: 17px;
              font-weight: bold;
              letter-spacing: 0.5px;
              color: #000000;
              text-align: center;
            }
            .doc-type {
              font-size: 14px;
              font-weight: bold;
              color: #000000;
              text-align: center;
            }
            .doc-number {
              font-size: 15px;
              font-weight: bold;
              color: #000000;
              text-align: center;
            }
            .hr { border-top: 1.5px dashed #000000; margin: 6px 0; }
            table { width: 100%; border-collapse: collapse; color: #000000; }
            th {
              font-size: 14px;
              font-weight: bold;
              color: #000000;
              padding-bottom: 4px;
            }
            .item-name {
              padding-top: 5px;
              font-size: 14px;
              font-weight: bold;
              color: #000000;
            }
            .item-detail td {
              padding-bottom: 5px;
              font-size: 13px;
              color: #000000;
            }
            .subtotal {
              font-size: 14px;
              font-weight: bold;
              color: #000000;
            }
            .row {
              display: flex;
              justify-content: space-between;
              align-items: baseline;
              margin: 2px 0;
              color: #000000;
            }
            .subtotal-row {
              font-size: 14px;
              font-weight: bold;
              color: #000000;
            }
            .total {
              font-size: 17px;
              font-weight: bold;
              margin-top: 6px;
              color: #000000;
            }
            .obs-block {
              margin-top: 4px;
              max-width: 100%;
              font-size: 13px;
              line-height: 1.35;
              color: #000000;
              overflow-wrap: anywhere;
              word-break: break-word;
              white-space: pre-wrap;
            }
            .sunat-footer {
              text-align: center;
              font-size: 12px;
              color: #000000;
              margin-bottom: 6px;
              word-break: break-all;
            }
            .footer {
              margin-top: 8px;
              font-size: 13px;
              color: #000000;
              text-align: center;
            }
          </style>
        </head>
        <body>
          <div class="center">
            $logoHtml
            <div class="title">${esc(settings.tradeName)}</div>
            ${if (settings.razonSocial.isNotBlank() && !settings.razonSocial.equals(settings.tradeName, ignoreCase = true)) "<div class='label'>${esc(settings.razonSocial)}</div>" else ""}
            <div class="label">RUC: ${esc(settings.ruc)}</div>
            <div>${esc(settings.address)}</div>
          </div>
          <div class="hr"></div>
          <div class="center">
            <div class="doc-type">${esc(s.documentTypeLabel)}</div>
            <div class="doc-number">${esc(s.fullNumber)}</div>
          </div>
          <div class="hr"></div>
          <div><span class="label">FECHA:</span> $dateStr</div>
          <div><span class="label">ATENDIDO POR:</span> ${esc(s.attendedBy)}</div>
          <div><span class="label">CLIENTE:</span> ${esc(s.customerName)}</div>
          ${if (s.customerDocNumber.isNotBlank()) "<div><span class='label'>${esc(s.customerDocType)}:</span> ${esc(s.customerDocNumber)}</div>" else ""}
          ${if (s.customerAddress.isNotBlank()) "<div><span class='label'>DIR:</span> ${esc(s.customerAddress)}</div>" else ""}
          $quoteBlock
          $dispatchBlock
          <div class="hr"></div>
          <table>
            <thead>
              <tr style="border-bottom:1.5px solid #000000;">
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
          ${if (docType != PosDocumentType.COTIZACION && docType != PosDocumentType.GUIA_REMISION) "<div class='row'><span class='label'>PAGO:</span><span>${esc(payLabel)}</span></div>" else ""}
          $cashRows
          ${saleWithItems.manualObservation.takeIf { it.isNotBlank() }?.let { obs -> "<div class='obs-block'><span class='label'>Obs:</span> ${esc(obs)}</div>" } ?: ""}
          <div class="hr"></div>
          ${if (meta.sunatBilling?.sunatAccepted == true) {
            "<div class='sunat-footer'>" +
                (if (meta.sunatBilling.cdrDescription.isNotBlank()) "<div class='bold'>${esc(meta.sunatBilling.cdrDescription)}</div>" else "<div class='bold'>ACEPTADO POR SUNAT</div>") +
                (if (meta.sunatBilling.hash.isNotBlank()) "<div>HASH: ${esc(meta.sunatBilling.hash)}</div>" else "") +
                "</div>"
        } else ""}
          <div class="footer">
            <div>${if (docType == PosDocumentType.COTIZACION) "Cotización referencial — Precios sujetos a confirmación" else "Documento emitido por ${esc(settings.tradeName)} POS"}</div>
            <div class="label">¡Gracias por su preferencia!</div>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    internal fun buildA4Html(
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
            .obs-block { margin-top: 12px; padding: 8px 10px; background: #F8FAFC; border: 1px solid #E2E8F0; border-radius: 6px; font-size: 11px; color: #0F172A; max-width: 100%; overflow-wrap: anywhere; word-break: break-word; white-space: pre-wrap; }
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

          ${saleWithItems.manualObservation.takeIf { it.isNotBlank() }?.let { obs -> "<div class='obs-block'><b>Obs:</b> ${esc(obs)}</div>" } ?: ""}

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
