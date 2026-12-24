package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.UiState
import com.example.data.AudioMetadataInspector
import com.example.data.AuditLogRecord
import com.example.data.CopyrightClaimRecord
import com.example.data.UploadJobRecord
import com.example.data.VybeTrack
import com.example.data.formatDuration
import com.example.ui.components.QualityBadge
import com.example.ui.components.VybeEmptyCard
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
import kotlinx.coroutines.launch

@Composable
fun AdminDashboardScreen(
    adminTracksState: UiState<List<VybeTrack>>,
    uploadJobsState: UiState<List<UploadJobRecord>>,
    claimsState: UiState<List<CopyrightClaimRecord>>,
    auditLogsState: UiState<List<AuditLogRecord>>,
    onPublishTrack: (
        title: String, artist: String, album: String, genre: String, language: String,
        streamUrl: String, artworkUrl: String, codec: String, bitrateKbps: Long,
        sampleRateHz: Long, bitDepth: Long, durationMs: Long, licenseType: String,
        rightsHolder: String, lyrics: String, publishImmediately: Boolean,
        featured: Boolean, trending: Boolean, downloadable: Boolean
    ) -> Unit,
    onToggleTrackFlag: (String, String, Boolean) -> Unit,
    onDeleteTrack: (String, String) -> Unit,
    onUpdateClaimStatus: (String, String, String) -> Unit,
    onBack: () -> Unit,
    brokenCloudTrackIds: Set<String> = emptySet(),
    statusMessage: String? = null,
    onDismissStatus: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tabs = listOf("Overview", "Upload", "Catalogue", "Jobs", "Rights", "Audit")
    var selectedTab by remember { mutableStateOf("Overview") }

    // Upload form state
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("Electronic") }
    var language by remember { mutableStateOf("Instrumental") }
    var streamUrl by remember { mutableStateOf("") }
    var artworkUrl by remember { mutableStateOf("") }
    var codec by remember { mutableStateOf("FLAC") }
    var bitrateKbps by remember { mutableLongStateOf(1411L) }
    var sampleRateHz by remember { mutableLongStateOf(48000L) }
    var bitDepth by remember { mutableLongStateOf(24L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var licenseType by remember { mutableStateOf("Owner Authorized Master") }
    var rightsHolder by remember { mutableStateOf("VYBE Studio") }
    var lyrics by remember { mutableStateOf("") }
    var publishNow by remember { mutableStateOf(true) }
    var featured by remember { mutableStateOf(false) }
    var trending by remember { mutableStateOf(false) }
    var downloadable by remember { mutableStateOf(true) }
    var inspectionStatus by remember { mutableStateOf<String?>(null) }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch {
                inspectionStatus = "Inspecting audio container & metadata…"
                AudioMetadataInspector.inspectUri(context, uri)
                    .onSuccess { info ->
                        title = info.title
                        artist = info.artist
                        album = info.album
                        codec = info.codec
                        bitrateKbps = info.bitrateKbps
                        sampleRateHz = info.sampleRateHz
                        durationMs = info.durationMs
                        bitDepth = if (info.codec.uppercase() in listOf("FLAC", "WAV")) 24L else 0L
                        streamUrl = info.uriString
                        inspectionStatus = "Verified ${info.codec} · ${info.bitrateKbps} kbps · ${formatDuration(info.durationMs)}"
                    }
                    .onFailure { err ->
                        inspectionStatus = "Inspection failed: ${err.message}"
                    }
            }
        }
    }

    val allTracks = (adminTracksState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        if (msg.startsWith("Published ") || msg.startsWith("Repaired ") || msg.startsWith("Saved ")) {
            title = ""
            artist = ""
            album = ""
            streamUrl = ""
            artworkUrl = ""
            lyrics = ""
            inspectionStatus = null
            selectedTab = "Catalogue"
        } else if (
            msg.contains("fail", true) ||
            msg.contains("not found", true) ||
            msg.contains("block", true) ||
            msg.contains("Skipped duplicate", true)
        ) {
            inspectionStatus = msg
        }
    }
    val publishedCount = allTracks.count { it.published }
    val totalPlays = allTracks.sumOf { it.playCount }
    val jobs = (uploadJobsState as? UiState.Success)?.data.orEmpty()
    val claims = (claimsState as? UiState.Success)?.data.orEmpty()
    val logs = (auditLogsState as? UiState.Success)?.data.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VybeVoidBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = VybeTextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("VYBE Admin Studio", style = MaterialTheme.typography.headlineMedium, color = VybeTextPrimary)
                Text("Owner-controlled catalogue & RBAC console", style = MaterialTheme.typography.bodySmall, color = VybeCyanHighlight)
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tabs) { tab ->
                FilterChip(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    label = { Text(tab) },
                    modifier = Modifier.testTag("admin_tab_$tab")
                )
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (
                    statusMessage.contains("fail", true) ||
                    statusMessage.contains("not found", true) ||
                    statusMessage.contains("block", true) ||
                    statusMessage.contains("missing", true) ||
                    statusMessage.contains("error", true) ||
                    statusMessage.contains("cannot", true)
                ) VybeErrorRose.copy(alpha = 0.16f) else VybeObsidian,
                border = BorderStroke(
                    1.dp,
                    if (
                        statusMessage.contains("fail", true) ||
                        statusMessage.contains("not found", true) ||
                        statusMessage.contains("block", true) ||
                        statusMessage.contains("missing", true) ||
                        statusMessage.contains("error", true) ||
                        statusMessage.contains("cannot", true)
                    ) VybeErrorRose.copy(alpha = 0.6f) else VybeCyanHighlight.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = VybeTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismissStatus) {
                        Text("OK", color = VybeCyanHighlight)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                "Overview" -> {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile("Total Tracks", allTracks.size.toString(), Modifier.weight(1f))
                            StatTile("Published", publishedCount.toString(), Modifier.weight(1f))
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile("Total Plays", totalPlays.toString(), Modifier.weight(1f))
                            StatTile("Open Claims", claims.count { it.status == "OPEN" }.toString(), Modifier.weight(1f))
                        }
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = VybeObsidian,
                            border = BorderStroke(0.75.dp, VybeGlassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Backend Pipeline Architecture", style = MaterialTheme.typography.titleMedium, color = VybeCyanHighlight)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "All analytics above are read live from Firestore. For multi-gigabyte S3/CDN audio transcoding (preserving lossless originals), deploy the modular Node.js/TypeScript backend provided in /backend.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VybeTextSecondary
                                )
                            }
                        }
                    }
                }
                "Upload" -> {
                    item {
                        OutlinedButton(
                            onClick = { audioPicker.launch(arrayOf("audio/*")) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VybeCyanHighlight.copy(0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("admin_pick_audio_button")
                        ) {
                            Icon(Icons.Rounded.UploadFile, null, tint = VybeCyanHighlight)
                            Spacer(Modifier.width(8.dp))
                            Text("Inspect Local Audio File (MP3/FLAC/WAV)", color = VybeCyanHighlight)
                        }
                        if (inspectionStatus != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(inspectionStatus!!, style = MaterialTheme.typography.labelSmall, color = VybeSuccessEmerald)
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(title, { title = it }, label = { Text("Track title *") }, modifier = Modifier.fillMaxWidth().testTag("admin_title_input"), singleLine = true)
                            OutlinedTextField(artist, { artist = it }, label = { Text("Artist name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(album, { album = it }, label = { Text("Album name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(genre, { genre = it }, label = { Text("Genre") }, modifier = Modifier.weight(1f), singleLine = true)
                                OutlinedTextField(language, { language = it }, label = { Text("Language") }, modifier = Modifier.weight(1f), singleLine = true)
                            }
                            OutlinedTextField(streamUrl, { streamUrl = it }, label = { Text("HTTPS Stream URL or Local File (auto-uploads) *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            if (streamUrl.startsWith("content://") || streamUrl.startsWith("file://")) {
                                Text(
                                    "Local file will be uploaded to VYBE Cloud (Cloudinary) automatically before publishing so all accounts can play it.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VybeCyanHighlight
                                )
                            }
                            OutlinedTextField(artworkUrl, { artworkUrl = it }, label = { Text("Artwork HTTPS URL (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(codec, { codec = it }, label = { Text("Codec") }, modifier = Modifier.weight(1f), singleLine = true)
                                OutlinedTextField(bitrateKbps.toString(), { bitrateKbps = it.toLongOrNull() ?: 0L }, label = { Text("Bitrate kbps") }, modifier = Modifier.weight(1f), singleLine = true)
                            }
                            OutlinedTextField(licenseType, { licenseType = it }, label = { Text("Distribution license") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(rightsHolder, { rightsHolder = it }, label = { Text("Rights holder") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(lyrics, { lyrics = it }, label = { Text("Lyrics (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                            ToggleRow("Publish immediately", publishNow) { publishNow = it }
                            ToggleRow("Featured", featured) { featured = it }
                            ToggleRow("Trending", trending) { trending = it }
                            ToggleRow("Allow offline download", downloadable) { downloadable = it }
                            Spacer(Modifier.height(6.dp))
                            Button(
                                onClick = {
                                    onPublishTrack(
                                        title, artist, album, genre, language, streamUrl, artworkUrl,
                                        codec, bitrateKbps, sampleRateHz, bitDepth, durationMs,
                                        licenseType, rightsHolder, lyrics, publishNow, featured, trending, downloadable
                                    )
                                    inspectionStatus = if (streamUrl.startsWith("content://") || streamUrl.startsWith("file://")) {
                                        "Uploading to VYBE Cloud storage… check the status banner above."
                                    } else {
                                        "Submitting track to VYBE Cloud catalogue…"
                                    }
                                },
                                enabled = title.isNotBlank() && artist.isNotBlank() && streamUrl.isNotBlank(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = VybeNeonViolet),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("admin_publish_track_button")
                            ) {
                                Icon(Icons.Rounded.Publish, null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (publishNow) "Publish to VYBE Catalogue" else "Save as Draft")
                            }
                        }
                    }
                }
                "Catalogue" -> {
                    if (allTracks.isEmpty()) {
                        item { VybeEmptyCard(Icons.Rounded.AudioFile, "Catalogue empty", "Use the Upload tab to publish your first authorized track.") }
                    } else {
                        items(allTracks, key = { it.id }) { track ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = VybeSurfaceElevated,
                                border = BorderStroke(0.75.dp, VybeGlassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    val isLocalOnly = track.streamUrl.startsWith("content://") || track.streamUrl.startsWith("file://")
                                    val isMissingFile = track.id in brokenCloudTrackIds
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(track.title, style = MaterialTheme.typography.titleMedium, color = VybeTextPrimary)
                                            Text("${track.artist} · ${track.playCount} plays · ${track.qualityBadge()}", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                                            if (isLocalOnly) {
                                                Text(
                                                    "Local device URI — won't play on other accounts. Re-upload or delete.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = VybeErrorRose
                                                )
                                            } else if (isMissingFile) {
                                                Text(
                                                    "Audio file missing in Storage — re-upload or delete.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = VybeErrorRose
                                                )
                                            }
                                        }
                                        QualityBadge(
                                            label = when {
                                                isLocalOnly -> "LOCAL"
                                                isMissingFile -> "MISSING"
                                                track.published -> "LIVE"
                                                else -> "DRAFT"
                                            },
                                            highlighted = track.published && !isLocalOnly && !isMissingFile
                                        )
                                        IconButton(onClick = { onDeleteTrack(track.id, track.title) }) {
                                            Icon(Icons.Rounded.DeleteOutline, "Delete track", tint = VybeErrorRose)
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = track.published,
                                            onClick = { onToggleTrackFlag(track.id, "published", !track.published) },
                                            label = { Text("Published") }
                                        )
                                        FilterChip(
                                            selected = track.featured,
                                            onClick = { onToggleTrackFlag(track.id, "featured", !track.featured) },
                                            label = { Text("Featured") }
                                        )
                                        FilterChip(
                                            selected = track.trending,
                                            onClick = { onToggleTrackFlag(track.id, "trending", !track.trending) },
                                            label = { Text("Trending") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                "Jobs" -> {
                    if (jobs.isEmpty()) {
                        item { VybeEmptyCard(Icons.Rounded.UploadFile, "No upload jobs", "Track submissions record processing progress here.") }
                    } else {
                        items(jobs, key = { it.id }) { job ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VybeObsidian,
                                border = BorderStroke(0.75.dp, VybeGlassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(job.fileName, style = MaterialTheme.typography.titleSmall, color = VybeTextPrimary)
                                        Text("${job.extractedCodec} · ${job.extractedBitrateKbps} kbps · ${job.progressPercent}%", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                                    }
                                    QualityBadge(label = job.status, highlighted = job.status == "PUBLISHED")
                                }
                            }
                        }
                    }
                }
                "Rights" -> {
                    if (claims.isEmpty()) {
                        item { VybeEmptyCard(Icons.Rounded.AudioFile, "No copyright claims", "All content complaints submitted by users appear here for review.") }
                    } else {
                        items(claims, key = { it.id }) { claim ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VybeObsidian,
                                border = BorderStroke(0.75.dp, VybeGlassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(claim.trackTitle, style = MaterialTheme.typography.titleSmall, color = VybeTextPrimary)
                                        QualityBadge(label = claim.status, highlighted = claim.status == "OPEN")
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(claim.reason, style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(selected = claim.status == "UNDER_REVIEW", onClick = { onUpdateClaimStatus(claim.id, "UNDER_REVIEW", "Under review") }, label = { Text("Review") })
                                        FilterChip(selected = claim.status == "REMOVED", onClick = { onUpdateClaimStatus(claim.id, "REMOVED", "Content removed") }, label = { Text("Remove") })
                                        FilterChip(selected = claim.status == "RESOLVED", onClick = { onUpdateClaimStatus(claim.id, "RESOLVED", "Resolved") }, label = { Text("Resolve") })
                                    }
                                }
                            }
                        }
                    }
                }
                "Audit" -> {
                    if (logs.isEmpty()) {
                        item { VybeEmptyCard(Icons.Rounded.AudioFile, "No audit events yet", "Administrative actions are recorded immutably here.") }
                    } else {
                        items(logs, key = { it.id }) { log ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VybeObsidian,
                                border = BorderStroke(0.5.dp, VybeGlassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("${log.action} · ${log.targetType}", style = MaterialTheme.typography.labelMedium, color = VybeCyanHighlight)
                                    Text(log.details, style = MaterialTheme.typography.bodySmall, color = VybeTextPrimary)
                                    Text(log.actorEmail.ifBlank { log.actorUid }, style = MaterialTheme.typography.labelSmall, color = VybeTextSecondary)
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
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = VybeSurfaceElevated,
        border = BorderStroke(0.75.dp, VybeGlassBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.displaySmall, color = VybeCyanHighlight)
            Text(label, style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = VybeTextPrimary)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
