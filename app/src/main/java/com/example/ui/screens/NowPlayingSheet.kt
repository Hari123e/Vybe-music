package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.material3.TextButton
import com.example.core.UiState
import com.example.data.RepeatModeOption
import com.example.data.TrackLyricsResult
import com.example.data.VybeTrack
import com.example.data.formatDuration
import com.example.media.PlaybackUiState
import com.example.ui.components.QualityBadge
import com.example.ui.components.VybeArtwork
import com.example.ui.theme.VybeCyanHighlight
import com.example.ui.theme.VybeErrorRose
import com.example.ui.theme.VybeFavoritePink
import com.example.ui.theme.VybeGlassBorder
import com.example.ui.theme.VybeNeonViolet
import com.example.ui.theme.VybeObsidian
import com.example.ui.theme.VybeTextMuted
import com.example.ui.theme.VybeTextPrimary
import com.example.ui.theme.VybeTextSecondary
import com.example.ui.theme.VybeVoidBlack

@Composable
fun NowPlayingScreen(
    playbackState: PlaybackUiState,
    isLiked: Boolean,
    lyricsState: UiState<TrackLyricsResult> = UiState.Idle,
    onLoadLyrics: (VybeTrack, Boolean) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: (VybeTrack) -> Unit,
    onDownload: (VybeTrack) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onSelectQueueTrack: (VybeTrack) -> Unit
) {
    val track = playbackState.currentTrack ?: return
    var activePanel by remember { mutableStateOf("none") } // none, lyrics, queue, sleep, speed
    LaunchedEffect(track.id) {
        onLoadLyrics(track, false)
    }
    val artScale by animateFloatAsState(
        targetValue = if (playbackState.isPlaying) 1.0f else 0.92f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "art_scale"
    )
    val duration = playbackState.durationMs.coerceAtLeast(1L)
    val progress = (playbackState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val remaining = (playbackState.durationMs - playbackState.positionMs).coerceAtLeast(0L)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color(0xFF28124D),
                    0.45f to VybeObsidian,
                    1.0f to VybeVoidBlack
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("now_playing_dismiss")) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Collapse player", tint = VybeTextPrimary, modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall, color = VybeCyanHighlight)
                    Text(
                        track.album.ifBlank { "VYBE Audio" },
                        style = MaterialTheme.typography.labelMedium,
                        color = VybeTextSecondary,
                        maxLines = 1
                    )
                }
                IconButton(onClick = { onDownload(track) }, modifier = Modifier.testTag("now_playing_download")) {
                    Icon(Icons.Rounded.Download, "Save offline", tint = VybeTextPrimary)
                }
            }

            Spacer(Modifier.height(18.dp))

            // Large Cinematic Artwork
            VybeArtwork(
                artworkUrl = track.artworkUrl,
                seedKey = track.id,
                contentDescription = "${track.title} album art",
                size = 310.dp,
                cornerRadius = 26.dp,
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .aspectRatio(1f)
                    .scale(artScale)
            )

            Spacer(Modifier.height(22.dp))

            // Technical Source Telemetry Strip
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = VybeObsidian.copy(alpha = 0.72f),
                border = BorderStroke(0.75.dp, VybeGlassBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QualityBadge(label = track.qualityBadge(), highlighted = true)
                    Text(
                        text = buildString {
                            if (track.sampleRateHz > 0) append("${track.sampleRateHz / 1000.0} kHz")
                            if (track.bitDepth > 0) append(" · ${track.bitDepth}-bit")
                            if (playbackState.lastStartupLatencyMs > 0) append(" · ${playbackState.lastStartupLatencyMs}ms")
                        }.trim(' ', '·').ifBlank { playbackState.networkStatus.label },
                        style = MaterialTheme.typography.labelSmall,
                        color = VybeTextSecondary
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Title + Like Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = VybeTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} · ${track.genre}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = VybeTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { onToggleLike(track) }, modifier = Modifier.testTag("now_playing_like")) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Toggle favourite",
                        tint = if (isLiked) VybeFavoritePink else VybeTextPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Progress Slider
            Slider(
                value = progress,
                onValueChange = { fraction -> onSeek((fraction * duration).toLong()) },
                colors = SliderDefaults.colors(
                    thumbColor = VybeCyanHighlight,
                    activeTrackColor = VybeCyanHighlight,
                    inactiveTrackColor = Color.White.copy(alpha = 0.14f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("now_playing_slider")
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDuration(playbackState.positionMs), style = MaterialTheme.typography.labelSmall, color = VybeTextSecondary)
                Text("-${formatDuration(remaining)}", style = MaterialTheme.typography.labelSmall, color = VybeTextSecondary)
            }

            Spacer(Modifier.height(14.dp))

            // Playback Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle, modifier = Modifier.testTag("now_playing_shuffle")) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        "Shuffle",
                        tint = if (playbackState.shuffleEnabled) VybeCyanHighlight else VybeTextMuted
                    )
                }
                IconButton(onClick = onPrevious, modifier = Modifier.testTag("now_playing_prev")) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = VybeTextPrimary, modifier = Modifier.size(36.dp))
                }
                Surface(
                    shape = CircleShape,
                    color = VybeNeonViolet,
                    onClick = onPlayPause,
                    modifier = Modifier
                        .size(68.dp)
                        .testTag("now_playing_play_pause")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(Modifier.size(26.dp), color = VybeTextPrimary, strokeWidth = 2.5.dp)
                        } else {
                            Icon(
                                if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (playbackState.isPlaying) "Pause" else "Play",
                                tint = VybeTextPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.testTag("now_playing_next")) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = VybeTextPrimary, modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = onCycleRepeat, modifier = Modifier.testTag("now_playing_repeat")) {
                    Icon(
                        imageVector = if (playbackState.repeatMode == RepeatModeOption.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat mode",
                        tint = if (playbackState.repeatMode != RepeatModeOption.OFF) VybeCyanHighlight else VybeTextMuted
                    )
                }
            }

            if (playbackState.errorMessage != null) {
                Spacer(Modifier.height(10.dp))
                Text(playbackState.errorMessage, style = MaterialTheme.typography.bodySmall, color = VybeErrorRose)
            }

            Spacer(Modifier.height(16.dp))

            // Utility action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(onClick = { activePanel = if (activePanel == "lyrics") "none" else "lyrics" }) {
                    Icon(Icons.Rounded.Lyrics, "Lyrics", tint = if (activePanel == "lyrics") VybeCyanHighlight else VybeTextSecondary)
                }
                IconButton(onClick = { activePanel = if (activePanel == "queue") "none" else "queue" }) {
                    Icon(Icons.Rounded.QueueMusic, "Queue", tint = if (activePanel == "queue") VybeCyanHighlight else VybeTextSecondary)
                }
                IconButton(onClick = { activePanel = if (activePanel == "sleep") "none" else "sleep" }) {
                    Icon(Icons.Rounded.Bedtime, "Sleep timer", tint = if (playbackState.sleepTimerRemainingSec > 0 || activePanel == "sleep") VybeCyanHighlight else VybeTextSecondary)
                }
                IconButton(onClick = { activePanel = if (activePanel == "speed") "none" else "speed" }) {
                    Icon(Icons.Rounded.Speed, "Playback speed", tint = if (playbackState.playbackSpeed != 1.0f || activePanel == "speed") VybeCyanHighlight else VybeTextSecondary)
                }
            }

            // Expandable panels
            if (activePanel != "none") {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VybeObsidian.copy(alpha = 0.85f),
                    border = BorderStroke(0.75.dp, VybeGlassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        when (activePanel) {
                            "lyrics" -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Lyrics & Info", style = MaterialTheme.typography.titleMedium, color = VybeCyanHighlight)
                                    TextButton(
                                        onClick = { onLoadLyrics(track, true) },
                                        modifier = Modifier.testTag("lyrics_ai_detect_button")
                                    ) {
                                        Icon(
                                            Icons.Rounded.AutoAwesome,
                                            contentDescription = "AI detect lyrics",
                                            tint = VybeCyanHighlight,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("AI Detect", color = VybeCyanHighlight)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                when (lyricsState) {
                                    is UiState.Loading -> {
                                        Row(
                                            modifier = Modifier.padding(vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CircularProgressIndicator(Modifier.size(18.dp), color = VybeCyanHighlight, strokeWidth = 2.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Text("Auto-detecting lyrics & track info…", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                                        }
                                    }
                                    is UiState.Error -> {
                                        Text(lyricsState.message, style = MaterialTheme.typography.bodySmall, color = VybeErrorRose)
                                        Spacer(Modifier.height(6.dp))
                                        TextButton(onClick = { onLoadLyrics(track, true) }) {
                                            Text("Retry", color = VybeCyanHighlight)
                                        }
                                    }
                                    is UiState.Success -> {
                                        val res = lyricsState.data
                                        if (res.sourceLabel.isNotBlank()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                QualityBadge(label = res.sourceLabel, highlighted = res.syncedLines.isNotEmpty())
                                                if (res.detectedTitle.isNotBlank() && !res.detectedTitle.equals(track.title, true)) {
                                                    Text(
                                                        "Matched: ${res.detectedTitle}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = VybeTextSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(10.dp))
                                        }
                                        if (res.syncedLines.isNotEmpty()) {
                                            val activeIndex = res.syncedLines.indexOfLast { it.timestampMs <= playbackState.positionMs }
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                res.syncedLines.forEachIndexed { idx, line ->
                                                    val isActive = idx == activeIndex
                                                    Text(
                                                        text = line.text,
                                                        style = if (isActive) {
                                                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                                        } else {
                                                            MaterialTheme.typography.bodyMedium
                                                        },
                                                        color = if (isActive) VybeCyanHighlight else VybeTextSecondary.copy(alpha = 0.72f),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { onSeek(line.timestampMs) }
                                                            .padding(vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        } else if (res.plainLyrics.isNotBlank()) {
                                            Text(
                                                res.plainLyrics,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = VybeTextPrimary
                                            )
                                        } else if (res.isInstrumental) {
                                            Text(
                                                "This track is marked as instrumental.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = VybeTextSecondary
                                            )
                                        } else {
                                            Text(
                                                track.lyrics.ifBlank { "No published lyrics found for this recording. Tap AI Detect to refine title matching." },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = VybeTextSecondary
                                            )
                                        }

                                        if (res.aiInsight.isNotBlank()) {
                                            Spacer(Modifier.height(12.dp))
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = VybeNeonViolet.copy(alpha = 0.14f),
                                                border = BorderStroke(0.75.dp, VybeNeonViolet.copy(alpha = 0.35f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp)) {
                                                    Text("AI Track Insight", style = MaterialTheme.typography.labelSmall, color = VybeCyanHighlight)
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(res.aiInsight, style = MaterialTheme.typography.bodySmall, color = VybeTextPrimary)
                                                }
                                            }
                                        }
                                    }
                                    is UiState.Idle -> {
                                        Text(
                                            track.lyrics.ifBlank { "Tap AI Detect to auto-match lyrics & cover art." },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = VybeTextSecondary
                                        )
                                    }
                                }
                            }
                            "queue" -> {
                                Text("Up Next (${playbackState.queue.size})", style = MaterialTheme.typography.titleMedium, color = VybeCyanHighlight)
                                Spacer(Modifier.height(8.dp))
                                playbackState.queue.forEach { qTrack ->
                                    Surface(
                                        onClick = { onSelectQueueTrack(qTrack) },
                                        color = if (qTrack.id == track.id) VybeNeonViolet.copy(0.2f) else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(qTrack.title, color = VybeTextPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                                            Text(qTrack.artist, color = VybeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                            "sleep" -> {
                                Text(
                                    if (playbackState.sleepTimerRemainingSec > 0)
                                        "Sleep Timer: ${playbackState.sleepTimerRemainingSec / 60}m ${playbackState.sleepTimerRemainingSec % 60}s left"
                                    else "Sleep Timer",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VybeCyanHighlight
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (mins, label) ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { onSetSleepTimer(mins) },
                                            label = { Text(label) },
                                            colors = FilterChipDefaults.filterChipColors()
                                        )
                                    }
                                }
                            }
                            "speed" -> {
                                Text("Playback Speed (${playbackState.playbackSpeed}x)", style = MaterialTheme.typography.titleMedium, color = VybeCyanHighlight)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0.75f, 1.0f, 1.25f, 1.5f).forEach { speed ->
                                        FilterChip(
                                            selected = playbackState.playbackSpeed == speed,
                                            onClick = { onSetSpeed(speed) },
                                            label = { Text("${speed}x") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
