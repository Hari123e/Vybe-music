package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AudioQualityTier(
    val label: String,
    val description: String,
    val targetBitrateKbps: Int,
    val isLossless: Boolean
) {
    DATA_SAVER("Data Saver", "64 kbps Opus · Ultra-low data", 64, false),
    LOW("Low", "96 kbps AAC · Cellular friendly", 96, false),
    NORMAL("Normal", "160 kbps AAC · Balanced clarity", 160, false),
    HIGH("High", "320 kbps AAC · Studio compressed", 320, false),
    VERY_HIGH("Very High", "320+ kbps · Master tuned", 320, false),
    LOSSLESS("Lossless", "16-bit / 44.1 kHz FLAC · CD quality", 1411, true),
    HI_RES_LOSSLESS("Hi-Res Lossless", "24-bit / 96 kHz FLAC · Source master", 2304, true);

    companion object {
        fun fromRaw(raw: String?): AudioQualityTier =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HIGH
    }
}

enum class StreamingNetworkMode(val label: String, val subtitle: String) {
    AUTO("Automatic", "Adaptive bitrate based on live connection"),
    WIFI_ONLY_HIRES("Wi-Fi Only Hi-Res", "Preserve mobile data, full lossless on Wi-Fi"),
    MANUAL("Manual", "Lock playback to your selected quality tier"),
    DATA_SAVER("Mobile Saver", "Cap cellular streams at 96 kbps")
}

enum class UploadJobStatus(val label: String) {
    VALIDATING("Validating"),
    EXTRACTING_METADATA("Extracting Metadata"),
    PROCESSING("Processing"),
    READY("Ready"),
    PUBLISHED("Published"),
    FAILED("Failed");

    companion object {
        fun fromRaw(raw: String?): UploadJobStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: VALIDATING
    }
}

enum class RepeatModeOption { OFF, ALL, ONE }

