package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.dagus.data.model.PaymentMethod
import com.example.dagus.data.model.PosDashboardSnapshot
import com.example.dagus.data.model.SaleWithItems
import com.example.dagus.data.model.formatMoney
import com.example.dagus.ui.components.DagusGradientHeader
import com.example.dagus.ui.viewmodel.AuthSessionState
import com.example.ui.theme.DagusCardGradient
import com.example.ui.theme.DagusEmeraldGradient
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SalesHistoryScreen(
    snapshot: PosDashboardSnapshot,
    authState: AuthSessionState,
    onLogout: () -> Unit,
    onOpenReceipt: (SaleWithItems) -> Unit,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }

    val filteredSales = remember(snapshot.sales, search) {
        val q = search.trim().lowercase()
        snapshot.sales.filter { sw ->
            q.isEmpty() ||
                sw.sale.fullNumber.lowercase().contains(q) ||
                sw.sale.customerName.lowercase().contains(q) ||
                sw.sale.customerDocNumber.contains(q) ||
                sw.sale.attendedBy.lowercase().contains(q)
        }
    }

    val totalVolume = remember(snapshot.sales) { snapshot.sales.sumOf { it.sale.totalAmount } }

    Column(modifier = modifier.fillMaxSize()) {
        DagusGradientHeader(
            title = "Historial de Ventas",
            subtitle = "Comprobantes emitidos, auditoría por cajero y envío WhatsApp",
            settings = snapshot.settings,
            currentUser = authState.currentUser,
            onLogout = onLogout
        )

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
                    Text("Comprobantes", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                    Text(
                        "${snapshot.sales.size}",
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
                    Text("Total Vendido", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                    Text(
                        "${snapshot.settings.currencySymbol} ${formatMoney(totalVolume)}",
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                        color = Color.White
                    )
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Buscar por comprobante, cliente, DNI o cajero...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = DagusNavy) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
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
                        onOpen = { onOpenReceipt(saleWithItems) }
                    )
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun SaleHistoryCard(
    saleWithItems: SaleWithItems,
    currency: String,
    onOpen: () -> Unit
) {
    val s = saleWithItems.sale
    val dateStr = remember(s.createdAtMillis) {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(s.createdAtMillis))
    }
    val payLabel = runCatching { PaymentMethod.valueOf(s.paymentMethod).label }.getOrDefault(s.paymentMethod)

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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    color = EmeraldPrimary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.customerName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${saleWithItems.items.size} ítem(s) • $payLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Atendido por: ${s.attendedBy}",
                        style = MaterialTheme.typography.labelSmall,
                        color = DagusNavy,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DagusNavy
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Icon(Icons.Rounded.Print, null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Ver / Imprimir", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
            }
        }
    }
}
