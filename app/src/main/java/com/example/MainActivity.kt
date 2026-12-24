package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.core.UiState
import com.example.core.configureAppCheck
import com.example.data.ExternalMusicResult
import com.example.data.VybeTrack
import com.example.ui.components.VybeMiniPlayer
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InAppYouTubePlayerScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.theme.VYBETheme
import com.example.ui.theme.VybeCyanHighlight
import com.example.ui.theme.VybeNeonViolet
import com.example.ui.theme.VybeObsidian
import com.example.ui.theme.VybeTextMuted
import com.example.ui.theme.VybeTextPrimary
import com.example.ui.theme.VybeVoidBlack
import com.example.viewmodel.VybeViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

private enum class VybeDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    EXPLORE("explore", "Explore", Icons.Rounded.Explore, Icons.Outlined.Explore),
    SEARCH("search", "Search", Icons.Rounded.Search, Icons.Outlined.Search),
    LIBRARY("library", "Library", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
    PROFILE("profile", "Profile", Icons.Rounded.Person, Icons.Outlined.Person)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Mandatory App Check initialization BEFORE any Compose UI or Firebase calls
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            VYBETheme {
                VybeAppRoot()
            }
        }
    }
}

@Composable
private fun VybeAppRoot() {
    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    if (currentUser == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = currentUser!!.uid
        key(uid) {
            VybeAuthenticatedShell(user = currentUser!!)
        }
    }
}

