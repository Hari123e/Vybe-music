package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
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
import com.example.data.ListeningRecommendations
import com.example.data.LocalAudioItem
import com.example.data.LyricsAndArtworkResolver
import com.example.data.OnlineMusicCatalogProvider
import com.example.data.PlaybackSource
import com.example.data.SongDuplicateDetector
import com.example.data.StreamingNetworkMode
import com.example.data.TrackLyricsResult
import com.example.data.UploadJobRecord
import com.example.data.UploadJobStatus
import com.example.data.UserPlaylist
import com.example.data.UserProfile
import com.example.data.VybeAiRepository
import com.example.data.VybeAlbum
import com.example.data.VybeCloudUploadManager
import com.example.data.VybeFirestoreRepository
import com.example.data.VybeOfflineDownloadManager
import com.example.data.VybeTrack
import com.example.data.YouTubeDataApiProvider
import java.io.File
import java.util.Locale
import com.example.media.PlaybackUiState
import com.example.media.VybeEqualizerPresets
import com.example.media.VybePlaybackController
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class VybeViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val repository: VybeFirestoreRepository = VybeFirestoreRepository(
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    ),
    private val prefsRepo: AudioPreferencesRepository = AudioPreferencesRepository(appContext),
    private val aiRepo: VybeAiRepository = VybeAiRepository(),
    private val onlineProvider: OnlineMusicCatalogProvider = OnlineMusicCatalogProvider(),
    private val youtubeProvider: YouTubeDataApiProvider = YouTubeDataApiProvider(apiKey = BuildConfig.YOUTUBE_API_KEY),
    private val offlineDownloadManager: VybeOfflineDownloadManager = VybeOfflineDownloadManager(appContext),
    private val lyricsResolver: LyricsAndArtworkResolver = LyricsAndArtworkResolver(appContext),
    private val cloudUploadManager: VybeCloudUploadManager = VybeCloudUploadManager(appContext)
) : ViewModel() {

    val playbackController = VybePlaybackController(
        appContext = appContext,
        onTrackStarted = { track ->
            val src = when {
                track.streamUrl.startsWith("content://") || track.streamUrl.startsWith("file://") -> PlaybackSource.LOCAL_DEVICE
                else -> PlaybackSource.VYBE_CLOUD
            }
            viewModelScope.launch {
                repository.recordPlayback(track, src)
            }
        },
        onPersistPosition = { trackId, posMs ->
            viewModelScope.launch { prefsRepo.persistPlaybackPosition(trackId, posMs) }
        },
        onPlaybackFailed = { failedTrack, responseCode, isLocalUriError ->
            handlePlaybackFailure(failedTrack, responseCode, isLocalUriError)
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

    // --- Live Online Playable Music (Audius full-length + iTunes preview fallback) ---

    private val _onlineTrackCache = MutableStateFlow<Map<String, VybeTrack>>(emptyMap())
    val onlineTrackCache: StateFlow<Map<String, VybeTrack>> = _onlineTrackCache.asStateFlow()

    private val _homeMood = MutableStateFlow("All")
    val homeMood: StateFlow<String> = _homeMood.asStateFlow()

    private val _onlineTrendingState = MutableStateFlow<UiState<List<VybeTrack>>>(UiState.Loading)
    val onlineTrendingState: StateFlow<UiState<List<VybeTrack>>> = _onlineTrendingState.asStateFlow()

    private val _onlineSearchState = MutableStateFlow<UiState<List<VybeTrack>>>(UiState.Idle)
    val onlineSearchState: StateFlow<UiState<List<VybeTrack>>> = _onlineSearchState.asStateFlow()

    private val _selectedGenre = MutableStateFlow<String?>(null)
    val selectedGenre: StateFlow<String?> = _selectedGenre.asStateFlow()

    private val _genreTracksState = MutableStateFlow<UiState<List<VybeTrack>>>(UiState.Idle)
    val genreTracksState: StateFlow<UiState<List<VybeTrack>>> = _genreTracksState.asStateFlow()

    private var onlineSearchJob: Job? = null
    private var youtubeSearchJob: Job? = null
    private var genreJob: Job? = null
    private var homeMoodJob: Job? = null
    private var recommendationsJob: Job? = null
    private var lastRecommendationKey: String = ""
    private val activeDownloadIds = mutableSetOf<String>()

    private val _aiMixesState = MutableStateFlow<UiState<List<AiMixSuggestion>>>(UiState.Idle)
    val aiMixesState: StateFlow<UiState<List<AiMixSuggestion>>> = _aiMixesState.asStateFlow()

    private val _externalSearchState = MutableStateFlow<UiState<List<ExternalMusicResult>>>(UiState.Idle)
    val externalSearchState: StateFlow<UiState<List<ExternalMusicResult>>> = _externalSearchState.asStateFlow()

    private val _youtubeTrendingState = MutableStateFlow<UiState<List<ExternalMusicResult>>>(UiState.Idle)
    val youtubeTrendingState: StateFlow<UiState<List<ExternalMusicResult>>> = _youtubeTrendingState.asStateFlow()

    private val _recommendationsState = MutableStateFlow<UiState<ListeningRecommendations>>(UiState.Idle)
    val recommendationsState: StateFlow<UiState<ListeningRecommendations>> = _recommendationsState.asStateFlow()

    private val _lyricsState = MutableStateFlow<UiState<TrackLyricsResult>>(UiState.Idle)
    val lyricsState: StateFlow<UiState<TrackLyricsResult>> = _lyricsState.asStateFlow()
    private val lyricsCache = mutableMapOf<String, TrackLyricsResult>()
    private var lyricsJob: Job? = null

    private val _cloudUploadProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val cloudUploadProgress: StateFlow<Map<String, Int>> = _cloudUploadProgress.asStateFlow()
    private val activeCloudUploadIds = mutableSetOf<String>()

    private val _brokenCloudTrackIds = MutableStateFlow<Set<String>>(emptySet())
    val brokenCloudTrackIds: StateFlow<Set<String>> = _brokenCloudTrackIds.asStateFlow()
    private val retriedStorageRefreshIds = mutableSetOf<String>()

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
        loadHomeTrending("All")
        if (youtubeProvider.isConfigured) {
            loadYouTubeTrending()
        }
    }

    private fun cacheTracks(tracks: List<VybeTrack>) {
        if (tracks.isEmpty()) return
        _onlineTrackCache.update { current ->
            val updated = current.toMutableMap()
            tracks.forEach { t ->
                if (t.id.isNotBlank() && t.streamUrl.isNotBlank()) {
                    updated[t.id] = t
                }
            }
            updated
        }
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
        viewModelScope.launch {
            combine(historyState, likedTracksState) { histState, likeState ->
                val h = (histState as? UiState.Success)?.data.orEmpty()
                val l = (likeState as? UiState.Success)?.data.orEmpty()
                h to l
            }.collect { (history, likes) ->
                if (history.isNotEmpty() || likes.isNotEmpty()) {
                    loadRecommendationsFromProfile(history, likes, force = false)
                }
            }
        }
    }

    fun refreshRecommendations(force: Boolean = true) {
        val history = (historyState.value as? UiState.Success)?.data.orEmpty()
        val likes = (likedTracksState.value as? UiState.Success)?.data.orEmpty()
        loadRecommendationsFromProfile(history, likes, force = force)
    }

    private fun loadRecommendationsFromProfile(
        history: List<ListeningHistoryEntry>,
        likes: List<LikedTrackRecord>,
        force: Boolean
    ) {
        val ignoredGenres = setOf("", "local import", "music", "unknown", "all")
        val ignoredArtists = setOf("", "artist", "independent artist", "unknown artist", "device owner")

        val genreCounts = mutableMapOf<String, Int>()
        history.forEach { entry ->
            val g = entry.genre.trim()
            if (g.lowercase() !in ignoredGenres) {
                genreCounts[g] = (genreCounts[g] ?: 0) + 1
            }
        }
        val topGenres = genreCounts.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(3)

        val artistCounts = mutableMapOf<String, Int>()
        history.forEach { entry ->
            val a = entry.artist.trim()
            if (a.lowercase() !in ignoredArtists) {
                artistCounts[a] = (artistCounts[a] ?: 0) + 1
            }
        }
        likes.forEach { like ->
            val a = like.artist.trim()
            if (a.lowercase() !in ignoredArtists) {
                artistCounts[a] = (artistCounts[a] ?: 0) + 2
            }
        }
        val topArtists = artistCounts.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(2)

        if (topGenres.isEmpty() && topArtists.isEmpty()) {
            _recommendationsState.value = UiState.Idle
            return
        }

        val profileKey = "${topGenres.joinToString("|")}_${topArtists.joinToString("|")}"
        if (!force && profileKey == lastRecommendationKey && _recommendationsState.value is UiState.Success) {
            return
        }
        lastRecommendationKey = profileKey

        val reason = when {
            topArtists.isNotEmpty() && topGenres.isNotEmpty() ->
                "Based on ${topArtists.first()} & ${topGenres.first()}"
            topArtists.isNotEmpty() ->
                "Because you listen to ${topArtists.first()}"
            else ->
                "Because you listen to ${topGenres.take(2).joinToString(" & ")}"
        }

        val recentIds = history.take(6).map { it.trackId }.toSet()
        val cloudTracks = (catalogueTracksState.value as? UiState.Success)?.data.orEmpty()
        val matchingCloud = cloudTracks.filter { t ->
            topGenres.any { g -> t.genre.equals(g, ignoreCase = true) } ||
                topArtists.any { a -> t.artist.equals(a, ignoreCase = true) }
        }

        recommendationsJob?.cancel()
        recommendationsJob = viewModelScope.launch {
            _recommendationsState.value = UiState.Loading

            val primaryArtist = topArtists.firstOrNull()
            val primaryGenre = topGenres.firstOrNull()
            val secondaryGenre = topGenres.getOrNull(1)

            val fetched = coroutineScope {
                val artistDeferred = if (primaryArtist != null) {
                    async { onlineProvider.search(primaryArtist, limit = 10).getOrDefault(emptyList()) }
                } else null
                val genreDeferred = if (primaryGenre != null) {
                    async { onlineProvider.getTrending(genre = primaryGenre, limit = 12).getOrDefault(emptyList()) }
                } else null
                val secondGenreDeferred = if (secondaryGenre != null) {
                    async { onlineProvider.getTrending(genre = secondaryGenre, limit = 8).getOrDefault(emptyList()) }
                } else null
                val ytDeferred = if (youtubeProvider.isConfigured) {
                    val ytQuery = listOfNotNull(primaryArtist, primaryGenre).joinToString(" ").ifBlank { "music" }
                    async { youtubeProvider.search("$ytQuery music").getOrDefault(emptyList()).take(10) }
                } else null

                val combinedAudio = buildList {
                    addAll(matchingCloud)
                    artistDeferred?.await()?.let { addAll(it) }
                    genreDeferred?.await()?.let { addAll(it) }
                    secondGenreDeferred?.await()?.let { addAll(it) }
                }.distinctBy { it.id }

                val ytList = ytDeferred?.await().orEmpty()
                combinedAudio to ytList
            }

            val allCandidates = fetched.first
            val freshTracks = allCandidates.filter { it.id !in recentIds }
            val finalTracks = (if (freshTracks.size >= 4) freshTracks else allCandidates).take(16)

            if (finalTracks.isEmpty() && fetched.second.isEmpty()) {
                _recommendationsState.value = UiState.Idle
            } else {
                cacheTracks(finalTracks)
                _recommendationsState.value = UiState.Success(
                    ListeningRecommendations(
                        reasonLabel = reason,
                        topGenres = topGenres,
                        tracks = finalTracks,
                        youtubeTracks = fetched.second
                    )
                )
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

    // --- Live Online Discovery & Playback Resolution ---

    fun loadHomeTrending(mood: String = _homeMood.value) {
        _homeMood.value = mood
        homeMoodJob?.cancel()
        homeMoodJob = viewModelScope.launch {
            _onlineTrendingState.value = UiState.Loading
            onlineProvider.getTrending(genre = mood, limit = 25)
                .onSuccess { tracks ->
                    cacheTracks(tracks)
                    _onlineTrendingState.value = UiState.Success(tracks)
                }
                .onFailure { e ->
                    _onlineTrendingState.value = UiState.Error(e.message ?: "Unable to load live music right now.")
                }
        }
    }

    fun searchOnlineMusic(query: String) {
        onlineSearchJob?.cancel()
        val clean = query.trim()
        if (clean.isEmpty()) {
            _onlineSearchState.value = UiState.Idle
            return
        }
        onlineSearchJob = viewModelScope.launch {
            _onlineSearchState.value = UiState.Loading
            onlineProvider.search(clean, limit = 25)
                .onSuccess { tracks ->
                    cacheTracks(tracks)
                    _onlineSearchState.value = UiState.Success(tracks)
                }
                .onFailure { e ->
                    _onlineSearchState.value = UiState.Error(e.message ?: "No matching tracks found.")
                }
        }
    }

    fun clearOnlineSearch() {
        onlineSearchJob?.cancel()
        youtubeSearchJob?.cancel()
        _onlineSearchState.value = UiState.Idle
        _externalSearchState.value = UiState.Idle
    }

    fun loadGenreTracks(genre: String) {
        _selectedGenre.value = genre
        genreJob?.cancel()
        genreJob = viewModelScope.launch {
            _genreTracksState.value = UiState.Loading
            onlineProvider.getTrending(genre = genre, limit = 20)
                .onSuccess { tracks ->
                    cacheTracks(tracks)
                    _genreTracksState.value = UiState.Success(tracks)
                }
                .onFailure { e ->
                    _genreTracksState.value = UiState.Error(e.message ?: "Could not load $genre tracks.")
                }
        }
    }

    fun resolveTrackIdsAsync(trackIds: List<String>) {
        val missing = trackIds.filter { id ->
            id.isNotBlank() &&
                !_onlineTrackCache.value.containsKey(id) &&
                (id.startsWith(OnlineMusicCatalogProvider.AUDIUS_PREFIX) ||
                    id.startsWith(OnlineMusicCatalogProvider.ITUNES_PREFIX))
        }.distinct()
        if (missing.isEmpty()) return

        viewModelScope.launch {
            val resolved = coroutineScope {
                missing.map { id ->
                    async { onlineProvider.resolveTrackById(id) }
                }.awaitAll().filterNotNull()
            }
            cacheTracks(resolved)
        }
    }

    private fun applyOfflineFileIfPresent(track: VybeTrack): VybeTrack {
        val localFile = offlineDownloadManager.getExistingFile(track.id) ?: return track
        return track.copy(
            streamUrl = Uri.fromFile(localFile).toString(),
            sourceFormat = "OFFLINE"
        )
    }

    fun playOrResolveTrack(track: VybeTrack, queue: List<VybeTrack>) {
        retriedStorageRefreshIds.remove(track.id)
        val offlineOrOriginal = applyOfflineFileIfPresent(track)
        if (offlineOrOriginal.streamUrl.isNotBlank()) {
            cacheTracks(listOf(track))
            val resolvedQueue = queue.map { applyOfflineFileIfPresent(it) }
            playbackController.playTrack(offlineOrOriginal, resolvedQueue)
            return
        }
        viewModelScope.launch {
            val resolved = onlineProvider.resolveTrackById(track.id)
            if (resolved != null) {
                cacheTracks(listOf(resolved))
                val playable = applyOfflineFileIfPresent(resolved)
                playbackController.playTrack(playable, listOf(playable))
            } else {
                _statusMessage.value = "Could not load audio stream for \"${track.title}\"."
            }
        }
    }

    fun playHistoryEntry(entry: ListeningHistoryEntry) {
        val cached = _onlineTrackCache.value[entry.trackId]
        val localMatch = _localTracks.value.map { it.toVybeTrack() }.firstOrNull { it.id == entry.trackId }
        val cloudMatch = (catalogueTracksState.value as? UiState.Success)?.data?.firstOrNull { it.id == entry.trackId }
        val target = cached ?: localMatch ?: cloudMatch ?: VybeTrack(
            id = entry.trackId,
            title = entry.title,
            artist = entry.artist,
            genre = entry.genre
        )
        playOrResolveTrack(target, listOf(target))
    }

    fun playDownloadRecord(record: DownloadRecord, allDownloads: List<DownloadRecord>) {
        val existingFile = record.localPath
            .takeIf { it.isNotBlank() }
            ?.let { File(it) }
            ?.takeIf { it.isFile && it.length() > 0L }
            ?: offlineDownloadManager.getExistingFile(record.trackId)

        if (existingFile == null) {
            if (record.status == "DOWNLOADING") {
                _statusMessage.value = "\"${record.title}\" is still downloading…"
            } else {
                _statusMessage.value = "Offline file missing on device. Re-download \"${record.title}\" while online."
            }
            return
        }

        val offlineQueue = allDownloads.mapNotNull { dl ->
            val f = dl.localPath
                .takeIf { it.isNotBlank() }
                ?.let { File(it) }
                ?.takeIf { it.isFile && it.length() > 0L }
                ?: offlineDownloadManager.getExistingFile(dl.trackId)
                ?: return@mapNotNull null
            VybeTrack(
                id = dl.trackId,
                title = dl.title,
                artist = dl.artist,
                album = "Downloaded Offline",
                codec = "MP3",
                sourceFormat = "OFFLINE",
                qualityTier = dl.qualityTier,
                streamUrl = Uri.fromFile(f).toString(),
                licenseStatus = "OFFLINE",
                downloadable = true
            )
        }

        val selected = offlineQueue.firstOrNull { it.id == record.trackId } ?: VybeTrack(
            id = record.trackId,
            title = record.title,
            artist = record.artist,
            album = "Downloaded Offline",
            codec = "MP3",
            sourceFormat = "OFFLINE",
            qualityTier = record.qualityTier,
            streamUrl = Uri.fromFile(existingFile).toString(),
            licenseStatus = "OFFLINE",
            downloadable = true
        )
        playbackController.playTrack(selected, offlineQueue.ifEmpty { listOf(selected) })
    }

    // --- Local Device Import (Zero-permission SAF) ---

    fun importLocalAudioUris(uris: List<Uri>, autoPlayFirst: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val existingLocals = _localTracks.value.toMutableList()
            val imported = mutableListOf<LocalAudioItem>()
            var failures = 0
            var duplicatesSkipped = 0
            for (uri in uris) {
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                AudioMetadataInspector.inspectUri(appContext, uri)
                    .onSuccess { raw ->
                        val localDup = SongDuplicateDetector.findSimilarLocal(raw, existingLocals)
                        if (localDup != null || existingLocals.any { it.uriString == raw.uriString }) {
                            duplicatesSkipped++
                        } else {
                            val savedArt = lyricsResolver.saveEmbeddedArtwork(raw.uriString, raw.embeddedArtworkBytes)
                            val enriched = raw.copy(artworkUri = savedArt)
                            imported.add(enriched)
                            existingLocals.add(enriched)
                        }
                    }
                    .onFailure { failures++ }
            }
            if (imported.isNotEmpty()) {
                val merged = (_localTracks.value + imported).distinctBy { it.uriString }
                _localTracks.value = merged
                _statusMessage.value = buildString {
                    append("Imported ${imported.size} local track(s)")
                    if (duplicatesSkipped > 0) append(" · $duplicatesSkipped duplicate(s) skipped")
                    if (failures > 0) append(" ($failures unsupported)")
                }
                if (autoPlayFirst) {
                    val queue = merged.map { it.toVybeTrack() }
                    playbackController.playTrack(imported.first().toVybeTrack(), queue)
                }
                // Background auto-enrichment: AI clean metadata + missing thumbnail + lyrics + cloud upload (admin)
                imported.forEach { item ->
                    enrichImportedLocalTrack(item, autoUploadIfAdmin = true)
                }
            } else if (duplicatesSkipped > 0) {
                _statusMessage.value = "Skipped $duplicatesSkipped similar/duplicate song(s) already in your library."
            } else {
                _statusMessage.value = "Could not import selected file(s). Supported: MP3, FLAC, WAV, AAC, M4A, OGG, OPUS."
            }
        }
    }

    fun uploadTrackToCloudByTrack(track: VybeTrack) {
        val localMatch = _localTracks.value.firstOrNull { it.toVybeTrack().id == track.id }
        if (localMatch == null) {
            _statusMessage.value = "Only imported local audio files can be uploaded to VYBE Cloud."
            return
        }
        uploadLocalTrackToCloud(localMatch, silentIfDuplicate = false)
    }

    fun uploadLocalTrackToCloud(item: LocalAudioItem, silentIfDuplicate: Boolean = false) {
        if (!_isAdmin.value) {
            if (!silentIfDuplicate) {
                _statusMessage.value = "Only the VYBE Cloud owner can upload tracks to the shared cloud catalogue."
            }
            return
        }
        val localTrackId = item.toVybeTrack().id
        if (!activeCloudUploadIds.add(localTrackId)) {
            if (!silentIfDuplicate) _statusMessage.value = "\"${item.title}\" is already uploading…"
            return
        }

        viewModelScope.launch {
            try {
                // 1. Pre-check VYBE Cloud for exact or similar songs BEFORE uploading audio bytes
                val existingCloud = repository.fetchExistingCloudTracksForDedup(isAdmin = true)
                val duplicate = SongDuplicateDetector.findSimilarTrack(
                    title = item.title,
                    artist = item.artist,
                    durationMs = item.durationMs,
                    existingTracks = existingCloud
                )
                var repairExistingId: String? = null
                if (duplicate != null) {
                    val isLegacyLocal = duplicate.streamUrl.startsWith("content://") || duplicate.streamUrl.startsWith("file://")
                    val existsInCloud = !isLegacyLocal && cloudUploadManager.checkCloudAudioExists(duplicate.streamUrl)
                    if (!existsInCloud) {
                        // Existing Firestore entry points to a deleted Storage file or device-local URI — repair it!
                        repairExistingId = duplicate.id
                        if (!silentIfDuplicate) {
                            _statusMessage.value = "Repairing missing cloud audio for \"${duplicate.title}\"…"
                        }
                    } else {
                        _statusMessage.value = "Already in VYBE Cloud: \"${duplicate.title}\" by ${duplicate.artist} (duplicate skipped)"
                        return@launch
                    }
                }

                val canonicalId = repairExistingId ?: SongDuplicateDetector.canonicalTrackId(item.title, item.artist)
                _cloudUploadProgress.update { it + (localTrackId to 1) }
                if (!silentIfDuplicate && repairExistingId == null) {
                    _statusMessage.value = "Uploading \"${item.title}\" to VYBE Cloud…"
                }

                val uploadOutcome = cloudUploadManager.uploadLocalAudio(
                    item = item,
                    canonicalId = canonicalId,
                    onProgress = { pct ->
                        _cloudUploadProgress.update { it + (localTrackId to pct) }
                    }
                ).getOrElse { err ->
                    _statusMessage.value = err.message ?: "Cloud upload failed for \"${item.title}\""
                    return@launch
                }

                val localTrack = item.toVybeTrack()
                val cloudTrack = localTrack.copy(
                    id = canonicalId,
                    streamUrl = uploadOutcome.audioDownloadUrl,
                    artworkUrl = uploadOutcome.artworkDownloadUrl,
                    licenseType = "Owner Uploaded Master",
                    rightsHolder = item.artist.ifBlank { "VYBE Owner" },
                    licenseStatus = "VERIFIED",
                    published = true,
                    downloadable = true
                )
                repository.publishTrackFromAdmin(
                    track = cloudTrack,
                    existingTrackId = repairExistingId,
                    canonicalId = canonicalId
                )
                    .onSuccess { trackId ->
                        _brokenCloudTrackIds.update { it - trackId }
                        repository.createUploadJob(
                            fileName = "${item.title}.${item.codec.lowercase()}",
                            mimeType = item.mimeType,
                            sizeBytes = uploadOutcome.sizeBytes,
                            codec = item.codec,
                            bitrateKbps = item.bitrateKbps,
                            durationMs = item.durationMs,
                            status = UploadJobStatus.PUBLISHED,
                            progress = 100L,
                            trackId = trackId
                        )
                        _statusMessage.value = if (repairExistingId != null) {
                            "Re-uploaded \"${item.title}\" to VYBE Cloud!"
                        } else {
                            "Uploaded \"${item.title}\" to VYBE Cloud!"
                        }
                    }
                    .onFailure { err ->
                        _statusMessage.value = err.message ?: "Could not publish uploaded track"
                    }
            } finally {
                activeCloudUploadIds.remove(localTrackId)
                _cloudUploadProgress.update { it - localTrackId }
            }
        }
    }

    private fun handlePlaybackFailure(track: VybeTrack, responseCode: Int?, isLocalUriError: Boolean) {
        val isCloudTrack = track.published ||
            (catalogueTracksState.value as? UiState.Success)?.data?.any { it.id == track.id } == true ||
            cloudUploadManager.isFirebaseStorageUrl(track.streamUrl)

        if (!isCloudTrack) return

        viewModelScope.launch {
            if ((responseCode == 401 || responseCode == 403) &&
                cloudUploadManager.isFirebaseStorageUrl(track.streamUrl) &&
                retriedStorageRefreshIds.add(track.id)
            ) {
                val freshUrl = cloudUploadManager.refreshDownloadUrl(track.streamUrl)
                if (!freshUrl.isNullOrBlank()) {
                    val refreshedTrack = track.copy(streamUrl = freshUrl)
                    cacheTracks(listOf(refreshedTrack))
                    if (_isAdmin.value) {
                        repository.updateTrackStreamUrl(track.id, freshUrl)
                    }
                    val updatedQueue = playbackState.value.queue.map {
                        if (it.id == track.id) refreshedTrack else it
                    }
                    playbackController.playTrack(refreshedTrack, updatedQueue)
                    return@launch
                }
            }

            if (responseCode == 404 || isLocalUriError) {
                _brokenCloudTrackIds.update { it + track.id }
                val message = if (_isAdmin.value) {
                    "\"${track.title}\" is missing in VYBE Cloud storage. Re-upload it or remove the dead track from Admin Studio / track menu."
                } else {
                    "\"${track.title}\" is unavailable because its cloud audio file was removed by the owner."
                }
                _statusMessage.value = message
            }
        }
    }

    private fun enrichImportedLocalTrack(item: LocalAudioItem, autoUploadIfAdmin: Boolean = false) {
        viewModelScope.launch {
            var cleanTitle = item.title
            var cleanArtist = item.artist
            var detectedGenre = ""
            var aiInsight = ""

            val needsMetaCleanup = cleanArtist.equals("Unknown Artist", true) ||
                cleanTitle.contains('_') ||
                Regex("^\\d{1,3}[\\s._-]").containsMatchIn(cleanTitle) ||
                cleanTitle.contains("320", ignoreCase = true) ||
                cleanTitle.contains("official", ignoreCase = true)

            if (needsMetaCleanup) {
                aiRepo.identifyTrackMetadata(item.title, item.artist, item.album)
                    .onSuccess { intel ->
                        if (intel.cleanTitle.isNotBlank()) cleanTitle = intel.cleanTitle
                        if (intel.cleanArtist.isNotBlank()) cleanArtist = intel.cleanArtist
                        detectedGenre = intel.genre
                        aiInsight = intel.vibeSummary
                    }
            }

            // Fetch real cover thumbnail online only if the file didn't have embedded artwork
            val artworkUri = if (item.artworkUri.isNotBlank()) {
                item.artworkUri
            } else {
                lyricsResolver.findArtworkUrl(cleanTitle, cleanArtist)
            }

            val updatedItem = item.copy(
                title = cleanTitle,
                artist = cleanArtist,
                artworkUri = artworkUri
            )
            _localTracks.update { current ->
                current.map { if (it.uriString == item.uriString) updatedItem else it }
            }
            val updatedTrack = updatedItem.toVybeTrack().let {
                if (detectedGenre.isNotBlank()) it.copy(genre = detectedGenre) else it
            }
            cacheTracks(listOf(updatedTrack))
            playbackController.updateTrackMetadata(updatedTrack)

            // Pre-fetch synced lyrics so opening Now Playing feels instantaneous
            val lyrics = lyricsResolver.fetchLyrics(cleanTitle, cleanArtist, item.album, item.durationMs)
            if (lyrics != null || aiInsight.isNotBlank()) {
                val combined = (lyrics ?: TrackLyricsResult(
                    detectedTitle = cleanTitle,
                    detectedArtist = cleanArtist,
                    sourceLabel = if (aiInsight.isNotBlank()) "AI Track Insight" else ""
                )).copy(
                    detectedArtworkUrl = artworkUri,
                    aiInsight = aiInsight
                )
                lyricsCache[updatedTrack.id] = combined
                if (playbackState.value.currentTrack?.id == updatedTrack.id) {
                    _lyricsState.value = UiState.Success(combined)
                }
            }

            // Automatically upload enriched imported audio to VYBE Cloud (admin owner only, dedup enforced)
            if (autoUploadIfAdmin && _isAdmin.value) {
                uploadLocalTrackToCloud(updatedItem, silentIfDuplicate = true)
            }
        }
    }

    fun loadLyricsForTrack(track: VybeTrack, forceAiDetect: Boolean = false) {
        if (!forceAiDetect) {
            lyricsCache[track.id]?.let { cached ->
                _lyricsState.value = UiState.Success(cached)
                return
            }
            if (track.lyrics.isNotBlank()) {
                val embedded = TrackLyricsResult(
                    detectedTitle = track.title,
                    detectedArtist = track.artist,
                    detectedArtworkUrl = track.artworkUrl,
                    plainLyrics = track.lyrics,
                    sourceLabel = "Embedded Lyrics"
                )
                lyricsCache[track.id] = embedded
                _lyricsState.value = UiState.Success(embedded)
                return
            }
        }

        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _lyricsState.value = UiState.Loading

            var searchTitle = track.title
            var searchArtist = track.artist
            var aiInsight = ""
            var detectedArtwork = track.artworkUrl
            var aiError: String? = null

            // Step 1: Fast LRCLIB lookup first when not forcing AI detect
            var lyricsResult = if (!forceAiDetect) {
                lyricsResolver.fetchLyrics(track.title, track.artist, track.album, track.durationMs)
            } else null

            // Step 2: Invoke Gemini AI to detect clean song/artist + vibe insight when forced or missing lyrics
            if (forceAiDetect || lyricsResult == null) {
                aiRepo.identifyTrackMetadata(track.title, track.artist, track.album)
                    .onSuccess { intel ->
                        if (intel.cleanTitle.isNotBlank()) searchTitle = intel.cleanTitle
                        if (intel.cleanArtist.isNotBlank()) searchArtist = intel.cleanArtist
                        aiInsight = intel.vibeSummary
                    }
                    .onFailure { err ->
                        aiError = err.message
                    }

                if (lyricsResult == null) {
                    lyricsResult = lyricsResolver.fetchLyrics(searchTitle, searchArtist, track.album, track.durationMs)
                }
            }

            // Step 3: Fill missing cover art thumbnail automatically
            if (detectedArtwork.isBlank()) {
                detectedArtwork = lyricsResolver.findArtworkUrl(searchTitle, searchArtist)
                if (detectedArtwork.isNotBlank()) {
                    val enriched = track.copy(artworkUrl = detectedArtwork)
                    cacheTracks(listOf(enriched))
                    playbackController.updateTrackMetadata(enriched)
                    _localTracks.update { list ->
                        list.map {
                            if (it.toVybeTrack().id == track.id) it.copy(artworkUri = detectedArtwork) else it
                        }
                    }
                }
            }

            if (lyricsResult == null && aiInsight.isBlank() && aiError != null) {
                _lyricsState.value = UiState.Error(aiError ?: "Could not detect lyrics for this track.")
                return@launch
            }

            val finalResult = (lyricsResult ?: TrackLyricsResult(
                detectedTitle = searchTitle,
                detectedArtist = searchArtist,
                sourceLabel = if (aiInsight.isNotBlank()) "AI Track Insight" else "No published lyrics found"
            )).copy(
                detectedTitle = lyricsResult?.detectedTitle?.ifBlank { searchTitle } ?: searchTitle,
                detectedArtist = lyricsResult?.detectedArtist?.ifBlank { searchArtist } ?: searchArtist,
                detectedArtworkUrl = detectedArtwork,
                aiInsight = aiInsight
            )
            lyricsCache[track.id] = finalResult
            _lyricsState.value = UiState.Success(finalResult)
        }
    }

    // --- Library & Playlist Actions ---

    fun toggleLikeTrack(track: VybeTrack) {
        cacheTracks(listOf(track))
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

    fun createPlaylist(title: String, description: String = "", mood: String = "", trackIds: List<String> = emptyList()) {
        viewModelScope.launch {
            repository.createPlaylist(title, description, mood, trackIds)
                .onSuccess {
                    _statusMessage.value = if (trackIds.isEmpty()) {
                        "Playlist \"$title\" created"
                    } else {
                        "Saved \"$title\" with ${trackIds.size} song(s)"
                    }
                }
                .onFailure { _statusMessage.value = it.message ?: "Failed to create playlist" }
        }
    }

    fun saveAiMixAsPlaylist(mix: AiMixSuggestion) {
        val playable = mix.resolvedTracks.filter { it.id.isNotBlank() }
        cacheTracks(playable)
        val ids = playable.map { it.id }.distinct()
        if (ids.isEmpty()) {
            _statusMessage.value = "Resolving playable songs failed for this mix. Try again."
            return
        }
        createPlaylist(
            title = mix.title,
            description = mix.rationale,
            mood = mix.mood,
            trackIds = ids
        )
    }

    fun addTrackToPlaylist(playlist: UserPlaylist, track: VybeTrack) {
        cacheTracks(listOf(track))
        viewModelScope.launch {
            repository.updatePlaylistTracks(playlist.id, playlist.trackIds + track.id)
                .onSuccess { _statusMessage.value = "Added \"${track.title}\" to ${playlist.title}" }
                .onFailure { _statusMessage.value = it.message ?: "Failed to update playlist" }
        }
    }

    fun removeTrackFromPlaylist(playlist: UserPlaylist, trackId: String) {
        viewModelScope.launch {
            repository.updatePlaylistTracks(playlist.id, playlist.trackIds.filterNot { it == trackId })
                .onSuccess { _statusMessage.value = "Removed song from ${playlist.title}" }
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
            _statusMessage.value = "Offline download isn't enabled by the artist for \"${track.title}\". You can still import local files or save artist-enabled Audius & VYBE tracks."
            return
        }
        if (track.streamUrl.startsWith("content://") || track.streamUrl.startsWith("file://")) {
            _statusMessage.value = "\"${track.title}\" is already stored offline on this device."
            return
        }
        if (!activeDownloadIds.add(track.id)) {
            _statusMessage.value = "\"${track.title}\" is already downloading…"
            return
        }
        viewModelScope.launch {
            try {
                val quality = audioSettings.value.downloadQuality
                _statusMessage.value = "Downloading \"${track.title}\" for offline playback…"
                repository.saveDownloadRecord(
                    track = track,
                    quality = quality,
                    localPath = "",
                    sizeBytes = 0L,
                    status = "DOWNLOADING"
                )
                offlineDownloadManager.downloadTrack(track)
                    .onSuccess { outcome ->
                        repository.saveDownloadRecord(
                            track = track,
                            quality = quality,
                            localPath = outcome.localFilePath,
                            sizeBytes = outcome.sizeBytes,
                            status = "COMPLETED"
                        )
                        val sizeMb = String.format(Locale.US, "%.1f MB", outcome.sizeBytes / (1024.0 * 1024.0))
                        _statusMessage.value = "Downloaded \"${track.title}\" ($sizeMb) for offline playback"
                    }
                    .onFailure { err ->
                        repository.saveDownloadRecord(
                            track = track,
                            quality = quality,
                            localPath = "",
                            sizeBytes = 0L,
                            status = "FAILED"
                        )
                        _statusMessage.value = err.message ?: "Download failed for \"${track.title}\""
                    }
            } finally {
                activeDownloadIds.remove(track.id)
            }
        }
    }

    fun removeDownloadRecord(trackId: String) {
        viewModelScope.launch {
            offlineDownloadManager.deleteDownloadedFile(trackId)
            repository.deleteDownloadRecord(trackId)
                .onSuccess { _statusMessage.value = "Removed offline download" }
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

    // --- AI Discovery (Firebase AI Logic + Live Playable Track Resolution) ---

    fun generateAiMixes(moodPrompt: String) {
        viewModelScope.launch {
            _aiMixesState.value = UiState.Loading
            val catalogue = (catalogueTracksState.value as? UiState.Success)?.data.orEmpty()
            val localAsTracks = _localTracks.value.map { it.toVybeTrack() }
            val knownPool = catalogue + localAsTracks + _onlineTrackCache.value.values
            val history = (historyState.value as? UiState.Success)?.data.orEmpty()

            aiRepo.generateSmartMixes(moodPrompt, catalogue, history)
                .onSuccess { rawMixes ->
                    // Resolve each AI-suggested title into real playable songs
                    val resolvedMixes = coroutineScope {
                        rawMixes.map { mix ->
                            async {
                                val matched = mutableListOf<VybeTrack>()
                                val usedIds = mutableSetOf<String>()

                                // 1. Try matching existing catalogue / local / cached tracks first
                                for (title in mix.trackTitles.take(5)) {
                                    val cleanTitle = title.trim()
                                    if (cleanTitle.isEmpty()) continue
                                    val localHit = knownPool.firstOrNull { t ->
                                        t.id !in usedIds && (
                                            t.title.equals(cleanTitle, ignoreCase = true) ||
                                                t.title.contains(cleanTitle, ignoreCase = true) ||
                                                cleanTitle.contains(t.title, ignoreCase = true)
                                            )
                                    }
                                    val track = localHit ?: onlineProvider.searchBestMatch(cleanTitle)
                                    if (track != null && track.id !in usedIds) {
                                        usedIds.add(track.id)
                                        matched.add(track)
                                    }
                                }

                                // 2. Guarantee playable music even for abstract Gemini suggestions
                                if (matched.size < 3) {
                                    val fallback = onlineProvider.search(
                                        query = "${mix.mood} ${mix.title}".trim(),
                                        limit = 6
                                    ).getOrDefault(emptyList())
                                        .ifEmpty {
                                            onlineProvider.getTrending(genre = mix.mood, limit = 6)
                                                .getOrDefault(emptyList())
                                        }
                                    for (t in fallback) {
                                        if (matched.size >= 4) break
                                        if (t.id !in usedIds) {
                                            usedIds.add(t.id)
                                            matched.add(t)
                                        }
                                    }
                                }

                                cacheTracks(matched)
                                mix.copy(resolvedTracks = matched)
                            }
                        }.awaitAll()
                    }
                    _aiMixesState.value = UiState.Success(resolvedMixes)
                }
                .onFailure { _aiMixesState.value = UiState.Error(it.message ?: "AI mix generation failed") }
        }
    }

    // --- External YouTube Discovery ---

    fun loadYouTubeTrending() {
        if (!youtubeProvider.isConfigured) {
            _youtubeTrendingState.value = UiState.Idle
            return
        }
        viewModelScope.launch {
            _youtubeTrendingState.value = UiState.Loading
            youtubeProvider.getTrendingMusic(maxResults = 12)
                .onSuccess { _youtubeTrendingState.value = UiState.Success(it) }
                .onFailure { _youtubeTrendingState.value = UiState.Error(it.message ?: "Could not load YouTube trending music") }
        }
    }

    fun searchYouTube(query: String) {
        youtubeSearchJob?.cancel()
        val clean = query.trim()
        if (clean.isEmpty()) {
            _externalSearchState.value = UiState.Idle
            return
        }
        youtubeSearchJob = viewModelScope.launch {
            _externalSearchState.value = UiState.Loading
            youtubeProvider.search(clean)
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
            val existingCloud = repository.fetchExistingCloudTracksForDedup(isAdmin = true)
            val duplicate = SongDuplicateDetector.findSimilarTrack(
                title = title,
                artist = artist,
                durationMs = durationMs,
                existingTracks = existingCloud
            )
            var repairExistingId: String? = null
            if (duplicate != null) {
                val isLegacyLocal = duplicate.streamUrl.startsWith("content://") || duplicate.streamUrl.startsWith("file://")
                val existsInCloud = !isLegacyLocal && cloudUploadManager.checkCloudAudioExists(duplicate.streamUrl)
                if (!existsInCloud) {
                    repairExistingId = duplicate.id
                } else {
                    _statusMessage.value = "Skipped duplicate: \"${duplicate.title}\" by ${duplicate.artist} is already in VYBE Cloud."
                    return@launch
                }
            }

            val canonicalId = repairExistingId ?: SongDuplicateDetector.canonicalTrackId(title, artist)
            var finalStreamUrl = streamUrl.trim()
            var finalArtworkUrl = artworkUrl.trim()
            var uploadedSizeBytes = 0L

            // Never publish a device-local URI directly to Firestore — upload to Firebase Storage first!
            if (finalStreamUrl.startsWith("content://") || finalStreamUrl.startsWith("file://")) {
                val localUri = runCatching { Uri.parse(finalStreamUrl) }.getOrNull()
                if (localUri == null) {
                    _statusMessage.value = "Invalid local audio file URI."
                    return@launch
                }
                _statusMessage.value = "Uploading \"$title\" to VYBE Cloud storage…"
                val inspected = AudioMetadataInspector.inspectUri(appContext, localUri).getOrNull()
                val savedArt = if (finalArtworkUrl.isNotBlank()) {
                    finalArtworkUrl
                } else {
                    lyricsResolver.saveEmbeddedArtwork(finalStreamUrl, inspected?.embeddedArtworkBytes)
                }
                val itemToUpload = LocalAudioItem(
                    uriString = finalStreamUrl,
                    title = title.ifBlank { inspected?.title ?: "Untitled" },
                    artist = artist.ifBlank { inspected?.artist ?: "Unknown Artist" },
                    album = album.ifBlank { inspected?.album ?: "VYBE Cloud" },
                    durationMs = if (durationMs > 0L) durationMs else (inspected?.durationMs ?: 0L),
                    bitrateKbps = if (bitrateKbps > 0L) bitrateKbps else (inspected?.bitrateKbps ?: 0L),
                    sampleRateHz = if (sampleRateHz > 0L) sampleRateHz else (inspected?.sampleRateHz ?: 0L),
                    codec = codec.ifBlank { inspected?.codec ?: "MP3" },
                    mimeType = inspected?.mimeType ?: "audio/mpeg",
                    sizeBytes = inspected?.sizeBytes ?: 0L,
                    artworkUri = savedArt
                )
                val uploadOutcome = cloudUploadManager.uploadLocalAudio(
                    item = itemToUpload,
                    canonicalId = canonicalId
                ).getOrElse { err ->
                    _statusMessage.value = err.message ?: "Cloud upload failed for \"$title\""
                    return@launch
                }
                finalStreamUrl = uploadOutcome.audioDownloadUrl
                finalArtworkUrl = uploadOutcome.artworkDownloadUrl
                uploadedSizeBytes = uploadOutcome.sizeBytes
            }

            val qualityTier = when {
                codec.uppercase() in listOf("FLAC", "WAV") && bitDepth >= 24L -> AudioQualityTier.HI_RES_LOSSLESS.name
                codec.uppercase() in listOf("FLAC", "WAV") -> AudioQualityTier.LOSSLESS.name
                bitrateKbps >= 320L -> AudioQualityTier.HIGH.name
                bitrateKbps >= 160L -> AudioQualityTier.NORMAL.name
                else -> AudioQualityTier.LOW.name
            }
            val track = VybeTrack(
                id = canonicalId,
                title = title,
                artist = artist,
                album = album,
                genre = genre.ifBlank { "Electronic" },
                language = language.ifBlank { "Instrumental" },
                streamUrl = finalStreamUrl,
                artworkUrl = finalArtworkUrl,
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
            repository.publishTrackFromAdmin(
                track = track,
                existingTrackId = repairExistingId,
                canonicalId = canonicalId
            )
                .onSuccess { trackId ->
                    _brokenCloudTrackIds.update { it - trackId }
                    repository.createUploadJob(
                        fileName = "${title.replace(" ", "_").lowercase()}.${codec.lowercase().ifBlank { "aac" }}",
                        mimeType = "audio/${codec.lowercase().ifBlank { "aac" }}",
                        sizeBytes = uploadedSizeBytes,
                        codec = track.codec,
                        bitrateKbps = bitrateKbps,
                        durationMs = durationMs,
                        status = if (publishImmediately) UploadJobStatus.PUBLISHED else UploadJobStatus.READY,
                        progress = 100L,
                        trackId = trackId
                    )
                    _statusMessage.value = when {
                        repairExistingId != null -> "Repaired & published \"$title\" to VYBE Cloud!"
                        publishImmediately -> "Published \"$title\" to VYBE Cloud!"
                        else -> "Saved \"$title\" as draft."
                    }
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
            val existing = ((adminTracksState.value as? UiState.Success)?.data.orEmpty() +
                (catalogueTracksState.value as? UiState.Success)?.data.orEmpty())
                .firstOrNull { it.id == trackId }
            if (existing != null) {
                cloudUploadManager.deleteCloudFilesForTrack(existing.streamUrl, existing.artworkUrl)
            }
            repository.deleteTrack(trackId, title)
                .onSuccess {
                    _brokenCloudTrackIds.update { it - trackId }
                    _statusMessage.value = "Deleted \"$title\" from VYBE Cloud"
                }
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
