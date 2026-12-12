package com.example.dagus.data.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Plays a crisp, unmistakable cash-register / coin chime ("ka-ching!") when a Yape payment
 * alert arrives in real time, with automatic fallback to ToneGenerator if AudioTrack is unavailable.
 */
object YapeSoundPlayer {
    private val soundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun playCashChime(context: Context? = null) {
        if (SupabaseConfigResolver.disableNetworkForTests) return
        soundScope.launch {
            val audioManager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager?.ringerMode == AudioManager.RINGER_MODE_SILENT) {
                return@launch
            }
            val played = runCatching { playSynthesizedCoinChime() }.getOrDefault(false)
            if (!played) {
                playToneFallback()
            }
        }
    }

    private fun playSynthesizedCoinChime(): Boolean {
        val sampleRate = 22050
        val durationMs = 420
        val totalSamples = (sampleRate * durationMs) / 1000
        val pcm = ShortArray(totalSamples)

        // Two-note metallic coin / cash-register chime: B5 (987.77 Hz) -> E6 (1318.51 Hz) with bell harmonics
        val noteSplit = (sampleRate * 115) / 1000
        for (i in 0 until totalSamples) {
            val sampleVal = if (i < noteSplit) {
                val t = i.toDouble() / sampleRate.toDouble()
                val env = exp(-t * 14.0)
                val base = sin(2.0 * PI * 987.77 * t)
                val harmonic = 0.45 * sin(2.0 * PI * 1975.53 * t)
                val shimmer = 0.20 * sin(2.0 * PI * 2963.30 * t)
                (base + harmonic + shimmer) * env * 0.55
            } else {
                val t = (i - noteSplit).toDouble() / sampleRate.toDouble()
                val env = exp(-t * 8.5)
                val base = sin(2.0 * PI * 1318.51 * t)
                val harmonic = 0.45 * sin(2.0 * PI * 2637.02 * t)
                val shimmer = 0.25 * sin(2.0 * PI * 3955.53 * t)
                (base + harmonic + shimmer) * env * 0.62
            }
            pcm[i] = (sampleVal.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(maxOf(pcm.size * 2, minBuf))
            .build()

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return false
        }

        return try {
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((durationMs + 80).toLong())
            true
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun playToneFallback() {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            try {
                tg.startTone(ToneGenerator.TONE_PROP_ACK, 260)
                Thread.sleep(320L)
            } finally {
                tg.release()
            }
        }
    }
}
