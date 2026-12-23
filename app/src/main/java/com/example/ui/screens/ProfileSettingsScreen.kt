package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.AudioQualityTier
import com.example.data.AudioSettingsState
import com.example.data.StreamingNetworkMode
import com.example.media.PlaybackUiState
import com.example.media.VybeEqualizerPresets
import com.example.ui.components.QualityBadge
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

@Composable
fun ProfileSettingsScreen(
    displayName: String,
    email: String,
    photoUrl: String,
    isAdmin: Boolean,
    settings: AudioSettingsState,
    playbackState: PlaybackUiState,
    onSelectQuality: (AudioQualityTier) -> Unit,
    onSelectNetworkMode: (StreamingNetworkMode) -> Unit,
    onSelectDownloadQuality: (AudioQualityTier) -> Unit,
    onToggleWifiOnlyHiRes: (Boolean) -> Unit,
    onToggleNormalization: (Boolean) -> Unit,
    onCrossfadeChange: (Int) -> Unit,
    onSelectEqPreset: (String) -> Unit,
    onEqBandChange: (Int, Int) -> Unit,
    onBassStrengthChange: (Int) -> Unit,
    onSubmitCopyrightClaim: (String, String, String) -> Unit,
    onOpenAdminStudio: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClaimDialog by remember { mutableStateOf(false) }
    var claimTrackTitle by remember { mutableStateOf("") }
    var claimReason by remember { mutableStateOf("") }
    val bandLabels = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // User Header Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = VybeSurfaceElevated,
                border = BorderStroke(1.dp, VybeGlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = photoUrl.ifBlank { null },
                        contentDescription = "Profile photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(VybeNeonViolet.copy(alpha = 0.25f))
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(displayName.ifBlank { "VYBE Listener" }, style = MaterialTheme.typography.titleLarge, color = VybeTextPrimary)
                        Text(email, style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                        Spacer(Modifier.height(4.dp))
                        QualityBadge(
                            label = if (isAdmin) "OWNER ADMIN" else "AD-FREE MEMBER",
                            highlighted = true
                        )
                    }
                }
            }
        }

        // Admin Studio Entry Point (RBAC gated)
        if (isAdmin) {
            item {
                Button(
                    onClick = onOpenAdminStudio,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VybeSuccessEmerald.copy(alpha = 0.18f)),
                    border = BorderStroke(1.dp, VybeSuccessEmerald.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("open_admin_studio_button")
                ) {
                    Icon(Icons.Rounded.AdminPanelSettings, null, tint = VybeSuccessEmerald)
                    Spacer(Modifier.width(10.dp))
                    Text("Open Owner Admin Studio", color = VybeSuccessEmerald, style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        // Audio Quality Configuration
        item {
            SettingsCard(icon = Icons.Rounded.GraphicEq, title = "Audio Quality & Source Truth") {
                Text(
                    "Lossless & Hi-Res playback are only active when the source file itself supports that resolution. VYBE never falsely upscales lossy files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VybeTextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Text("Streaming Quality", style = MaterialTheme.typography.labelLarge, color = VybeCyanHighlight)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AudioQualityTier.entries) { tier ->
                        FilterChip(
                            selected = settings.audioQuality == tier,
                            onClick = { onSelectQuality(tier) },
                            label = { Text(tier.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VybeNeonViolet.copy(0.28f),
                                selectedLabelColor = VybeCyanHighlight
                            )
                        )
                    }
                }
                Text(settings.audioQuality.description, style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)

                Spacer(Modifier.height(12.dp))
                Text("Download Quality", style = MaterialTheme.typography.labelLarge, color = VybeCyanHighlight)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(AudioQualityTier.LOW, AudioQualityTier.NORMAL, AudioQualityTier.HIGH, AudioQualityTier.LOSSLESS)) { tier ->
                        FilterChip(
                            selected = settings.downloadQuality == tier,
                            onClick = { onSelectDownloadQuality(tier) },
                            label = { Text(tier.label) }
                        )
                    }
                }
            }
        }

        // Intelligent Streaming & Network Management
        item {
            SettingsCard(icon = Icons.Rounded.NetworkCheck, title = "Network & Streaming Engine") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live Connection", style = MaterialTheme.typography.bodyMedium, color = VybeTextPrimary)
                    QualityBadge(label = playbackState.networkStatus.label, highlighted = playbackState.networkStatus.isConnected)
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(StreamingNetworkMode.entries) { mode ->
                        FilterChip(
                            selected = settings.networkMode == mode,
                            onClick = { onSelectNetworkMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wi-Fi only for Hi-Res", style = MaterialTheme.typography.bodyMedium, color = VybeTextPrimary)
                        Text("Prevent high cellular data usage", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                    }
                    Switch(checked = settings.wifiOnlyHiRes, onCheckedChange = onToggleWifiOnlyHiRes)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Volume Normalization", style = MaterialTheme.typography.bodyMedium, color = VybeTextPrimary)
                        Text("Consistent loudness across tracks", style = MaterialTheme.typography.bodySmall, color = VybeTextSecondary)
                    }
                    Switch(checked = settings.volumeNormalization, onCheckedChange = onToggleNormalization)
                }
                Spacer(Modifier.height(8.dp))
                Text("Crossfade: ${settings.crossfadeSeconds}s", style = MaterialTheme.typography.bodyMedium, color = VybeTextPrimary)
                Slider(
                    value = settings.crossfadeSeconds.toFloat(),
                    onValueChange = { onCrossfadeChange(it.toInt()) },
                    valueRange = 0f..12f,
                    steps = 11,
                    colors = SliderDefaults.colors(thumbColor = VybeCyanHighlight, activeTrackColor = VybeCyanHighlight)
                )
            }
        }

        // Audiophile Equalizer
        item {
            SettingsCard(icon = Icons.Rounded.Tune, title = "Audio Equalizer & Bass") {
                Text(
                    if (playbackState.eqHardwareAvailable) "Device DSP effects connected to active Media3 session."
                    else "Effects attach automatically once playback begins on supported hardware.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VybeTextSecondary
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(VybeEqualizerPresets.ALL) { preset ->
                        FilterChip(
                            selected = settings.eqPresetId == preset.id,
                            onClick = { onSelectEqPreset(preset.id) },
                            label = { Text(preset.label) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                settings.customBandLevels.forEachIndexed { idx, levelMb ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            bandLabels.getOrElse(idx) { "B${idx + 1}" },
                            style = MaterialTheme.typography.labelSmall,
                            color = VybeTextSecondary,
                            modifier = Modifier.width(48.dp)
                        )
                        Slider(
                            value = levelMb.toFloat(),
                            onValueChange = { onEqBandChange(idx, it.toInt()) },
                            valueRange = -1000f..1000f,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(thumbColor = VybeNeonViolet, activeTrackColor = VybeNeonViolet)
                        )
                        Text(
                            "${levelMb / 100}dB",
                            style = MaterialTheme.typography.labelSmall,
                            color = VybeCyanHighlight,
                            modifier = Modifier.width(40.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Bass Enhancement: ${settings.bassStrength / 10}%", style = MaterialTheme.typography.labelMedium, color = VybeTextPrimary)
                Slider(
                    value = settings.bassStrength.toFloat(),
                    onValueChange = { onBassStrengthChange(it.toInt()) },
                    valueRange = 0f..1000f,
                    colors = SliderDefaults.colors(thumbColor = VybeCyanHighlight, activeTrackColor = VybeCyanHighlight)
                )
            }
        }

        // Rights & Sign Out
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showClaimDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VybeGlassBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("copyright_claim_button")
                ) {
                    Icon(Icons.Rounded.Report, null, tint = VybeCyanHighlight, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copyright", color = VybeTextPrimary)
                }
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VybeErrorRose.copy(0.5f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, null, tint = VybeErrorRose, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sign Out", color = VybeErrorRose)
                }
            }
        }
    }

    if (showClaimDialog) {
        AlertDialog(
            onDismissRequest = { showClaimDialog = false },
            containerColor = VybeSurfaceElevated,
            title = { Text("Copyright Removal Request", color = VybeTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Report unauthorized content to VYBE rights management for admin review.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VybeTextSecondary
                    )
                    OutlinedTextField(
                        value = claimTrackTitle,
                        onValueChange = { claimTrackTitle = it },
                        label = { Text("Track title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = claimReason,
                        onValueChange = { claimReason = it },
                        label = { Text("Reason / ownership details") },
                        minLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (claimTrackTitle.isNotBlank() && claimReason.length >= 5) {
                            onSubmitCopyrightClaim(claimTrackTitle.trim(), claimReason.trim(), email)
                            claimTrackTitle = ""
                            claimReason = ""
                            showClaimDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VybeNeonViolet)
                ) { Text("Submit") }
            },
            dismissButton = {
                TextButton(onClick = { showClaimDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = VybeObsidian,
        border = BorderStroke(0.75.dp, VybeGlassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = VybeCyanHighlight, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, color = VybeTextPrimary)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
