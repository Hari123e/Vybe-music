package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.data.DownloadRecord
import com.example.data.ExternalMusicResult
import com.example.data.LikedTrackRecord
import com.example.data.ListeningHistoryEntry
import com.example.data.ListeningRecommendations
import com.example.data.LocalAudioItem
import com.example.data.VybeAlbum
import com.example.data.VybeTrack
import com.example.media.PlaybackUiState
import com.example.ui.components.QualityBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.VybeArtwork
import com.example.ui.components.VybeEmptyCard
import com.example.ui.components.VybeTrackRow
import com.example.ui.theme.VybeCyanHighlight
import com.example.ui.theme.VybeGlassBorder
import com.example.ui.theme.VybeNeonViolet
import com.example.ui.theme.VybeObsidian
import com.example.ui.theme.VybeSuccessEmerald
import com.example.ui.theme.VybeSurfaceElevated
import com.example.ui.theme.VybeTextPrimary
import com.example.ui.theme.VybeTextSecondary
import com.example.ui.theme.VybeVoidBlack
import kotlinx.coroutines.delay
import java.util.Calendar

@Composable
fun HomeScreen(
    displayName: String,
    isAdmin: Boolean,
    homeMood: String,
    onlineTrendingState: UiState<List<VybeTrack>>,
    onlineSearchState: UiState<List<VybeTrack>>,
    youtubeTrendingState: UiState<List<ExternalMusicResult>> = UiState.Idle,
    externalSearchState: UiState<List<ExternalMusicResult>> = UiState.Idle,
    recommendationsState: UiState<ListeningRecommendations> = UiState.Idle,
    isYouTubeConfigured: Boolean = false,
    catalogueState: UiState<List<VybeTrack>>,
    albumsState: UiState<List<VybeTrack>>? = null,
    featuredAlbums: List<VybeAlbum> = emptyList(),
    likedTracks: List<LikedTrackRecord>,
    downloads: List<DownloadRecord> = emptyList(),
    history: List<ListeningHistoryEntry>,
    localTracks: List<LocalAudioItem>,
    playbackState: PlaybackUiState,
    onSelectMood: (String) -> Unit,
    onSearchMusic: (String) -> Unit,
    onSearchYouTube: (String) -> Unit = {},
    onClearSearch: () -> Unit,
    onRefreshRecommendations: () -> Unit = {},
    onPlayTrack: (VybeTrack, List<VybeTrack>) -> Unit,
    onPlayYouTubeVideo: (ExternalMusicResult, List<ExternalMusicResult>) -> Unit = { _, _ -> },
    onPlayDownload: (DownloadRecord, List<DownloadRecord>) -> Unit = { _, _ -> },
    onPlayHistoryEntry: (ListeningHistoryEntry) -> Unit = {},
    onToggleLike: (VybeTrack) -> Unit,
    onTrackMenu: (VybeTrack) -> Unit,
    onImportLocalAudio: () -> Unit,
    onNavigateToExplore: () -> Unit,
    onNavigateToAdmin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        in 18..22 -> "Good evening"
        else -> "Late night session"
    }
    var searchQuery by remember { mutableStateOf("") }
    val recommendations = (recommendationsState as? UiState.Success)?.data
    val baseMoods = listOf("Relax", "Energize", "Focus", "Workout", "Electronic", "Lo-Fi", "Hip-Hop", "Indie", "Pop", "Jazz")
    val moods = remember(recommendations?.topGenres) {
        val preferred = recommendations?.topGenres.orEmpty().filter { it.isNotBlank() }
        (listOf("All") + preferred + baseMoods).distinctBy { it.lowercase() }
    }

    val likedIds = likedTracks.map { it.trackId }.toSet()
    val publishedTracks = (catalogueState as? UiState.Success)?.data.orEmpty()
    val localAsTracks = remember(localTracks) { localTracks.map { it.toVybeTrack() } }
    val trendingTracks = (onlineTrendingState as? UiState.Success)?.data.orEmpty()
    val completedDownloads = remember(downloads) { downloads.filter { it.status == "COMPLETED" } }
    val youtubeTrending = (youtubeTrendingState as? UiState.Success)?.data.orEmpty()

    // Debounced live all-sources search right from Home (Audius + YouTube + Local + Offline)
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            onClearSearch()
        } else if (q.length >= 2) {
            delay(400L)
            onSearchMusic(q)
            if (isYouTubeConfigured) {
                onSearchYouTube(q)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Header Row (YouTube Music style clean branding + Admin button)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_vybe_logo_1798007881590),
                        contentDescription = "VYBE logo",
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "$greeting, ${displayName.substringBefore(" ").ifBlank { "Listener" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = VybeTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "VYBE",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = VybeTextPrimary
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = VybeSuccessEmerald.copy(alpha = 0.14f),
                        border = BorderStroke(0.75.dp, VybeSuccessEmerald.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = VybeSuccessEmerald,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "AD-FREE",
                                style = MaterialTheme.typography.labelSmall,
                                color = VybeSuccessEmerald
                            )
                        }
                    }
                    if (isAdmin) {
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = onNavigateToAdmin,
                            modifier = Modifier.testTag("home_admin_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = "Admin Studio",
                                tint = VybeCyanHighlight
                            )
                        }
                    }
                }
            }
        }

        // Prominent Search & Play Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search all songs, YouTube, artists, offline…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search music",
                        tint = VybeCyanHighlight
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            searchQuery = ""
                            onClearSearch()
                        }) {
                            Icon(Icons.Rounded.Clear, "Clear search", tint = VybeTextSecondary)
                        }
                    } else {
                        IconButton(
                            onClick = onNavigateToExplore,
                            modifier = Modifier.testTag("home_ai_shortcut")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, "Open AI Curator", tint = VybeNeonViolet)
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (searchQuery.isNotBlank()) {
                        onSearchMusic(searchQuery)
                        if (isYouTubeConfigured) onSearchYouTube(searchQuery)
                    }
                }),
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = VybeSurfaceElevated,
                    unfocusedContainerColor = VybeObsidian,
                    focusedBorderColor = VybeCyanHighlight,
                    unfocusedBorderColor = VybeGlassBorder,
                    focusedTextColor = VybeTextPrimary,
                    unfocusedTextColor = VybeTextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_search_input")
            )
        }

        // Unified all-sources live search right on Home (Offline + Local + Cloud + Audius Full + YouTube In-App)
        if (searchQuery.isNotBlank()) {
            val q = searchQuery.trim().lowercase()
            val offlineMatches = completedDownloads.filter {
                it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
            }
            val localMatches = (publishedTracks + localAsTracks).filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.genre.lowercase().contains(q)
            }

            if (offlineMatches.isNotEmpty()) {
                item {
                    SectionHeader(title = "Offline Downloads", subtitle = "${offlineMatches.size} saved on device")
                }
                items(offlineMatches, key = { "hdl_${it.id}" }) { dl ->
                    HomeOfflineDownloadRow(
                        record = dl,
                        onClick = { onPlayDownload(dl, completedDownloads) }
                    )
                }
            }

            if (localMatches.isNotEmpty()) {
                item {
                    SectionHeader(title = "VYBE Cloud & Local Files", subtitle = "${localMatches.size} match(es)")
                }
                items(localMatches, key = { "hl_${it.id}" }) { track ->
                    VybeTrackRow(
                        track = track,
                        isCurrent = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isLiked = track.id in likedIds,
                        onClick = { onPlayTrack(track, localMatches) },
                        onLikeClick = { onToggleLike(track) },
                        onMoreClick = { onTrackMenu(track) }
                    )
                }
            }

            // Full-Length Online Streams (Audius)
            when (onlineSearchState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(20.dp), color = VybeCyanHighlight, strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Searching full-length streams…", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                            }
                        }
                    }
                }
                is UiState.Success -> {
                    val onlineTracks = onlineSearchState.data
                    if (onlineTracks.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "Full-Length Streams",
                                subtitle = "${onlineTracks.size} playable track(s) · Audius"
                            )
                        }
                        items(onlineTracks, key = { "hs_${it.id}" }) { track ->
                            VybeTrackRow(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                isLiked = track.id in likedIds,
                                onClick = { onPlayTrack(track, onlineTracks) },
                                onLikeClick = { onToggleLike(track) },
                                onMoreClick = { onTrackMenu(track) }
                            )
                        }
                    }
                }
                is UiState.Error -> {
                    if (offlineMatches.isEmpty() && localMatches.isEmpty() && !isYouTubeConfigured) {
                        item {
                            VybeEmptyCard(
                                icon = Icons.Rounded.Search,
                                title = "No full-length streams found",
                                message = onlineSearchState.message
                            )
                        }
                    }
                }
                is UiState.Idle -> {}
            }

            // YouTube Music (In-App Official Player)
            if (isYouTubeConfigured) {
                when (externalSearchState) {
                    is UiState.Loading -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(20.dp), color = VybeNeonViolet, strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text("Searching YouTube Music…", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                                }
                            }
                        }
                    }
                    is UiState.Success -> {
                        val ytResults = externalSearchState.data
                        if (ytResults.isNotEmpty()) {
                            item {
                                SectionHeader(
                                    title = "YouTube Music",
                                    subtitle = "${ytResults.size} video(s) · Plays inside VYBE"
                                )
                            }
                            items(ytResults, key = { "hyt_${it.videoId}" }) { video ->
                                HomeYouTubeRow(
                                    result = video,
                                    onClick = { onPlayYouTubeVideo(video, ytResults) }
                                )
                            }
                        }
                    }
                    is UiState.Error -> {
                        item {
                            VybeEmptyCard(
                                icon = Icons.Rounded.PlayCircle,
                                title = "YouTube search unavailable",
                                message = externalSearchState.message
                            )
                        }
                    }
                    is UiState.Idle -> {}
                }
            }
            return@LazyColumn
        }

        // Mood & Genre Chips (YouTube Music style)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(moods) { mood ->
                    val selected = homeMood == mood
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectMood(mood) },
                        label = { Text(mood, style = MaterialTheme.typography.labelLarge) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = VybeObsidian,
                            labelColor = VybeTextSecondary,
                            selectedContainerColor = VybeNeonViolet,
                            selectedLabelColor = VybeTextPrimary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = VybeGlassBorder,
                            selectedBorderColor = VybeCyanHighlight.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.testTag("home_mood_$mood")
                    )
                }
            }
        }

        // Personalized Listening Suggestions (driven by real history & liked tracks)
        if (homeMood == "All" && recommendations != null && recommendations.tracks.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Picked For You",
                    subtitle = recommendations.reasonLabel,
                    actionLabel = "Refresh",
                    onActionClick = onRefreshRecommendations
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recommendations.tracks, key = { "rec_${it.id}" }) { track ->
                        FeaturedTrackCard(
                            track = track,
                            onClick = { onPlayTrack(track, recommendations.tracks) }
                        )
                    }
                }
            }
        }

        // Personalized YouTube Music Recommendations (plays inside VYBE)
        if (homeMood == "All" && recommendations != null && recommendations.youtubeTracks.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "For You on YouTube",
                    subtitle = recommendations.reasonLabel
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recommendations.youtubeTracks, key = { "recyt_${it.videoId}" }) { video ->
                        HomeYouTubeCard(
                            result = video,
                            onClick = { onPlayYouTubeVideo(video, recommendations.youtubeTracks) }
                        )
                    }
                }
            }
        }

        // Live Playable Music Feed
        when (onlineTrendingState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = VybeCyanHighlight)
                            Spacer(Modifier.height(10.dp))
                            Text("Loading playable tracks…", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                        }
                    }
                }
            }
            is UiState.Error -> {
                item {
                    VybeEmptyCard(
                        icon = Icons.Rounded.Refresh,
                        title = "Couldn't reach live music",
                        message = onlineTrendingState.message,
                        actionLabel = "Retry",
                        onActionClick = { onSelectMood(homeMood) }
                    )
                }
            }
            is UiState.Success -> {
                val heroTrack = trendingTracks.firstOrNull()
                if (heroTrack != null) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(164.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { onPlayTrack(heroTrack, trendingTracks) }
                                .testTag("home_hero_banner")
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_vybe_hero_1798007880257),
                                contentDescription = "Featured Mix",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            0.0f to VybeVoidBlack.copy(alpha = 0.90f),
                                            0.65f to VybeVoidBlack.copy(alpha = 0.45f),
                                            1.0f to Color.Transparent
                                        )
                                    )
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    QualityBadge(
                                        label = if (homeMood == "All") "TRENDING NOW" else "${homeMood.uppercase()} MIX",
                                        highlighted = true
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = heroTrack.title,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = VybeTextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = heroTrack.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VybeTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = VybeNeonViolet
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, null, tint = VybeTextPrimary, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Play All", style = MaterialTheme.typography.labelLarge, color = VybeTextPrimary)
                                        }
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                VybeArtwork(
                                    artworkUrl = heroTrack.artworkUrl,
                                    seedKey = heroTrack.id,
                                    contentDescription = heroTrack.title,
                                    size = 96.dp,
                                    cornerRadius = 14.dp
                                )
                            }
                        }
                    }
                }

                // Horizontal Trending Cards
                if (trendingTracks.size > 1) {
                    item {
                        SectionHeader(
                            title = if (homeMood == "All") "Trending Now" else "$homeMood Picks",
                            subtitle = "Stream instantly · Tap to play"
                        )
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(trendingTracks.take(10), key = { "card_${it.id}" }) { track ->
                                FeaturedTrackCard(
                                    track = track,
                                    onClick = { onPlayTrack(track, trendingTracks) }
                                )
                            }
                        }
                    }
                }

                // Quick Picks Track List
                item {
                    SectionHeader(
                        title = "Quick Picks",
                        subtitle = "${trendingTracks.size} playable tracks"
                    )
                }
                items(trendingTracks, key = { "row_${it.id}" }) { track ->
                    VybeTrackRow(
                        track = track,
                        isCurrent = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isLiked = track.id in likedIds,
                        onClick = { onPlayTrack(track, trendingTracks) },
                        onLikeClick = { onToggleLike(track) },
                        onMoreClick = { onTrackMenu(track) }
                    )
                }
            }
            is UiState.Idle -> {}
        }

        // YouTube Trending Music (plays inside VYBE)
        if (youtubeTrending.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "YouTube Trending Music",
                    subtitle = "Plays full videos directly in VYBE"
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(youtubeTrending, key = { "ytt_${it.videoId}" }) { video ->
                        HomeYouTubeCard(
                            result = video,
                            onClick = { onPlayYouTubeVideo(video, youtubeTrending) }
                        )
                    }
                }
            }
        }

        // Saved Offline Downloads (playable with zero mobile data)
        if (completedDownloads.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Offline Downloads",
                    subtitle = "${completedDownloads.size} track(s) ready without internet"
                )
            }
            items(completedDownloads.take(6), key = { "dlh_${it.id}" }) { dl ->
                HomeOfflineDownloadRow(
                    record = dl,
                    onClick = { onPlayDownload(dl, completedDownloads) }
                )
            }
        }

        // VYBE Cloud Releases (shown once admin publishes tracks)
        if (publishedTracks.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "VYBE Exclusives",
                    subtitle = "Owner-published studio tracks"
                )
            }
            items(publishedTracks.take(10), key = { "cloud_${it.id}" }) { track ->
                VybeTrackRow(
                    track = track,
                    isCurrent = playbackState.currentTrack?.id == track.id,
                    isPlaying = playbackState.isPlaying,
                    isLiked = track.id in likedIds,
                    onClick = { onPlayTrack(track, publishedTracks) },
                    onLikeClick = { onToggleLike(track) },
                    onMoreClick = { onTrackMenu(track) }
                )
            }
        }

        // Featured Albums if present
        if (featuredAlbums.isNotEmpty()) {
            item {
                SectionHeader(title = "Featured Albums", subtitle = "Curated collections")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(featuredAlbums, key = { it.id }) { album ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = VybeObsidian,
                            border = BorderStroke(0.75.dp, VybeGlassBorder),
                            modifier = Modifier.width(156.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                VybeArtwork(
                                    artworkUrl = album.artworkUrl,
                                    seedKey = album.id,
                                    contentDescription = album.title,
                                    size = 136.dp,
                                    cornerRadius = 12.dp
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(album.title, style = MaterialTheme.typography.titleMedium, color = VybeTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(album.artist, style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // On Device (only if the user actually imported files)
        if (localAsTracks.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "On This Device",
                    subtitle = "${localAsTracks.size} local file(s)",
                    actionLabel = "Add",
                    onActionClick = onImportLocalAudio
                )
            }
            items(localAsTracks.take(6), key = { "loc_${it.id}" }) { track ->
                VybeTrackRow(
                    track = track,
                    isCurrent = playbackState.currentTrack?.id == track.id,
                    isPlaying = playbackState.isPlaying,
                    isLiked = track.id in likedIds,
                    onClick = { onPlayTrack(track, localAsTracks) },
                    onLikeClick = { onToggleLike(track) },
                    onMoreClick = { onTrackMenu(track) }
                )
            }
        }

        // Recently Played
        if (history.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recently Played",
                    subtitle = "Pick up where you left off"
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(history.take(10), key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VybeSurfaceElevated,
                            border = BorderStroke(0.5.dp, VybeGlassBorder),
                            modifier = Modifier
                                .width(172.dp)
                                .clickable { onPlayHistoryEntry(entry) }
                                .testTag("home_history_${entry.trackId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.GraphicEq, null, tint = VybeCyanHighlight, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.title, style = MaterialTheme.typography.titleSmall, color = VybeTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.artist, style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedTrackCard(
    track: VybeTrack,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VybeObsidian,
        border = BorderStroke(0.75.dp, VybeGlassBorder),
        modifier = Modifier
            .width(156.dp)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box {
                VybeArtwork(
                    artworkUrl = track.artworkUrl,
                    seedKey = track.id,
                    contentDescription = track.title,
                    size = 136.dp,
                    cornerRadius = 12.dp
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(VybeNeonViolet),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play ${track.title}",
                        tint = VybeTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            QualityBadge(
                label = track.qualityBadge(),
                highlighted = track.sourceFormat.uppercase() in listOf("FLAC", "WAV", "FULL", "STREAM")
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = VybeTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = VybeTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeYouTubeCard(
    result: ExternalMusicResult,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VybeObsidian,
        border = BorderStroke(0.75.dp, VybeGlassBorder),
        modifier = Modifier
            .width(176.dp)
            .clickable(onClick = onClick)
            .testTag("home_yt_card_${result.videoId}")
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box {
                VybeArtwork(
                    artworkUrl = result.thumbnailUrl,
                    seedKey = result.videoId,
                    contentDescription = result.title,
                    size = 156.dp,
                    cornerRadius = 12.dp
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(VybeVoidBlack.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = "Play ${result.title} in VYBE",
                        tint = VybeCyanHighlight,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            QualityBadge(label = "YOUTUBE", highlighted = false)
            Spacer(Modifier.height(4.dp))
            Text(
                text = result.title,
                style = MaterialTheme.typography.titleMedium,
                color = VybeTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = result.channelTitle,
                style = MaterialTheme.typography.bodySmall,
                color = VybeTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeYouTubeRow(
    result: ExternalMusicResult,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VybeObsidian,
        border = BorderStroke(0.75.dp, VybeGlassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("home_yt_row_${result.videoId}")
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VybeArtwork(
                artworkUrl = result.thumbnailUrl,
                seedKey = result.videoId,
                contentDescription = result.title,
                size = 52.dp,
                cornerRadius = 10.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = VybeTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = result.channelTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = VybeTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    QualityBadge(label = "YOUTUBE")
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.PlayCircle,
                contentDescription = "Play in VYBE",
                tint = VybeCyanHighlight,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun HomeOfflineDownloadRow(
    record: DownloadRecord,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VybeObsidian,
        border = BorderStroke(0.75.dp, VybeSuccessEmerald.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("home_dl_row_${record.trackId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.DownloadDone,
                contentDescription = "Offline ready",
                tint = VybeSuccessEmerald,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = VybeTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = record.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = VybeTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    QualityBadge(label = "OFFLINE", highlighted = true)
                }
            }
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play offline",
                tint = VybeCyanHighlight,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