enum class PlaybackSource { VYBE_CLOUD, LOCAL_DEVICE, EXTERNAL_YOUTUBE }

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val preferredQuality: String = AudioQualityTier.HIGH.name,
    val streamingNetworkMode: String = StreamingNetworkMode.AUTO.name,
    val downloadQuality: String = AudioQualityTier.HIGH.name,
    val wifiOnlyHiRes: Boolean = true,
    val cacheLimitMb: Long = 1024L,
    val crossfadeSeconds: Long = 3L,
    val volumeNormalization: Boolean = true,
    val totalListeningSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VybeTrack(
    @DocumentId val id: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val releaseDate: String = "",
    val genre: String = "Electronic",
    val language: String = "Instrumental",
    val description: String = "",
    val durationMs: Long = 0L,
    val codec: String = "AAC",
    val bitrateKbps: Long = 0L,
    val sampleRateHz: Long = 44100L,
    val bitDepth: Long = 16L,
    val sourceFormat: String = "MP3",
    val qualityTier: String = AudioQualityTier.HIGH.name,
    val streamUrl: String = "",
    val artworkUrl: String = "",
    val lyrics: String = "",
    val licenseType: String = "Owner Authorized Master",
    val rightsHolder: String = "",
    val licenseStatus: String = "VERIFIED",
    val published: Boolean = false,
    val featured: Boolean = false,
    val trending: Boolean = false,
    val downloadable: Boolean = true,
    val playCount: Long = 0L,
    val uploadedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun qualityBadge(): String {
        val fmt = sourceFormat.ifBlank { codec }.uppercase()
        return when {
            fmt == "FULL" || fmt == "STREAM" -> "FULL"
            fmt == "PREVIEW" -> "30S PREVIEW"
            fmt in listOf("FLAC", "WAV", "ALAC") && bitDepth >= 24L -> "HI-RES $fmt"
            fmt in listOf("FLAC", "WAV", "ALAC") -> "LOSSLESS $fmt"
            bitrateKbps > 0 -> "${bitrateKbps}K $fmt"
            else -> fmt
        }
    }

    fun availableQualityTiers(): List<AudioQualityTier> {
        val fmt = sourceFormat.ifBlank { codec }.uppercase()
        val isSourceHiRes = fmt in listOf("FLAC", "WAV") && (bitDepth >= 24L || sampleRateHz >= 88200L)
        val isSourceLossless = fmt in listOf("FLAC", "WAV", "ALAC")
        return AudioQualityTier.entries.filter { tier ->
            when (tier) {
                AudioQualityTier.HI_RES_LOSSLESS -> isSourceHiRes
                AudioQualityTier.LOSSLESS -> isSourceLossless
                else -> true
            }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class VybeAlbum(
    @DocumentId val id: String = "",
    val title: String = "",
    val artist: String = "",
    val releaseDate: String = "",
    val genre: String = "",
    val artworkUrl: String = "",
    val description: String = "",
    val published: Boolean = false,
    val featured: Boolean = false,
    val trackIds: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LikedTrackRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ListeningHistoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val genre: String = "",
    val sourceType: String = PlaybackSource.VYBE_CLOUD.name,
    val playedDurationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPlaylist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val description: String = "",
    val mood: String = "",
    val trackIds: List<String> = emptyList(),
    val sharedPublicly: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DownloadRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val qualityTier: String = AudioQualityTier.HIGH.name,
    val localPath: String = "",
    val sizeBytes: Long = 0L,
    val status: String = "QUEUED",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UploadJobRecord(
    @DocumentId val id: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val extractedCodec: String = "",
    val extractedBitrateKbps: Long = 0L,
    val extractedDurationMs: Long = 0L,
    val status: String = UploadJobStatus.VALIDATING.name,
    val progressPercent: Long = 0L,
    val errorMessage: String = "",
    val trackId: String = "",
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CopyrightClaimRecord(
    @DocumentId val id: String = "",
    val reporterUid: String = "",
    val trackId: String = "",
    val trackTitle: String = "",
    val reason: String = "",
    val contactEmail: String = "",
    val status: String = "OPEN",
    val resolutionNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogRecord(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorEmail: String = "",
    val action: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class ExternalMusicResult(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val thumbnailUrl: String,
    val providerName: String = "YouTube",
    val officialWatchUrl: String = "https://www.youtube.com/watch?v=$videoId"
)

data class AiMixSuggestion(
    val title: String,
    val mood: String,
    val rationale: String,
    val trackTitles: List<String>,
    val resolvedTracks: List<VybeTrack> = emptyList()
)

data class ListeningRecommendations(
    val reasonLabel: String,
    val topGenres: List<String> = emptyList(),
    val tracks: List<VybeTrack> = emptyList(),
    val youtubeTracks: List<ExternalMusicResult> = emptyList()
)

data class SyncedLyricLine(
    val timestampMs: Long,
    val text: String
)

data class TrackLyricsResult(
    val detectedTitle: String = "",
    val detectedArtist: String = "",
    val detectedArtworkUrl: String = "",
    val syncedLines: List<SyncedLyricLine> = emptyList(),
    val plainLyrics: String = "",
    val aiInsight: String = "",
    val sourceLabel: String = "",
    val isInstrumental: Boolean = false
)

data class TrackIdentification(
    val cleanTitle: String,
    val cleanArtist: String,
    val genre: String = "",
    val vibeSummary: String = "",
    val isLikelyInstrumental: Boolean = false
)

data class LocalAudioItem(
    val uriString: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val codec: String,
    val bitrateKbps: Long,
    val sampleRateHz: Long,
    val mimeType: String,
    val sizeBytes: Long,
    val embeddedArtworkBytes: ByteArray? = null,
    val artworkUri: String = ""
) {
    fun toVybeTrack(idPrefix: String = "local_"): VybeTrack = VybeTrack(
        id = "$idPrefix${uriString.hashCode().toUInt()}",
        title = title,
        artist = artist,
        album = album,
        genre = "Local Import",
        language = "Device",
        durationMs = durationMs,
        codec = codec,
        bitrateKbps = bitrateKbps,
        sampleRateHz = sampleRateHz,
        bitDepth = if (codec.equals("FLAC", true) || codec.equals("WAV", true)) 16L else 0L,
        sourceFormat = codec.uppercase(),
        qualityTier = when {
            codec.equals("FLAC", true) || codec.equals("WAV", true) -> AudioQualityTier.LOSSLESS.name
            bitrateKbps >= 256 -> AudioQualityTier.HIGH.name
            bitrateKbps >= 128 -> AudioQualityTier.NORMAL.name
            else -> AudioQualityTier.LOW.name
        },
        streamUrl = uriString,
        artworkUrl = artworkUri,
        licenseType = "User Imported Local File",
        rightsHolder = "Device Owner",
        licenseStatus = "LOCAL",
        published = false,
        downloadable = false
    )
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
