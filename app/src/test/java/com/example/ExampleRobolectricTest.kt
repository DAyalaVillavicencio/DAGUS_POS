package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import com.example.dagus.data.local.DagusDatabase
import com.example.dagus.data.local.ProductEntity
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.local.SaleEntity
import com.example.dagus.data.local.SaleItemEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.ApisPeruBillingDefaults
import com.example.dagus.data.model.CartItem
import com.example.dagus.data.model.CustomerDocType
import com.example.dagus.data.model.DispatchGuideInfo
import com.example.dagus.data.model.DocumentNotesHelper
import com.example.dagus.data.model.DocumentNotesMetadata
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDocumentType
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.SunatBillingResult
import com.example.dagus.data.model.SunatTaxBreakdown
import com.example.dagus.data.model.SunatTaxCalculator
import com.example.dagus.data.model.TaxAffectation
import com.example.dagus.data.repository.RoomDagusStorageService
import android.print.PrintAttributes
import com.example.dagus.data.service.ApisPeruBillingService
import com.example.dagus.data.service.CatalogExcelService
import com.example.dagus.data.service.ExcelProductRow
import com.example.dagus.data.service.ExternalIntegrationService
import com.example.dagus.data.service.PasswordSecurity
import com.example.dagus.data.service.ReceiptPrintFormat
import com.example.dagus.data.service.ReceiptPrintService
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.dagus.data.service.SupabaseCloudService
import com.example.dagus.data.service.SupabaseConfigResolver
import com.example.dagus.data.service.SupabaseGlobalSettingsService
import com.example.dagus.data.service.SupabaseRealtimeClient
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import org.junit.AfterClass
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
class ExampleRobolectricTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun disableLiveNetwork() {
            SupabaseConfigResolver.disableNetworkForTests = true
        }

        @JvmStatic
        @AfterClass
        fun restoreLiveNetwork() {
            SupabaseConfigResolver.disableNetworkForTests = false
        }
    }

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app launches cleanly on tablet and navigates all 5 modules`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Dagus POS", context.getString(R.string.app_name))

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("login_username_input").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(composeTestRule.onAllNodesWithTag("login_sync_users_button").fetchSemanticsNodes().isNotEmpty())

        composeTestRule.onNodeWithTag("login_username_input").performTextInput("  AdMiN  ")
        composeTestRule.onNodeWithTag("login_password_input").performTextInput("dagus2026")
        composeTestRule.onNodeWithTag("login_submit_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("rail_pos_screen").fetchSemanticsNodes().isNotEmpty()
        }

        // POS search barcode scan button, two-pane cart, AND checkout customer DNI/RUC inputs are visible immediately
        assertTrue(composeTestRule.onAllNodesWithTag("tablet_pos_cart_pane").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("pos_barcode_scan_button").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("customer_doc_input").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("lookup_customer_api_button").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("customer_name_input").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("customer_address_input").fetchSemanticsNodes().isNotEmpty())

        composeTestRule.onNodeWithTag("rail_catalog_screen").performClick()
        composeTestRule.waitForIdle()
        // Catalog Excel menu and search barcode scan buttons are visible for Admin
        assertTrue(composeTestRule.onAllNodesWithTag("catalog_excel_menu_button").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("catalog_search_scan_button").fetchSemanticsNodes().isNotEmpty())

        composeTestRule.onNodeWithTag("rail_stock_screen").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rail_history_screen").performClick()
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithTag("history_pdf_format_80mm").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("history_pdf_format_a4").fetchSemanticsNodes().isNotEmpty())
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("history_download_pdf_NV01-000001").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(composeTestRule.onAllNodesWithTag("history_download_pdf_NV01-000001").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("history_share_pdf_NV01-000001").fetchSemanticsNodes().isNotEmpty())

        // Open receipt modal and verify Ticket 80mm preview + Imprimir, Descargar PDF, and Compartir / RawBT controls
        composeTestRule.onNodeWithTag("history_open_receipt_NV01-000001").performClick()
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithTag("thermal_80mm_preview_card").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("receipt_format_80mm").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("receipt_format_a4").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("print_receipt_button").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("download_pdf_button").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("share_rawbt_pdf_button").fetchSemanticsNodes().isNotEmpty())
        composeTestRule.onNodeWithTag("close_receipt_modal").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("rail_customers_screen").performClick()
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithTag("customers_search_input").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("new_customer_button").fetchSemanticsNodes().isNotEmpty())

        // Tablet direct top-bar Settings gear button is visible and opens Settings cleanly
        assertTrue(composeTestRule.onAllNodesWithTag("tablet_topbar_settings_button").fetchSemanticsNodes().isNotEmpty())
        composeTestRule.onNodeWithTag("tablet_topbar_settings_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithTag("settings_tab_users").fetchSemanticsNodes().isNotEmpty())

        composeTestRule.onNodeWithTag("rail_pos_screen").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rail_settings_screen").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_tab_users").performClick()
        composeTestRule.waitForIdle()

        // Logout returns cleanly to LoginScreen
        composeTestRule.onNodeWithTag("rail_logout_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("login_username_input").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `password hashing fallback matches JCE PBKDF2-HMAC-SHA256 byte-for-byte`() {
        val salt = "0123456789abcdef".toByteArray(Charsets.UTF_8)
        val jceBytes = PasswordSecurity.deriveKey("dagus2026", salt, 2_000, 32)
        val fallbackBytes = PasswordSecurity.deriveKeyHmacFallback(
            "dagus2026".toByteArray(Charsets.UTF_8),
            salt,
            2_000,
            32
        )
        assertArrayEquals(jceBytes, fallbackBytes)

        val hash = PasswordSecurity.hashPassword("dagus2026")
        assertTrue(PasswordSecurity.verifyPassword("dagus2026", hash))
    }

    @Test
    fun `apisperu URL builder and DNI RUC response parser map official payloads accurately`() {
        val service = ExternalIntegrationService()

        val dniUrl = service.buildLookupUrl("", CustomerDocType.DNI, "45891234", "tok123")
        assertEquals("https://dniruc.apisperu.com/api/v1/dni/45891234?token=tok123", dniUrl)

        val rucUrl = service.buildLookupUrl("", CustomerDocType.RUC, "20601234567", "tok123")
        assertEquals("https://dniruc.apisperu.com/api/v1/ruc/20601234567?token=tok123", rucUrl)

        assertNull(service.buildLookupUrl("http://dniruc.apisperu.com/api/v1", CustomerDocType.DNI, "45891234", "tok123"))
        assertNull(service.buildLookupUrl("https://127.0.0.1/api", CustomerDocType.DNI, "45891234", "tok123"))

        val dniJson = """
            {"dni":"45891234","nombres":"CARLOS ALBERTO","apellidoPaterno":"MENDOZA","apellidoMaterno":"QUISPE","direccion":"-"}
        """.trimIndent()
        val dniRes = service.parseApisPeruResponse(dniJson, CustomerDocType.DNI)
        assertTrue(dniRes.success)
        assertEquals("CARLOS ALBERTO MENDOZA QUISPE", dniRes.name)
        assertEquals("", dniRes.address)
        assertFalse(dniRes.fromCache)

        val rucJson = """
            {
              "ruc": "20601234567",
              "razonSocial": "FERRETERIA LUCMA S.A.C.",
              "direccion": "JR. COMERCIO 140",
              "distrito": "LUCMA",
              "provincia": "MARISCAL LUZURIAGA",
              "departamento": "ANCASH",
              "estado": "ACTIVO",
              "condicion": "HABIDO"
            }
        """.trimIndent()
        val rucRes = service.parseApisPeruResponse(rucJson, CustomerDocType.RUC)
        assertTrue(rucRes.success)
        assertEquals("FERRETERIA LUCMA S.A.C.", rucRes.name)
        assertEquals("JR. COMERCIO 140 - LUCMA, MARISCAL LUZURIAGA, ANCASH", rucRes.address)
        assertEquals("ACTIVO", rucRes.sunatEstado)
        assertEquals("HABIDO", rucRes.sunatCondicion)

        // RUC 20 where direccion already includes distrito/provincia/departamento (must not duplicate)
        val rucAlreadyFullJson = """
            {
              "success": true,
              "data": {
                "ruc": "20100047218",
                "razonSocial": "DISTRIBUIDORA NORTE S.A.",
                "direccion": "AV. LARCO 450, MIRAFLORES, LIMA",
                "distrito": "MIRAFLORES",
                "provincia": "LIMA",
                "departamento": "LIMA",
                "estado": "ACTIVO",
                "condicion": "HABIDO"
              }
            }
        """.trimIndent()
        val rucAlreadyFullRes = service.parseApisPeruResponse(rucAlreadyFullJson, CustomerDocType.RUC)
        assertTrue(rucAlreadyFullRes.success)
        assertEquals("DISTRIBUIDORA NORTE S.A.", rucAlreadyFullRes.name)
        assertEquals("AV. LARCO 450, MIRAFLORES, LIMA", rucAlreadyFullRes.address)

        // RUC 10 (persona natural) where SUNAT hides address as "-" (must return empty address, never "-" or lone ubigeo)
        val ruc10HiddenJson = """
            {
              "ruc": "10458912341",
              "razonSocial": "MENDOZA QUISPE CARLOS ALBERTO",
              "direccion": "-",
              "distrito": "LUCMA",
              "provincia": "MARISCAL LUZURIAGA",
              "departamento": "ANCASH",
              "estado": "ACTIVO",
              "condicion": "HABIDO"
            }
        """.trimIndent()
        val ruc10Res = service.parseApisPeruResponse(ruc10HiddenJson, CustomerDocType.RUC)
        assertTrue(ruc10Res.success)
        assertEquals("MENDOZA QUISPE CARLOS ALBERTO", ruc10Res.name)
        assertEquals("", ruc10Res.address)

        val errRes = service.parseApisPeruResponse("""{"success":false,"message":"No se encontraron resultados"}""", CustomerDocType.DNI)
        assertFalse(errRes.success)
        assertEquals("No se encontraron resultados", errRes.errorMessage)
    }

    @Test
    fun `supabase cloud sync, storage bucket URLs, and 7-table realtime channel payloads are valid`() {
        assertEquals(
            "https://demo.supabase.co",
            SupabaseConfigResolver.validateHttpsPublicUrl("https://demo.supabase.co/")
        )
        assertNull(SupabaseConfigResolver.validateHttpsPublicUrl("http://demo.supabase.co"))
        assertNull(SupabaseConfigResolver.validateHttpsPublicUrl("https://192.168.1.5"))

        val cloud = SupabaseCloudService()
        val pubUrl = cloud.buildPublicImageUrl("https://demo.supabase.co", "prod_1.jpg")
        assertEquals("https://demo.supabase.co/storage/v1/object/public/productos-imagenes/prod_1.jpg", pubUrl)

        val prodJson = cloud.productToJson(
            ProductEntity(id = 7, name = "Arroz Extra", categoryId = 1, imageUri = pubUrl),
            listOf(ProductVariantEntity(id = 12, productId = 7, name = "Saco 50 kg", unitCode = "SA", conversionFactor = 50.0, salePrice = 195.0, isDefault = true))
        )
        assertEquals(7L, prodJson.getLong("id"))
        assertEquals(pubUrl, prodJson.getString("image_url"))
        assertEquals(1, prodJson.getJSONArray("variants").length())

        val saleJson = cloud.saleToJson(
            SaleEntity(id = 1, series = "NV01", correlative = 15, fullNumber = "NV01-000015", documentTypeLabel = "NOTA DE VENTA", totalAmount = 48.0, amountReceived = 50.0, changeGiven = 2.0),
            listOf(SaleItemEntity(saleId = 1, productId = 7, variantId = 12, description = "Arroz Extra", variantName = "Arroba", unitCode = "ARR", quantity = 1.0, catalogUnitPrice = 48.0, appliedUnitPrice = 48.0, isPriceEdited = false, isFreeSale = false, conversionFactor = 11.5, subtotal = 48.0))
        )
        assertEquals("NV01-000015", saleJson.getString("full_number"))
        assertEquals(1, saleJson.getJSONArray("items").length())

        val wsUrl = SupabaseRealtimeClient.buildRealtimeWebSocketUrl("https://demo.supabase.co", "anon123")
        assertEquals("wss://demo.supabase.co/realtime/v1/websocket?apikey=anon123&vsn=1.0.0", wsUrl)

        val joinJson = JSONObject(SupabaseRealtimeClient.buildPhxJoinPayload("anon123", "1"))
        assertEquals("phx_join", joinJson.getString("event"))
        val changes = joinJson.getJSONObject("payload").getJSONObject("config").getJSONArray("postgres_changes")
        assertEquals(7, changes.length())

        // Normalize accidental /rest/v1/ suffix & verify default fallback credentials + HTTP/SQL error formatting
        assertEquals(
            "https://dgpykwgblhrfavzdfswa.supabase.co",
            SupabaseConfigResolver.validateHttpsPublicUrl("https://dgpykwgblhrfavzdfswa.supabase.co/rest/v1/")
        )
        val blankSettings = StoreSettingsEntity(supabaseUrl = "", supabaseAnonKey = "")
        val resolvedDefault = SupabaseConfigResolver.resolve(blankSettings)
        assertNotNull(resolvedDefault)
        assertEquals("https://dgpykwgblhrfavzdfswa.supabase.co", resolvedDefault!!.baseUrl)
        assertTrue(resolvedDefault.anonKey.startsWith("eyJ"))
        assertEquals("https://dgpykwgblhrfavzdfswa.supabase.co", SupabaseConfigResolver.defaultDisplayUrl(blankSettings))
        assertTrue(SupabaseConfigResolver.defaultDisplayAnonKey(blankSettings).startsWith("eyJ"))

        val errFormatted = cloud.formatSupabaseHttpError(
            table = "ventas",
            httpCode = 401,
            rawBody = """{"code":"PGRST301","message":"JWT expired","hint":"Re-check anon key"}"""
        )
        assertTrue(errFormatted.contains("ventas"))
        assertTrue(errFormatted.contains("HTTP 401"))
        assertTrue(errFormatted.contains("PGRST301"))
        assertTrue(errFormatted.contains("JWT expired"))
    }

    @Test
    fun `excel xlsx write and read round-trip preserves 11 web columns, IGV affectation, ZZ service unit, and serial dates`() {
        val rows = listOf(
            CatalogExcelService.HEADERS,
            listOf(
                "7759990001112",
                "Fideos Tallarín 500g",
                "Abarrotes",
                "Pastas",
                "KG",
                "2.80",
                "3.80",
                "24",
                "6",
                "2027-08-15",
                "GRAVADO"
            ),
            listOf(
                "7759990002228",
                "Llave Stilson 12\"",
                "Herramientas",
                "Gasfitería",
                "UND",
                "18.50",
                "25.00",
                "10",
                "3",
                "46568", // Excel serial date (2027-06-30)
                "EXONERADO"
            ),
            listOf(
                "",
                "Instalación Eléctrica Domiciliaria",
                "Servicios",
                "Instalación",
                "ZZ",
                "0.00",
                "80.00",
                "0",
                "0",
                "",
                "INAFECTO"
            )
        )

        val baos = ByteArrayOutputStream()
        CatalogExcelService.writeXlsxToStream(rows, baos)
        val parsed = CatalogExcelService.readXlsxFromStream(ByteArrayInputStream(baos.toByteArray()))

        assertEquals(3, parsed.size)
        assertEquals("7759990001112", parsed[0].barcode)
        assertEquals("Fideos Tallarín 500g", parsed[0].name)
        assertEquals("Abarrotes", parsed[0].categoryName)
        assertEquals("Pastas", parsed[0].subcategoryName)
        assertEquals("KGM", parsed[0].baseUnitCode)
        assertEquals(2.80, parsed[0].costPrice, 0.001)
        assertEquals(3.80, parsed[0].salePrice, 0.001)
        assertEquals(24.0, parsed[0].initialStock, 0.001)
        assertEquals(6.0, parsed[0].minStockAlert, 0.001)
        assertEquals("2027-08-15", parsed[0].expiryDateIso)
        assertEquals("GRAVADO", parsed[0].taxType)

        assertEquals("NIU", parsed[1].baseUnitCode)
        assertEquals("2027-06-30", parsed[1].expiryDateIso)
        assertEquals("EXONERADO", parsed[1].taxType)

        assertEquals("ZZ", parsed[2].baseUnitCode)
        assertEquals("INAFECTO", parsed[2].taxType)
    }

    @Test
    fun `importCatalogFromExcelRows creates categories, updates existing products, and creates stock batches`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DagusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val storage = RoomDagusStorageService(db.dagusDao())
            storage.initializeIfNeeded()

            val importRows = listOf(
                // Existing product by barcode -> should update price and add batch
                ExcelProductRow(
                    rowNumber = 2,
                    barcode = "7750101000015",
                    name = "Arroz Extra Finca Perú",
                    categoryName = "Abarrotes",
                    subcategoryName = "Granos y Cereales",
                    baseUnitCode = "KGM",
                    costPrice = 3.75,
                    salePrice = 4.90,
                    initialStock = 30.0,
                    minStockAlert = 25.0,
                    expiryDateIso = "2027-12-31"
                ),
                // Brand new category, subcategory, product, and batch
                ExcelProductRow(
                    rowNumber = 3,
                    barcode = "7758881112223",
                    name = "Galleta Vainilla Paquete x6",
                    categoryName = "Snacks y Galletas",
                    subcategoryName = "Dulces",
                    baseUnitCode = "PK",
                    costPrice = 2.40,
                    salePrice = 3.50,
                    initialStock = 18.0,
                    minStockAlert = 5.0,
                    expiryDateIso = "2027-09-10"
                )
            )

            val summary = storage.importCatalogFromExcelRows(importRows)
            assertEquals(1, summary.createdProducts)
            assertEquals(1, summary.updatedProducts)
            assertEquals(1, summary.createdCategories)
            assertEquals(1, summary.createdSubcategories)
            assertEquals(2, summary.createdStockBatches)
            assertEquals(0, summary.skippedRows)

            val snap = storage.observeSnapshot().first()
            val updatedArroz = snap.products.firstOrNull { it.product.barcode == "7750101000015" }
            assertNotNull(updatedArroz)
            assertEquals(4.90, updatedArroz!!.variants.first { it.isDefault }.salePrice, 0.001)

            val newGalleta = snap.products.firstOrNull { it.product.barcode == "7758881112223" }
            assertNotNull(newGalleta)
            assertEquals("Snacks y Galletas", newGalleta!!.categoryName)
            assertEquals("Dulces", newGalleta.subcategoryName)
            assertEquals(18.0, newGalleta.totalBaseStock, 0.001)
            assertTrue(newGalleta.product.tracksExpiry)
        } finally {
            db.close()
        }
    }

    @Test
    fun `sunat tax calculator computes gravado 18 percent, exonerado, and inafecto breakdown accurately`() {
        val items = listOf(
            CartItem(
                cartKey = "1",
                productId = 1L,
                variantId = 1L,
                description = "Cemento Sol",
                variantName = "Bolsa",
                unitCode = "BG",
                quantity = 2.0,
                catalogUnitPrice = 59.0,
                appliedUnitPrice = 59.0,
                conversionFactor = 1.0,
                taxType = TaxAffectation.GRAVADO
            ),
            CartItem(
                cartKey = "2",
                productId = 2L,
                variantId = 2L,
                description = "Papa Blanca",
                variantName = "Kilo",
                unitCode = "KGM",
                quantity = 5.0,
                catalogUnitPrice = 3.0,
                appliedUnitPrice = 3.0,
                conversionFactor = 1.0,
                taxType = TaxAffectation.EXONERADO
            ),
            CartItem(
                cartKey = "3",
                productId = null,
                variantId = null,
                description = "Trámite / Servicio Inafecto",
                variantName = "Servicio",
                unitCode = "ZZ",
                quantity = 1.0,
                catalogUnitPrice = 20.0,
                appliedUnitPrice = 20.0,
                conversionFactor = 1.0,
                isFreeSale = true,
                isService = true,
                taxType = TaxAffectation.INAFECTO
            )
        )

        val breakdown = SunatTaxCalculator.breakdownFromCart(items)
        // Gravado: 118.0 -> base 100.00 + igv 18.00
        assertEquals(100.00, breakdown.opGravada, 0.001)
        assertEquals(18.00, breakdown.igvAmount, 0.001)
        assertEquals(15.00, breakdown.opExonerada, 0.001)
        assertEquals(20.00, breakdown.opInafecta, 0.001)
        assertEquals(153.00, breakdown.totalAmount, 0.001)
    }

    @Test
    fun `multi-document emission keeps quotes non-deductible, enforces factura RUC, encodes guia metadata, and skips stock for services`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DagusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val storage = RoomDagusStorageService(db.dagusDao())
            storage.initializeIfNeeded()

            // Create a zero-stock service product -> should NOT trigger outOfStock alert
            val initialSnap = storage.observeSnapshot().first()
            val outOfStockBefore = initialSnap.alerts.outOfStockCount
            val catId = initialSnap.categories.first().category.id
            storage.saveProduct(
                product = ProductEntity(
                    name = "Armado de Tablero Eléctrico",
                    categoryId = catId,
                    baseUnitCode = "ZZ",
                    costPrice = 0.0,
                    minStockAlert = 0.0,
                    isService = true,
                    taxType = TaxAffectation.GRAVADO.name
                ),
                variants = listOf(
                    ProductVariantEntity(
                        productId = 0L,
                        name = "Servicio",
                        unitCode = "ZZ",
                        conversionFactor = 1.0,
                        salePrice = 120.0,
                        isDefault = true
                    )
                ),
                initialStockQty = null,
                initialBatchNumber = null,
                initialExpiryEpochDay = null
            )

            val snapBefore = storage.observeSnapshot().first()
            val stockedProduct = snapBefore.products.first { !it.product.isService && it.totalBaseStock >= 10.0 }
            val initialStock = stockedProduct.totalBaseStock
            val serviceProduct = snapBefore.products.first { it.product.isService }
            assertEquals(Double.POSITIVE_INFINITY, serviceProduct.availableStockForVariant(serviceProduct.variants.first()), 0.0)
            assertEquals(com.example.dagus.data.model.StockStatus.OPTIMAL, serviceProduct.stockStatus)
            // Service with 0 stock batches must not increase out-of-stock count
            assertEquals(outOfStockBefore, snapBefore.alerts.outOfStockCount)

            val stockedCart = CartItem(
                cartKey = "P_${stockedProduct.product.id}",
                productId = stockedProduct.product.id,
                variantId = stockedProduct.variants.first().id,
                description = stockedProduct.product.name,
                variantName = stockedProduct.variants.first().name,
                unitCode = stockedProduct.variants.first().unitCode,
                quantity = 2.0,
                catalogUnitPrice = stockedProduct.variants.first().salePrice,
                appliedUnitPrice = stockedProduct.variants.first().salePrice,
                conversionFactor = stockedProduct.variants.first().conversionFactor,
                taxType = TaxAffectation.fromCode(stockedProduct.product.taxType)
            )
            val serviceCart = CartItem(
                cartKey = "S_${serviceProduct.product.id}",
                productId = serviceProduct.product.id,
                variantId = serviceProduct.variants.first().id,
                description = serviceProduct.product.name,
                variantName = "Servicio",
                unitCode = "ZZ",
                quantity = 1.0,
                catalogUnitPrice = 120.0,
                appliedUnitPrice = 120.0,
                conversionFactor = 1.0,
                isService = true,
                taxType = TaxAffectation.GRAVADO
            )

            // 1. COTIZACIÓN (COT1-000001) MUST NOT deduct stock
            val quote = storage.completeSale(
                cartItems = listOf(stockedCart, serviceCart),
                documentType = PosDocumentType.COTIZACION,
                customerDocType = CustomerDocType.DNI,
                customerDocNumber = "44556677",
                customerName = "JUAN PEREZ",
                customerAddress = "LUCMA",
                customerWhatsapp = "",
                paymentMethod = PaymentMethod.EFECTIVO,
                amountReceived = 0.0,
                attendedBy = "Administrador DAGUS",
                validityDays = 10
            )
            assertEquals("COT1-000001", quote.sale.fullNumber)
            assertEquals(10, quote.notesMetadata.validityDays)
            val afterQuoteStock = storage.observeSnapshot().first().products
                .first { it.product.id == stockedProduct.product.id }.totalBaseStock
            assertEquals(initialStock, afterQuoteStock, 0.001)

            // 2. FACTURA without 11-digit RUC must fail validation
            var facturaRejected = false
            try {
                storage.completeSale(
                    cartItems = listOf(stockedCart),
                    documentType = PosDocumentType.FACTURA,
                    customerDocType = CustomerDocType.DNI,
                    customerDocNumber = "12345678",
                    customerName = "INVALIDO",
                    customerAddress = "",
                    customerWhatsapp = "",
                    paymentMethod = PaymentMethod.EFECTIVO,
                    amountReceived = 100.0,
                    attendedBy = "Administrador DAGUS"
                )
            } catch (_: IllegalArgumentException) {
                facturaRejected = true
            }
            assertTrue(facturaRejected)

            // 3. FACTURA with valid 11-digit RUC succeeds on F001-000001 and deducts stock
            val factura = storage.completeSale(
                cartItems = listOf(stockedCart, serviceCart),
                documentType = PosDocumentType.FACTURA,
                customerDocType = CustomerDocType.RUC,
                customerDocNumber = "20601234567",
                customerName = "CONSTRUCTORA LUCMA SAC",
                customerAddress = "PLAZA DE ARMAS",
                customerWhatsapp = "",
                paymentMethod = PaymentMethod.TRANSFERENCIA,
                amountReceived = 0.0,
                attendedBy = "Administrador DAGUS",
                convertedFromQuote = quote.sale.fullNumber
            )
            assertEquals("F001-000001", factura.sale.fullNumber)
            assertEquals("COT1-000001", factura.notesMetadata.convertedFromQuote)
            val expectedDeducted = 2.0 * stockedCart.conversionFactor
            val afterFacturaStock = storage.observeSnapshot().first().products
                .first { it.product.id == stockedProduct.product.id }.totalBaseStock
            assertEquals(initialStock - expectedDeducted, afterFacturaStock, 0.001)

            // 4. GUÍA DE REMISIÓN (T001-000001) with deductStockOnDispatch=false preserves stock and stores guide JSON
            val guia = storage.completeSale(
                cartItems = listOf(stockedCart),
                documentType = PosDocumentType.GUIA_REMISION,
                customerDocType = CustomerDocType.RUC,
                customerDocNumber = "20601234567",
                customerName = "CONSTRUCTORA LUCMA SAC",
                customerAddress = "OBRA KM 5",
                customerWhatsapp = "",
                paymentMethod = PaymentMethod.EFECTIVO,
                amountReceived = 0.0,
                attendedBy = "Administrador DAGUS",
                dispatchGuide = DispatchGuideInfo(
                    motivoTraslado = "Traslado entre establecimientos",
                    puntoPartida = "Plaza de Armas Lucma",
                    puntoLlegada = "Obra Km 5",
                    placaVehiculo = "ABC-123",
                    conductorDocLicencia = "44556677 / Q44556677",
                    pesoBrutoTotalKgm = "45.5"
                ),
                deductStockOnDispatch = false
            )
            assertEquals("T001-000001", guia.sale.fullNumber)
            assertEquals("ABC-123", guia.notesMetadata.dispatchGuide?.placaVehiculo)
            val afterGuiaStock = storage.observeSnapshot().first().products
                .first { it.product.id == stockedProduct.product.id }.totalBaseStock
            assertEquals(afterFacturaStock, afterGuiaStock, 0.001)
        } finally {
            db.close()
        }
    }

    @Test
    fun `preloaded fiscal defaults and apisperu billing URL and token resolution match specification`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DagusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val storage = RoomDagusStorageService(db.dagusDao())
            storage.initializeIfNeeded()
            val settings = storage.observeSnapshot().first().settings

            assertEquals("10324862281", settings.ruc)
            assertEquals("AYALA LOPEZ GERMAN NILO", settings.razonSocial)
            assertEquals("DAGUS", settings.tradeName)
            assertEquals("Plaza de armas s/n - Lucma", settings.address)
            assertEquals("https://facturacion.apisperu.com/api/v1", settings.sunatApiUrl)
            assertEquals(ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN, settings.sunatApiToken)
            assertTrue(settings.sunatEnabled)

            val billing = ApisPeruBillingService()
            assertEquals("https://facturacion.apisperu.com/api/v1", billing.resolveApiBaseUrl(settings))
            assertNull(billing.resolveApiBaseUrl(settings.copy(sunatApiUrl = "http://facturacion.apisperu.com/api/v1")))
            assertNull(billing.resolveApiBaseUrl(settings.copy(sunatApiUrl = "https://192.168.1.10/api/v1")))
            assertEquals(ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN, billing.resolveBillingToken(settings))

            assertTrue(ApisPeruBillingService.shouldSendToSunat(PosDocumentType.BOLETA))
            assertTrue(ApisPeruBillingService.shouldSendToSunat(PosDocumentType.FACTURA))
            assertTrue(ApisPeruBillingService.shouldSendToSunat(PosDocumentType.GUIA_REMISION))
            assertFalse(ApisPeruBillingService.shouldSendToSunat(PosDocumentType.NOTA_VENTA))
            assertFalse(ApisPeruBillingService.shouldSendToSunat(PosDocumentType.COTIZACION))
        } finally {
            db.close()
        }
    }

    @Test
    fun `apisperu billing payload builders and CDR response parser handle invoice, despatch, and errors`() {
        val settings = StoreSettingsEntity(
            tradeName = ApisPeruBillingDefaults.DEFAULT_TRADE_NAME,
            razonSocial = ApisPeruBillingDefaults.DEFAULT_RAZON_SOCIAL,
            ruc = ApisPeruBillingDefaults.DEFAULT_RUC,
            address = ApisPeruBillingDefaults.DEFAULT_ADDRESS,
            sunatEnabled = true,
            sunatApiUrl = ApisPeruBillingDefaults.DEFAULT_SUNAT_API_URL,
            sunatApiToken = ApisPeruBillingDefaults.DEFAULT_SUNAT_API_TOKEN
        )
        val billing = ApisPeruBillingService()

        // Factura 01 with Gravado (10), Exonerado (20), Inafecto (30)
        val facturaSale = SaleWithItems(
            sale = SaleEntity(
                id = 50L,
                series = "F001",
                correlative = 12,
                fullNumber = "F001-000012",
                documentTypeLabel = "FACTURA",
                customerDocType = "RUC",
                customerDocNumber = "20601234567",
                customerName = "CONSTRUCTORA LUCMA SAC",
                customerAddress = "JR. LIMA 210",
                totalAmount = 153.0,
                amountReceived = 153.0,
                changeGiven = 0.0
            ),
            items = listOf(
                SaleItemEntity(
                    saleId = 50L,
                    productId = 1L,
                    variantId = 1L,
                    description = "Cemento Sol",
                    variantName = "Bolsa",
                    unitCode = "BG",
                    quantity = 2.0,
                    catalogUnitPrice = 59.0,
                    appliedUnitPrice = 59.0,
                    isPriceEdited = false,
                    isFreeSale = false,
                    conversionFactor = 1.0,
                    subtotal = 118.0,
                    taxType = TaxAffectation.GRAVADO.name
                ),
                SaleItemEntity(
                    saleId = 50L,
                    productId = 2L,
                    variantId = 2L,
                    description = "Papa Blanca",
                    variantName = null,
                    unitCode = "KGM",
                    quantity = 5.0,
                    catalogUnitPrice = 3.0,
                    appliedUnitPrice = 3.0,
                    isPriceEdited = false,
                    isFreeSale = false,
                    conversionFactor = 1.0,
                    subtotal = 15.0,
                    taxType = TaxAffectation.EXONERADO.name
                ),
                SaleItemEntity(
                    saleId = 50L,
                    productId = null,
                    variantId = null,
                    description = "Trámite Municipal",
                    variantName = "Servicio",
                    unitCode = "ZZ",
                    quantity = 1.0,
                    catalogUnitPrice = 20.0,
                    appliedUnitPrice = 20.0,
                    isPriceEdited = false,
                    isFreeSale = true,
                    conversionFactor = 1.0,
                    subtotal = 20.0,
                    taxType = TaxAffectation.INAFECTO.name
                )
            )
        )

        val invoiceJson = billing.buildInvoicePayloadJson(facturaSale, settings)
        assertEquals("01", invoiceJson.getString("tipoDoc"))
        assertEquals("F001", invoiceJson.getString("serie"))
        assertEquals("12", invoiceJson.getString("correlativo"))
        assertEquals("10324862281", invoiceJson.getJSONObject("company").getString("ruc"))
        assertEquals("AYALA LOPEZ GERMAN NILO", invoiceJson.getJSONObject("company").getString("razonSocial"))
        assertEquals("6", invoiceJson.getJSONObject("client").getString("tipoDoc"))
        assertEquals(100.0, invoiceJson.getDouble("mtoOperGravadas"), 0.001)
        assertEquals(15.0, invoiceJson.getDouble("mtoOperExoneradas"), 0.001)
        assertEquals(20.0, invoiceJson.getDouble("mtoOperInafectas"), 0.001)
        assertEquals(18.0, invoiceJson.getDouble("mtoIGV"), 0.001)
        assertEquals(153.0, invoiceJson.getDouble("mtoImpVenta"), 0.001)

        val details = invoiceJson.getJSONArray("details")
        assertEquals(3, details.length())
        assertEquals("BG", details.getJSONObject(0).getString("unidad"))
        assertEquals(10, details.getJSONObject(0).getInt("tipAfeIgv"))
        assertEquals(20, details.getJSONObject(1).getInt("tipAfeIgv"))
        assertEquals("ZZ", details.getJSONObject(2).getString("unidad"))
        assertEquals(30, details.getJSONObject(2).getInt("tipAfeIgv"))

        // Guía de Remisión 09 payload
        val guiaSale = SaleWithItems(
            sale = SaleEntity(
                id = 51L,
                series = "T001",
                correlative = 3,
                fullNumber = "T001-000003",
                documentTypeLabel = "GUÍA DE REMISIÓN",
                customerDocType = "RUC",
                customerDocNumber = "20601234567",
                customerName = "CONSTRUCTORA LUCMA SAC",
                totalAmount = 118.0,
                amountReceived = 0.0,
                changeGiven = 0.0,
                notes = DocumentNotesHelper.encode(
                    meta = DocumentNotesMetadata(
                        docKind = PosDocumentType.GUIA_REMISION.name,
                        dispatchGuide = DispatchGuideInfo(
                            motivoTraslado = "Venta",
                            puntoPartida = "Plaza de armas s/n - Lucma",
                            puntoLlegada = "Obra Norte Km 4",
                            placaVehiculo = "T1A-908",
                            conductorDocLicencia = "44556677 / Q44556677",
                            pesoBrutoTotalKgm = "120"
                        )
                    ),
                    breakdown = SunatTaxBreakdown(
                        opGravada = 100.0,
                        igvAmount = 18.0,
                        totalAmount = 118.0
                    )
                )
            ),
            items = listOf(facturaSale.items.first())
        )
        val despatchJson = billing.buildDespatchPayloadJson(guiaSale, settings)
        assertEquals("2022", despatchJson.getString("version"))
        assertEquals("09", despatchJson.getString("tipoDoc"))
        assertEquals("T001", despatchJson.getString("serie"))
        assertEquals("01", despatchJson.getJSONObject("envio").getString("codTraslado"))
        assertEquals("T1A-908", despatchJson.getJSONObject("envio").getJSONObject("vehiculo").getString("placa"))
        assertEquals(1, despatchJson.getJSONArray("details").length())

        // Accepted CDR response
        val acceptedJson = """
            {
              "sunatResponse": {
                "success": true,
                "cdrResponse": {
                  "accepted": true,
                  "code": "0",
                  "description": "La Factura numero F001-000012, ha sido aceptada"
                }
              },
              "hash": "abc123XYZ=="
            }
        """.trimIndent()
        val okResult = billing.parseApisPeruBillingResponse(200, acceptedJson)
        assertTrue(okResult.attempted)
        assertTrue(okResult.sunatAccepted)
        assertEquals("La Factura numero F001-000012, ha sido aceptada", okResult.cdrDescription)
        assertEquals("abc123XYZ==", okResult.hash)

        // Rejected / HTTP Error response
        val errJson = """
            {
              "sunatResponse": {
                "success": false,
                "error": {
                  "code": "2010",
                  "message": "El RUC del emisor no esta habilitado"
                }
              }
            }
        """.trimIndent()
        val errResult = billing.parseApisPeruBillingResponse(200, errJson)
        assertTrue(errResult.attempted)
        assertFalse(errResult.sunatAccepted)
        assertTrue(errResult.errorMessage.contains("2010"))
    }

    @Test
    fun `updateSaleSunatResult persists CDR and hash inside ventas notes JSONB without losing existing metadata`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DagusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val storage = RoomDagusStorageService(db.dagusDao())
            storage.initializeIfNeeded()

            val snap = storage.observeSnapshot().first()
            val prod = snap.products.first { !it.product.isService && it.totalBaseStock >= 5.0 }
            val variant = prod.variants.first()
            val boleta = storage.completeSale(
                cartItems = listOf(
                    CartItem(
                        cartKey = "P_${prod.product.id}",
                        productId = prod.product.id,
                        variantId = variant.id,
                        description = prod.product.name,
                        variantName = variant.name,
                        unitCode = variant.unitCode,
                        quantity = 1.0,
                        catalogUnitPrice = variant.salePrice,
                        appliedUnitPrice = variant.salePrice,
                        conversionFactor = variant.conversionFactor,
                        taxType = TaxAffectation.GRAVADO
                    )
                ),
                documentType = PosDocumentType.BOLETA,
                customerDocType = CustomerDocType.DNI,
                customerDocNumber = "44556677",
                customerName = "MARIA LOPEZ",
                customerAddress = "LUCMA",
                customerWhatsapp = "",
                paymentMethod = PaymentMethod.EFECTIVO,
                amountReceived = variant.salePrice,
                attendedBy = "Administrador DAGUS"
            )

            val updated = storage.updateSaleSunatResult(
                saleId = boleta.sale.id,
                sunatResult = SunatBillingResult(
                    attempted = true,
                    sunatAccepted = true,
                    cdrDescription = "La Boleta numero B001-000001, ha sido aceptada",
                    hash = "XYZ987HASH==",
                    errorMessage = "",
                    sentAtMillis = 1_750_000_000_000L
                )
            )
            assertNotNull(updated)
            assertEquals(PosDocumentType.BOLETA, updated!!.documentType)
            assertTrue(updated.notesMetadata.sunatBilling?.sunatAccepted == true)
            assertEquals("XYZ987HASH==", updated.notesMetadata.sunatBilling?.hash)

            val notesJson = JSONObject(updated.sale.notes)
            assertEquals("BOLETA", notesJson.getString("doc_kind"))
            assertTrue(notesJson.getBoolean("sunat_accepted"))
            assertEquals("La Boleta numero B001-000001, ha sido aceptada", notesJson.getString("cdr_description"))
            assertEquals("XYZ987HASH==", notesJson.getString("hash"))
            assertNotNull(notesJson.optJSONObject("sunat_totals"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `customer directory persistence and document-specific DNI RUC address validation work correctly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DagusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val storage = RoomDagusStorageService(db.dagusDao())
            storage.initializeIfNeeded()

            val snap0 = storage.observeSnapshot().first()
            val prod = snap0.products.first { !it.product.isService && it.totalBaseStock >= 10.0 }
            val variant = prod.variants.first()
            val cartItem = CartItem(
                cartKey = "P_${prod.product.id}",
                productId = prod.product.id,
                variantId = variant.id,
                description = prod.product.name,
                variantName = variant.name,
                unitCode = variant.unitCode,
                quantity = 1.0,
                catalogUnitPrice = variant.salePrice,
                appliedUnitPrice = variant.salePrice,
                conversionFactor = variant.conversionFactor,
                taxType = TaxAffectation.GRAVADO
            )

            // 1. Factura with valid 11-digit RUC but blank address MUST fail
            var rejectedBlankAddress = false
            try {
                storage.completeSale(
                    cartItems = listOf(cartItem),
                    documentType = PosDocumentType.FACTURA,
                    customerDocType = CustomerDocType.RUC,
                    customerDocNumber = "20100047218",
                    customerName = "EMPRESA PRUEBA SAC",
                    customerAddress = "   ",
                    customerWhatsapp = "",
                    paymentMethod = PaymentMethod.EFECTIVO,
                    amountReceived = variant.salePrice,
                    attendedBy = "Administrador DAGUS"
                )
            } catch (_: IllegalArgumentException) {
                rejectedBlankAddress = true
            }
            assertTrue("Factura should require non-blank address", rejectedBlankAddress)

            // 2. Boleta without document defaults to CLIENTE VARIOS and succeeds
            val boletaVarios = storage.completeSale(
                cartItems = listOf(cartItem),
                documentType = PosDocumentType.BOLETA,
                customerDocType = CustomerDocType.SIN_DOCUMENTO,
                customerDocNumber = "",
                customerName = "",
                customerAddress = "",
                customerWhatsapp = "",
                paymentMethod = PaymentMethod.EFECTIVO,
                amountReceived = variant.salePrice,
                attendedBy = "Administrador DAGUS"
            )
            assertEquals("B001-000001", boletaVarios.sale.fullNumber)
            assertEquals("CLIENTE VARIOS", boletaVarios.sale.customerName)

            // 3. Nota de Venta with 8-digit DNI succeeds and registers customer in `clientes`
            val nvDni = storage.completeSale(
                cartItems = listOf(cartItem),
                documentType = PosDocumentType.NOTA_VENTA,
                customerDocType = CustomerDocType.DNI,
                customerDocNumber = "45678912",
                customerName = "CARLOS RAMOS DIAZ",
                customerAddress = "JR. LUCMA 101",
                customerWhatsapp = "999111222",
                paymentMethod = PaymentMethod.EFECTIVO,
                amountReceived = variant.salePrice,
                attendedBy = "Administrador DAGUS"
            )
            assertTrue(nvDni.sale.fullNumber.startsWith("NV01-"))
            assertEquals("CARLOS RAMOS DIAZ", nvDni.sale.customerName)

            // 4. Cotización without document succeeds as CLIENTE VARIOS
            val cotVarios = storage.completeSale(
                cartItems = listOf(cartItem),
                documentType = PosDocumentType.COTIZACION,
                customerDocType = CustomerDocType.SIN_DOCUMENTO,
                customerDocNumber = "",
                customerName = "",
                customerAddress = "",
                customerWhatsapp = "",
                paymentMethod = PaymentMethod.EFECTIVO,
                amountReceived = 0.0,
                attendedBy = "Administrador DAGUS"
            )
            assertEquals("COT1-000001", cotVarios.sale.fullNumber)
            assertEquals("CLIENTE VARIOS", cotVarios.sale.customerName)

            // 5. Verify registered customer is exposed in snapshot and deleteCustomer removes it
            val customersAfterSale = storage.observeSnapshot().first().customers
            assertTrue(customersAfterSale.any { it.docNumber == "45678912" && it.fullName == "CARLOS RAMOS DIAZ" })

            storage.deleteCustomer("45678912")
            val customersAfterDelete = storage.observeSnapshot().first().customers
            assertFalse(customersAfterDelete.any { it.docNumber == "45678912" })
        } finally {
            db.close()
        }
    }

    @Test
    fun `native print attributes and PdfDocument export support 80mm dynamic height and ISO A4 in Downloads DAGUS_POS`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = StoreSettingsEntity(
            tradeName = "DAGUS",
            razonSocial = "AYALA LOPEZ GERMAN NILO",
            ruc = "10324862281",
            address = "Plaza de armas s/n - Lucma"
        )

        // 1. PrintAttributes validation: 80mm = 3150 mils, A4 = ISO_A4
        val thermalAttrs = ReceiptPrintService.buildPrintAttributes(ReceiptPrintFormat.THERMAL_80MM, 8500)
        assertEquals(3150, thermalAttrs.mediaSize?.widthMils)
        assertEquals(8500, thermalAttrs.mediaSize?.heightMils)
        assertEquals(PrintAttributes.Margins.NO_MARGINS, thermalAttrs.minMargins)

        val a4Attrs = ReceiptPrintService.buildPrintAttributes(ReceiptPrintFormat.SHEET_A4)
        assertEquals(PrintAttributes.MediaSize.ISO_A4, a4Attrs.mediaSize)

        fun buildSale(itemCount: Int) = SaleWithItems(
            sale = SaleEntity(
                id = 77L,
                series = "F001",
                correlative = 25,
                fullNumber = "F001-000025",
                documentTypeLabel = "FACTURA",
                customerDocType = "RUC",
                customerDocNumber = "20100047218",
                customerName = "EMPRESA LUCMA SAC",
                customerAddress = "JR. COMERCIO 120 - LUCMA",
                paymentMethod = PaymentMethod.EFECTIVO.name,
                totalAmount = itemCount * 10.0,
                amountReceived = itemCount * 10.0,
                changeGiven = 0.0
            ),
            items = (1..itemCount).map { i ->
                SaleItemEntity(
                    saleId = 77L,
                    productId = i.toLong(),
                    variantId = i.toLong(),
                    description = "Producto Ferretería #$i",
                    variantName = "Unidad",
                    unitCode = "NIU",
                    quantity = 1.0,
                    catalogUnitPrice = 10.0,
                    appliedUnitPrice = 10.0,
                    isPriceEdited = false,
                    isFreeSale = false,
                    conversionFactor = 1.0,
                    subtotal = 10.0,
                    taxType = TaxAffectation.GRAVADO.name
                )
            }
        )

        val shortSale = buildSale(2)
        val longSale = buildSale(12)
        assertEquals("F001-000025.pdf", ReceiptPrintService.buildPdfFileName(shortSale))

        // 2. Native PdfDocument Ticket 80mm: exact 227pt width & dynamic height growing with items
        val short80mm = ReceiptPrintService.generateReceiptPdfBytes(context, shortSale, settings, ReceiptPrintFormat.THERMAL_80MM)
        val long80mm = ReceiptPrintService.generateReceiptPdfBytes(context, longSale, settings, ReceiptPrintFormat.THERMAL_80MM)
        assertEquals(ReceiptPrintService.THERMAL_80MM_WIDTH_PT, short80mm.pageWidthPt)
        assertEquals(ReceiptPrintService.THERMAL_80MM_WIDTH_PT, long80mm.pageWidthPt)
        assertTrue("80mm PDF height should grow dynamically with more items", long80mm.pageHeightPt > short80mm.pageHeightPt)
        assertTrue("80mm PDF bytes should not be empty", short80mm.bytes.isNotEmpty())

        // 3. Native PdfDocument ISO A4: 595 x 842 pt
        val a4Pdf = ReceiptPrintService.generateReceiptPdfBytes(context, shortSale, settings, ReceiptPrintFormat.SHEET_A4)
        assertEquals(ReceiptPrintService.A4_WIDTH_PT, a4Pdf.pageWidthPt)
        assertEquals(ReceiptPrintService.A4_HEIGHT_PT, a4Pdf.pageHeightPt)
        assertTrue("A4 PDF bytes should not be empty", a4Pdf.bytes.isNotEmpty())

        // 4. Export saves to Downloads/DAGUS_POS & provides valid Open and Share/RawBT intents
        val exported = ReceiptPrintService.exportReceiptPdf(context, shortSale, settings, ReceiptPrintFormat.THERMAL_80MM)
        assertEquals("F001-000025.pdf", exported.fileName)
        assertNotNull(exported.shareUri)
        assertTrue(exported.byteSize > 0)

        val openChooser = ReceiptPrintService.buildOpenPdfIntent(exported.shareUri)
        assertEquals(android.content.Intent.ACTION_CHOOSER, openChooser.action)
        val shareChooser = ReceiptPrintService.buildSharePdfIntent(exported.shareUri, shortSale, ReceiptPrintFormat.THERMAL_80MM)
        assertEquals(android.content.Intent.ACTION_CHOOSER, shareChooser.action)

        // 5. Ticket 80mm HTML layout (74mm centered inside 80mm) & crisp sans-serif pure-black typography
        val thermalHtml = ReceiptPrintService.buildThermal80mmHtml(shortSale, settings, null)
        assertTrue(thermalHtml.contains("width: 74mm"))
        assertTrue(thermalHtml.contains("margin: 0 auto"))
        assertTrue(thermalHtml.contains("padding: 3mm 2mm"))
        assertTrue(thermalHtml.contains("box-sizing: border-box"))
        assertTrue(thermalHtml.contains("Arial, Roboto, sans-serif"))
        assertTrue(thermalHtml.contains("#000000"))
        assertTrue(thermalHtml.contains("font-size: 13px"))
        assertTrue(thermalHtml.contains("line-height: 1.35"))
        assertTrue(thermalHtml.contains("font-size: 14px"))
        assertTrue(thermalHtml.contains("font-size: 17px"))
        assertTrue(thermalHtml.contains("text-align: center"))
    }

    @Test
    fun `sunat catalog 03 unit normalization prevents error 2936 on new sales, retries, and despatch guides`() {
        // 1. Direct helper tests
        assertEquals("ZZ", ApisPeruBillingService.normalizeSunatUnitCode("NIU", isService = true))
        assertEquals("ZZ", ApisPeruBillingService.normalizeSunatUnitCode("ARR", isService = true))
        assertEquals("ZZ", ApisPeruBillingService.normalizeSunatUnitCode("", isService = true))

        for (valid in listOf("NIU", "ZZ", "KGM", "GRM", "LTR", "MLT", "MTR", "BX", "BG", "PK", "DZN", "SET", "GLL", "TNE")) {
            assertEquals(valid, ApisPeruBillingService.normalizeSunatUnitCode(valid.lowercase(), isService = false))
        }

        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode("UND"))
        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode("UN"))
        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode("PZA"))
        assertEquals("KGM", ApisPeruBillingService.normalizeSunatUnitCode("KG"))
        assertEquals("KGM", ApisPeruBillingService.normalizeSunatUnitCode("KILO"))
        assertEquals("LTR", ApisPeruBillingService.normalizeSunatUnitCode("LT"))
        assertEquals("LTR", ApisPeruBillingService.normalizeSunatUnitCode("LITRO"))
        assertEquals("BX", ApisPeruBillingService.normalizeSunatUnitCode("CAJA"))
        assertEquals("PK", ApisPeruBillingService.normalizeSunatUnitCode("BOLSA"))
        assertEquals("PK", ApisPeruBillingService.normalizeSunatUnitCode("PAQ"))
        assertEquals("ZZ", ApisPeruBillingService.normalizeSunatUnitCode("SERV"))
        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode("ARR"))
        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode("SA"))
        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode("TIRA"))
        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode("DYP"))
        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode(""))
        assertEquals("NIU", ApisPeruBillingService.normalizeSunatUnitCode("DESCONOCIDO"))

        // 2. Catalog selector only contains official SUNAT Catalog 03 codes
        val catalogCodes = com.example.dagus.data.model.SunatUnits.all.map { it.code }
        assertTrue(catalogCodes.containsAll(listOf("NIU", "KGM", "LTR", "BX", "PK", "BG", "DZN", "ZZ")))
        assertTrue(catalogCodes.all { it in com.example.dagus.data.model.SunatUnits.VALID_SUNAT_CATALOG_03_CODES })
        assertFalse("ARR" in catalogCodes)
        assertFalse("SA" in catalogCodes)
        assertFalse("TIRA" in catalogCodes)
        assertFalse("DYP" in catalogCodes)

        // 3. Invoice & Despatch payload builders normalize legacy/invalid unit codes (including on retry)
        val settings = StoreSettingsEntity(
            tradeName = "DAGUS",
            razonSocial = "AYALA LOPEZ GERMAN NILO",
            ruc = "10324862281",
            address = "Plaza de armas s/n - Lucma"
        )
        val legacySale = SaleWithItems(
            sale = SaleEntity(
                id = 88L,
                series = "B001",
                correlative = 9,
                fullNumber = "B001-000009",
                documentTypeLabel = "BOLETA DE VENTA",
                customerDocType = "DNI",
                customerDocNumber = "44556677",
                customerName = "JUAN PEREZ",
                totalAmount = 148.0,
                amountReceived = 150.0,
                changeGiven = 2.0
            ),
            items = listOf(
                SaleItemEntity(
                    saleId = 88L, productId = 1L, variantId = 2L,
                    description = "Arroz Extra", variantName = "Arroba 11.5 kg",
                    unitCode = "ARR", quantity = 1.0,
                    catalogUnitPrice = 48.0, appliedUnitPrice = 48.0,
                    isPriceEdited = false, isFreeSale = false, conversionFactor = 11.5, subtotal = 48.0
                ),
                SaleItemEntity(
                    saleId = 88L, productId = 2L, variantId = 3L,
                    description = "Azúcar Rubia", variantName = "Por Kilo",
                    unitCode = "KG", quantity = 5.0,
                    catalogUnitPrice = 4.0, appliedUnitPrice = 4.0,
                    isPriceEdited = false, isFreeSale = false, conversionFactor = 1.0, subtotal = 20.0
                ),
                SaleItemEntity(
                    saleId = 88L, productId = 99L, variantId = 99L,
                    description = "Instalación Eléctrica", variantName = "Estándar",
                    unitCode = "UND", quantity = 1.0,
                    catalogUnitPrice = 80.0, appliedUnitPrice = 80.0,
                    isPriceEdited = false, isFreeSale = false, conversionFactor = 1.0, subtotal = 80.0
                )
            )
        )
        val billing = ApisPeruBillingService()
        val invoicePayload = billing.buildInvoicePayloadJson(legacySale, settings, serviceProductIds = setOf(99L))
        val invDetails = invoicePayload.getJSONArray("details")
        assertEquals("NIU", invDetails.getJSONObject(0).getString("unidad"))
        assertEquals("KGM", invDetails.getJSONObject(1).getString("unidad"))
        assertEquals("ZZ", invDetails.getJSONObject(2).getString("unidad"))

        val despatchPayload = billing.buildDespatchPayloadJson(legacySale, settings, serviceProductIds = setOf(99L))
        val dispDetails = despatchPayload.getJSONArray("details")
        assertEquals("NIU", dispDetails.getJSONObject(0).getString("unidad"))
        assertEquals("KGM", dispDetails.getJSONObject(1).getString("unidad"))
        assertEquals("ZZ", dispDetails.getJSONObject(2).getString("unidad"))
    }

    @Test
    fun `global settings service excludes SYSTEM_CONFIG from cash, compresses logo to 260px, and merges Web JSON`() {
        // 1. Exclude SYSTEM_CONFIG / DAGUS_GLOBAL_SETTINGS from cash movements & calculations
        assertTrue(
            SupabaseGlobalSettingsService.isSystemConfigCashMovement(
                type = "SYSTEM_CONFIG",
                concept = "DAGUS_GLOBAL_SETTINGS"
            )
        )
        assertTrue(
            SupabaseGlobalSettingsService.isSystemConfigCashMovement(
                type = "INGRESO",
                concept = "DAGUS_GLOBAL_SETTINGS"
            )
        )
        assertFalse(
            SupabaseGlobalSettingsService.isSystemConfigCashMovement(
                type = "INGRESO",
                concept = "Apertura de caja"
            )
        )

        val rows = listOf(
            Triple("SYSTEM_CONFIG", "DAGUS_GLOBAL_SETTINGS", 0.0),
            Triple("INGRESO", "Venta mostrador", 120.0),
            Triple("EGRESO", "Compra bolsas", 20.0)
        )
        val visible = SupabaseGlobalSettingsService.filterVisibleCashMovements(
            items = rows,
            typeSelector = { it.first },
            conceptSelector = { it.second }
        )
        assertEquals(2, visible.size)
        assertEquals(140.0, visible.sumOf { it.third }, 0.001)

        // 2. Compress wide bitmap (600x300) to <= 260px width preserving aspect ratio (260x130)
        val wideBmp = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888)
        wideBmp.eraseColor(Color.rgb(15, 35, 80))
        val (compressedBytes, dataUri) = SupabaseGlobalSettingsService.compressLogoBitmapToBase64(wideBmp)
        wideBmp.recycle()

        assertTrue(dataUri.startsWith("data:image/"))
        assertTrue(dataUri.contains(";base64,"))
        val decodedBytes = SupabaseGlobalSettingsService.decodeLogoBase64ToBytes(dataUri)
        assertNotNull(decodedBytes)
        assertArrayEquals(compressedBytes, decodedBytes)
        val decodedBmp = BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes!!.size)
        assertNotNull(decodedBmp)
        assertTrue("Scaled logo width must be <= 260px", decodedBmp.width <= 260)
        assertEquals(260, decodedBmp.width)
        assertEquals(130, decodedBmp.height)
        decodedBmp.recycle()

        // 3. Parse Web row & merge Android changes while preserving unknown Web keys & max 2 users
        val webRow = JSONObject().apply {
            put("id", "cfg-row-1")
            put("type", "SYSTEM_CONFIG")
            put("concept", "DAGUS_GLOBAL_SETTINGS")
            put(
                "notes",
                JSONObject().apply {
                    put("webTheme", "corporate-navy")
                    put("logoBase64", dataUri)
                    put(
                        "users",
                        org.json.JSONArray().apply {
                            put(
                                JSONObject().apply {
                                    put("id", "u-admin-1")
                                    put("username", "admin")
                                    put("name", "Germán Ayala")
                                    put("role", "ADMIN")
                                    put("password", "nuevaClave2026")
                                }
                            )
                            put(
                                JSONObject().apply {
                                    put("id", "u-cashier-2")
                                    put("username", "cajero")
                                    put("name", "Caja Lucma")
                                    put("role", "CAJERO")
                                    put("password", "caja2026")
                                }
                            )
                            put(
                                JSONObject().apply {
                                    put("id", "u-extra-3")
                                    put("username", "extra3")
                                    put("name", "Ignorado por limite 2")
                                    put("role", "CAJERO")
                                    put("password", "ignored")
                                }
                            )
                        }
                    )
                }.toString()
            )
        }

        val parsed = SupabaseGlobalSettingsService.parseGlobalSettingsRow(webRow)
        assertNotNull(parsed)
        assertEquals("cfg-row-1", parsed!!.rowId)
        assertEquals("notes", parsed.payloadColumn)
        assertEquals(dataUri, parsed.payload.logoBase64)
        assertEquals(2, parsed.payload.users.size)
        assertEquals("ADMINISTRADOR", parsed.payload.users[0].role)
        assertEquals("nuevaClave2026", parsed.payload.users[0].plainPassword)

        val merged = SupabaseGlobalSettingsService.buildMergedGlobalSettingsJson(
            existingPayload = parsed.payload,
            updateLogo = true,
            newLogoBase64 = dataUri
        )
        assertEquals("corporate-navy", merged.getString("webTheme"))
        assertEquals(dataUri, merged.getString("logo"))
        assertEquals(dataUri, merged.getString("logoBase64"))
        assertEquals(7, SupabaseRealtimeClient.WATCHED_TABLES.size)
    }

    @Test
    fun `remote DAGUS_GLOBAL_SETTINGS logo cache and Web password updates persist offline in Room`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DagusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val tempLogoFile = File(context.cacheDir, "test-dagus-logo-${System.currentTimeMillis()}.png")
        try {
            val storage = RoomDagusStorageService(db.dagusDao(), logoCacheFile = tempLogoFile)
            storage.initializeIfNeeded()

            // 1. Apply remote Base64 logo into local cache & StoreSettingsEntity
            val bmp = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.rgb(20, 90, 140))
            val (_, dataUri) = SupabaseGlobalSettingsService.compressLogoBitmapToBase64(bmp)
            bmp.recycle()

            val settingsBefore = storage.observeSnapshot().first().settings
            val logoApplied = storage.applyRemoteLogoToLocalCache(dataUri, settingsBefore, tempLogoFile)
            assertTrue(logoApplied)
            assertTrue(tempLogoFile.exists())
            assertTrue(tempLogoFile.length() > 0L)

            val settingsAfter = storage.observeSnapshot().first().settings
            assertTrue(settingsAfter.logoUri.startsWith(tempLogoFile.absolutePath))

            // ReceiptPrintService loads the cached logo cleanly (even with ?v= cache-bust query)
            val loadedDataUri = ReceiptPrintService.loadStoreLogoDataUri(context, settingsAfter)
            assertNotNull(loadedDataUri)
            val loadedBytes = SupabaseGlobalSettingsService.decodeLogoBase64ToBytes(loadedDataUri)
            assertNotNull(loadedBytes)
            val loadedForReceipt = BitmapFactory.decodeByteArray(loadedBytes, 0, loadedBytes!!.size)
            assertNotNull(loadedForReceipt)
            assertEquals(260, loadedForReceipt.width)
            loadedForReceipt.recycle()

            // 2. Apply Web-updated user password via DAGUS_GLOBAL_SETTINGS into Room SQLite
            val existingAdmin = storage.observeSnapshot().first().users.first { it.username == "admin" }
            val remoteUsers = listOf(
                com.example.dagus.data.service.GlobalSettingsUserDto(
                    uuid = existingAdmin.uuid,
                    username = "admin",
                    displayName = "Admin Web Sincronizado",
                    role = "ADMIN",
                    plainPassword = "WebPassword99",
                    isActive = true,
                    updatedAtMillis = System.currentTimeMillis() + 60_000L
                )
            )
            val usersApplied = storage.applyGlobalSettingsUsers(remoteUsers, System.currentTimeMillis() + 60_000L)
            assertTrue(usersApplied)

            // Offline login succeeds with new Web password and rejects old default password
            val authNew = storage.authenticateUser("admin", "WebPassword99")
            assertTrue(authNew.isSuccess)
            val authedUser = authNew.getOrThrow()
            assertEquals("Admin Web Sincronizado", authedUser.displayName)
            assertEquals("ADMINISTRADOR", authedUser.role)
            assertTrue(storage.authenticateUser("admin", "dagus2026").isFailure)
        } finally {
            tempLogoFile.delete()
            db.close()
        }
    }

    @Test
    fun `receipt Obs hides technical JSON metadata and wraps manual observations in 80mm and A4`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = StoreSettingsEntity(
            tradeName = "DAGUS",
            razonSocial = "AYALA LOPEZ GERMAN NILO",
            ruc = "10324862281",
            address = "Plaza de armas s/n - Lucma"
        )

        // 1. Technical JSON with no manual note -> Obs: must be completely hidden
        val techOnlyJson = """{"doc_kind":"BOLETA","sunat_totals":{"op_gravada":84.75,"igv_18":15.25,"total":100.0},"sunat_accepted":true,"deduct_stock_on_dispatch":true}"""
        assertEquals("", DocumentNotesHelper.extractManualObservation(techOnlyJson))

        // 2. Technical JSON with user_note or observacion -> extract ONLY manual note
        val withUserNoteJson = """{"doc_kind":"FACTURA","sunat_totals":{"total":50.0},"user_note":"Entregar en puerta lateral antes de las 5pm"}"""
        assertEquals("Entregar en puerta lateral antes de las 5pm", DocumentNotesHelper.extractManualObservation(withUserNoteJson))

        val withObservacionJson = """{"doc_kind":"NOTA_VENTA","sunat_accepted":false,"observacion":"Cliente recoge mañana"}"""
        assertEquals("Cliente recoge mañana", DocumentNotesHelper.extractManualObservation(withObservacionJson))

        // 3. Truncated/malformed technical JSON never leaks raw JSON
        val truncatedTech = """{"doc_kind":"BOLETA","sunat_totals":{"op_gravada":10"""
        assertEquals("", DocumentNotesHelper.extractManualObservation(truncatedTech))

        val baseSale = SaleEntity(
            id = 91L,
            series = "B001",
            correlative = 40,
            fullNumber = "B001-000040",
            documentTypeLabel = "BOLETA DE VENTA",
            customerDocType = "DNI",
            customerDocNumber = "44556677",
            customerName = "LUIS RAMIREZ",
            totalAmount = 100.0,
            amountReceived = 100.0,
            changeGiven = 0.0,
            notes = techOnlyJson
        )
        val item = SaleItemEntity(
            saleId = 91L, productId = 1L, variantId = 1L,
            description = "Arroz Extra", variantName = "Saco", unitCode = "BG",
            quantity = 1.0, catalogUnitPrice = 100.0, appliedUnitPrice = 100.0,
            isPriceEdited = false, isFreeSale = false, conversionFactor = 1.0, subtotal = 100.0
        )

        val saleNoManual = SaleWithItems(sale = baseSale, items = listOf(item))
        val html80NoObs = ReceiptPrintService.buildThermal80mmHtml(saleNoManual, settings, null)
        val htmlA4NoObs = ReceiptPrintService.buildA4Html(saleNoManual, settings, null)
        assertFalse("80mm HTML should not render Obs: for technical-only JSON", html80NoObs.contains("Obs:"))
        assertFalse("80mm HTML should never leak doc_kind", html80NoObs.contains("doc_kind"))
        assertFalse("A4 HTML should not render Obs: for technical-only JSON", htmlA4NoObs.contains("Obs:"))
        assertFalse("A4 HTML should never leak sunat_totals", htmlA4NoObs.contains("sunat_totals"))

        val saleWithManual = SaleWithItems(sale = baseSale.copy(notes = withUserNoteJson), items = listOf(item))
        val html80WithObs = ReceiptPrintService.buildThermal80mmHtml(saleWithManual, settings, null)
        val htmlA4WithObs = ReceiptPrintService.buildA4Html(saleWithManual, settings, null)
        assertTrue(html80WithObs.contains("Obs:"))
        assertTrue(html80WithObs.contains("Entregar en puerta lateral antes de las 5pm"))
        assertTrue(html80WithObs.contains("overflow-wrap: anywhere"))
        assertFalse(html80WithObs.contains("sunat_totals"))
        assertTrue(htmlA4WithObs.contains("Obs:"))
        assertTrue(htmlA4WithObs.contains("Entregar en puerta lateral antes de las 5pm"))

        // Native PDF generation succeeds cleanly with long manual observation
        val longManualSale = SaleWithItems(
            sale = baseSale.copy(notes = """{"doc_kind":"BOLETA","observacion":"Entregar con boleta fisica en almacen secundario calle independencia cuadra cuatro referencia frente a la plaza"}"""),
            items = listOf(item)
        )
        val pdf80 = ReceiptPrintService.generateReceiptPdfBytes(context, longManualSale, settings, ReceiptPrintFormat.THERMAL_80MM)
        val pdfA4 = ReceiptPrintService.generateReceiptPdfBytes(context, longManualSale, settings, ReceiptPrintFormat.SHEET_A4)
        assertTrue(pdf80.bytes.isNotEmpty())
        assertTrue(pdfA4.bytes.isNotEmpty())
    }

    @Test
    fun `tablet login trims username case-insensitively, keeps password exact, and cloud users override default seed`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DagusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val storage = RoomDagusStorageService(db.dagusDao())
            storage.initializeIfNeeded()

            // Offline fallback login trims username & ignores case, but keeps password exact
            assertTrue(storage.authenticateUser("  AdMiN  ", "dagus2026").isSuccess)
            assertTrue(storage.authenticateUser("admin", " dagus2026 ").isFailure)
            assertTrue(storage.authenticateUser("admin", "DAGUS2026").isFailure)

            // Even if remote Web user has an older timestamp than local clock, preferRemote/defaultSeed applies it
            val olderRemoteTs = 1_700_000_000_000L
            val applied = storage.applyGlobalSettingsUsers(
                remoteUsers = listOf(
                    com.example.dagus.data.service.GlobalSettingsUserDto(
                        uuid = "web-admin-uuid",
                        username = "admin",
                        displayName = "Germán Admin",
                        role = "ADMIN",
                        plainPassword = "ClaveWebExacta#1",
                        isActive = true,
                        updatedAtMillis = olderRemoteTs
                    ),
                    com.example.dagus.data.service.GlobalSettingsUserDto(
                        uuid = "web-cajero-uuid",
                        username = "caja1",
                        displayName = "Caja Principal",
                        role = "CAJERO",
                        plainPassword = "CajaExacta22",
                        isActive = true,
                        updatedAtMillis = olderRemoteTs
                    )
                ),
                payloadUpdatedAtMillis = olderRemoteTs,
                preferRemote = true
            )
            assertTrue(applied)
            assertTrue(storage.authenticateUser("  ADMIN ", "ClaveWebExacta#1").isSuccess)
            assertTrue(storage.authenticateUser("Caja1 ", "CajaExacta22").isSuccess)
            assertTrue(storage.authenticateUser("admin", "dagus2026").isFailure)
        } finally {
            db.close()
        }
    }

    @Test
    fun `variant conversion factor calculator computes variant divided by base rounded to 4 decimals`() {
        val f1 = com.example.dagus.ui.screens.calculateVariantConversionFactor("50", "1")
        assertNotNull(f1)
        assertEquals(0.02, f1!!, 0.00001)
        assertEquals("0.02", com.example.dagus.ui.screens.formatConversionFactor(f1))

        val f2 = com.example.dagus.ui.screens.calculateVariantConversionFactor("50", "11.5")
        assertNotNull(f2)
        assertEquals(0.23, f2!!, 0.00001)
        assertEquals("0.23", com.example.dagus.ui.screens.formatConversionFactor(f2))

        val f3 = com.example.dagus.ui.screens.calculateVariantConversionFactor("42.5", "1")
        assertNotNull(f3)
        assertEquals(0.0235, f3!!, 0.00001)
        assertEquals("0.0235", com.example.dagus.ui.screens.formatConversionFactor(f3))

        val f4 = com.example.dagus.ui.screens.calculateVariantConversionFactor("3", "1")
        assertNotNull(f4)
        assertEquals(0.3333, f4!!, 0.00001)
        assertEquals("0.3333", com.example.dagus.ui.screens.formatConversionFactor(f4))

        val fComma = com.example.dagus.ui.screens.calculateVariantConversionFactor("24", "6")
        assertNotNull(fComma)
        assertEquals("0.25", com.example.dagus.ui.screens.formatConversionFactor(fComma!!))

        assertNull(com.example.dagus.ui.screens.calculateVariantConversionFactor("0", "5"))
        assertNull(com.example.dagus.ui.screens.calculateVariantConversionFactor("50", "0"))
        assertNull(com.example.dagus.ui.screens.calculateVariantConversionFactor("-10", "2"))
        assertNull(com.example.dagus.ui.screens.calculateVariantConversionFactor("abc", "1"))
    }

    @Test
    fun `yape detector parses official notifications, builds YAPE_ALERT JSON, excludes from cash audits, and handles Realtime`() = runBlocking {
        // 1. Strict package filter: ignore non-Yape packages
        assertNull(
            com.example.dagus.data.service.YapePaymentParser.parseNotification(
                packageName = "com.whatsapp",
                title = "Yape",
                text = "Juan Perez te envió un pago por S/ 45.00"
            )
        )

        // 2. Standard incoming Yape notification: "<Nombre> te envió un pago por S/ XX.XX"
        val p1 = com.example.dagus.data.service.YapePaymentParser.parseNotification(
            packageName = "com.bcp.innovacxion.yapeapp",
            title = "Confirmación de Pago",
            text = "Juan Perez te envió un pago por S/ 45.00. El cód. de seguridad es: 123",
            timestampMillis = 1_765_000_000_000L
        )
        assertNotNull(p1)
        assertEquals("Juan Perez", p1!!.sender)
        assertEquals(45.0, p1.amount, 0.001)
        assertEquals("💰 Yape recibido: S/ 45.00 — Juan Perez", p1.bannerTitle())

        // 3. Variant with thousands comma and "Yape!" prefix
        val p2 = com.example.dagus.data.service.YapePaymentParser.parseNotification(
            packageName = "com.bcp.innovacxion.yapeapp",
            title = "Yape",
            text = "Yape! MARIA LOPEZ te envió un pago por S/ 1,250.50"
        )
        assertNotNull(p2)
        assertEquals("MARIA LOPEZ", p2!!.sender)
        assertEquals(1250.5, p2.amount, 0.001)

        // 4. "Recibiste un yapeo de <Nombre> por S/ XX.XX"
        val p3 = com.example.dagus.data.service.YapePaymentParser.parseNotification(
            packageName = "com.bcp.innovacxion.yapeapp",
            title = "¡Recibiste un yapeo!",
            text = "Recibiste un yapeo de Carlos Mendoza por S/ 18.50"
        )
        assertNotNull(p3)
        assertEquals("Carlos Mendoza", p3!!.sender)
        assertEquals(18.5, p3.amount, 0.001)

        // 5. "Recibiste S/ XX.XX de <Nombre>"
        val p4 = com.example.dagus.data.service.YapePaymentParser.parseNotification(
            packageName = "com.bcp.innovacxion.yapeapp",
            title = "Yape",
            text = "Recibiste S/ 25.00 de Ana Torres"
        )
        assertNotNull(p4)
        assertEquals("Ana Torres", p4!!.sender)
        assertEquals(25.0, p4.amount, 0.001)

        // 6. Reject outgoing transfers & promotional/OTP notifications
        assertNull(
            com.example.dagus.data.service.YapePaymentParser.parseNotification(
                packageName = "com.bcp.innovacxion.yapeapp",
                title = "Yape",
                text = "Yapeaste S/ 20.00 a Pedro Castillo"
            )
        )
        assertNull(
            com.example.dagus.data.service.YapePaymentParser.parseNotification(
                packageName = "com.bcp.innovacxion.yapeapp",
                title = "Yape",
                text = "Tu código de verificación es 654321"
            )
        )

        // 7. Verify Supabase movimientos_caja insert payload schema
        val yapeService = com.example.dagus.data.service.SupabaseYapeAlertService()
        val insertPayload = yapeService.buildInsertPayload(p1)
        assertEquals("YAPE_ALERT", insertPayload.getString("type"))
        assertEquals(45.0, insertPayload.getDouble("amount"), 0.001)
        val conceptJson = JSONObject(insertPayload.getString("concept"))
        assertEquals("Juan Perez", conceptJson.getString("sender"))
        assertEquals(45.0, conceptJson.getDouble("amount"), 0.001)
        assertEquals(false, conceptJson.getBoolean("applied"))
        assertTrue(conceptJson.getString("raw").contains("S/ 45.00"))

        // 8. Verify YAPE_ALERT is excluded from cash register audits alongside SYSTEM_CONFIG
        val cashRows = listOf(
            Triple("SYSTEM_CONFIG", "DAGUS_GLOBAL_SETTINGS", 0.0),
            Triple("YAPE_ALERT", insertPayload.getString("concept"), 45.0),
            Triple("INGRESO", "Venta efectivo", 100.0),
            Triple("EGRESO", "Gasto movilidad", 15.0)
        )
        val visibleCash = SupabaseGlobalSettingsService.filterVisibleCashMovements(
            items = cashRows,
            typeSelector = { it.first },
            conceptSelector = { it.second }
        )
        assertEquals(2, visibleCash.size)
        assertEquals(115.0, visibleCash.sumOf { it.third }, 0.001)

        // 9. Verify Supabase Realtime YAPE_ALERT channel subscription & incoming postgres_changes parsing
        val yapeJoin = JSONObject(SupabaseRealtimeClient.buildYapeAlertPhxJoinPayload("anon123", "2"))
        assertEquals(SupabaseRealtimeClient.YAPE_CHANNEL_TOPIC, yapeJoin.getString("topic"))
        val yapeChange = yapeJoin.getJSONObject("payload")
            .getJSONObject("config")
            .getJSONArray("postgres_changes")
            .getJSONObject(0)
        assertEquals("INSERT", yapeChange.getString("event"))
        assertEquals("movimientos_caja", yapeChange.getString("table"))
        assertEquals("type=eq.YAPE_ALERT", yapeChange.getString("filter"))

        var receivedRemoteAlert: com.example.dagus.data.service.YapePaymentAlert? = null
        var remoteTableSyncCount = 0
        val rtClient = SupabaseRealtimeClient(
            scope = this,
            onRemoteTableChanged = { remoteTableSyncCount++ },
            onYapeAlertReceived = { receivedRemoteAlert = it }
        )
        val realtimeMsg = JSONObject().apply {
            put("topic", SupabaseRealtimeClient.YAPE_CHANNEL_TOPIC)
            put("event", "postgres_changes")
            put(
                "payload",
                JSONObject().apply {
                    put(
                        "data",
                        JSONObject().apply {
                            put("table", "movimientos_caja")
                            put("type", "INSERT")
                            put(
                                "record",
                                JSONObject().apply {
                                    put("id", "9012")
                                    put("type", "YAPE_ALERT")
                                    put("amount", 45.0)
                                    put("concept", insertPayload.getString("concept"))
                                }
                            )
                        }
                    )
                }
            )
        }.toString()
        rtClient.handleIncomingMessage(realtimeMsg)
        assertNotNull(receivedRemoteAlert)
        val parsedRemote = receivedRemoteAlert!!
        assertEquals("9012", parsedRemote.id)
        assertEquals("Juan Perez", parsedRemote.sender)
        assertEquals(45.0, parsedRemote.amount, 0.001)
        assertEquals(0, remoteTableSyncCount)
    }

    @Test
    fun `persistent session stores user_id username name role until explicit clear and GitHub updater parses latest APK release`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Persistent user session across app restarts / switching apps
        com.example.dagus.data.service.SessionPersistenceStore.clear(context)
        assertNull(com.example.dagus.data.service.SessionPersistenceStore.load(context))

        val admin = com.example.dagus.data.local.PosUserEntity(
            id = 42L,
            uuid = "uuid-admin-42",
            username = "admin",
            displayName = "Germán Ayala",
            role = "ADMINISTRADOR",
            passwordHash = "hash",
            isActive = true
        )
        com.example.dagus.data.service.SessionPersistenceStore.save(context, admin)

        val restored = com.example.dagus.data.service.SessionPersistenceStore.load(context)
        assertNotNull(restored)
        assertEquals(42L, restored!!.userId)
        assertEquals("admin", restored.username)
        assertEquals("Germán Ayala", restored.name)
        assertEquals("ADMINISTRADOR", restored.role)
        val restoredEntity = restored.toPosUserEntity()
        assertEquals("Germán Ayala", restoredEntity.displayName)
        assertEquals("ADMINISTRADOR", restoredEntity.role)

        // Cleared ONLY on explicit logout
        com.example.dagus.data.service.SessionPersistenceStore.clear(context)
        assertNull(com.example.dagus.data.service.SessionPersistenceStore.load(context))

        // 2. GitHub Releases latest APK parser & version/date comparator
        assertEquals(
            "https://api.github.com/repos/DAyalaVillavicencio/DAGUS_POS/releases/tags/latest",
            com.example.dagus.data.service.AppUpdaterService.GITHUB_LATEST_RELEASE_URL
        )
        assertTrue(
            com.example.dagus.data.service.AppUpdaterService.isAllowedGitHubDownloadUrl(
                "https://github.com/DAyalaVillavicencio/DAGUS_POS/releases/download/latest/app-debug.apk"
            )
        )
        assertFalse(
            com.example.dagus.data.service.AppUpdaterService.isAllowedGitHubDownloadUrl(
                "http://evil.example.com/app-debug.apk"
            )
        )

        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "DAGUS POS v1.5 (Build 6)",
              "body": "Detector Yape y mejoras POS",
              "published_at": "2026-12-10T10:00:00Z",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 120,
                  "updated_at": "2026-12-11T18:00:00Z",
                  "browser_download_url": "https://github.com/DAyalaVillavicencio/DAGUS_POS/releases/download/latest/checksums.txt"
                },
                {
                  "name": "app-debug.apk",
                  "size": 18500000,
                  "updated_at": "2026-12-11T21:30:00Z",
                  "browser_download_url": "https://github.com/DAyalaVillavicencio/DAGUS_POS/releases/download/latest/app-debug.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = com.example.dagus.data.service.AppUpdaterService.parseGitHubReleaseJson(releaseJson)
        assertNotNull(parsed)
        assertEquals("app-debug.apk", parsed!!.assetName)
        assertEquals(
            "https://github.com/DAyalaVillavicencio/DAGUS_POS/releases/download/latest/app-debug.apk",
            parsed.downloadUrl
        )
        assertTrue(parsed.updatedAtMillis > 0L)
        assertTrue(
            com.example.dagus.data.service.AppUpdaterService.isRemoteReleaseNewer(
                remote = parsed,
                installedTimeMillis = parsed.updatedAtMillis - 3_600_000L,
                installedVersionName = "1.4",
                installedVersionCode = 5
            )
        )
        assertFalse(
            com.example.dagus.data.service.AppUpdaterService.isRemoteReleaseNewer(
                remote = parsed.copy(releaseName = "DAGUS POS v1.4", body = ""),
                installedTimeMillis = parsed.updatedAtMillis + 60_000L,
                installedVersionName = "1.4",
                installedVersionCode = 5
            )
        )
    }

    @Test
    fun `Yape Supabase insert payload includes exact movimientos_caja columns user_id and diagnostics persist`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val yapeService = com.example.dagus.data.service.SupabaseYapeAlertService()

        val testAlert = com.example.dagus.data.service.YapePaymentAlert(
            id = "local-test-1",
            sender = "Prueba DAGUS POS",
            amount = 0.10,
            rawText = "Prueba DAGUS POS te envió un pago por S/ 0.10",
            timestampMillis = 1_750_000_000_000L,
            formattedDateTime = "2025-06-15 10:00:00",
            applied = false
        )

        // 1. Exact payload with active user_id
        val payloadWithUser = yapeService.buildInsertPayload(testAlert, userId = "uuid-admin-99")
        assertEquals("YAPE_ALERT", payloadWithUser.getString("type"))
        assertEquals(0.10, payloadWithUser.getDouble("amount"), 0.0001)
        assertEquals("uuid-admin-99", payloadWithUser.getString("user_id"))
        val conceptJson = JSONObject(payloadWithUser.getString("concept"))
        assertEquals("Prueba DAGUS POS", conceptJson.getString("sender"))
        assertEquals(0.10, conceptJson.getDouble("amount"), 0.0001)
        assertEquals("Prueba DAGUS POS te envió un pago por S/ 0.10", conceptJson.getString("raw"))

        // 2. Exact payload with null user_id
        val payloadNullUser = yapeService.buildInsertPayload(testAlert, userId = null)
        assertEquals("YAPE_ALERT", payloadNullUser.getString("type"))
        assertTrue(payloadNullUser.has("user_id"))
        assertTrue(payloadNullUser.isNull("user_id"))

        // 3. Fallback payload without user_id when PostgREST schema lacks column
        val payloadWithoutUser = yapeService.buildInsertPayload(testAlert, userId = null, includeUserId = false)
        assertFalse(payloadWithoutUser.has("user_id"))

        // 4. Mirrored Supabase credentials round-trip for background NotificationListenerService
        com.example.dagus.data.service.YapeDetectorPreferences.saveSupabaseCredentials(
            context,
            "https://example.supabase.co",
            "anon-test-key"
        )
        val (savedUrl, savedKey) = com.example.dagus.data.service.YapeDetectorPreferences.loadSupabaseCredentials(context)
        assertEquals("https://example.supabase.co", savedUrl)
        assertEquals("anon-test-key", savedKey)

        // 5. Last send diagnostics persistence (OK & HTTP error)
        val okStatus = com.example.dagus.data.service.YapeLastSendStatus(
            isSuccess = true,
            summary = "Último envío: OK (S/ 0.10)",
            errorDetail = null,
            timestampLabel = "14:22:05"
        )
        com.example.dagus.data.service.YapeDetectorPreferences.saveLastSendStatus(context, okStatus)
        val loadedOk = com.example.dagus.data.service.YapeDetectorPreferences.loadLastSendStatus(context)
        assertNotNull(loadedOk)
        assertTrue(loadedOk!!.isSuccess)
        assertEquals("Último envío: OK (S/ 0.10)", loadedOk.summary)
        assertNull(loadedOk.errorDetail)

        val errStatus = com.example.dagus.data.service.YapeLastSendStatus(
            isSuccess = false,
            summary = "Último envío: ERROR (S/ 0.10)",
            errorDetail = "HTTP 401: Invalid API key",
            timestampLabel = "14:23:10"
        )
        com.example.dagus.data.service.YapeDetectorPreferences.saveLastSendStatus(context, errStatus)
        val loadedErr = com.example.dagus.data.service.YapeDetectorPreferences.loadLastSendStatus(context)
        assertNotNull(loadedErr)
        assertFalse(loadedErr!!.isSuccess)
        assertEquals("HTTP 401: Invalid API key", loadedErr.errorDetail)

        // 6. Shared sendYapeAlertFromContext records OK status in test mode
        val sendRes = yapeService.sendYapeAlertFromContext(
            context = context,
            alert = testAlert,
            settingsOverride = StoreSettingsEntity()
        )
        assertTrue(sendRes.isSuccess)
        val statusAfterSend = com.example.dagus.data.service.YapeDetectorPreferences.loadLastSendStatus(context)
        assertNotNull(statusAfterSend)
        assertTrue(statusAfterSend!!.isSuccess)
        assertEquals("Último envío: OK (S/ 0.10)", statusAfterSend.summary)
    }

    @Test
    fun `YapeVoiceAnnouncer formats amounts in Peruvian Spanish soles and voice preference defaults to enabled`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Natural Spanish soles formatting
        assertEquals("15 soles con 50 céntimos", com.example.dagus.data.service.YapeVoiceAnnouncer.formatAmountInSpanishSoles(15.50))
        assertEquals("20 soles", com.example.dagus.data.service.YapeVoiceAnnouncer.formatAmountInSpanishSoles(20.00))
        assertEquals("1 sol", com.example.dagus.data.service.YapeVoiceAnnouncer.formatAmountInSpanishSoles(1.00))
        assertEquals("1 sol con 50 céntimos", com.example.dagus.data.service.YapeVoiceAnnouncer.formatAmountInSpanishSoles(1.50))
        assertEquals("10 céntimos", com.example.dagus.data.service.YapeVoiceAnnouncer.formatAmountInSpanishSoles(0.10))
        assertEquals("1 céntimo", com.example.dagus.data.service.YapeVoiceAnnouncer.formatAmountInSpanishSoles(0.01))

        val alert = com.example.dagus.data.service.YapePaymentAlert(
            id = "local-tts-1",
            sender = "Juan Perez",
            amount = 15.50,
            rawText = "Juan Perez te envió un pago por S/ 15.50",
            timestampMillis = 1_750_000_000_000L,
            formattedDateTime = "2025-06-15 10:00:00",
            applied = false
        )
        assertEquals(
            "Yape recibido de Juan Perez por 15 soles con 50 céntimos",
            com.example.dagus.data.service.YapeVoiceAnnouncer.buildAnnouncement(alert)
        )

        val testAlert = alert.copy(sender = "Prueba DAGUS POS", amount = 0.10)
        assertEquals(
            "Yape recibido de Prueba DAGUS POS por 10 céntimos",
            com.example.dagus.data.service.YapeVoiceAnnouncer.buildAnnouncement(testAlert)
        )

        // Default voice readout preference is true and persists changes
        assertTrue(com.example.dagus.data.service.YapeDetectorPreferences.isVoiceReadoutEnabled(context))
        com.example.dagus.data.service.YapeDetectorPreferences.setVoiceReadoutEnabled(context, false)
        assertFalse(com.example.dagus.data.service.YapeDetectorPreferences.isVoiceReadoutEnabled(context))
        com.example.dagus.data.service.YapeDetectorPreferences.setVoiceReadoutEnabled(context, true)
        assertTrue(com.example.dagus.data.service.YapeDetectorPreferences.isVoiceReadoutEnabled(context))
    }
}



