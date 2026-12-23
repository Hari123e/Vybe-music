package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.core.UiState
import com.example.data.AiMixSuggestion
import com.example.data.AudioMetadataInspector
import com.example.data.AudioPreferencesRepository
import com.example.data.AudioQualityTier
import com.example.data.AudioSettingsState
import com.example.data.AuditLogRecord
import com.example.data.CopyrightClaimRecord
import com.example.data.DownloadRecord
import com.example.data.ExternalMusicResult
import com.example.data.LikedTrackRecord
import com.example.data.ListeningHistoryEntry
import com.example.data.LocalAudioItem
import com.example.data.PlaybackSource
import com.example.data.StreamingNetworkMode
import com.example.data.UploadJobRecord
import com.example.data.UploadJobStatus
import com.example.data.UserPlaylist
import com.example.data.UserProfile
import com.example.data.VybeAiRepository
import com.example.data.VybeAlbum
import com.example.data.VybeFirestoreRepository
import com.example.data.VybeTrack
import com.example.data.YouTubeDataApiProvider
import com.example.media.PlaybackUiState
import com.example.media.VybeEqualizerPresets
import com.example.media.VybePlaybackController
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VybeViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val repository: VybeFirestoreRepository = VybeFirestoreRepository(
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    ),
    private val prefsRepo: AudioPreferencesRepository = AudioPreferencesRepository(appContext),
    private val aiRepo: VybeAiRepository = VybeAiRepository(),
    private val youtubeProvider: YouTubeDataApiProvider = YouTubeDataApiProvider(apiKey = "")
) : ViewModel() {

    val playbackController = VybePlaybackController(
        appContext = appContext,
        onTrackStarted = { track ->
            val src = when {
                track.streamUrl.startsWith("content://") -> PlaybackSource.LOCAL_DEVICE
                else -> PlaybackSource.VYBE_CLOUD
            }
            viewModelScope.launch {
                repository.recordPlayback(track, src)
            }
        },
        onPersistPosition = { trackId, posMs ->
            viewModelScope.launch { prefsRepo.persistPlaybackPosition(trackId, posMs) }
        }
    )

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state

    val audioSettings: StateFlow<AudioSettingsState> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AudioSettingsState())

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _localTracks = MutableStateFlow<List<LocalAudioItem>>(emptyList())
    val localTracks: StateFlow<List<LocalAudioItem>> = _localTracks.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _aiMixesState = MutableStateFlow<UiState<List<AiMixSuggestion>>>(UiState.Idle)
    val aiMixesState: StateFlow<UiState<List<AiMixSuggestion>>> = _aiMixesState.asStateFlow()

    private val _externalSearchState = MutableStateFlow<UiState<List<ExternalMusicResult>>>(UiState.Idle)
    val externalSearchState: StateFlow<UiState<List<ExternalMusicResult>>> = _externalSearchState.asStateFlow()

    val isYouTubeConfigured: Boolean get() = youtubeProvider.isConfigured

    private fun <T> unwrapFirestoreState(
        sourceFlow: kotlinx.coroutines.flow.Flow<T>,
        fallbackMessage: String
    ): StateFlow<UiState<T>> = sourceFlow
        .map<T, UiState<T>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(UiState.Error(rootError.message ?: fallbackMessage))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val catalogueTracksState: StateFlow<UiState<List<VybeTrack>>> =
        unwrapFirestoreState(repository.observePublishedTracks(), "Failed to load VYBE catalogue")

    val catalogueAlbumsState: StateFlow<UiState<List<VybeAlbum>>> =
        unwrapFirestoreState(repository.observePublishedAlbums(), "Failed to load albums")

    val likedTracksState: StateFlow<UiState<List<LikedTrackRecord>>> =
        unwrapFirestoreState(repository.observeLikedTracks(), "Failed to load liked tracks")

    val historyState: StateFlow<UiState<List<ListeningHistoryEntry>>> =
        unwrapFirestoreState(repository.observeHistory(), "Failed to load listening history")

    val playlistsState: StateFlow<UiState<List<UserPlaylist>>> =
        unwrapFirestoreState(repository.observePlaylists(), "Failed to load playlists")

    val downloadsState: StateFlow<UiState<List<DownloadRecord>>> =
        unwrapFirestoreState(repository.observeDownloads(), "Failed to load downloads")

    private val _adminTracksState = MutableStateFlow<UiState<List<VybeTrack>>>(UiState.Idle)
    val adminTracksState: StateFlow<UiState<List<VybeTrack>>> = _adminTracksState.asStateFlow()

    private val _uploadJobsState = MutableStateFlow<UiState<List<UploadJobRecord>>>(UiState.Idle)
    val uploadJobsState: StateFlow<UiState<List<UploadJobRecord>>> = _uploadJobsState.asStateFlow()

    private val _claimsState = MutableStateFlow<UiState<List<CopyrightClaimRecord>>>(UiState.Idle)
    val claimsState: StateFlow<UiState<List<CopyrightClaimRecord>>> = _claimsState.asStateFlow()

    private val _auditLogsState = MutableStateFlow<UiState<List<AuditLogRecord>>>(UiState.Idle)
    val auditLogsState: StateFlow<UiState<List<AuditLogRecord>>> = _auditLogsState.asStateFlow()

    init {
        playbackController.initialize()
        bootstrapUserSession()
    }

    private fun bootstrapUserSession() {
        viewModelScope.launch {
            repository.ensureUserProfile().onSuccess { _userProfile.value = it }
            val admin = repository.checkIsAdmin()
            _isAdmin.value = admin
            if (admin) {
                observeAdminCollections()
            }
        }
        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { settings ->
                playbackController.applyEqualizerSettings(settings)
            }
        }
    }

    private fun observeAdminCollections() {
        viewModelScope.launch {
            repository.observeAllTracksAdmin()
                .map<List<VybeTrack>, UiState<List<VybeTrack>>> { UiState.Success(it) }
                .catch { e ->
                    val fe = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && e is CancellationException) throw e
                    emit(UiState.Error((fe ?: e).message ?: "Failed to load admin tracks"))
                }
                .collect { _adminTracksState.value = it }
        }
        viewModelScope.launch {
            repository.observeUploadJobsAdmin()
                .map<List<UploadJobRecord>, UiState<List<UploadJobRecord>>> { UiState.Success(it) }
                .catch { e ->
                    val fe = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && e is CancellationException) throw e
                    emit(UiState.Error((fe ?: e).message ?: "Failed to load upload jobs"))
                }
                .collect { _uploadJobsState.value = it }
        }
        viewModelScope.launch {
            repository.observeAllClaimsAdmin()
                .map<List<CopyrightClaimRecord>, UiState<List<CopyrightClaimRecord>>> { UiState.Success(it) }
                .catch { e ->
                    val fe = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && e is CancellationException) throw e
                    emit(UiState.Error((fe ?: e).message ?: "Failed to load claims"))
                }
                .collect { _claimsState.value = it }
        }
        viewModelScope.launch {
            repository.observeAuditLogsAdmin()
                .map<List<AuditLogRecord>, UiState<List<AuditLogRecord>>> { UiState.Success(it) }
                .catch { e ->
                    val fe = generateSequence(e) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && e is CancellationException) throw e
                    emit(UiState.Error((fe ?: e).message ?: "Failed to load audit logs"))
                }
                .collect { _auditLogsState.value = it }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    // --- Local Device Import (Zero-permission SAF) ---

    fun importLocalAudioUris(uris: List<Uri>, autoPlayFirst: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = mutableListOf<LocalAudioItem>()
            var failures = 0
            for (uri in uris) {
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                AudioMetadataInspector.inspectUri(appContext, uri)
                    .onSuccess { imported.add(it) }
                    .onFailure { failures++ }
            }
            if (imported.isNotEmpty()) {
                val merged = (_localTracks.value + imported).distinctBy { it.uriString }
                _localTracks.value = merged
                _statusMessage.value = buildString {
                    append("Imported ${imported.size} local track(s)")
                    if (failures > 0) append(" ($failures unsupported)")
                }
                if (autoPlayFirst) {
                    val queue = merged.map { it.toVybeTrack() }
                    playbackController.playTrack(imported.first().toVybeTrack(), queue)
                }
            } else {
                _statusMessage.value = "Could not import selected file(s). Supported: MP3, FLAC, WAV, AAC, M4A, OGG, OPUS."
            }
        }
    }

    // --- Library & Playlist Actions ---

    fun toggleLikeTrack(track: VybeTrack) {
        val likedList = (likedTracksState.value as? UiState.Success)?.data.orEmpty()
        val isLiked = likedList.any { it.trackId == track.id }
        viewModelScope.launch {
            repository.toggleLike(track, isLiked)
                .onSuccess {
                    _statusMessage.value = if (isLiked) "Removed from Liked Songs" else "Added to Liked Songs"
                }
                .onFailure { _statusMessage.value = it.message ?: "Could not update favourite" }
        }
    }

    fun createPlaylist(title: String, description: String = "", mood: String = "") {
        viewModelScope.launch {
            repository.createPlaylist(title, description, mood)
                .onSuccess { _statusMessage.value = "Playlist \"$title\" created" }
                .onFailure { _statusMessage.value = it.message ?: "Failed to create playlist" }
        }
    }

    fun addTrackToPlaylist(playlist: UserPlaylist, trackId: String) {
        viewModelScope.launch {
            repository.updatePlaylistTracks(playlist.id, playlist.trackIds + trackId)
                .onSuccess { _statusMessage.value = "Added to ${playlist.title}" }
                .onFailure { _statusMessage.value = it.message ?: "Failed to update playlist" }
        }
    }

    fun removeTrackFromPlaylist(playlist: UserPlaylist, trackId: String) {
        viewModelScope.launch {
            repository.updatePlaylistTracks(playlist.id, playlist.trackIds.filterNot { it == trackId })
                .onFailure { _statusMessage.value = it.message ?: "Failed to remove track" }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
                .onSuccess { _statusMessage.value = "Playlist deleted" }
                .onFailure { _statusMessage.value = it.message ?: "Failed to delete playlist" }
        }
    }

    fun queueDownloadRecord(track: VybeTrack) {
        if (!track.downloadable) {
            _statusMessage.value = "Downloads are not authorized for this track."
            return
        }
        viewModelScope.launch {
            repository.saveDownloadRecord(
                track = track,
                quality = audioSettings.value.downloadQuality,
                localPath = track.streamUrl,
                sizeBytes = 0L,
                status = "QUEUED"
            ).onSuccess {
                _statusMessage.value = "Saved download entry for \"${track.title}\" (${audioSettings.value.downloadQuality.label})"
            }.onFailure {
                _statusMessage.value = it.message ?: "Could not save download"
            }
        }
    }

    fun removeDownloadRecord(trackId: String) {
        viewModelScope.launch {
            repository.deleteDownloadRecord(trackId)
                .onSuccess { _statusMessage.value = "Download record removed" }
                .onFailure { _statusMessage.value = it.message ?: "Failed to remove download" }
        }
    }

    // --- Audio Quality & Preferences ---

    fun setAudioQuality(tier: AudioQualityTier) {
        viewModelScope.launch {
            prefsRepo.updateQuality(tier)
            repository.syncAudioSettingsToProfile(audioSettings.value.copy(audioQuality = tier))
        }
    }

    fun setNetworkMode(mode: StreamingNetworkMode) {
        viewModelScope.launch {
            prefsRepo.updateNetworkMode(mode)
            repository.syncAudioSettingsToProfile(audioSettings.value.copy(networkMode = mode))
        }
    }

    fun setDownloadQuality(tier: AudioQualityTier) {
        viewModelScope.launch {
            prefsRepo.updateDownloadQuality(tier)
            repository.syncAudioSettingsToProfile(audioSettings.value.copy(downloadQuality = tier))
        }
    }

    fun setWifiOnlyHiRes(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateWifiOnlyHiRes(enabled)
            repository.syncAudioSettingsToProfile(audioSettings.value.copy(wifiOnlyHiRes = enabled))
        }
    }

    fun setCacheLimitMb(limitMb: Int) {
        viewModelScope.launch {
            prefsRepo.updateCacheLimit(limitMb)
            repository.syncAudioSettingsToProfile(audioSettings.value.copy(cacheLimitMb = limitMb))
        }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch {
            prefsRepo.updateCrossfade(seconds)
            repository.syncAudioSettingsToProfile(audioSettings.value.copy(crossfadeSeconds = seconds))
        }
    }

    fun setVolumeNormalization(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateVolumeNormalization(enabled)
            repository.syncAudioSettingsToProfile(audioSettings.value.copy(volumeNormalization = enabled))
        }
    }

    fun selectEqPreset(presetId: String) {
        val preset = VybeEqualizerPresets.ALL.firstOrNull { it.id == presetId } ?: return
        viewModelScope.launch {
            prefsRepo.updateEqualizer(preset.id, preset.bandLevelsMb, preset.bassStrength)
        }
    }

    fun updateCustomEqBand(index: Int, valueMb: Int) {
        val current = audioSettings.value.customBandLevels.toMutableList()
        if (index in current.indices) {
            current[index] = valueMb
            viewModelScope.launch {
                prefsRepo.updateEqualizer("custom", current, audioSettings.value.bassStrength)
            }
        }
    }

    fun updateBassStrength(strength: Int) {
        viewModelScope.launch {
            prefsRepo.updateEqualizer(audioSettings.value.eqPresetId, audioSettings.value.customBandLevels, strength)
        }
    }

    // --- AI Discovery (Firebase AI Logic) ---

    fun generateAiMixes(moodPrompt: String) {
        viewModelScope.launch {
            _aiMixesState.value = UiState.Loading
            val catalogue = (catalogueTracksState.value as? UiState.Success)?.data.orEmpty()
            val history = (historyState.value as? UiState.Success)?.data.orEmpty()
            aiRepo.generateSmartMixes(moodPrompt, catalogue, history)
                .onSuccess { _aiMixesState.value = UiState.Success(it) }
                .onFailure { _aiMixesState.value = UiState.Error(it.message ?: "AI mix generation failed") }
        }
    }

    // --- External YouTube Discovery ---

    fun searchYouTube(query: String) {
        viewModelScope.launch {
            _externalSearchState.value = UiState.Loading
            youtubeProvider.search(query)
                .onSuccess { _externalSearchState.value = UiState.Success(it) }
                .onFailure { _externalSearchState.value = UiState.Error(it.message ?: "YouTube search failed") }
        }
    }

    // --- Copyright Claim ---

    fun submitCopyrightClaim(trackId: String, trackTitle: String, reason: String, contactEmail: String) {
        viewModelScope.launch {
            repository.submitCopyrightClaim(trackId, trackTitle, reason, contactEmail)
                .onSuccess { _statusMessage.value = "Copyright report submitted for admin review." }
                .onFailure { _statusMessage.value = it.message ?: "Could not submit claim" }
        }
    }

    // --- Admin Studio Actions ---

    fun publishAdminTrack(
        title: String,
        artist: String,
        album: String,
        genre: String,
        language: String,
        streamUrl: String,
        artworkUrl: String,
        codec: String,
        bitrateKbps: Long,
        sampleRateHz: Long,
        bitDepth: Long,
        durationMs: Long,
        licenseType: String,
        rightsHolder: String,
        lyrics: String,
        publishImmediately: Boolean,
        featured: Boolean,
        trending: Boolean,
        downloadable: Boolean
    ) {
        viewModelScope.launch {
            val qualityTier = when {
                codec.uppercase() in listOf("FLAC", "WAV") && bitDepth >= 24L -> AudioQualityTier.HI_RES_LOSSLESS.name
                codec.uppercase() in listOf("FLAC", "WAV") -> AudioQualityTier.LOSSLESS.name
                bitrateKbps >= 320L -> AudioQualityTier.HIGH.name
                bitrateKbps >= 160L -> AudioQualityTier.NORMAL.name
                else -> AudioQualityTier.LOW.name
            }
            val track = VybeTrack(
                title = title,
                artist = artist,
                album = album,
                genre = genre.ifBlank { "Electronic" },
                language = language.ifBlank { "Instrumental" },
                streamUrl = streamUrl,
                artworkUrl = artworkUrl,
                codec = codec.ifBlank { "AAC" }.uppercase(),
                sourceFormat = codec.ifBlank { "AAC" }.uppercase(),
                bitrateKbps = bitrateKbps,
                sampleRateHz = sampleRateHz,
                bitDepth = bitDepth,
                durationMs = durationMs,
                qualityTier = qualityTier,
                licenseType = licenseType.ifBlank { "Owner Authorized Master" },
                rightsHolder = rightsHolder.ifBlank { "VYBE Owner" },
                licenseStatus = "VERIFIED",
                lyrics = lyrics,
                published = publishImmediately,
                featured = featured,
                trending = trending,
                downloadable = downloadable
            )
            repository.publishTrackFromAdmin(track)
                .onSuccess { trackId ->
                    repository.createUploadJob(
                        fileName = "${title.replace(" ", "_").lowercase()}.${codec.lowercase().ifBlank { "aac" }}",
                        mimeType = "audio/${codec.lowercase().ifBlank { "aac" }}",
                        sizeBytes = 0L,
                        codec = track.codec,
                        bitrateKbps = bitrateKbps,
                        durationMs = durationMs,
                        status = if (publishImmediately) UploadJobStatus.PUBLISHED else UploadJobStatus.READY,
                        progress = 100L,
                        trackId = trackId
                    )
                    _statusMessage.value = if (publishImmediately) "Published \"$title\" to VYBE catalogue!" else "Saved \"$title\" as draft."
                }
                .onFailure { _statusMessage.value = it.message ?: "Failed to save track" }
        }
    }

    fun toggleTrackFlag(trackId: String, field: String, value: Boolean) {
        viewModelScope.launch {
            repository.toggleTrackFlag(trackId, field, value)
                .onFailure { _statusMessage.value = it.message ?: "Update failed" }
        }
    }

    fun deleteAdminTrack(trackId: String, title: String) {
        viewModelScope.launch {
            repository.deleteTrack(trackId, title)
                .onSuccess { _statusMessage.value = "Deleted \"$title\"" }
                .onFailure { _statusMessage.value = it.message ?: "Delete failed" }
        }
    }

    fun updateClaimStatus(claimId: String, status: String, note: String) {
        viewModelScope.launch {
            repository.updateClaimStatus(claimId, status, note)
                .onSuccess { _statusMessage.value = "Claim updated to $status" }
                .onFailure { _statusMessage.value = it.message ?: "Claim update failed" }
        }
    }

    override fun onCleared() {
        playbackController.release()
        super.onCleared()
    }
}
