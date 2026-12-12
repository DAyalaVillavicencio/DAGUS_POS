package com.example.dagus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.dagus.data.local.PosUserEntity
import com.example.dagus.data.model.UserRole
import com.example.dagus.data.repository.MAX_POS_USERS
import com.example.dagus.ui.viewmodel.AuthSessionState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DagusNavy
import com.example.ui.theme.DagusSky
import com.example.ui.theme.DagusSkySoft
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.RedContainer
import com.example.ui.theme.RedCritical
import com.example.ui.theme.RedOnContainer

@Composable
fun UserManagementSection(
    users: List<PosUserEntity>,
    authState: AuthSessionState,
    onCreateUser: (username: String, displayName: String, role: UserRole, password: String, onDone: (Boolean, String) -> Unit) -> Unit,
    onUpdateUser: (userId: Long, username: String, displayName: String, role: UserRole, isActive: Boolean, newPassword: String?, onDone: (Boolean, String) -> Unit) -> Unit,
    onDeleteUser: (Long) -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<PosUserEntity?>(null) }
    var deletingUser by remember { mutableStateOf<PosUserEntity?>(null) }

    val userCount = users.size
    val limitReached = userCount >= MAX_POS_USERS

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Counter + Create / Sync Header Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Usuarios y Acceso (Máx. $MAX_POS_USERS usuarios)",
                            style = MaterialTheme.typography.titleMedium,
                            color = DagusNavy
                        )
                        Text(
                            text = "$userCount de $MAX_POS_USERS usuarios creados",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                            color = if (limitReached) AmberWarning else EmeraldPrimary
                        )
                    }
                    OutlinedButton(
                        onClick = onSyncNow,
                        enabled = !authState.isSyncingUsers,
                        modifier = Modifier.testTag("sync_users_supabase_button")
                    ) {
                        if (authState.isSyncingUsers) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(17.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        Text("Sync")
                    }
                }

                authState.syncStatusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (limitReached) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AmberContainer,
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = AmberOnContainer, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Límite máximo de 2 usuarios alcanzado. Elimina o edita un usuario para liberar o cambiar el cupo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberOnContainer,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Button(
                    onClick = { showCreateDialog = true },
                    enabled = !limitReached,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("create_pos_user_button")
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (limitReached) "Límite máximo de 2 usuarios alcanzado" else "Crear Segundo Usuario",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Users List
        users.forEach { user ->
            val role = UserRole.fromCode(user.role)
            val isCurrentSession = authState.currentUser?.id == user.id
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(
                    width = if (isCurrentSession) 1.5.dp else 1.dp,
                    color = if (isCurrentSession) DagusSky else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("user_card_${user.username}")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (role == UserRole.ADMINISTRADOR) DagusNavy else DagusSkySoft,
                                modifier = Modifier.size(42.dp)
                            ) {
                                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (role == UserRole.ADMINISTRADOR) Icons.Rounded.AdminPanelSettings else Icons.Rounded.Person,
                                        contentDescription = role.label,
                                        tint = if (role == UserRole.ADMINISTRADOR) Color.White else DagusNavy,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(user.displayName, style = MaterialTheme.typography.titleMedium, color = DagusNavy)
                                    if (isCurrentSession) {
                                        Surface(shape = RoundedCornerShape(6.dp), color = DagusSkySoft) {
                                            Text(
                                                "Tú",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DagusNavy,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "@${user.username}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (role == UserRole.ADMINISTRADOR) DagusNavy else DagusSky
                            ) {
                                Text(
                                    text = role.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (user.isActive) EmeraldContainer else RedContainer
                            ) {
                                Text(
                                    text = if (user.isActive) "Activo" else "Desactivado",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (user.isActive) EmeraldOnContainer else RedOnContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { editingUser = user },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_user_${user.username}")
                        ) {
                            Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Editar / Clave")
                        }

                        if (!isCurrentSession) {
                            OutlinedButton(
                                onClick = { deletingUser = user },
                                border = BorderStroke(1.dp, RedCritical.copy(alpha = 0.5f)),
                                modifier = Modifier.testTag("delete_user_${user.username}")
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar usuario", tint = RedCritical, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Eliminar", color = RedCritical)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        UserFormDialog(
            existing = null,
            onSave = { username, displayName, role, _, password, onError ->
                onCreateUser(username, displayName, role, password) { ok, msg ->
                    if (ok) showCreateDialog = false else onError(msg)
                }
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    editingUser?.let { target ->
        UserFormDialog(
            existing = target,
            onSave = { username, displayName, role, isActive, newPassword, onError ->
                onUpdateUser(
                    target.id,
                    username,
                    displayName,
                    role,
                    isActive,
                    newPassword.ifBlank { null }
                ) { ok, msg ->
                    if (ok) editingUser = null else onError(msg)
                }
            },
            onDismiss = { editingUser = null }
        )
    }

    deletingUser?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingUser = null },
            modifier = Modifier.widthIn(max = 560.dp),
            title = { Text("Eliminar Usuario") },
            text = {
                Text("¿Deseas eliminar a ${target.displayName} (@${target.username})? Esto liberará el cupo para registrar otro usuario.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteUser(target.id)
                        deletingUser = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RedCritical)
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingUser = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun UserFormDialog(
    existing: PosUserEntity?,
    onSave: (
        username: String,
        displayName: String,
        role: UserRole,
        isActive: Boolean,
        password: String,
        onError: (String) -> Unit
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var displayName by remember { mutableStateOf(existing?.displayName.orEmpty()) }
    var username by remember { mutableStateOf(existing?.username.orEmpty()) }
    var role by remember { mutableStateOf(existing?.let { UserRole.fromCode(it.role) } ?: UserRole.CAJERO) }
    var isActive by remember { mutableStateOf(existing?.isActive ?: true) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var inlineError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 560.dp).imePadding(),
        title = {
            Text(
                text = if (existing == null) "Crear Segundo Usuario" else "Editar Usuario",
                color = DagusNavy,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it; inlineError = null },
                    label = { Text("Nombre para mostrar") },
                    placeholder = { Text("ej. Cajero Turno Mañana") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.filterNot { c -> c.isWhitespace() }; inlineError = null },
                    label = { Text("Usuario (sin espacios)") },
                    placeholder = { Text("ej. cajero1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Rol de acceso", style = MaterialTheme.typography.labelMedium, color = DagusNavy)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    UserRole.entries.forEachIndexed { idx, option ->
                        SegmentedButton(
                            selected = role == option,
                            onClick = { role = option },
                            shape = SegmentedButtonDefaults.itemShape(idx, UserRole.entries.size)
                        ) {
                            Text(option.label)
                        }
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; inlineError = null },
                    label = {
                        Text(if (existing == null) "Contraseña *" else "Nueva contraseña (opcional)")
                    },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Mostrar contraseña"
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (existing != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Usuario activo", style = MaterialTheme.typography.titleSmall)
                            Text("Si se desactiva, no podrá iniciar sesión", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = isActive, onCheckedChange = { isActive = it })
                    }
                }

                inlineError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = RedCritical, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(username, displayName, role, isActive, password) { err ->
                        inlineError = err
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                Text(if (existing == null) "Crear Usuario" else "Guardar Cambios")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
