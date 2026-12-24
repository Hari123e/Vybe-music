package com.example.media

import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.AudioSettingsState
import com.example.data.RepeatModeOption
import com.example.data.VybeTrack
import com.google.common.util.concurrent.ListenableFuture
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class NetworkStatus(
    val isConnected: Boolean = false,
    val isWifi: Boolean = false,
    val downstreamKbps: Int = 0
) {
    val label: String
        get() = when {
            !isConnected -> "Offline"
            isWifi -> if (downstreamKbps > 0) "Wi-Fi · ${downstreamKbps / 1000} Mbps" else "Wi-Fi"
            else -> if (downstreamKbps > 0) "Cellular · ${downstreamKbps / 1000} Mbps" else "Cellular"
        }
}

data class PlaybackUiState(
    val currentTrack: VybeTrack? = null,
    val queue: List<VybeTrack> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingSec: Int = 0,
    val errorMessage: String? = null,
    val networkStatus: NetworkStatus = NetworkStatus(),
    val eqHardwareAvailable: Boolean = false,
    val lastStartupLatencyMs: Long = 0L
)

class VybePlaybackController(
    private val appContext: Context,
    private val onTrackStarted: (VybeTrack) -> Unit,
    private val onPersistPosition: (String, Long) -> Unit,
    private val onPlaybackFailed: (VybeTrack, Int?, Boolean) -> Unit = { _, _, _ -> }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var playRequestTimestampMs: Long = 0L
    private val effectsManager = VybeAudioEffectsManager()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshNetworkStatus()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refreshNetworkStatus()
        override fun onLost(network: Network) = refreshNetworkStatus()
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying && playRequestTimestampMs > 0L) {
                val latency = (System.currentTimeMillis() - playRequestTimestampMs).coerceAtLeast(0L)
                playRequestTimestampMs = 0L
                _state.update { it.copy(lastStartupLatencyMs = latency) }
            }
            if (isPlaying) startPositionTicker() else stopPositionTicker()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = mediaController?.duration?.takeIf { d -> d > 0 } ?: it.durationMs
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId ?: return
            val matched = _state.value.queue.firstOrNull { it.id == id }
            if (matched != null) {
                _state.update {
                    it.copy(
                        currentTrack = matched,
                        durationMs = mediaController?.duration?.takeIf { d -> d > 0 } ?: matched.durationMs,
                        errorMessage = null
                    )
                }
                onTrackStarted(matched)
            }
        }

        @OptIn(UnstableApi::class)
        override fun onPlayerError(error: PlaybackException) {
            Log.e("VybePlayer", "Playback error: ${error.errorCodeName}", error)
            val failedTrack = _state.value.currentTrack
            val causes = generateSequence<Throwable>(error) { it.cause }.toList()
            val httpErr = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
            val responseCode = httpErr?.responseCode
            val isLocalUriError = failedTrack?.streamUrl?.let {
                it.startsWith("content://") || it.startsWith("file://")
            } == true
            val isNetworkDown = causes.any {
                it is UnknownHostException || it is ConnectException || it is SocketTimeoutException
            }

            val friendlyMessage = when {
                responseCode == 404 ->
                    "This song's audio file was deleted from VYBE Cloud storage. Ask the owner to re-upload or remove it."
                responseCode == 401 || responseCode == 403 ->
                    "VYBE Cloud blocked access to this audio file (HTTP $responseCode). Checking Storage rules or token…"
                responseCode != null ->
                    "Stream server returned HTTP $responseCode. Please try again."
                isLocalUriError ->
                    "This track points to a local file from another device or a deleted file. Re-upload it to VYBE Cloud so every account can play it."
                isNetworkDown ->
                    "No internet connection or stream server unreachable."
                else ->
                    "Playback failed (${error.errorCodeName}). Check stream URL or connection."
            }

            _state.update {
                it.copy(
                    isBuffering = false,
                    errorMessage = friendlyMessage
                )
            }
            if (failedTrack != null) {
                onPlaybackFailed(failedTrack, responseCode, isLocalUriError)
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            effectsManager.attachToSession(audioSessionId)
            _state.update { it.copy(eqHardwareAvailable = effectsManager.isSupported) }
        }
    }

    fun initialize() {
        refreshNetworkStatus()
        runCatching { connectivityManager.registerDefaultNetworkCallback(networkCallback) }

        val sessionToken = SessionToken(appContext, ComponentName(appContext, VybePlaybackService::class.java))
        controllerFuture = MediaController.Builder(appContext, sessionToken).buildAsync().also { future ->
            future.addListener(
                {
                    try {
                        val controller = future.get()
                        mediaController = controller
                        controller.addListener(playerListener)
                        _state.update {
                            it.copy(
                                isPlaying = controller.isPlaying,
                                shuffleEnabled = controller.shuffleModeEnabled
                            )
                        }
                        if (controller.isPlaying) startPositionTicker()
                    } catch (e: Exception) {
                        Log.e("VybePlayer", "Failed to bind MediaController", e)
                    }
                },
                ContextCompat.getMainExecutor(appContext)
            )
        }
    }

    private fun refreshNetworkStatus() {
        try {
            val active = connectivityManager.activeNetwork
            val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
            val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val downKbps = caps?.linkDownstreamBandwidthKbps ?: 0
            _state.update {
                it.copy(
                    networkStatus = NetworkStatus(
                        isConnected = connected,
                        isWifi = wifi,
                        downstreamKbps = downKbps
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    fun playTrack(track: VybeTrack, queue: List<VybeTrack> = listOf(track), startPositionMs: Long = 0L) {
        val controller = mediaController ?: run {
            _state.update { it.copy(errorMessage = "Audio engine is still connecting. Tap play again.") }
            return
        }
        val activeQueue = if (queue.any { it.id == track.id }) queue else listOf(track) + queue
        val mediaItems = activeQueue.map { it.toMediaItem() }
        val startIndex = activeQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        playRequestTimestampMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                queue = activeQueue,
                currentTrack = track,
                positionMs = startPositionMs,
                durationMs = track.durationMs,
                errorMessage = null
            )
        }
        controller.setMediaItems(mediaItems, startIndex, startPositionMs)
        controller.prepare()
        controller.play()
        onTrackStarted(track)
    }

    fun addToQueue(track: VybeTrack) {
        val controller = mediaController ?: return
        if (_state.value.queue.none { it.id == track.id }) {
            controller.addMediaItem(track.toMediaItem())
            _state.update { it.copy(queue = it.queue + track) }
        }
    }

    fun removeFromQueue(trackId: String) {
        val controller = mediaController ?: return
        val index = _state.value.queue.indexOfFirst { it.id == trackId }
        if (index >= 0) {
            controller.removeMediaItem(index)
            _state.update { st ->
                val updated = st.queue.toMutableList().apply { removeAt(index) }
                st.copy(queue = updated)
            }
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) controller.pause() else controller.play()
    }

    fun pause() {
        mediaController?.pause()
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        controller.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun skipNext() {
        mediaController?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem()
    }

    fun skipPrevious() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 4000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
        }
    }

    fun toggleShuffle() {
        val controller = mediaController ?: return
        val next = !controller.shuffleModeEnabled
        controller.shuffleModeEnabled = next
        _state.update { it.copy(shuffleEnabled = next) }
    }

    fun cycleRepeatMode() {
        val controller = mediaController ?: return
        val next = when (_state.value.repeatMode) {
            RepeatModeOption.OFF -> RepeatModeOption.ALL
            RepeatModeOption.ALL -> RepeatModeOption.ONE
            RepeatModeOption.ONE -> RepeatModeOption.OFF
        }
        controller.repeatMode = when (next) {
            RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
            RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        mediaController?.setPlaybackSpeed(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun applyEqualizerSettings(settings: AudioSettingsState) {
        effectsManager.applyBands(settings.customBandLevels, settings.bassStrength)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSec = 0) }
            return
        }
        var remaining = minutes * 60
        _state.update { it.copy(sleepTimerRemainingSec = remaining) }
        sleepTimerJob = scope.launch {
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining -= 1
                _state.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            mediaController?.pause()
            _state.update { it.copy(sleepTimerRemainingSec = 0) }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            var tick = 0
            while (isActive) {
                val c = mediaController
                if (c != null) {
                    val pos = c.currentPosition.coerceAtLeast(0L)
                    val dur = c.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    val buf = c.bufferedPosition.coerceAtLeast(0L)
                    _state.update {
                        it.copy(positionMs = pos, durationMs = dur, bufferedPositionMs = buf)
                    }
                    tick++
                    if (tick % 10 == 0) {
                        _state.value.currentTrack?.id?.let { id -> onPersistPosition(id, pos) }
                    }
                }
                delay(500L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        val pos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
        _state.value.currentTrack?.id?.let { id -> onPersistPosition(id, pos) }
    }

    fun updateTrackMetadata(updated: VybeTrack) {
        _state.update { s ->
            val updatedCurrent = if (s.currentTrack?.id == updated.id) {
                s.currentTrack.copy(
                    title = updated.title.ifBlank { s.currentTrack.title },
                    artist = updated.artist.ifBlank { s.currentTrack.artist },
                    artworkUrl = updated.artworkUrl.ifBlank { s.currentTrack.artworkUrl },
                    genre = updated.genre.ifBlank { s.currentTrack.genre }
                )
            } else s.currentTrack
            val updatedQueue = s.queue.map { q ->
                if (q.id == updated.id) {
                    q.copy(
                        title = updated.title.ifBlank { q.title },
                        artist = updated.artist.ifBlank { q.artist },
                        artworkUrl = updated.artworkUrl.ifBlank { q.artworkUrl },
                        genre = updated.genre.ifBlank { q.genre }
                    )
                } else q
            }
            s.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    private fun VybeTrack.toMediaItem(): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setGenre(genre)
        if (artworkUrl.isNotBlank() && (artworkUrl.startsWith("http") || artworkUrl.startsWith("content") || artworkUrl.startsWith("file"))) {
            metadataBuilder.setArtworkUri(Uri.parse(artworkUrl))
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(streamUrl))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    fun release() {
        stopPositionTicker()
        sleepTimerJob?.cancel()
        effectsManager.release()
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
    }
}
