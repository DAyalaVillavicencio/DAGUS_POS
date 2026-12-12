package com.example.dagus.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.local.StoreSettingsEntity
import com.example.dagus.data.model.ExpiryStatus
import com.example.dagus.data.model.StockStatus
import com.example.dagus.data.model.UserRole
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DagusHeaderGradient
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSky
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical
import com.example.ui.theme.RedOnContainer
import java.io.File

val LocalTabletSettingsAction = staticCompositionLocalOf<(() -> Unit)?> { null }
val LocalIsSettingsTabActive = staticCompositionLocalOf { false }
val LocalIsTabletLayout = staticCompositionLocalOf { false }

@Composable
fun DagusGradientHeader(
    title: String,
    subtitle: String,
    settings: StoreSettingsEntity,
    modifier: Modifier = Modifier,
    currentUser: PosUserEntity? = null,
    onLogout: (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null
) {
    val tabletSettingsAction = LocalTabletSettingsAction.current
    val isSettingsActive = LocalIsSettingsTabActive.current
    val isTabletLayout = LocalIsTabletLayout.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DagusHeaderGradient)
            .statusBarsPadding()
            .padding(horizontal = if (isTabletLayout) 16.dp else 12.dp, vertical = 10.dp)
    ) {
        if (currentUser != null && onLogout != null) {
            val role = UserRole.fromCode(currentUser.role)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (role == UserRole.ADMINISTRADOR) Icons.Rounded.AdminPanelSettings else Icons.Rounded.Person,
                        contentDescription = role.label,
                        tint = Color.White.copy(alpha = 0.95f),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = currentUser.displayName,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (role == UserRole.ADMINISTRADOR) EmeraldPrimary else Color.White.copy(alpha = 0.22f)
                    ) {
                        Text(
                            text = role.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (tabletSettingsAction != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSettingsActive) EmeraldPrimary else Color.White.copy(alpha = 0.22f),
                            modifier = Modifier
                                .clickable(onClick = tabletSettingsAction)
                                .testTag("tablet_topbar_settings_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Ajustes",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Ajustes",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White.copy(alpha = 0.18f),
                        modifier = Modifier
                            .clickable(onClick = onLogout)
                            .testTag("header_logout_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Cerrar sesión",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isTabletLayout) "Cerrar Sesión" else "Salir",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.16f),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Storefront,
                            contentDescription = settings.tradeName,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (settings.sunatEnabled) EmeraldPrimary else Color.White.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = if (settings.sunatEnabled) "SUNAT" else settings.internalSeries,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMono,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailingContent != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingContent()
            }
        }
    }
}

@Composable
fun ProductThumbnail(
    imageUri: String?,
    drawableKey: String?,
    productName: String,
    modifier: Modifier = Modifier
) {
    val bundledDrawableRes = when (drawableKey) {
        "img_arroz_extra" -> R.drawable.img_arroz_extra_1796492501511
        "img_codo_pvc" -> R.drawable.img_codo_pvc_1796492504490
        "img_aceite_vegetal" -> R.drawable.img_aceite_vegetal_1796492504395
        "img_cemento_bolsa" -> R.drawable.img_cemento_bolsa_1796492505292
        else -> null
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF0F4F8)),
        contentAlignment = Alignment.Center
    ) {
        when {
            !imageUri.isNullOrBlank() && imageUri.startsWith("https://", ignoreCase = true) -> {
                AsyncImage(
                    model = imageUri,
                    contentDescription = productName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            !imageUri.isNullOrBlank() && File(imageUri).exists() -> {
                AsyncImage(
                    model = File(imageUri),
                    contentDescription = productName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            bundledDrawableRes != null -> {
                Image(
                    painter = painterResource(id = bundledDrawableRes),
                    contentDescription = productName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                val (gradient, icon) = fallbackVisualStyle(drawableKey, productName)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(gradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = productName,
                        tint = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
        }
    }
}

private fun fallbackVisualStyle(drawableKey: String?, name: String): Pair<Brush, ImageVector> {
    return when {
        drawableKey == "icon_azucar" || name.contains("azúcar", true) ->
            Brush.linearGradient(listOf(Color(0xFFB45309), Color(0xFFF59E0B))) to Icons.Rounded.ShoppingBasket
        drawableKey == "icon_leche" || name.contains("leche", true) ->
            Brush.linearGradient(listOf(Color(0xFF0369A1), Color(0xFF38BDF8))) to Icons.Rounded.LocalDrink
        drawableKey == "icon_clavos" || name.contains("clavo", true) || name.contains("pvc", true) ->
            Brush.linearGradient(listOf(Color(0xFF334155), Color(0xFF64748B))) to Icons.Rounded.Build
        drawableKey == "icon_detergente" || name.contains("detergente", true) ->
            Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF2DD4BF))) to Icons.Rounded.CleaningServices
        else ->
            Brush.linearGradient(listOf(DagusNavy, DagusSky)) to Icons.Rounded.Inventory2
    }
}

@Composable
fun StockStatusPill(
    status: StockStatus,
    label: String,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (status) {
        StockStatus.OPTIMAL -> EmeraldContainer to EmeraldOnContainer
        StockStatus.LOW -> AmberContainer to AmberOnContainer
        StockStatus.OUT_OF_STOCK -> RedContainer to RedOnContainer
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun ExpiryStatusPill(
    status: ExpiryStatus,
    label: String,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (status) {
        ExpiryStatus.EXPIRED -> RedCritical to Color.White
        ExpiryStatus.EXPIRING_SOON -> AmberWarning to Color.White
        ExpiryStatus.OK -> EmeraldContainer to EmeraldOnContainer
        ExpiryStatus.NONE -> Color(0xFFE2E8F0) to Color(0xFF475569)
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}
