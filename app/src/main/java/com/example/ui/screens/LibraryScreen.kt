package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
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
    onlineTrackCache: Map<String, VybeTrack>,
    likedTracks: List<LikedTrackRecord>,
    playlists: List<UserPlaylist>,
    localTracks: List<LocalAudioItem>,
    downloads: List<DownloadRecord>,
    history: List<ListeningHistoryEntry>,
    playbackState: PlaybackUiState,
    onResolveTrackIds: (List<String>) -> Unit,
    onPlayTrack: (VybeTrack, List<VybeTrack>) -> Unit,
    onToggleLike: (VybeTrack) -> Unit,
    onImportLocalAudio: () -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onRemoveTrackFromPlaylist: (UserPlaylist, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onPlayDownload: (DownloadRecord, List<DownloadRecord>) -> Unit = { _, _ -> },
    onRemoveDownload: (String) -> Unit,
    isAdmin: Boolean = false,
    cloudUploadProgress: Map<String, Int> = emptyMap(),
    onUploadLocalToCloud: (LocalAudioItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tabs = listOf("Playlists", "Liked", "Local", "Downloads", "History")
    var selectedTab by remember { mutableStateOf("Playlists") }
    var activePlaylistId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }

    val likedIds = likedTracks.map { it.trackId }.toSet()
    val localAsTracks = remember(localTracks) { localTracks.map { it.toVybeTrack() } }
    val trackIndex = remember(catalogueTracks, onlineTrackCache, localAsTracks) {
        buildMap {
            putAll(onlineTrackCache)
            catalogueTracks.forEach { put(it.id, it) }
            localAsTracks.forEach { put(it.id, it) }
        }
    }

    // Resolve any saved online tracks for playlists & liked songs
    LaunchedEffect(playlists, likedTracks) {
        val allIds = playlists.flatMap { it.trackIds } + likedTracks.map { it.trackId }
        onResolveTrackIds(allIds)
    }

    val activePlaylist = playlists.firstOrNull { it.id == activePlaylistId }
    if (activePlaylist != null) {
        BackHandler { activePlaylistId = null }
        val resolvedSongs = activePlaylist.trackIds.mapNotNull { trackIndex[it] }
        val stillResolving = activePlaylist.trackIds.any { id ->
            id !in trackIndex && (id.startsWith("audius_") || id.startsWith("itunes_"))
        }

        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .background(VybeVoidBlack),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 124.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { activePlaylistId = null },
                        modifier = Modifier.testTag("playlist_detail_back")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to playlists", tint = VybeTextPrimary)
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            activePlaylist.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = VybeTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${activePlaylist.trackIds.size} song(s)" +
                                if (activePlaylist.mood.isNotBlank()) " · ${activePlaylist.mood}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = VybeTextSecondary
                        )
                    }
                    IconButton(
                        onClick = {
                            onDeletePlaylist(activePlaylist.id)
                            activePlaylistId = null
                        }
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, "Delete playlist", tint = VybeErrorRose)
                    }
                }
            }

            if (activePlaylist.description.isNotBlank()) {
                item {
                    Text(
                        activePlaylist.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = VybeTextSecondary
                    )
                }
            }

            if (resolvedSongs.isNotEmpty()) {
                item {
                    Button(
                        onClick = { onPlayTrack(resolvedSongs.first(), resolvedSongs) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VybeNeonViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("playlist_play_all_button")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play All (${resolvedSongs.size})", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            if (stillResolving) {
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
                            Text("Loading playlist songs…", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                        }
                    }
                }
            }

            if (resolvedSongs.isEmpty() && !stillResolving) {
                item {
                    VybeEmptyCard(
                        icon = Icons.Rounded.QueueMusic,
                        title = "Playlist is empty",
                        message = "Tap the menu icon (⋮) on any song in Home, Search, or Explore to add songs here."
                    )
                }
            } else {
                items(resolvedSongs, key = { "pl_${it.id}" }) { track ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            VybeTrackRow(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                isLiked = track.id in likedIds,
                                onClick = { onPlayTrack(track, resolvedSongs) },
                                onLikeClick = { onToggleLike(track) }
                            )
                        }
                        IconButton(
                            onClick = { onRemoveTrackFromPlaylist(activePlaylist, track.id) },
                            modifier = Modifier.testTag("remove_from_pl_${track.id}")
                        ) {
                            Icon(Icons.Rounded.RemoveCircleOutline, "Remove from playlist", tint = VybeTextSecondary)
                        }
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 124.dp),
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
                    Text("Synced playlists, liked tracks & local files", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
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
                            message = "Create your first cloud-synced playlist or save a Gemini AI mix from Explore.",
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
                                    onResolveTrackIds(pl.trackIds)
                                    activePlaylistId = pl.id
                                }
                                .testTag("playlist_item_${pl.id}")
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
                                    onClick = {
                                        val queue = pl.trackIds.mapNotNull { trackIndex[it] }
                                        if (queue.isNotEmpty()) {
                                            onPlayTrack(queue.first(), queue)
                                        } else {
                                            onResolveTrackIds(pl.trackIds)
                                            activePlaylistId = pl.id
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, "Open or play playlist", tint = VybeCyanHighlight)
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
                    val likedResolvedList = likedTracks.map { liked ->
                        trackIndex[liked.trackId] ?: VybeTrack(
                            id = liked.trackId,
                            title = liked.title,
                            artist = liked.artist,
                            album = liked.album,
                            artworkUrl = liked.artworkUrl,
                            durationMs = liked.durationMs
                        )
                    }
                    items(likedResolvedList, key = { it.id }) { resolved ->
                        VybeTrackRow(
                            track = resolved,
                            isCurrent = playbackState.currentTrack?.id == resolved.id,
                            isPlaying = playbackState.isPlaying,
                            isLiked = true,
                            onClick = { onPlayTrack(resolved, likedResolvedList.filter { it.streamUrl.isNotBlank() }.ifEmpty { listOf(resolved) }) },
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
                            message = if (isAdmin) {
                                "Import MP3/FLAC/WAV files to play offline and auto-upload unique tracks to VYBE Cloud (duplicates are skipped automatically)."
                            } else {
                                "Select audio files via Android's zero-permission document picker for offline playback."
                            }
                        )
                    }
                } else {
                    items(localTracks, key = { it.uriString }) { localItem ->
                        val track = localItem.toVybeTrack()
                        val uploadPct = cloudUploadProgress[track.id]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                VybeTrackRow(
                                    track = track,
                                    isCurrent = playbackState.currentTrack?.id == track.id,
                                    isPlaying = playbackState.isPlaying,
                                    isLiked = track.id in likedIds,
                                    onClick = { onPlayTrack(track, localAsTracks) },
                                    onLikeClick = { onToggleLike(track) }
                                )
                            }
                            if (isAdmin) {
                                if (uploadPct != null) {
                                    Box(
                                        modifier = Modifier.size(48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            progress = { uploadPct / 100f },
                                            modifier = Modifier.size(22.dp),
                                            color = VybeCyanHighlight,
                                            strokeWidth = 2.dp
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = { onUploadLocalToCloud(localItem) },
                                        modifier = Modifier.testTag("upload_local_cloud_${track.id}")
                                    ) {
                                        Icon(
                                            Icons.Rounded.CloudUpload,
                                            contentDescription = "Upload to VYBE Cloud",
                                            tint = VybeCyanHighlight
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "Downloads" -> {
                if (downloads.isEmpty()) {
                    item {
                        VybeEmptyCard(
                            icon = Icons.Rounded.DownloadDone,
                            title = "No offline downloads yet",
                            message = "Save owner-authorized VYBE tracks or artist-enabled Audius songs via the menu (⋮) to listen offline with zero data."
                        )
                    }
                } else {
                    items(downloads, key = { it.id }) { dl ->
                        val isCompleted = dl.status == "COMPLETED"
                        val isDownloading = dl.status == "DOWNLOADING"
                        val sizeLabel = if (dl.sizeBytes > 0L) {
                            String.format(java.util.Locale.US, " · %.1f MB", dl.sizeBytes / (1024.0 * 1024.0))
                        } else ""
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VybeObsidian,
                            border = BorderStroke(0.75.dp, VybeGlassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlayDownload(dl, downloads) }
                                .testTag("library_dl_item_${dl.trackId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                when {
                                    isDownloading -> CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = VybeCyanHighlight,
                                        strokeWidth = 2.dp
                                    )
                                    isCompleted -> Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play ${dl.title} offline",
                                        tint = VybeCyanHighlight,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    else -> Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = dl.status,
                                        tint = VybeErrorRose,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        dl.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = VybeTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${dl.artist}$sizeLabel",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = VybeTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        QualityBadge(
                                            label = if (isCompleted) "OFFLINE READY" else dl.status,
                                            highlighted = isCompleted
                                        )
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
