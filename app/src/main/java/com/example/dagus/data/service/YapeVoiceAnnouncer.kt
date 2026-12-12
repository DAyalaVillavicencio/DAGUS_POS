package com.example.dagus.data.service

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import java.util.UUID

/**
 * Announces incoming Yape payments aloud in natural Peruvian Spanish using Android's
 * on-device [TextToSpeech] engine with [AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE]
 * so payments are clearly audible even while the device screen is locked.
 */
object YapeVoiceAnnouncer {
    private const val TAG = "YapeVoiceAnnouncer"
    private const val DEDUP_WINDOW_MS = 12_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var isInitialized = false

    @Volatile
    private var isInitializing = false

    private val pendingUtterances = ArrayDeque<Pair<String, Boolean>>()
    private val recentSpokenFingerprints = LinkedHashMap<String, Long>()

    /**
     * Converts a numeric amount in Peruvian soles into natural Spanish speech text:
     * - `15.50` -> `"15 soles con 50 céntimos"`
     * - `20.00` -> `"20 soles"`
     * - `1.00`  -> `"1 sol"`
     * - `1.50`  -> `"1 sol con 50 céntimos"`
     * - `0.10`  -> `"10 céntimos"`
     */
    fun formatAmountInSpanishSoles(amount: Double): String {
        val safeAmount = if (amount.isNaN() || amount.isInfinite() || amount < 0.0) 0.0 else amount
        val totalCents = BigDecimal.valueOf(safeAmount)
            .setScale(2, RoundingMode.HALF_UP)
            .movePointRight(2)
            .toLong()
            .coerceAtLeast(0L)

        val soles = totalCents / 100L
        val centimos = (totalCents % 100L).toInt()

        val solesPart = when (soles) {
            0L -> ""
            1L -> "1 sol"
            else -> "$soles soles"
        }
        val centimosPart = when (centimos) {
            0 -> ""
            1 -> "1 céntimo"
            else -> "$centimos céntimos"
        }

        return when {
            solesPart.isNotEmpty() && centimosPart.isNotEmpty() -> "$solesPart con $centimosPart"
            solesPart.isNotEmpty() -> solesPart
            centimosPart.isNotEmpty() -> centimosPart
            else -> "0 soles"
        }
    }

    /**
     * Builds the full spoken phrase:
     * `"Yape recibido de [Nombre del remitente] por [monto en soles]"`.
     */
    fun buildAnnouncement(alert: YapePaymentAlert): String {
        val cleanSender = alert.sender.trim().ifBlank { "Cliente Yape" }
        val spokenAmount = formatAmountInSpanishSoles(alert.amount)
        return "Yape recibido de $cleanSender por $spokenAmount"
    }

    /**
     * Pre-initializes the system [TextToSpeech] engine so the first incoming payment is
     * spoken without cold-start delay.
     */
    fun warmUp(context: Context) {
        if (SupabaseConfigResolver.disableNetworkForTests) return
        if (!YapeDetectorPreferences.isVoiceReadoutEnabled(context)) return
        ensureInitialized(context.applicationContext)
    }

    /**
     * Speaks the Yape alert aloud in Spanish if the user has "Leer Yapes en voz alta" enabled.
     *
     * @param delayMillis Optional delay (e.g. after the cash chime) before speaking.
     * @param forceReplay If true, bypasses short-window deduplication and flushes current speech
     *                    (used by the Settings test button so users can test volume repeatedly).
     */
    fun speakIfEnabled(
        context: Context,
        alert: YapePaymentAlert,
        delayMillis: Long = 0L,
        forceReplay: Boolean = false
    ) {
        val appContext = context.applicationContext
        if (!YapeDetectorPreferences.isVoiceReadoutEnabled(appContext)) return
        if (SupabaseConfigResolver.disableNetworkForTests) return

        val fingerprint = alert.semanticFingerprint()
        val alreadySpokenRecently = isDuplicateRecent(fingerprint)
        if (!forceReplay && alreadySpokenRecently) return

        val announcement = buildAnnouncement(alert)
        if (delayMillis > 0L) {
            scope.launch {
                delay(delayMillis)
                enqueueOrSpeak(appContext, announcement, flush = forceReplay)
            }
        } else {
            enqueueOrSpeak(appContext, announcement, flush = forceReplay)
        }
    }

    private fun isDuplicateRecent(fingerprint: String): Boolean {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val iter = recentSpokenFingerprints.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (now - entry.value > DEDUP_WINDOW_MS) {
                    iter.remove()
                }
            }
            val prev = recentSpokenFingerprints[fingerprint]
            if (prev != null && now - prev <= DEDUP_WINDOW_MS) {
                return true
            }
            recentSpokenFingerprints[fingerprint] = now
            return false
        }
    }

    private fun enqueueOrSpeak(appContext: Context, text: String, flush: Boolean) {
        val readyEngine: TextToSpeech? = synchronized(lock) {
            if (isInitialized && tts != null) {
                tts
            } else {
                if (flush) pendingUtterances.clear()
                if (pendingUtterances.size >= 8) pendingUtterances.removeFirst()
                pendingUtterances.addLast(text to flush)
                null
            }
        }

        if (readyEngine != null) {
            speakNow(readyEngine, text, flush)
        } else {
            ensureInitialized(appContext)
        }
    }

    private fun ensureInitialized(appContext: Context) {
        synchronized(lock) {
            if (isInitialized || isInitializing) return
            isInitializing = true
        }

        runCatching {
            lateinit var engine: TextToSpeech
            engine = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    configureEngine(engine)
                    val toSpeak: List<Pair<String, Boolean>> = synchronized(lock) {
                        tts = engine
                        isInitialized = true
                        isInitializing = false
                        val queued = pendingUtterances.toList()
                        pendingUtterances.clear()
                        queued
                    }
                    toSpeak.forEach { (msg, flush) ->
                        speakNow(engine, msg, flush)
                    }
                } else {
                    Log.w(TAG, "No se pudo inicializar TextToSpeech (status=$status)")
                    synchronized(lock) {
                        isInitializing = false
                        isInitialized = false
                        pendingUtterances.clear()
                    }
                    runCatching { engine.shutdown() }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Error iniciando TextToSpeech: ${err.message}")
            synchronized(lock) {
                isInitializing = false
                isInitialized = false
                pendingUtterances.clear()
            }
        }
    }

    private fun configureEngine(engine: TextToSpeech) {
        runCatching {
            val preferredLocales = listOf(
                Locale.forLanguageTag("es-PE"),
                Locale.forLanguageTag("es-ES"),
                Locale.forLanguageTag("es")
            )
            for (locale in preferredLocales) {
                val res = engine.setLanguage(locale)
                if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                    break
                }
            }
            engine.setSpeechRate(1.0f)
            engine.setPitch(1.0f)
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        }.onFailure { err ->
            Log.w(TAG, "Error configurando parámetros de TextToSpeech: ${err.message}")
        }
    }

    private fun speakNow(engine: TextToSpeech, text: String, flush: Boolean) {
        runCatching {
            val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            engine.speak(text, queueMode, params, "yape-${UUID.randomUUID()}")
        }.onFailure { err ->
            Log.w(TAG, "Error pronunciando alerta Yape: ${err.message}")
        }
    }
}
