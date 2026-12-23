package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vybePrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "vybe_audio_prefs")

data class AudioSettingsState(
    val audioQuality: AudioQualityTier = AudioQualityTier.HIGH,
    val networkMode: StreamingNetworkMode = StreamingNetworkMode.AUTO,
    val downloadQuality: AudioQualityTier = AudioQualityTier.HIGH,
    val wifiOnlyHiRes: Boolean = true,
    val cacheLimitMb: Int = 1024,
    val crossfadeSeconds: Int = 3,
    val volumeNormalization: Boolean = true,
    val eqPresetId: String = "audiophile",
    val bassStrength: Int = 180,
    val customBandLevels: List<Int> = listOf(150, 50, 0, 200, 350),
    val lastTrackId: String = "",
    val lastPositionMs: Long = 0L
)

class AudioPreferencesRepository(private val context: Context) {

    private object Keys {
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val NETWORK_MODE = stringPreferencesKey("network_mode")
        val DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        val WIFI_ONLY_HIRES = booleanPreferencesKey("wifi_only_hires")
        val CACHE_LIMIT_MB = intPreferencesKey("cache_limit_mb")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_sec")
        val VOLUME_NORM = booleanPreferencesKey("volume_norm")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val BASS_STRENGTH = intPreferencesKey("bass_strength")
        val BANDS_CSV = stringPreferencesKey("eq_bands_csv")
        val LAST_TRACK_ID = stringPreferencesKey("last_track_id")
        val LAST_POS_MS = longPreferencesKey("last_pos_ms")
    }

    val settingsFlow: Flow<AudioSettingsState> = context.vybePrefsDataStore.data.map { prefs ->
        val bandsCsv = prefs[Keys.BANDS_CSV] ?: "150,50,0,200,350"
        val bands = bandsCsv.split(",").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 5 }
            ?: listOf(150, 50, 0, 200, 350)
        AudioSettingsState(
            audioQuality = AudioQualityTier.fromRaw(prefs[Keys.AUDIO_QUALITY]),
            networkMode = StreamingNetworkMode.entries.firstOrNull {
                it.name == prefs[Keys.NETWORK_MODE]
            } ?: StreamingNetworkMode.AUTO,
            downloadQuality = AudioQualityTier.fromRaw(prefs[Keys.DOWNLOAD_QUALITY]),
            wifiOnlyHiRes = prefs[Keys.WIFI_ONLY_HIRES] ?: true,
            cacheLimitMb = prefs[Keys.CACHE_LIMIT_MB] ?: 1024,
            crossfadeSeconds = prefs[Keys.CROSSFADE_SEC] ?: 3,
            volumeNormalization = prefs[Keys.VOLUME_NORM] ?: true,
            eqPresetId = prefs[Keys.EQ_PRESET] ?: "audiophile",
            bassStrength = prefs[Keys.BASS_STRENGTH] ?: 180,
            customBandLevels = bands,
            lastTrackId = prefs[Keys.LAST_TRACK_ID] ?: "",
            lastPositionMs = prefs[Keys.LAST_POS_MS] ?: 0L
        )
    }

    suspend fun updateQuality(tier: AudioQualityTier) {
        context.vybePrefsDataStore.edit { it[Keys.AUDIO_QUALITY] = tier.name }
    }

    suspend fun updateNetworkMode(mode: StreamingNetworkMode) {
        context.vybePrefsDataStore.edit { it[Keys.NETWORK_MODE] = mode.name }
    }

    suspend fun updateDownloadQuality(tier: AudioQualityTier) {
        context.vybePrefsDataStore.edit { it[Keys.DOWNLOAD_QUALITY] = tier.name }
    }

    suspend fun updateWifiOnlyHiRes(enabled: Boolean) {
        context.vybePrefsDataStore.edit { it[Keys.WIFI_ONLY_HIRES] = enabled }
    }

    suspend fun updateCacheLimit(limitMb: Int) {
        context.vybePrefsDataStore.edit { it[Keys.CACHE_LIMIT_MB] = limitMb.coerceIn(64, 32768) }
    }

    suspend fun updateCrossfade(seconds: Int) {
        context.vybePrefsDataStore.edit { it[Keys.CROSSFADE_SEC] = seconds.coerceIn(0, 12) }
    }

    suspend fun updateVolumeNormalization(enabled: Boolean) {
        context.vybePrefsDataStore.edit { it[Keys.VOLUME_NORM] = enabled }
    }

    suspend fun updateEqualizer(presetId: String, bands: List<Int>, bassStrength: Int) {
        context.vybePrefsDataStore.edit {
            it[Keys.EQ_PRESET] = presetId
            it[Keys.BANDS_CSV] = bands.joinToString(",")
            it[Keys.BASS_STRENGTH] = bassStrength.coerceIn(0, 1000)
        }
    }

    suspend fun persistPlaybackPosition(trackId: String, positionMs: Long) {
        context.vybePrefsDataStore.edit {
            it[Keys.LAST_TRACK_ID] = trackId
            it[Keys.LAST_POS_MS] = positionMs.coerceAtLeast(0L)
        }
    }
}
