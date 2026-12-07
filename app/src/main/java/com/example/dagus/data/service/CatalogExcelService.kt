package com.example.dagus.data.service

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.dagus.data.model.ProductWithDetails
import com.example.dagus.data.model.SunatUnits
import com.example.dagus.data.model.TaxAffectation
import com.example.dagus.data.model.formatEpochDayIso
import com.example.dagus.data.model.parseDateToEpochDay
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ExcelProductRow(
    val rowNumber: Int,
    val barcode: String,
    val name: String,
    val categoryName: String,
    val subcategoryName: String,
    val baseUnitCode: String,
    val costPrice: Double,
    val salePrice: Double,
    val initialStock: Double,
    val minStockAlert: Double,
    val expiryDateIso: String,
    val taxType: String = TaxAffectation.GRAVADO.name
)

data class ExcelImportSummary(
    val createdProducts: Int = 0,
    val updatedProducts: Int = 0,
    val createdCategories: Int = 0,
    val createdSubcategories: Int = 0,
    val createdStockBatches: Int = 0,
    val skippedRows: Int = 0,
    val syncedToCloud: Boolean = false
)

data class ExcelExportOutcome(
    val fileName: String,
    val shareUri: Uri,
    val savedLocationLabel: String,
    val rowCount: Int
)

/**
 * Pure Kotlin standard OOXML (.xlsx) reader & writer compatible with Microsoft Excel,
 * Google Sheets, LibreOffice, and the Web SheetJS exporter/importer.
 * Uses identical column headers to the Web version of DAGUS POS.
 */
object CatalogExcelService {
    const val MIME_TYPE_XLSX =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    val HEADERS = listOf(
        "codigo_barras",
        "nombre",
        "categoria",
        "subcategoria",
        "unidad_base",
        "precio_costo",
        "precio_venta",
        "stock_inicial",
        "stock_minimo",
        "fecha_vencimiento",
        "afectacion_igv"
    )

    private val NUMERIC_COLUMNS = setOf(5, 6, 7, 8)
    private const val MAX_ZIP_ENTRY_BYTES = 12 * 1024 * 1024
    private const val MAX_ROWS = 15_000

    fun buildTemplateTable(): List<List<String>> = listOf(
        HEADERS,
        listOf(
            "7750101000015",
            "Arroz Extra Ejemplo 50kg",
            "Abarrotes",
            "Granos y Cereales",
            "KGM",
            "3.60",
            "4.50",
            "50",
            "20",
            "2027-06-30",
            "EXONERADO"
        ),
        listOf(
            "7750202000104",
            "Codo PVC 1/2 Ejemplo",
            "Ferretería",
            "Gasfitería PVC",
            "NIU",
            "0.90",
            "1.50",
            "40",
            "10",
            "",
            "GRAVADO"
        ),
        listOf(
            "",
            "Instalación y Mantenimiento Ejemplo",
            "Servicios",
            "",
            "ZZ",
            "0.00",
            "35.00",
            "0",
            "0",
            "",
            "GRAVADO"
        )
    )

    fun buildCatalogTable(products: List<ProductWithDetails>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        rows.add(HEADERS)
        products.forEach { item ->
            val primaryVariant = item.variants.firstOrNull { it.isDefault } ?: item.variants.firstOrNull()
            val salePrice = primaryVariant?.salePrice ?: 0.0
            rows.add(
                listOf(
                    item.product.barcode.orEmpty(),
                    item.product.name,
                    item.categoryName,
                    item.subcategoryName.orEmpty(),
                    item.product.baseUnitCode,
                    String.format(Locale.US, "%.2f", item.product.costPrice),
                    String.format(Locale.US, "%.2f", salePrice),
                    if (item.product.isService) "0" else String.format(Locale.US, "%.3f", item.totalBaseStock).trimEnd('0').trimEnd('.'),
                    if (item.product.isService) "0" else String.format(Locale.US, "%.3f", item.product.minStockAlert).trimEnd('0').trimEnd('.'),
                    if (item.product.isService) "" else formatEpochDayIso(item.earliestExpiryEpochDay),
                    TaxAffectation.fromCode(item.product.taxType).name
                )
            )
        }
        return rows
    }

