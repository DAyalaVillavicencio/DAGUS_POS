package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.dagus.data.local.ProductEntity
import com.example.dagus.data.local.ProductVariantEntity
import com.example.dagus.data.local.SaleEntity
import com.example.dagus.data.local.SaleItemEntity
import com.example.dagus.data.model.CustomerDocType
import com.example.dagus.data.service.ExternalIntegrationService
import com.example.dagus.data.service.PasswordSecurity
import com.example.dagus.data.service.SupabaseCloudService
import com.example.dagus.data.service.SupabaseConfigResolver
import com.example.dagus.data.service.SupabaseRealtimeClient
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app launches cleanly on tablet and navigates all 5 modules`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Dagus POS", context.getString(R.string.app_name))

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("login_username_input").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithTag("login_username_input").performTextInput("admin")
        composeTestRule.onNodeWithTag("login_password_input").performTextInput("dagus2026")
        composeTestRule.onNodeWithTag("login_submit_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("rail_pos_screen").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithTag("rail_catalog_screen").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rail_stock_screen").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rail_history_screen").performClick()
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
            {"dni":"45891234","nombres":"CARLOS ALBERTO","apellidoPaterno":"MENDOZA","apellidoMaterno":"QUISPE"}
        """.trimIndent()
        val dniRes = service.parseApisPeruResponse(dniJson, CustomerDocType.DNI)
        assertTrue(dniRes.success)
        assertEquals("CARLOS ALBERTO MENDOZA QUISPE", dniRes.name)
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
    }
}
