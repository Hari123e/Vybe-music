package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.UiState
import com.example.data.ExternalMusicResult
import com.example.data.LikedTrackRecord
import com.example.data.LocalAudioItem
import com.example.data.VybeTrack
import com.example.media.PlaybackUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.VybeEmptyCard
import com.example.ui.components.VybeTrackRow
import com.example.ui.theme.VybeCyanHighlight
import com.example.ui.theme.VybeErrorRose
import com.example.ui.theme.VybeGlassBorder
import com.example.ui.theme.VybeNeonViolet
import com.example.ui.theme.VybeObsidian
import com.example.ui.theme.VybeSurfaceElevated
import com.example.ui.theme.VybeTextPrimary
import com.example.ui.theme.VybeTextSecondary
import com.example.ui.theme.VybeVoidBlack
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    catalogueTracks: List<VybeTrack>,
    onlineTrendingState: UiState<List<VybeTrack>>,
    onlineSearchState: UiState<List<VybeTrack>>,
    externalSearchState: UiState<List<ExternalMusicResult>>,
    isYouTubeConfigured: Boolean,
    localTracks: List<LocalAudioItem>,
    likedTracks: List<LikedTrackRecord>,
    playbackState: PlaybackUiState,
    onSearchOnline: (String) -> Unit,
    onSearchYouTube: (String) -> Unit,
    onClearSearch: () -> Unit,
    onPlayTrack: (VybeTrack, List<VybeTrack>) -> Unit,
    onPlayYouTubeVideo: (ExternalMusicResult, List<ExternalMusicResult>) -> Unit,
    onToggleLike: (VybeTrack) -> Unit,
    onTrackMenu: (VybeTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") }
    val filters = buildList {
        add("All")
        if (isYouTubeConfigured) add("YouTube")
        add("Full Audio")
        add("VYBE Cloud")
        add("Lossless")
        add("Local")
    }
    val quickSearches = listOf("Lo-Fi Beats", "Synthwave", "Chill Piano", "Hip-Hop Instrumental", "Acoustic", "Deep House")
    val likedIds = likedTracks.map { it.trackId }.toSet()
    val localAsTracks = remember(localTracks) { localTracks.map { it.toVybeTrack() } }
    val trendingOnline = (onlineTrendingState as? UiState.Success)?.data.orEmpty()
    val searchedOnline = (onlineSearchState as? UiState.Success)?.data.orEmpty()
    val ytResults = (externalSearchState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(query, activeFilter) {
        val q = query.trim()
        if (q.isEmpty()) {
            onClearSearch()
        } else if (q.length >= 2) {
            delay(400L)
            if (activeFilter == "YouTube") {
                onSearchYouTube(q)
            } else {
                onSearchOnline(q)
                if (isYouTubeConfigured && activeFilter == "All") {
                    onSearchYouTube(q)
                }
            }
        }
    }

    val results = remember(query, activeFilter, catalogueTracks, localAsTracks, trendingOnline, searchedOnline) {
        val onlinePool = if (query.isBlank()) trendingOnline else searchedOnline
        val pool = when (activeFilter) {
            "Full Audio" -> onlinePool
            "VYBE Cloud" -> catalogueTracks
            "Local" -> localAsTracks
            "Lossless" -> (catalogueTracks + localAsTracks).filter {
                it.sourceFormat.uppercase() in listOf("FLAC", "WAV", "ALAC")
            }
            else -> (catalogueTracks + onlinePool + localAsTracks).distinctBy { it.id }
        }
        val q = query.trim().lowercase()
        if (q.isEmpty() || activeFilter == "Full Audio") pool
        else pool.filter { track ->
            track.id.startsWith("audius_") ||
                track.title.lowercase().contains(q) ||
                track.artist.lowercase().contains(q) ||
                track.album.lowercase().contains(q) ||
                track.genre.lowercase().contains(q) ||
                track.language.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Search", style = MaterialTheme.typography.displaySmall, color = VybeTextPrimary)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search songs, artists, albums, genres…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = VybeCyanHighlight) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = {
                                query = ""
                                onClearSearch()
                            }) {
                                Icon(Icons.Rounded.Clear, "Clear search", tint = VybeTextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (query.isNotBlank()) {
                            if (activeFilter == "YouTube") onSearchYouTube(query)
                            else {
                                onSearchOnline(query)
                                if (isYouTubeConfigured) onSearchYouTube(query)
                            }
                        }
                    }),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = VybeSurfaceElevated,
                        unfocusedContainerColor = VybeObsidian,
                        focusedBorderColor = VybeCyanHighlight,
                        unfocusedBorderColor = VybeGlassBorder,
                        focusedTextColor = VybeTextPrimary,
                        unfocusedTextColor = VybeTextPrimary
                    )
                )
            }
        }

        if (query.isBlank()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(quickSearches) { suggestion ->
                        FilterChip(
                            selected = false,
                            onClick = { query = suggestion },
                            label = { Text(suggestion, style = MaterialTheme.typography.bodySmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = VybeObsidian,
                                labelColor = VybeCyanHighlight
                            )
                        )
                    }
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filters) { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(filter) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VybeNeonViolet.copy(alpha = 0.25f),
                            selectedLabelColor = VybeCyanHighlight
                        ),
                        modifier = Modifier.testTag("search_filter_$filter")
                    )
                }
            }
        }

        // In-app YouTube results (when YouTube tab selected or shown beneath full audio results in All)
        if (activeFilter == "YouTube" || (activeFilter == "All" && isYouTubeConfigured && query.isNotBlank())) {
            when (externalSearchState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = VybeCyanHighlight)
                        }
                    }
                }
                is UiState.Error -> {
                    if (activeFilter == "YouTube") {
                        item {
                            Text(
                                text = externalSearchState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = VybeErrorRose
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (ytResults.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "YouTube (Plays In-App)",
                                subtitle = "${ytResults.size} video(s) · Tap to watch & listen inside VYBE"
                            )
                        }
                        items(ytResults, key = { "yt_${it.videoId}" }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VybeSurfaceElevated,
                                border = BorderStroke(0.5.dp, VybeGlassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayYouTubeVideo(item, ytResults) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = VybeTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.channelTitle} · In-App YouTube",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = VybeTextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                    Icon(Icons.Rounded.PlayArrow, "Play inside VYBE", tint = VybeCyanHighlight)
                                }
                            }
                        }
                    }
                }
                is UiState.Idle -> {}
            }
        }

        if (activeFilter != "YouTube") {
            if (query.isNotBlank() && onlineSearchState is UiState.Loading && activeFilter in listOf("All", "Full Audio")) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = VybeCyanHighlight)
                    }
                }
            }

            if (results.isEmpty() && onlineSearchState !is UiState.Loading && ytResults.isEmpty()) {
                item {
                    Spacer(Modifier.height(16.dp))
                    VybeEmptyCard(
                        icon = Icons.Rounded.Search,
                        title = "No matching tracks",
                        message = if (query.isBlank()) {
                            "Try searching for any artist, song, or mood above."
                        } else {
                            "No full-length audio matched \"$query\"."
                        }
                    )
                }
            } else if (results.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = if (query.isBlank()) "Popular Full-Length Tracks" else "Full-Length Audio",
                        subtitle = "${results.size} complete song(s)"
                    )
                }
                items(results, key = { it.id }) { track ->
                    VybeTrackRow(
                        track = track,
                        isCurrent = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isLiked = track.id in likedIds,
                        onClick = { onPlayTrack(track, results) },
                        onLikeClick = { onToggleLike(track) },
                        onMoreClick = { onTrackMenu(track) }
                    )
                }
            }
        }
    }
}
