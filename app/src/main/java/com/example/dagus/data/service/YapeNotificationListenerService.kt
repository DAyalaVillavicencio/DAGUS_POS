package com.example.dagus.data.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.dagus.data.local.DagusDatabase
import com.example.dagus.data.local.StoreSettingsEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Listens EXCLUSIVELY to incoming payment notifications from the official Yape Peru app
 * (`com.bcp.innovacxion.yapeapp`), parses amount, sender name, and exact timestamp,
 * notifies the local app immediately, and pushes a `YAPE_ALERT` row into Supabase `movimientos_caja`.
 */
class YapeNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val yapeAlertService = SupabaseYapeAlertService()

    private val recentLock = Any()
    private val recentFingerprints = LinkedHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        // Strict package filter: ignore every app except official Yape
        if (sbn.packageName != YapePaymentParser.YAPE_PACKAGE_NAME) return
        if (!YapeDetectorPreferences.isUserEnabled(applicationContext)) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val postTime = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()

        val alert = YapePaymentParser.parseNotification(
            packageName = sbn.packageName,
            title = title,
            text = text,
            bigText = bigText,
            timestampMillis = postTime
        ) ?: return

        if (isDuplicateRecent(alert)) return

        // 1. Trigger immediate local UI/sound alert on this device
        YapeAlertBus.emit(alert)

        // 2. Push immediately to Supabase `movimientos_caja` (type = "YAPE_ALERT") for Realtime broadcast
        serviceScope.launch {
            runCatching {
                val settings = runCatching {
                    DagusDatabase.getInstance(applicationContext).dagusDao().getSettings()
                }.getOrNull() ?: StoreSettingsEntity()

                val res = yapeAlertService.insertYapeAlert(settings, alert)
                if (res.isFailure) {
                    Log.w(TAG, "No se pudo subir YAPE_ALERT a Supabase: ${res.exceptionOrNull()?.message}")
                }
            }.onFailure { err ->
                Log.w(TAG, "Error procesando notificación de Yape: ${err.message}")
            }
        }
    }

    private fun isDuplicateRecent(alert: YapePaymentAlert): Boolean {
        val now = System.currentTimeMillis()
        val key = "${alert.sender.lowercase()}|${alert.formattedAmount()}|${alert.rawText.trim()}"
        synchronized(recentLock) {
            val iter = recentFingerprints.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (now - entry.value > DEDUP_WINDOW_MS) {
                    iter.remove()
                }
            }
            val prev = recentFingerprints[key]
            if (prev != null && now - prev <= DEDUP_WINDOW_MS) {
                return true
            }
            recentFingerprints[key] = now
            return false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "YapeNotifListener"
        private const val DEDUP_WINDOW_MS = 15_000L
    }
}