    fun exportToDownloadsAndCache(
        context: Context,
        baseFileName: String,
        table: List<List<String>>
    ): ExcelExportOutcome {
        val bytes = ByteArrayOutputStream().use { baos ->
            writeXlsxToStream(table, baos)
            baos.toByteArray()
        }

        // Always keep a shareable FileProvider copy in cacheDir/exports
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val shareFile = File(exportsDir, baseFileName)
        FileOutputStream(shareFile).use { it.write(bytes) }
        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            shareFile
        )

        var locationLabel = "Guardado para compartir ($baseFileName)"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, baseFileName)
                put(MediaStore.Downloads.MIME_TYPE, MIME_TYPE_XLSX)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val dlUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (dlUri != null) {
                runCatching {
                    resolver.openOutputStream(dlUri)?.use { out -> out.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(dlUri, values, null, null)
                    locationLabel = "Descargas/$baseFileName"
                }
            }
        } else {
            val legacyDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            if (legacyDir != null) {
                runCatching {
                    legacyDir.mkdirs()
                    File(legacyDir, baseFileName).writeBytes(bytes)
                    locationLabel = "Descargas/$baseFileName"
                }
            }
        }

        return ExcelExportOutcome(
            fileName = baseFileName,
            shareUri = shareUri,
            savedLocationLabel = locationLabel,
            rowCount = (table.size - 1).coerceAtLeast(0)
        )
    }

    fun buildShareIntent(uri: Uri, fileName: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE_XLSX
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Catálogo DAGUS POS - $fileName")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Compartir archivo Excel (.xlsx)")
    }

    fun timestampedFileName(prefix: String): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "${prefix}_$stamp.xlsx"
    }

    fun writeXlsxToStream(
        rows: List<List<String>>,
        outputStream: OutputStream,
        sheetName: String = "Catalogo DAGUS"
    ) {
        ZipOutputStream(outputStream).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml(sheetName))
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            writeZipEntry(zip, "xl/styles.xml", STYLES_XML)
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildSheetXml(rows))
        }
    }

    fun readXlsxFromStream(inputStream: InputStream): List<ExcelProductRow> {
        var sharedStringsXml: String? = null
        var sheet1Xml: String? = null

        ZipInputStream(inputStream).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                // Zip Slip safeguard
                if (!entry.isDirectory && !name.contains("..") && !name.startsWith("/")) {
                    when {
                        name.equals("xl/sharedStrings.xml", ignoreCase = true) -> {
                            sharedStringsXml = readBoundedEntryText(zip)
                        }
                        name.equals("xl/worksheets/sheet1.xml", ignoreCase = true) -> {
                            sheet1Xml = readBoundedEntryText(zip)
                        }
                        sheet1Xml == null && name.startsWith("xl/worksheets/sheet", ignoreCase = true) && name.endsWith(".xml", ignoreCase = true) -> {
                            sheet1Xml = readBoundedEntryText(zip)
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val sheetXml = sheet1Xml
            ?: throw IllegalArgumentException("El archivo .xlsx no contiene una hoja de cálculo válida.")

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) }.orEmpty()
        val rawGrid = parseWorksheetRows(sheetXml, sharedStrings)
        if (rawGrid.isEmpty()) {
            throw IllegalArgumentException("La hoja Excel está vacía.")
        }

        val headerRow = rawGrid.first()
        val colIndexByName = mutableMapOf<String, Int>()
        headerRow.forEachIndexed { idx, rawHeader ->
            val key = normalizeHeader(rawHeader)
            if (key.isNotEmpty()) {
                colIndexByName[key] = idx
            }
        }

        // Map headers by canonical name with positional fallback matching the standard 10-column template
        fun col(canonical: String, fallbackIdx: Int): Int =
            colIndexByName[canonical] ?: fallbackIdx

        val idxBarcode = col("codigo_barras", 0)
        val idxName = col("nombre", 1)
        val idxCategory = col("categoria", 2)
        val idxSubcategory = col("subcategoria", 3)
        val idxUnit = col("unidad_base", 4)
        val idxCost = col("precio_costo", 5)
        val idxPrice = col("precio_venta", 6)
        val idxStock = col("stock_inicial", 7)
        val idxMinStock = col("stock_minimo", 8)
        val idxExpiry = col("fecha_vencimiento", 9)
        val idxTaxType = col("afectacion_igv", 10)

        val result = mutableListOf<ExcelProductRow>()
        for (i in 1 until rawGrid.size) {
            val row = rawGrid[i]
            val name = row.getOrNull(idxName)?.trim().orEmpty()
            val barcode = row.getOrNull(idxBarcode)?.trim().orEmpty()
            if (name.isEmpty() && barcode.isEmpty()) continue

            val category = row.getOrNull(idxCategory)?.trim().orEmpty().ifBlank { "General" }
            val subcategory = row.getOrNull(idxSubcategory)?.trim().orEmpty()
            val unitCode = normalizeUnitCode(row.getOrNull(idxUnit).orEmpty())
            val costPrice = parseDoubleCell(row.getOrNull(idxCost)) ?: 0.0
            val salePrice = parseDoubleCell(row.getOrNull(idxPrice)) ?: 0.0
            val initialStock = parseDoubleCell(row.getOrNull(idxStock)) ?: 0.0
            val minStock = parseDoubleCell(row.getOrNull(idxMinStock)) ?: if (unitCode == "ZZ") 0.0 else 10.0
            val expiryIso = normalizeExpiryCell(row.getOrNull(idxExpiry).orEmpty())
            val taxType = TaxAffectation.fromCode(row.getOrNull(idxTaxType)).name

            result.add(
                ExcelProductRow(
                    rowNumber = i + 1,
                    barcode = barcode,
                    name = name,
                    categoryName = category,
                    subcategoryName = subcategory,
                    baseUnitCode = unitCode,
                    costPrice = costPrice.coerceAtLeast(0.0),
                    salePrice = salePrice.coerceAtLeast(0.0),
                    initialStock = initialStock.coerceAtLeast(0.0),
                    minStockAlert = minStock.coerceAtLeast(0.0),
                    expiryDateIso = expiryIso,
                    taxType = taxType
                )
            )
        }
        return result
    }

    internal fun normalizeHeader(raw: String): String =
        raw.trim()
            .lowercase(Locale.ROOT)
            .replace("á", "a")
            .replace("é", "e")
            .replace("í", "i")
            .replace("ó", "o")
            .replace("ú", "u")
            .replace(" ", "_")

    internal fun normalizeUnitCode(raw: String): String {
        val clean = raw.trim().uppercase(Locale.ROOT)
        if (clean.isEmpty()) return "NIU"
        if (SunatUnits.all.any { it.code.equals(clean, ignoreCase = true) }) return clean
        return when (clean) {
            "KG", "KILO", "KILOGRAMO", "KILOGRAMOS" -> "KGM"
            "UND", "UNID", "UNIDAD", "UNIDADES", "PZA", "PIEZA" -> "NIU"
            "ZZ", "SERV", "SERVICIO", "SERVICIOS" -> "ZZ"
            "L", "LT", "LITRO", "LITROS" -> "LTR"
            "SACO", "SACOS" -> "SA"
            "BOLSA", "BOLSAS" -> "BG"
            "ARROBA", "ARROBAS" -> "ARR"
            "GALON", "GALÓN", "GALONES" -> "GLL"
            "CAJA", "CAJAS" -> "BX"
            "DISPLAY" -> "DYP"
            "TIRA", "TIRAS" -> "TIRA"
            "PAQUETE", "PAQUETES", "PAQ" -> "PK"
            "DOCENA", "DOCENAS" -> "DZN"
            else -> clean.take(5)
        }
    }

    internal fun normalizeExpiryCell(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return ""
        // Handle Excel serial date numbers (e.g. 46567 -> YYYY-MM-DD)
        val numeric = clean.toDoubleOrNull()
        if (numeric != null && numeric in 30_000.0..80_000.0) {
            // Excel epoch starts 1899-12-30 due to 1900 leap-year bug
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            cal.clear()
            cal.set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
            cal.add(Calendar.DAY_OF_YEAR, numeric.toInt())
            return String.format(
                Locale.US,
                "%04d-%02d-%02d",
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH)
            )
        }
        val parsedEpoch = parseDateToEpochDay(clean) ?: return ""
        return formatEpochDayIso(parsedEpoch)
    }

    private fun parseDoubleCell(raw: String?): Double? {
        val clean = raw?.trim()?.replace("S/", "")?.replace(",", ".")?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return clean.toDoubleOrNull()
    }

    private fun writeZipEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun readBoundedEntryText(zip: ZipInputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = zip.read(buf)
            if (read <= 0) break
            total += read
            if (total > MAX_ZIP_ENTRY_BYTES) {
                throw IllegalArgumentException("El archivo Excel excede el tamaño máximo permitido.")
            }
            out.write(buf, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun newSafeXmlParser(xml: String): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        return factory.newPullParser().apply {
            setInput(StringReader(xml))
        }
    }

    private fun parseSharedStrings(xml: String): List<String> {
        val strings = mutableListOf<String>()
        val parser = newSafeXmlParser(xml)
        var insideSi = false
        var insideText = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        insideSi = true
                        sb.setLength(0)
                    }
                    "t" -> if (insideSi) insideText = true
                }
                XmlPullParser.TEXT -> if (insideSi && insideText) {
                    sb.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> insideText = false
                    "si" -> {
                        strings.add(sb.toString())
                        insideSi = false
                    }
                }
            }
            event = parser.next()
        }
        return strings
    }

    private fun parseWorksheetRows(xml: String, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = newSafeXmlParser(xml)

        var currentRow = mutableMapOf<Int, String>()
        var currentColIdx = 0
        var inRow = false
        var inCell = false
        var cellType = ""
        var inValue = false
        var inInlineText = false
        val valueBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        if (rows.size >= MAX_ROWS) break
                        inRow = true
                        currentRow = mutableMapOf()
                        currentColIdx = 0
                    }
                    "c" -> if (inRow) {
                        inCell = true
                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                        val ref = parser.getAttributeValue(null, "r")
                        currentColIdx = if (!ref.isNullOrBlank()) columnRefToIndex(ref) else currentColIdx
                        valueBuilder.setLength(0)
                    }
                    "v" -> if (inCell) inValue = true
                    "t" -> if (inCell && cellType == "inlineStr") inInlineText = true
                }
                XmlPullParser.TEXT -> if (inValue || inInlineText) {
                    valueBuilder.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> if (inCell) {
                        val rawVal = valueBuilder.toString()
                        val resolved = when (cellType) {
                            "s" -> {
                                val idx = rawVal.trim().toIntOrNull()
                                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                            }
                            else -> rawVal
                        }
                        currentRow[currentColIdx] = resolved
                        currentColIdx++
                        inCell = false
                    }
                    "row" -> if (inRow) {
                        val maxCol = (currentRow.keys.maxOrNull() ?: -1)
                        if (maxCol >= 0) {
                            val rowList = MutableList(maxCol + 1) { idx -> currentRow[idx].orEmpty() }
                            rows.add(rowList)
                        }
                        inRow = false
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnRefToIndex(cellRef: String): Int {
        var idx = 0
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                idx = idx * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                idx = idx * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (idx - 1).coerceAtLeast(0)
    }

    private fun indexToColLetters(index: Int): String {
        val sb = StringBuilder()
        var n = index + 1
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun buildSheetXml(rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
                """<cols>""" +
                """<col min="1" max="1" width="18" customWidth="1"/>""" +
                """<col min="2" max="2" width="32" customWidth="1"/>""" +
                """<col min="3" max="4" width="18" customWidth="1"/>""" +
                """<col min="5" max="9" width="14" customWidth="1"/>""" +
                """<col min="10" max="11" width="18" customWidth="1"/>""" +
                """</cols><sheetData>"""
        )

        rows.forEachIndexed { rIdx, row ->
            val excelRow = rIdx + 1
            sb.append("<row r=\"").append(excelRow).append("\">")
            row.forEachIndexed { cIdx, cellValue ->
                val ref = "${indexToColLetters(cIdx)}$excelRow"
                val style = if (rIdx == 0) " s=\"1\"" else ""
                val asNum = if (rIdx > 0 && cIdx in NUMERIC_COLUMNS) cellValue.trim().toDoubleOrNull() else null
                if (asNum != null) {
                    sb.append("<c r=\"").append(ref).append("\" t=\"n\"><v>")
                        .append(cellValue.trim())
                        .append("</v></c>")
                } else {
                    sb.append("<c r=\"").append(ref).append("\"").append(style)
                        .append(" t=\"inlineStr\"><is><t>")
                        .append(escapeXml(cellValue))
                        .append("</t></is></c>")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun buildWorkbookXml(sheetName: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<sheets><sheet name="${escapeXml(sheetName.take(31))}" sheetId="1" r:id="rId1"/></sheets>""" +
            """</workbook>"""

    private const val CONTENT_TYPES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
            """</Types>"""

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private const val WORKBOOK_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            """</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/package/2006/main">""" +
            """<fonts count="2">""" +
            """<font><sz val="11"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
            """</fonts>""" +
            """<fills count="3">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF0F4C81"/><bgColor indexed="64"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="2">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>""" +
            """</cellXfs>""" +
            """</styleSheet>"""
}
