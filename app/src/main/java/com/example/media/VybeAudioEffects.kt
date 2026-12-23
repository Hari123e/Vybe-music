package com.example.media

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log

data class EqualizerPresetSpec(
    val id: String,
    val label: String,
    val bandLevelsMb: List<Int>,
    val bassStrength: Int
)

object VybeEqualizerPresets {
    val ALL = listOf(
        EqualizerPresetSpec("flat", "Reference Flat", listOf(0, 0, 0, 0, 0), 0),
        EqualizerPresetSpec("audiophile", "Audiophile Air", listOf(150, 50, 0, 200, 350), 180),
        EqualizerPresetSpec("bass", "Sub Bass", listOf(550, 350, 50, 100, 200), 650),
        EqualizerPresetSpec("vocal", "Vocal Clarity", listOf(-100, 100, 450, 350, 100), 100),
        EqualizerPresetSpec("midnight", "Midnight Spatial", listOf(300, 100, -100, 250, 450), 380)
    )
}

class VybeAudioEffectsManager {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var attachedSessionId: Int = 0

    var isSupported: Boolean = false
        private set

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == attachedSessionId) return
        release()
        attachedSessionId = audioSessionId
        try {
            equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
            bassBoost = BassBoost(0, audioSessionId).apply { enabled = true }
            isSupported = true
        } catch (e: Exception) {
            Log.w("VybeEQ", "Device audio effects unavailable for session $audioSessionId: ${e.message}")
            isSupported = false
        }
    }

    fun applyBands(bandLevelsMb: List<Int>, bassStrength: Int) {
        try {
            equalizer?.let { eq ->
                val count = eq.numberOfBands.toInt()
                val minLevel = eq.bandLevelRange[0].toInt()
                val maxLevel = eq.bandLevelRange[1].toInt()
                for (i in 0 until minOf(count, bandLevelsMb.size)) {
                    val clamped = bandLevelsMb[i].coerceIn(minLevel, maxLevel).toShort()
                    eq.setBandLevel(i.toShort(), clamped)
                }
            }
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    bb.setStrength(bassStrength.coerceIn(0, 1000).toShort())
                }
            }
        } catch (e: Exception) {
            Log.w("VybeEQ", "Failed to apply EQ settings: ${e.message}")
        }
    }

    fun release() {
        try {
            equalizer?.release()
            bassBoost?.release()
        } catch (_: Exception) {
        }
        equalizer = null
        bassBoost = null
        attachedSessionId = 0
        isSupported = false
    }
}
