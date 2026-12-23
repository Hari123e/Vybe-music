package com.example.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AudioMetadataInspector {

    private val SUPPORTED_EXTENSIONS = setOf("mp3", "flac", "wav", "aac", "m4a", "ogg", "opus", "webm")

    fun isSupportedAudio(fileName: String, mimeType: String?): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_EXTENSIONS || (mimeType?.startsWith("audio/") == true)
    }

    suspend fun inspectUri(context: Context, uri: Uri): Result<LocalAudioItem> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            val contentResolver = context.contentResolver
            var displayName = "Imported Track"
            var sizeBytes = 0L
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) displayName = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }

            val mimeType = contentResolver.getType(uri) ?: "audio/*"
            if (!isSupportedAudio(displayName, mimeType)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported audio format: $displayName ($mimeType)")
                )
            }

            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }
                ?: displayName.substringBeforeLast('.')
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }
                ?: "Unknown Artist"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }
                ?: "Local Import"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull() ?: 0L
            val sampleRateHz = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                ?.toLongOrNull() ?: 44100L
            val embeddedArt = retriever.embeddedPicture

            val ext = displayName.substringAfterLast('.', "").uppercase()
            val codec = when {
                ext.isNotBlank() && ext.length <= 5 -> ext
                mimeType.contains("flac", true) -> "FLAC"
                mimeType.contains("wav", true) -> "WAV"
                mimeType.contains("ogg", true) -> "OGG"
                mimeType.contains("opus", true) -> "OPUS"
                mimeType.contains("mp4", true) || mimeType.contains("m4a", true) -> "AAC"
                else -> "MP3"
            }

            Result.success(
                LocalAudioItem(
                    uriString = uri.toString(),
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    codec = codec,
                    bitrateKbps = if (bitrateBps > 0) bitrateBps / 1000L else 0L,
                    sampleRateHz = sampleRateHz,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes,
                    embeddedArtworkBytes = embeddedArt
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}
