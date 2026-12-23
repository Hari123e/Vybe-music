package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DownloadRecord
import com.example.data.LikedTrackRecord
import com.example.data.ListeningHistoryEntry
import com.example.data.LocalAudioItem
import com.example.data.UserPlaylist
import com.example.data.VybeTrack
import com.example.media.PlaybackUiState
import com.example.ui.components.QualityBadge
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

@Composable
fun LibraryScreen(
    catalogueTracks: List<VybeTrack>,
    likedTracks: List<LikedTrackRecord>,
    playlists: List<UserPlaylist>,
    localTracks: List<LocalAudioItem>,
    downloads: List<DownloadRecord>,
    history: List<ListeningHistoryEntry>,
    playbackState: PlaybackUiState,
    onPlayTrack: (VybeTrack, List<VybeTrack>) -> Unit,
    onToggleLike: (VybeTrack) -> Unit,
    onImportLocalAudio: () -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveDownload: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf("Playlists", "Liked", "Local", "Downloads", "History")
    var selectedTab by remember { mutableStateOf("Playlists") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }

    val likedIds = likedTracks.map { it.trackId }.toSet()
    val localAsTracks = localTracks.map { it.toVybeTrack() }
    val trackIndex = (catalogueTracks + localAsTracks).associateBy { it.id }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Your Library", style = MaterialTheme.typography.displaySmall, color = VybeTextPrimary)
                    Text("Synced playlists, local imports & offline items", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                }
                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("create_playlist_icon_button")
                ) {
                    Icon(Icons.Rounded.Add, "Create playlist", tint = VybeCyanHighlight)
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tabs) { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(tab) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VybeNeonViolet.copy(alpha = 0.25f),
                            selectedLabelColor = VybeCyanHighlight
                        ),
                        modifier = Modifier.testTag("library_tab_$tab")
                    )
                }
            }
        }

        when (selectedTab) {
            "Playlists" -> {
                if (playlists.isEmpty()) {
                    item {
                        VybeEmptyCard(
                            icon = Icons.Rounded.QueueMusic,
                            title = "No playlists yet",
                            message = "Create your first cloud-synced playlist or save an AI-curated mix from Explore.",
                            actionLabel = "Create Playlist",
                            onActionClick = { showCreateDialog = true }
                        )
                    }
                } else {
                    items(playlists, key = { it.id }) { pl ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = VybeSurfaceElevated,
                            border = BorderStroke(0.75.dp, VybeGlassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val queue = pl.trackIds.mapNotNull { trackIndex[it] }
                                    if (queue.isNotEmpty()) onPlayTrack(queue.first(), queue)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.LibraryMusic, null, tint = VybeCyanHighlight, modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.title, style = MaterialTheme.typography.titleMedium, color = VybeTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${pl.trackIds.size} track(s)" + if (pl.mood.isNotBlank()) " · ${pl.mood}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VybeTextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { onDeletePlaylist(pl.id) },
                                    modifier = Modifier.testTag("delete_playlist_${pl.id}")
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, "Delete playlist", tint = VybeErrorRose)
                                }
                            }
                        }
                    }
                }
            }
            "Liked" -> {
                if (likedTracks.isEmpty()) {
                    item {
                        VybeEmptyCard(
                            icon = Icons.Rounded.Favorite,
                            title = "No liked songs yet",
                            message = "Tap the heart icon on any track to save it here across all your signed-in devices."
                        )
                    }
                } else {
                    items(likedTracks, key = { it.id }) { liked ->
                        val resolved = trackIndex[liked.trackId] ?: VybeTrack(
                            id = liked.trackId,
                            title = liked.title,
                            artist = liked.artist,
                            album = liked.album,
                            artworkUrl = liked.artworkUrl,
                            durationMs = liked.durationMs
                        )
                        VybeTrackRow(
                            track = resolved,
                            isCurrent = playbackState.currentTrack?.id == resolved.id,
                            isPlaying = playbackState.isPlaying,
                            isLiked = true,
                            onClick = {
                                if (resolved.streamUrl.isNotBlank()) onPlayTrack(resolved, listOf(resolved))
                            },
                            onLikeClick = { onToggleLike(resolved) }
                        )
                    }
                }
            }
            "Local" -> {
                item {
                    Button(
                        onClick = onImportLocalAudio,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VybeNeonViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("library_import_local_button")
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Import Audio Files (MP3 / FLAC / WAV)")
                    }
                }
                if (localAsTracks.isEmpty()) {
                    item {
                        VybeEmptyCard(
                            icon = Icons.Rounded.FolderOpen,
                            title = "No local audio imported",
                            message = "Select audio files via Android's zero-permission document picker. Metadata (codec, bitrate, sample rate, duration) is extracted directly on device."
                        )
                    }
                } else {
                    items(localAsTracks, key = { it.id }) { track ->
                        VybeTrackRow(
                            track = track,
                            isCurrent = playbackState.currentTrack?.id == track.id,
                            isPlaying = playbackState.isPlaying,
                            isLiked = track.id in likedIds,
                            onClick = { onPlayTrack(track, localAsTracks) },
                            onLikeClick = { onToggleLike(track) }
                        )
                    }
                }
            }
            "Downloads" -> {
                if (downloads.isEmpty()) {
                    item {
                        VybeEmptyCard(
                            icon = Icons.Rounded.DownloadDone,
                            title = "No offline downloads",
                            message = "Save authorized downloadable tracks from the VYBE catalogue for offline access management."
                        )
                    }
                } else {
                    items(downloads, key = { it.id }) { dl ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VybeObsidian,
                            border = BorderStroke(0.75.dp, VybeGlassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dl.title, style = MaterialTheme.typography.titleMedium, color = VybeTextPrimary)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(dl.artist, style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                                        Spacer(Modifier.width(6.dp))
                                        QualityBadge(label = dl.status, highlighted = dl.status == "COMPLETED")
                                    }
                                }
                                IconButton(onClick = { onRemoveDownload(dl.trackId) }) {
                                    Icon(Icons.Rounded.DeleteOutline, "Remove download", tint = VybeErrorRose)
                                }
                            }
                        }
                    }
                }
            }
            "History" -> {
                if (history.isEmpty()) {
                    item {
                        VybeEmptyCard(
                            icon = Icons.Rounded.History,
                            title = "No listening history yet",
                            message = "Tracks you play are synced here to power VYBE AI personalized mixes."
                        )
                    }
                } else {
                    items(history, key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VybeObsidian,
                            border = BorderStroke(0.5.dp, VybeGlassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.title, style = MaterialTheme.typography.titleSmall, color = VybeTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${entry.artist} · ${entry.genre}", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                                }
                                QualityBadge(label = entry.sourceType.replace("_", " "))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = VybeSurfaceElevated,
            title = { Text("Create Playlist", color = VybeTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text("Playlist title") },
                        singleLine = true,
                        modifier = Modifier.testTag("playlist_title_input")
                    )
                    OutlinedTextField(
                        value = newDesc,
                        onValueChange = { newDesc = it },
                        label = { Text("Description (optional)") },
                        singleLine = false
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newTitle.isNotBlank()) {
                            onCreatePlaylist(newTitle.trim(), newDesc.trim())
                            newTitle = ""
                            newDesc = ""
                            showCreateDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VybeNeonViolet),
                    modifier = Modifier.testTag("confirm_create_playlist_button")
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}