@Composable
private fun VybeAuthenticatedShell(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: VybeViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                VybeViewModel(
                    appContext = context.applicationContext,
                    currentUserId = user.uid
                )
            }
        }
    )

    // Notification runtime permission for Media3 foreground playback controls on Android 13+
    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Zero-permission SAF multi-file audio importer
    val audioImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importLocalAudioUris(uris, autoPlayFirst = true)
        }
    }

    var currentTab by remember { mutableStateOf(VybeDestination.HOME) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showAdminStudio by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<VybeTrack?>(null) }
    var activeYouTubeVideo by remember { mutableStateOf<ExternalMusicResult?>(null) }
    var activeYouTubeQueue by remember { mutableStateOf<List<ExternalMusicResult>>(emptyList()) }

    val openYouTubeInApp: (ExternalMusicResult, List<ExternalMusicResult>) -> Unit = { video, queue ->
        viewModel.playbackController.pause()
        showNowPlaying = false
        activeYouTubeQueue = queue.ifEmpty { listOf(video) }
        activeYouTubeVideo = video
    }

    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val settings by viewModel.audioSettings.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val homeMood by viewModel.homeMood.collectAsStateWithLifecycle()
    val onlineTrendingState by viewModel.onlineTrendingState.collectAsStateWithLifecycle()
    val onlineSearchState by viewModel.onlineSearchState.collectAsStateWithLifecycle()
    val onlineTrackCache by viewModel.onlineTrackCache.collectAsStateWithLifecycle()
    val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
    val genreTracksState by viewModel.genreTracksState.collectAsStateWithLifecycle()
    val catalogueState by viewModel.catalogueTracksState.collectAsStateWithLifecycle()
    val albumsState by viewModel.catalogueAlbumsState.collectAsStateWithLifecycle()
    val likedState by viewModel.likedTracksState.collectAsStateWithLifecycle()
    val playlistsState by viewModel.playlistsState.collectAsStateWithLifecycle()
    val historyState by viewModel.historyState.collectAsStateWithLifecycle()
    val downloadsState by viewModel.downloadsState.collectAsStateWithLifecycle()
    val localTracks by viewModel.localTracks.collectAsStateWithLifecycle()
    val aiMixesState by viewModel.aiMixesState.collectAsStateWithLifecycle()
    val externalSearchState by viewModel.externalSearchState.collectAsStateWithLifecycle()
    val youtubeTrendingState by viewModel.youtubeTrendingState.collectAsStateWithLifecycle()
    val recommendationsState by viewModel.recommendationsState.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val cloudUploadProgress by viewModel.cloudUploadProgress.collectAsStateWithLifecycle()
    val brokenCloudTrackIds by viewModel.brokenCloudTrackIds.collectAsStateWithLifecycle()
    val adminTracksState by viewModel.adminTracksState.collectAsStateWithLifecycle()
    val uploadJobsState by viewModel.uploadJobsState.collectAsStateWithLifecycle()
    val claimsState by viewModel.claimsState.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val publishedTracks = (catalogueState as? UiState.Success)?.data.orEmpty()
    val featuredAlbums = (albumsState as? UiState.Success)?.data.orEmpty()
    val likedTracks = (likedState as? UiState.Success)?.data.orEmpty()
    val playlists = (playlistsState as? UiState.Success)?.data.orEmpty()
    val history = (historyState as? UiState.Success)?.data.orEmpty()
    val downloads = (downloadsState as? UiState.Success)?.data.orEmpty()
    val likedIds = likedTracks.map { it.trackId }.toSet()

    if (showAdminStudio && isAdmin) {
        AdminDashboardScreen(
            adminTracksState = adminTracksState,
            uploadJobsState = uploadJobsState,
            claimsState = claimsState,
            auditLogsState = auditLogsState,
            onPublishTrack = viewModel::publishAdminTrack,
            onToggleTrackFlag = viewModel::toggleTrackFlag,
            onDeleteTrack = viewModel::deleteAdminTrack,
            onUpdateClaimStatus = viewModel::updateClaimStatus,
            onBack = { showAdminStudio = false },
            brokenCloudTrackIds = brokenCloudTrackIds,
            statusMessage = statusMessage,
            onDismissStatus = viewModel::clearStatusMessage
        )
        return
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VybeVoidBlack)
    ) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = VybeVoidBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Transparent)
                    ) {
                        VybeMiniPlayer(
                            playbackState = playbackState,
                            onExpand = { showNowPlaying = true },
                            onPlayPause = { viewModel.playbackController.togglePlayPause() },
                            onNext = { viewModel.playbackController.skipNext() }
                        )
                        NavigationBar(
                            containerColor = VybeObsidian,
                            contentColor = VybeTextPrimary,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            VybeDestination.entries.forEach { dest ->
                                val selected = currentTab == dest
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = dest },
                                    icon = {
                                        Icon(
                                            if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = VybeCyanHighlight,
                                        selectedTextColor = VybeCyanHighlight,
                                        indicatorColor = VybeNeonViolet.copy(alpha = 0.28f),
                                        unselectedIconColor = VybeTextMuted,
                                        unselectedTextColor = VybeTextMuted
                                    ),
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = VybeObsidian,
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                    ) {
                        VybeDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = {
                                    Icon(
                                        if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        VybeDestination.HOME -> HomeScreen(
                            displayName = user.displayName ?: "Listener",
                            isAdmin = isAdmin,
                            homeMood = homeMood,
                            onlineTrendingState = onlineTrendingState,
                            onlineSearchState = onlineSearchState,
                            youtubeTrendingState = youtubeTrendingState,
                            externalSearchState = externalSearchState,
                            recommendationsState = recommendationsState,
                            isYouTubeConfigured = viewModel.isYouTubeConfigured,
                            catalogueState = catalogueState,
                            featuredAlbums = featuredAlbums,
                            likedTracks = likedTracks,
                            downloads = downloads,
                            history = history,
                            localTracks = localTracks,
                            playbackState = playbackState,
                            onSelectMood = viewModel::loadHomeTrending,
                            onSearchMusic = viewModel::searchOnlineMusic,
                            onSearchYouTube = viewModel::searchYouTube,
                            onClearSearch = viewModel::clearOnlineSearch,
                            onRefreshRecommendations = { viewModel.refreshRecommendations(force = true) },
                            onPlayTrack = viewModel::playOrResolveTrack,
                            onPlayYouTubeVideo = openYouTubeInApp,
                            onPlayDownload = viewModel::playDownloadRecord,
                            onPlayHistoryEntry = viewModel::playHistoryEntry,
                            onToggleLike = viewModel::toggleLikeTrack,
                            onTrackMenu = { menuTrack = it },
                            onImportLocalAudio = { audioImportLauncher.launch(arrayOf("audio/*")) },
                            onNavigateToExplore = { currentTab = VybeDestination.EXPLORE },
                            onNavigateToAdmin = { showAdminStudio = true }
                        )
                        VybeDestination.EXPLORE -> ExploreScreen(
                            aiMixesState = aiMixesState,
                            selectedGenre = selectedGenre,
                            genreTracksState = genreTracksState,
                            externalSearchState = externalSearchState,
                            likedTracks = likedTracks,
                            playbackState = playbackState,
                            isYouTubeConfigured = viewModel.isYouTubeConfigured,
                            onGenerateMixes = viewModel::generateAiMixes,
                            onSelectGenre = viewModel::loadGenreTracks,
                            onPlayTrack = viewModel::playOrResolveTrack,
                            onToggleLike = viewModel::toggleLikeTrack,
                            onTrackMenu = { menuTrack = it },
                            onSearchYouTube = viewModel::searchYouTube,
                            onPlayYouTubeVideo = openYouTubeInApp,
                            onSaveMixAsPlaylist = viewModel::saveAiMixAsPlaylist
                        )
                        VybeDestination.SEARCH -> SearchScreen(
                            catalogueTracks = publishedTracks,
                            onlineTrendingState = onlineTrendingState,
                            onlineSearchState = onlineSearchState,
                            externalSearchState = externalSearchState,
                            isYouTubeConfigured = viewModel.isYouTubeConfigured,
                            localTracks = localTracks,
                            likedTracks = likedTracks,
                            playbackState = playbackState,
                            onSearchOnline = viewModel::searchOnlineMusic,
                            onSearchYouTube = viewModel::searchYouTube,
                            onClearSearch = viewModel::clearOnlineSearch,
                            onPlayTrack = viewModel::playOrResolveTrack,
                            onPlayYouTubeVideo = openYouTubeInApp,
                            onToggleLike = viewModel::toggleLikeTrack,
                            onTrackMenu = { menuTrack = it }
                        )
                        VybeDestination.LIBRARY -> LibraryScreen(
                            catalogueTracks = publishedTracks,
                            onlineTrackCache = onlineTrackCache,
                            likedTracks = likedTracks,
                            playlists = playlists,
                            localTracks = localTracks,
                            downloads = downloads,
                            history = history,
                            playbackState = playbackState,
                            onResolveTrackIds = viewModel::resolveTrackIdsAsync,
                            onPlayTrack = viewModel::playOrResolveTrack,
                            onToggleLike = viewModel::toggleLikeTrack,
                            onImportLocalAudio = { audioImportLauncher.launch(arrayOf("audio/*")) },
                            onCreatePlaylist = { t, d -> viewModel.createPlaylist(t, d) },
                            onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                            onDeletePlaylist = viewModel::deletePlaylist,
                            onPlayDownload = viewModel::playDownloadRecord,
                            onRemoveDownload = viewModel::removeDownloadRecord,
                            isAdmin = isAdmin,
                            cloudUploadProgress = cloudUploadProgress,
                            onUploadLocalToCloud = { item -> viewModel.uploadLocalTrackToCloud(item, silentIfDuplicate = false) }
                        )
                        VybeDestination.PROFILE -> ProfileSettingsScreen(
                            displayName = user.displayName ?: "VYBE Listener",
                            email = user.email ?: "",
                            photoUrl = user.photoUrl?.toString() ?: "",
                            isAdmin = isAdmin,
                            settings = settings,
                            playbackState = playbackState,
                            onSelectQuality = viewModel::setAudioQuality,
                            onSelectNetworkMode = viewModel::setNetworkMode,
                            onSelectDownloadQuality = viewModel::setDownloadQuality,
                            onToggleWifiOnlyHiRes = viewModel::setWifiOnlyHiRes,
                            onToggleNormalization = viewModel::setVolumeNormalization,
                            onCrossfadeChange = viewModel::setCrossfadeSeconds,
                            onSelectEqPreset = viewModel::selectEqPreset,
                            onEqBandChange = viewModel::updateCustomEqBand,
                            onBassStrengthChange = viewModel::updateBassStrength,
                            onSubmitCopyrightClaim = { title, reason, email ->
                                viewModel.submitCopyrightClaim("", title, reason, email)
                            },
                            onOpenAdminStudio = { showAdminStudio = true },
                            onSignOut = {
                                signOut(credentialManager, scope)
                            }
                        )
                    }

                    if (useRail) {
                        VybeMiniPlayer(
                            playbackState = playbackState,
                            onExpand = { showNowPlaying = true },
                            onPlayPause = { viewModel.playbackController.togglePlayPause() },
                            onNext = { viewModel.playbackController.skipNext() },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                        )
                    }
                }
            }
        }

        // Full-screen Now Playing overlay
        AnimatedVisibility(
            visible = showNowPlaying && playbackState.currentTrack != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            val activeId = playbackState.currentTrack?.id
            NowPlayingScreen(
                playbackState = playbackState,
                isLiked = activeId != null && activeId in likedIds,
                lyricsState = lyricsState,
                onLoadLyrics = viewModel::loadLyricsForTrack,
                onDismiss = { showNowPlaying = false },
                onPlayPause = { viewModel.playbackController.togglePlayPause() },
                onSeek = { viewModel.playbackController.seekTo(it) },
                onNext = { viewModel.playbackController.skipNext() },
                onPrevious = { viewModel.playbackController.skipPrevious() },
                onToggleShuffle = { viewModel.playbackController.toggleShuffle() },
                onCycleRepeat = { viewModel.playbackController.cycleRepeatMode() },
                onToggleLike = viewModel::toggleLikeTrack,
                onDownload = viewModel::queueDownloadRecord,
                onSetSpeed = { viewModel.playbackController.setPlaybackSpeed(it) },
                onSetSleepTimer = { viewModel.playbackController.setSleepTimerMinutes(it) },
                onSelectQueueTrack = { viewModel.playbackController.playTrack(it, playbackState.queue) }
            )
        }

        // Compliant In-App YouTube IFrame Embed Player Overlay
        AnimatedVisibility(
            visible = activeYouTubeVideo != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            activeYouTubeVideo?.let { video ->
                InAppYouTubePlayerScreen(
                    current = video,
                    queue = activeYouTubeQueue,
                    onSelectVideo = { selected -> activeYouTubeVideo = selected },
                    onDismiss = { activeYouTubeVideo = null }
                )
            }
        }
    }

    // Track action menu dialog (Queue / Download / Add to Playlist)
    menuTrack?.let { track ->
        AlertDialog(
            onDismissRequest = { menuTrack = null },
            containerColor = VybeObsidian,
            title = { Text(track.title, color = VybeTextPrimary) },
            text = {
                Column {
                    TextButton(onClick = {
                        viewModel.playbackController.addToQueue(track)
                        menuTrack = null
                    }) { Text("Add to Play Queue", color = VybeCyanHighlight) }
                    if (isAdmin && track.streamUrl.startsWith("content://")) {
                        TextButton(onClick = {
                            viewModel.uploadTrackToCloudByTrack(track)
                            menuTrack = null
                        }) { Text("Upload to VYBE Cloud (No Duplicates)", color = VybeCyanHighlight) }
                    }
                    if (isAdmin && publishedTracks.any { it.id == track.id }) {
                        TextButton(onClick = {
                            viewModel.deleteAdminTrack(track.id, track.title)
                            menuTrack = null
                        }) { Text("Delete from VYBE Cloud", color = MaterialTheme.colorScheme.error) }
                    }
                    if (track.downloadable) {
                        TextButton(onClick = {
                            viewModel.queueDownloadRecord(track)
                            menuTrack = null
                        }) { Text("Download for Offline Play", color = VybeTextPrimary) }
                    } else if (!track.streamUrl.startsWith("content://") && !track.streamUrl.startsWith("file://")) {
                        TextButton(
                            onClick = {},
                            enabled = false
                        ) { Text("Offline download disabled by artist", color = VybeTextMuted) }
                    }
                    TextButton(onClick = {
                        viewModel.createPlaylist(
                            title = "${track.artist} Mix",
                            description = "Created from ${track.title}",
                            mood = track.genre,
                            trackIds = listOf(track.id)
                        )
                        menuTrack = null
                    }) { Text("+ New Playlist with this song", color = VybeCyanHighlight) }
                    playlists.forEach { pl ->
                        TextButton(onClick = {
                            viewModel.addTrackToPlaylist(pl, track)
                            menuTrack = null
                        }) { Text("Add to playlist: ${pl.title}", color = VybeTextPrimary) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuTrack = null }) { Text("Close") }
            }
        )
    }
}
