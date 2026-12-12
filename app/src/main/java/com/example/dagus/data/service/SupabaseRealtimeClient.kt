package com.example.dagus.data.service

import com.example.dagus.data.local.StoreSettingsEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

enum class RealtimeConnectionState(val label: String) {
    DISCONNECTED("Desconectado"),
    CONNECTING("Conectando..."),
    CONNECTED("En vivo (Realtime)"),
    RECONNECTING("Reconectando...")
}

/**
 * Native Supabase Realtime Phoenix Channels WebSocket listener (`postgres_changes`).
 * Subscribes to all 7 DAGUS POS tables so sales, stock changes, prices, products,
 * customers, and users pushed from Web or another device update this Android device instantly.
 */
class SupabaseRealtimeClient(
    private val scope: CoroutineScope,
    private val onRemoteTableChanged: (table: String) -> Unit,
    private val onYapeAlertReceived: (YapePaymentAlert) -> Unit = {}
) {
    private val wsClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _state = MutableStateFlow(RealtimeConnectionState.DISCONNECTED)
    val state: StateFlow<RealtimeConnectionState> = _state.asStateFlow()

    private val refCounter = AtomicInteger(1)
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var activeCreds: SupabaseCredentials? = null
    private var shouldStayConnected = false
    private var reconnectAttempt = 0

    fun connect(settings: StoreSettingsEntity) {
        if (SupabaseConfigResolver.disableNetworkForTests) {
            disconnect()
            return
        }
        val creds = SupabaseConfigResolver.resolve(settings)
        if (creds == null) {
            disconnect()
            return
        }
        if (shouldStayConnected && activeCreds == creds && _state.value == RealtimeConnectionState.CONNECTED) {
            return
        }
        activeCreds = creds
        shouldStayConnected = true
        reconnectAttempt = 0
        openSocket(creds)
    }

    fun disconnect() {
        shouldStayConnected = false
        activeCreds = null
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        webSocket?.close(1000, "client_disconnect")
        webSocket = null
        _state.value = RealtimeConnectionState.DISCONNECTED
    }

    private fun openSocket(creds: SupabaseCredentials) {
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        webSocket?.cancel()

        _state.value = if (reconnectAttempt == 0) {
            RealtimeConnectionState.CONNECTING
        } else {
            RealtimeConnectionState.RECONNECTING
        }

        val wsUrl = buildRealtimeWebSocketUrl(creds.baseUrl, creds.anonKey)
        val request = Request.Builder().url(wsUrl).build()

        webSocket = wsClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    reconnectAttempt = 0
                    ws.send(buildPhxJoinPayload(creds.anonKey, refCounter.getAndIncrement().toString()))
                    ws.send(buildYapeAlertPhxJoinPayload(creds.anonKey, refCounter.getAndIncrement().toString()))
                    startHeartbeat(ws)
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    handleIncomingMessage(text)
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    heartbeatJob?.cancel()
                    scheduleReconnect()
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    heartbeatJob?.cancel()
                    if (shouldStayConnected) {
                        scheduleReconnect()
                    } else {
                        _state.value = RealtimeConnectionState.DISCONNECTED
                    }
                }
            }
        )
    }

    internal fun handleIncomingMessage(text: String) {
        val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
        val event = msg.optString("event")
        val topic = msg.optString("topic")

        when (event) {
            "phx_reply" -> {
                if (topic == CHANNEL_TOPIC) {
                    val status = msg.optJSONObject("payload")?.optString("status")
                    if (status == "ok") {
                        _state.value = RealtimeConnectionState.CONNECTED
                    }
                }
            }
            "postgres_changes" -> {
                val data = msg.optJSONObject("payload")?.optJSONObject("data")
                val table = data?.optString("table").orEmpty().ifBlank { "all" }
                if (topic == YAPE_CHANNEL_TOPIC || table.equals(YapePaymentParser.TABLE_CASH_MOVEMENTS, ignoreCase = true)) {
                    val record = data?.optJSONObject("record")
                    if (record != null) {
                        YapePaymentParser.parseSupabaseRow(record)?.let { alert ->
                            onYapeAlertReceived(alert)
                        }
                    }
                    return
                }
                onRemoteTableChanged(table)
            }
            "system" -> {
                val status = msg.optJSONObject("payload")?.optString("status")
                if (status == "ok") {
                    _state.value = RealtimeConnectionState.CONNECTED
                }
            }
        }
    }

    private fun startHeartbeat(ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (shouldStayConnected) {
                delay(25_000L)
                val hb = JSONObject().apply {
                    put("topic", "phoenix")
                    put("event", "heartbeat")
                    put("payload", JSONObject())
                    put("ref", refCounter.getAndIncrement().toString())
                }
                if (!ws.send(hb.toString())) break
            }
        }
    }

    private fun scheduleReconnect() {
        if (!shouldStayConnected) return
        val creds = activeCreds ?: return
        _state.value = RealtimeConnectionState.RECONNECTING
        reconnectJob?.cancel()
        reconnectAttempt = (reconnectAttempt + 1).coerceAtMost(6)
        val backoffMs = (2_000L * reconnectAttempt).coerceAtMost(20_000L)
        reconnectJob = scope.launch(Dispatchers.IO) {
            delay(backoffMs)
            if (shouldStayConnected && activeCreds == creds) {
                openSocket(creds)
            }
        }
    }

    companion object {
        const val CHANNEL_TOPIC = "realtime:dagus-pos-sync"
        const val YAPE_CHANNEL_TOPIC = "realtime:dagus-yape-alerts"

        val WATCHED_TABLES = listOf(
            SupabaseCloudService.TABLE_USERS,
            SupabaseCloudService.TABLE_CATEGORIES,
            SupabaseCloudService.TABLE_SUBCATEGORIES,
            SupabaseCloudService.TABLE_PRODUCTS,
            SupabaseCloudService.TABLE_STOCK_BATCHES,
            SupabaseCloudService.TABLE_CUSTOMERS,
            SupabaseCloudService.TABLE_SALES
        )

        fun buildRealtimeWebSocketUrl(baseUrl: String, anonKey: String): String {
            val wssBase = baseUrl.trim().trimEnd('/').replaceFirst("https://", "wss://")
            val encodedKey = URLEncoder.encode(anonKey.trim(), "UTF-8")
            return "$wssBase/realtime/v1/websocket?apikey=$encodedKey&vsn=1.0.0"
        }

        fun buildPhxJoinPayload(anonKey: String, ref: String): String {
            val postgresChanges = JSONArray()
            WATCHED_TABLES.forEach { table ->
                postgresChanges.put(
                    JSONObject().apply {
                        put("event", "*")
                        put("schema", "public")
                        put("table", table)
                    }
                )
            }
            val config = JSONObject().apply {
                put("broadcast", JSONObject().put("self", false))
                put("presence", JSONObject().put("key", ""))
                put("postgres_changes", postgresChanges)
            }
            val payload = JSONObject().apply {
                put("config", config)
                put("access_token", anonKey.trim())
            }
            return JSONObject().apply {
                put("topic", CHANNEL_TOPIC)
                put("event", "phx_join")
                put("payload", payload)
                put("ref", ref)
            }.toString()
        }

        fun buildYapeAlertPhxJoinPayload(anonKey: String, ref: String): String {
            val postgresChanges = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("event", "INSERT")
                        put("schema", "public")
                        put("table", YapePaymentParser.TABLE_CASH_MOVEMENTS)
                        put("filter", "type=eq.${YapePaymentParser.YAPE_ALERT_TYPE}")
                    }
                )
            }
            val config = JSONObject().apply {
                put("broadcast", JSONObject().put("self", false))
                put("presence", JSONObject().put("key", ""))
                put("postgres_changes", postgresChanges)
            }
            val payload = JSONObject().apply {
                put("config", config)
                put("access_token", anonKey.trim())
            }
            return JSONObject().apply {
                put("topic", YAPE_CHANNEL_TOPIC)
                put("event", "phx_join")
                put("payload", payload)
                put("ref", ref)
            }.toString()
        }
    }
}
