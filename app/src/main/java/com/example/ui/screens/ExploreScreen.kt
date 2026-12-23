package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.UiState
import com.example.core.isAppCheckErrorMessage
import com.example.data.AiMixSuggestion
import com.example.data.ExternalMusicResult
import com.example.data.LikedTrackRecord
import com.example.data.VybeTrack
import com.example.media.PlaybackUiState
import com.example.ui.components.AppCheckDebugHintCard
import com.example.ui.components.QualityBadge
import com.example.ui.components.SectionHeader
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
fun ExploreScreen(
    aiMixesState: UiState<List<AiMixSuggestion>>,
    selectedGenre: String?,
    genreTracksState: UiState<List<VybeTrack>>,
    externalSearchState: UiState<List<ExternalMusicResult>>,
    likedTracks: List<LikedTrackRecord>,
    playbackState: PlaybackUiState,
    isYouTubeConfigured: Boolean,
    onGenerateMixes: (String) -> Unit,
    onSelectGenre: (String) -> Unit,
    onPlayTrack: (VybeTrack, List<VybeTrack>) -> Unit,
    onToggleLike: (VybeTrack) -> Unit,
    onTrackMenu: (VybeTrack) -> Unit,
    onSearchYouTube: (String) -> Unit,
    onSaveMixAsPlaylist: (AiMixSuggestion) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var moodInput by remember { mutableStateOf("") }
    var ytQuery by remember { mutableStateOf("") }
    val likedIds = likedTracks.map { it.trackId }.toSet()
    val moodPresets = listOf("Midnight Synth", "Deep Focus", "Rainy Lo-Fi", "High Energy", "Chill Jazz")
    val genreCards = listOf(
        "Electronic" to listOf(Color(0xFF3B1A78), Color(0xFF140D29)),
        "Ambient" to listOf(Color(0xFF0E3D52), Color(0xFF0A1424)),
        "Hip-Hop" to listOf(Color(0xFF5A1E5B), Color(0xFF170B1E)),
        "Indie" to listOf(Color(0xFF1E3A5F), Color(0xFF0D1426)),
        "Lo-Fi" to listOf(Color(0xFF422C63), Color(0xFF150E26)),
        "Jazz" to listOf(Color(0xFF1B433F), Color(0xFF0B1C1E)),
        "Pop" to listOf(Color(0xFF6B214C), Color(0xFF1B0B1E)),
        "Workout" to listOf(Color(0xFF4A2511), Color(0xFF180D0B))
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Column {
                Text("Explore", style = MaterialTheme.typography.displaySmall, color = VybeTextPrimary)
                Text(
                    "Browse playable genres & AI-curated playlists",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VybeTextSecondary
                )
            }
        }

        // Mood & Genre Grid (loads real playable songs immediately!)
        item {
            SectionHeader(title = "Moods & Genres", subtitle = "Tap any style to stream real tracks right away")
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                genreCards.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (name, colors) ->
                            val isSelected = selectedGenre == name
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Brush.linearGradient(colors))
                                    .clickable { onSelectGenre(name) }
                                    .padding(14.dp)
                                    .testTag("explore_genre_$name"),
                                contentAlignment = Alignment.BottomStart
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (isSelected) VybeCyanHighlight else VybeTextPrimary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play $name",
                                        tint = if (isSelected) VybeCyanHighlight else VybeTextPrimary.copy(alpha = 0.7f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Playable Genre Results
        if (selectedGenre != null) {
            when (genreTracksState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = VybeCyanHighlight)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Text(
                            text = genreTracksState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = VybeErrorRose
                        )
                    }
                }
                is UiState.Success -> {
                    val tracks = genreTracksState.data
                    item {
                        SectionHeader(
                            title = "$selectedGenre Tracks",
                            subtitle = "${tracks.size} playable song(s)",
                            actionLabel = if (tracks.isNotEmpty()) "Play All" else null,
                            onActionClick = {
                                if (tracks.isNotEmpty()) onPlayTrack(tracks.first(), tracks)
                            }
                        )
                    }
                    items(tracks.take(12), key = { "genre_${it.id}" }) { track ->
                        VybeTrackRow(
                            track = track,
                            isCurrent = playbackState.currentTrack?.id == track.id,
                            isPlaying = playbackState.isPlaying,
                            isLiked = track.id in likedIds,
                            onClick = { onPlayTrack(track, tracks) },
                            onLikeClick = { onToggleLike(track) },
                            onMoreClick = { onTrackMenu(track) }
                        )
                    }
                }
                is UiState.Idle -> {}
            }
        }

        // AI Curator Card (Gemini + Real Playable Song Matching)
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = VybeObsidian,
                border = BorderStroke(1.dp, Brush.horizontalGradient(listOf(VybeNeonViolet.copy(0.6f), VybeCyanHighlight.copy(0.5f))))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = VybeCyanHighlight, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("VYBE AI Curator", style = MaterialTheme.typography.titleLarge, color = VybeTextPrimary)
                        Spacer(Modifier.weight(1f))
                        QualityBadge(label = "GEMINI", highlighted = true)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Describe a vibe or activity. Gemini builds 3 mixes matched with real playable songs you can stream right away or save to your playlists.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VybeTextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(moodPresets) { preset ->
                            FilterChip(
                                selected = moodInput == preset,
                                onClick = { moodInput = preset },
                                label = { Text(preset, style = MaterialTheme.typography.bodySmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = VybeNeonViolet.copy(alpha = 0.25f),
                                    selectedLabelColor = VybeCyanHighlight
                                )
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = moodInput,
                        onValueChange = { moodInput = it },
                        placeholder = { Text("e.g., Late-night drive with neon synths") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_mood_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VybeCyanHighlight,
                            unfocusedBorderColor = VybeGlassBorder,
                            focusedTextColor = VybeTextPrimary,
                            unfocusedTextColor = VybeTextPrimary
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { onGenerateMixes(moodInput.ifBlank { "Personalized daily discovery mixes" }) },
                        enabled = aiMixesState !is UiState.Loading,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VybeNeonViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("generate_ai_mixes_button")
                    ) {
                        if (aiMixesState is UiState.Loading) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = VybeTextPrimary, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Finding playable songs…")
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Generate Playable Mixes", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // AI Output States (Real Playable Songs + Save with Track IDs!)
        when (aiMixesState) {
            is UiState.Error -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VybeErrorRose.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, VybeErrorRose.copy(0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = aiMixesState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = VybeErrorRose,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    if (isAppCheckErrorMessage(aiMixesState.message)) {
                        Spacer(Modifier.height(10.dp))
                        AppCheckDebugHintCard()
                    }
                }
            }
            is UiState.Success -> {
                items(aiMixesState.data) { mix ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VybeSurfaceElevated,
                        border = BorderStroke(0.75.dp, VybeGlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    mix.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = VybeTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                QualityBadge(label = mix.mood.uppercase(), highlighted = true)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(mix.rationale, style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                            Spacer(Modifier.height(10.dp))

                            if (mix.resolvedTracks.isNotEmpty()) {
                                mix.resolvedTracks.forEach { track ->
                                    VybeTrackRow(
                                        track = track,
                                        isCurrent = playbackState.currentTrack?.id == track.id,
                                        isPlaying = playbackState.isPlaying,
                                        isLiked = track.id in likedIds,
                                        onClick = { onPlayTrack(track, mix.resolvedTracks) },
                                        onLikeClick = { onToggleLike(track) },
                                        onMoreClick = { onTrackMenu(track) }
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { onPlayTrack(mix.resolvedTracks.first(), mix.resolvedTracks) },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = VybeNeonViolet),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play All", style = MaterialTheme.typography.labelLarge)
                                    }
                                    OutlinedButton(
                                        onClick = { onSaveMixAsPlaylist(mix) },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, VybeCyanHighlight.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .weight(1.2f)
                                            .testTag("save_ai_mix_${mix.title}")
                                    ) {
                                        Icon(Icons.Rounded.PlaylistAdd, null, tint = VybeCyanHighlight, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            "Save (${mix.resolvedTracks.size})",
                                            color = VybeCyanHighlight,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    "Could not resolve playable streams for this mix. Try again.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VybeTextSecondary
                                )
                            }
                        }
                    }
                }
            }
            else -> {}
        }

        // Compliant External YouTube Discovery Section
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = VybeObsidian,
                border = BorderStroke(0.75.dp, VybeGlassBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Public, null, tint = VybeCyanHighlight, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("External Discovery (YouTube)", style = MaterialTheme.typography.titleLarge, color = VybeTextPrimary)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Opens official YouTube playback externally—never scrapes or bypasses provider rules.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VybeTextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = ytQuery,
                            onValueChange = { ytQuery = it },
                            placeholder = { Text("Search YouTube music metadata") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("youtube_search_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VybeCyanHighlight,
                                unfocusedBorderColor = VybeGlassBorder,
                                focusedTextColor = VybeTextPrimary,
                                unfocusedTextColor = VybeTextPrimary
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onSearchYouTube(ytQuery) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VybeNeonViolet),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("youtube_search_button")
                        ) {
                            Icon(Icons.Rounded.Search, "Search YouTube")
                        }
                    }
                    if (!isYouTubeConfigured) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Optional: Add YOUTUBE_API_KEY via Secrets or backend proxy to enable external YouTube search.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VybeCyanHighlight
                        )
                    }
                    when (externalSearchState) {
                        is UiState.Loading -> {
                            Spacer(Modifier.height(12.dp))
                            CircularProgressIndicator(Modifier.size(22.dp), color = VybeCyanHighlight)
                        }
                        is UiState.Error -> {
                            Spacer(Modifier.height(10.dp))
                            Text(externalSearchState.message, style = MaterialTheme.typography.bodySmall, color = VybeErrorRose)
                        }
                        is UiState.Success -> {
                            Spacer(Modifier.height(12.dp))
                            externalSearchState.data.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.officialWatchUrl))
                                            runCatching { context.startActivity(intent) }
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, style = MaterialTheme.typography.titleSmall, color = VybeTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${item.channelTitle} · Official YouTube", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary, maxLines = 1)
                                    }
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open in YouTube", tint = VybeCyanHighlight, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        else -> {}
                    }
                }
            }
        }
    }
}
