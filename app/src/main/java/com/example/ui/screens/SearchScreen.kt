package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.core.UiState
import com.example.data.LikedTrackRecord
import com.example.data.LocalAudioItem
import com.example.data.VybeTrack
import com.example.media.PlaybackUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.VybeEmptyCard
import com.example.ui.components.VybeTrackRow
import com.example.ui.theme.VybeCyanHighlight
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
    localTracks: List<LocalAudioItem>,
    likedTracks: List<LikedTrackRecord>,
    playbackState: PlaybackUiState,
    onSearchOnline: (String) -> Unit,
    onClearSearch: () -> Unit,
    onPlayTrack: (VybeTrack, List<VybeTrack>) -> Unit,
    onToggleLike: (VybeTrack) -> Unit,
    onTrackMenu: (VybeTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Online", "VYBE Cloud", "Lossless", "Local")
    val quickSearches = listOf("Lo-Fi Beats", "Synthwave", "Chill Piano", "Hip-Hop Instrumental", "Acoustic", "Deep House")
    val likedIds = likedTracks.map { it.trackId }.toSet()
    val localAsTracks = remember(localTracks) { localTracks.map { it.toVybeTrack() } }
    val trendingOnline = (onlineTrendingState as? UiState.Success)?.data.orEmpty()
    val searchedOnline = (onlineSearchState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            onClearSearch()
        } else if (q.length >= 2) {
            delay(400L)
            onSearchOnline(q)
        }
    }

    val results = remember(query, activeFilter, catalogueTracks, localAsTracks, trendingOnline, searchedOnline) {
        val onlinePool = if (query.isBlank()) trendingOnline else searchedOnline
        val pool = when (activeFilter) {
            "Online" -> onlinePool
            "VYBE Cloud" -> catalogueTracks
            "Local" -> localAsTracks
            "Lossless" -> (catalogueTracks + localAsTracks).filter {
                it.sourceFormat.uppercase() in listOf("FLAC", "WAV", "ALAC")
            }
            else -> (catalogueTracks + onlinePool + localAsTracks).distinctBy { it.id }
        }
        val q = query.trim().lowercase()
        if (q.isEmpty() || activeFilter == "Online") pool
        else pool.filter { track ->
            track.id.startsWith("audius_") ||
                track.id.startsWith("itunes_") ||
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
                        if (query.isNotBlank()) onSearchOnline(query)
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

        // Quick search chips when empty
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

        if (query.isNotBlank() && onlineSearchState is UiState.Loading && activeFilter in listOf("All", "Online")) {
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

        if (results.isEmpty() && onlineSearchState !is UiState.Loading) {
            item {
                Spacer(Modifier.height(16.dp))
                VybeEmptyCard(
                    icon = Icons.Rounded.Search,
                    title = "No matching tracks",
                    message = if (query.isBlank()) {
                        "Try searching for any artist, song, or mood above."
                    } else {
                        "No tracks matched \"$query\" under $activeFilter."
                    }
                )
            }
        } else if (results.isNotEmpty()) {
            item {
                SectionHeader(
                    title = if (query.isBlank()) "Popular Right Now" else "Results",
                    subtitle = "${results.size} playable track(s)"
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
