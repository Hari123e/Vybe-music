package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.LikedTrackRecord
import com.example.data.LocalAudioItem
import com.example.data.VybeTrack
import com.example.media.PlaybackUiState
import com.example.ui.components.VybeEmptyCard
import com.example.ui.components.VybeTrackRow
import com.example.ui.theme.VybeCyanHighlight
import com.example.ui.theme.VybeGlassBorder
import com.example.ui.theme.VybeNeonViolet
import com.example.ui.theme.VybeTextPrimary
import com.example.ui.theme.VybeTextSecondary
import com.example.ui.theme.VybeVoidBlack

@Composable
fun SearchScreen(
    catalogueTracks: List<VybeTrack>,
    localTracks: List<LocalAudioItem>,
    likedTracks: List<LikedTrackRecord>,
    playbackState: PlaybackUiState,
    onPlayTrack: (VybeTrack, List<VybeTrack>) -> Unit,
    onToggleLike: (VybeTrack) -> Unit,
    onTrackMenu: (VybeTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Songs", "Artists", "Genres", "Lossless", "Local")
    val likedIds = likedTracks.map { it.trackId }.toSet()
    val localAsTracks = remember(localTracks) { localTracks.map { it.toVybeTrack() } }

    val results = remember(query, activeFilter, catalogueTracks, localAsTracks) {
        val pool = when (activeFilter) {
            "Local" -> localAsTracks
            "Lossless" -> (catalogueTracks + localAsTracks).filter {
                it.sourceFormat.uppercase() in listOf("FLAC", "WAV", "ALAC")
            }
            else -> catalogueTracks + localAsTracks
        }
        val q = query.trim().lowercase()
        if (q.isEmpty()) pool
        else pool.filter { track ->
            when (activeFilter) {
                "Artists" -> track.artist.lowercase().contains(q)
                "Genres" -> track.genre.lowercase().contains(q)
                "Songs" -> track.title.lowercase().contains(q)
                else -> track.title.lowercase().contains(q) ||
                    track.artist.lowercase().contains(q) ||
                    track.album.lowercase().contains(q) ||
                    track.genre.lowercase().contains(q) ||
                    track.language.lowercase().contains(q)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Search", style = MaterialTheme.typography.displaySmall, color = VybeTextPrimary)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Songs, artists, albums, genres, languages…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = VybeCyanHighlight) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Clear, "Clear search", tint = VybeTextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VybeCyanHighlight,
                        unfocusedBorderColor = VybeGlassBorder,
                        focusedTextColor = VybeTextPrimary,
                        unfocusedTextColor = VybeTextPrimary
                    )
                )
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

        if (results.isEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                VybeEmptyCard(
                    icon = Icons.Rounded.Search,
                    title = "No matching tracks",
                    message = if (query.isBlank()) {
                        "Publish tracks via Admin Studio or import local audio files from your device."
                    } else {
                        "No tracks matched \"$query\" under $activeFilter."
                    }
                )
            }
        } else {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "${results.size} result(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = VybeTextSecondary
                    )
                }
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
