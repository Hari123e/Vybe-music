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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.data.LikedTrackRecord
import com.example.data.ListeningHistoryEntry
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
import com.example.ui.theme.VybeErrorRose
import com.example.ui.theme.VybeGlassBorder
import com.example.ui.theme.VybeNeonViolet
import com.example.ui.theme.VybeObsidian
import com.example.ui.theme.VybeSuccessEmerald
import com.example.ui.theme.VybeSurfaceElevated
import com.example.ui.theme.VybeTextPrimary
import com.example.ui.theme.VybeTextSecondary
import com.example.ui.theme.VybeVoidBlack
import java.util.Calendar

@Composable
fun HomeScreen(
    displayName: String,
    isAdmin: Boolean,
    catalogueState: UiState<List<VybeTrack>>,
    albumsState: UiState<List<VybeAlbum>>,
    likedTracks: List<LikedTrackRecord>,
    history: List<ListeningHistoryEntry>,
    localTracks: List<LocalAudioItem>,
    playbackState: PlaybackUiState,
    onPlayTrack: (VybeTrack, List<VybeTrack>) -> Unit,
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
    val likedIds = likedTracks.map { it.trackId }.toSet()
    val publishedTracks = (catalogueState as? UiState.Success)?.data.orEmpty()
    val trendingTracks = publishedTracks.filter { it.trending }.ifEmpty { publishedTracks.sortedByDescending { it.playCount }.take(8) }
    val featuredAlbums = (albumsState as? UiState.Success)?.data.orEmpty()
    val localAsTracks = localTracks.map { it.toVybeTrack() }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Header Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$greeting,",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VybeTextSecondary
                    )
                    Text(
                        text = displayName.substringBefore(" ").ifBlank { "Listener" },
                        style = MaterialTheme.typography.displaySmall,
                        color = VybeTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = VybeSuccessEmerald.copy(alpha = 0.14f),
                    border = BorderStroke(0.75.dp, VybeSuccessEmerald.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = VybeSuccessEmerald,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "AD-FREE",
                            style = MaterialTheme.typography.labelSmall,
                            color = VybeSuccessEmerald
                        )
                    }
                }
            }
        }

        // Cinematic Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable {
                        if (publishedTracks.isNotEmpty()) {
                            onPlayTrack(publishedTracks.first(), publishedTracks)
                        } else if (localAsTracks.isNotEmpty()) {
                            onPlayTrack(localAsTracks.first(), localAsTracks)
                        } else {
                            onImportLocalAudio()
                        }
                    }
                    .testTag("home_hero_banner")
            ) {
                Image(
                    painter = painterResource(R.drawable.img_vybe_hero_1798007880257),
                    contentDescription = "VYBE Sonic Horizon",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to VybeVoidBlack.copy(alpha = 0.88f),
                                0.65f to VybeVoidBlack.copy(alpha = 0.4f),
                                1.0f to Color.Transparent
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        QualityBadge(
                            label = playbackState.networkStatus.label.uppercase(),
                            highlighted = true
                        )
                    }
                    Column {
                        Text(
                            text = "VYBE Soundstage",
                            style = MaterialTheme.typography.headlineLarge,
                            color = VybeTextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (publishedTracks.isNotEmpty()) {
                                "${publishedTracks.size} authorized track(s) ready for zero-ad streaming."
                            } else {
                                "Import local FLAC/MP3 files or publish tracks via Admin Studio."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = VybeTextSecondary,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = VybeNeonViolet
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = VybeTextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (publishedTracks.isNotEmpty() || localAsTracks.isNotEmpty()) "Listen Now" else "Import Audio",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = VybeTextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Action Tiles
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    icon = Icons.Rounded.AutoAwesome,
                    label = "AI Mixes",
                    subtitle = "Gemini curator",
                    accent = VybeCyanHighlight,
                    onClick = onNavigateToExplore,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_ai_mix_tile")
                )
                QuickActionTile(
                    icon = Icons.Rounded.FolderOpen,
                    label = "Local Audio",
                    subtitle = "FLAC · MP3 · WAV",
                    accent = VybeNeonViolet,
                    onClick = onImportLocalAudio,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_import_local_tile")
                )
                if (isAdmin) {
                    QuickActionTile(
                        icon = Icons.Rounded.AdminPanelSettings,
                        label = "Admin Studio",
                        subtitle = "Manage catalogue",
                        accent = VybeSuccessEmerald,
                        onClick = onNavigateToAdmin,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_admin_tile")
                    )
                }
            }
        }

        // Catalogue States
        when (catalogueState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = VybeCyanHighlight)
                    }
                }
            }
            is UiState.Error -> {
                item {
                    VybeEmptyCard(
                        icon = Icons.Rounded.GraphicEq,
                        title = "Catalogue unavailable",
                        message = catalogueState.message,
                        actionLabel = "Import Local Audio",
                        onActionClick = onImportLocalAudio
                    )
                }
            }
            is UiState.Success -> {
                if (publishedTracks.isEmpty()) {
                    item {
                        VybeEmptyCard(
                            icon = Icons.Rounded.MusicNote,
                            title = "Your VYBE catalogue is ready",
                            message = if (isAdmin) {
                                "No tracks are published yet. Open Admin Studio to inspect, configure licensing, and publish authorized music."
                            } else {
                                "No cloud tracks have been published by the owner yet. Import local MP3, FLAC, or WAV files to enjoy Media3 hi-res playback immediately."
                            },
                            actionLabel = if (isAdmin) "Open Admin Studio" else "Import Local Music",
                            onActionClick = if (isAdmin) onNavigateToAdmin else onImportLocalAudio
                        )
                    }
                } else {
                    if (trendingTracks.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "Trending & Featured",
                                subtitle = "Owner-authorized ad-free releases"
                            )
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(trendingTracks, key = { it.id }) { track ->
                                    FeaturedTrackCard(
                                        track = track,
                                        onClick = { onPlayTrack(track, trendingTracks) }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SectionHeader(
                            title = "New Releases",
                            subtitle = "${publishedTracks.size} published track(s)"
                        )
                    }
                    items(publishedTracks.take(15), key = { it.id }) { track ->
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
            }
            is UiState.Idle -> {}
        }

        // Featured Albums if present
        if (featuredAlbums.isNotEmpty()) {
            item {
                SectionHeader(title = "Featured Albums", subtitle = "Curated studio collections")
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
                                Text(
                                    text = album.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VybeTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = album.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VybeTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Local Device Tracks section
        if (localAsTracks.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Imported on Device",
                    subtitle = "${localAsTracks.size} ready for offline Media3 playback",
                    actionLabel = "Add More",
                    onActionClick = onImportLocalAudio
                )
            }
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

        // Recent Listening History snapshot
        if (history.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recently Played",
                    subtitle = "Synced across your devices"
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(history.take(8), key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VybeSurfaceElevated,
                            border = BorderStroke(0.5.dp, VybeGlassBorder),
                            modifier = Modifier.width(168.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VybeTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VybeTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(92.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = VybeObsidian,
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = VybeTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = VybeTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
            VybeArtwork(
                artworkUrl = track.artworkUrl,
                seedKey = track.id,
                contentDescription = track.title,
                size = 136.dp,
                cornerRadius = 12.dp
            )
            Spacer(Modifier.height(8.dp))
            QualityBadge(
                label = track.qualityBadge(),
                highlighted = track.sourceFormat.uppercase() in listOf("FLAC", "WAV")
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
