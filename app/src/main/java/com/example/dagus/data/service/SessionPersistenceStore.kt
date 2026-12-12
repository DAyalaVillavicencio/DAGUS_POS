package com.example.dagus.data.service

import android.content.Context
import com.example.dagus.data.local.PosUserEntity
import java.util.UUID

data class PersistedUserSession(
    val userId: Long,
    val userUuid: String,
    val username: String,
    val name: String,
    val role: String
) {
    fun toPosUserEntity(): PosUserEntity = PosUserEntity(
        id = userId,
        uuid = userUuid.ifBlank {
            UUID.nameUUIDFromBytes("dagus-session-$username".toByteArray(Charsets.UTF_8)).toString()
        },
        username = username,
        displayName = name.ifBlank { username },
        role = role.ifBlank { "CAJERO" },
        passwordHash = "",
        isActive = true
    )
}

/**
 * Persists the authenticated user session (`user_id`, `username`, `name`, `role`) in SharedPreferences
 * so DAGUS POS opens directly into the POS workspace across app switches (Yape/WhatsApp), screen locks,
 * and process restarts, clearing ONLY when the user explicitly taps "Cerrar Sesión".
 */
object SessionPersistenceStore {
    const val PREFS_NAME = "dagus_pos_session"
    const val KEY_USER_ID = "user_id"
    const val KEY_LEGACY_USER_ID = "logged_user_id"
    const val KEY_USER_UUID = "user_uuid"
    const val KEY_USERNAME = "username"
    const val KEY_NAME = "name"
    const val KEY_ROLE = "role"
    const val KEY_REMEMBER_ME = "remember_me"

    fun save(context: Context, user: PosUserEntity) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_REMEMBER_ME, true)
            .putLong(KEY_USER_ID, user.id)
            .putLong(KEY_LEGACY_USER_ID, user.id)
            .putString(KEY_USER_UUID, user.uuid)
            .putString(KEY_USERNAME, user.username.trim())
            .putString(KEY_NAME, user.displayName.trim())
            .putString(KEY_ROLE, user.role.trim())
            .apply()
    }

    fun load(context: Context): PersistedUserSession? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userId = prefs.getLong(KEY_USER_ID, -1L)
            .takeIf { it > 0L }
            ?: prefs.getLong(KEY_LEGACY_USER_ID, -1L)
        val username = prefs.getString(KEY_USERNAME, null)?.trim().orEmpty()
        val name = prefs.getString(KEY_NAME, null)?.trim().orEmpty()
        val role = prefs.getString(KEY_ROLE, null)?.trim().orEmpty()
        val uuid = prefs.getString(KEY_USER_UUID, null)?.trim().orEmpty()

        if (userId <= 0L && username.isEmpty()) return null
        return PersistedUserSession(
            userId = userId.coerceAtLeast(1L),
            userUuid = uuid,
            username = username,
            name = name,
            role = role
        )
    }

    fun clear(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_REMEMBER_ME)
            .remove(KEY_USER_ID)
            .remove(KEY_LEGACY_USER_ID)
            .remove(KEY_USER_UUID)
            .remove(KEY_USERNAME)
            .remove(KEY_NAME)
            .remove(KEY_ROLE)
            .apply()
    }
}
