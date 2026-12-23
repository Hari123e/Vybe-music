package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class OfflineDownloadOutcome(
    val localFilePath: String,
    val sizeBytes: Long
)

/**
 * Real on-device offline audio downloader for authorized downloadable tracks
 * (owner-published VYBE tracks with downloadable=true, and Audius tracks where
 * the artist explicitly enabled downloads).
 *
 * Uses app-private internal storage (filesDir/vybe_offline) requiring zero storage permissions.
 * Does NOT download from YouTube or extract unauthorized streams.
 */
class VybeOfflineDownloadManager(private val appContext: Context) {

    companion object {
        private const val TAG = "VybeOfflineDL"
        private const val DIR_NAME = "vybe_offline"
        private const val MAX_FILE_BYTES = 250L * 1024L * 1024L // 250 MB safety cap
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private fun downloadDir(): File {
        val dir = File(appContext.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun safeFileName(trackId: String): String =
        trackId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)

    private fun extensionForCodec(codec: String): String = when (codec.uppercase()) {
        "FLAC" -> "flac"
        "WAV" -> "wav"
        "AAC", "M4A", "ALAC" -> "m4a"
        "OGG", "OPUS" -> "ogg"
        else -> "mp3"
    }

    fun getExistingFile(trackId: String): File? {
        val base = safeFileName(trackId)
        val dir = downloadDir()
        return dir.listFiles()?.firstOrNull { f ->
            f.isFile && f.length() > 0L && f.nameWithoutExtension == base && !f.name.endsWith(".tmp")
        }
    }

    suspend fun downloadTrack(track: VybeTrack): Result<OfflineDownloadOutcome> = withContext(Dispatchers.IO) {
        if (!track.downloadable) {
            return@withContext Result.failure(
                IllegalStateException("Offline download is not enabled by the rights holder for this track.")
            )
        }
        val url = track.streamUrl.trim()
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            return@withContext Result.failure(
                IllegalArgumentException("Track does not have a valid network stream URL to download.")
            )
        }

        val dir = downloadDir()
        val ext = extensionForCodec(track.codec)
        val finalFile = File(dir, "${safeFileName(track.id)}.$ext")
        val tempFile = File(dir, "${safeFileName(track.id)}.$ext.tmp")

        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "VYBE-Android/1.0")
                .get()
                .build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("Download failed (HTTP ${res.code})"))
                }
                val body = res.body ?: return@withContext Result.failure(Exception("Empty audio response"))
                val contentLength = body.contentLength()
                if (contentLength > MAX_FILE_BYTES) {
                    return@withContext Result.failure(Exception("File exceeds 250 MB offline limit"))
                }

                var totalBytes = 0L
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            totalBytes += read
                            if (totalBytes > MAX_FILE_BYTES) {
                                tempFile.delete()
                                return@withContext Result.failure(Exception("File exceeds 250 MB offline limit"))
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }

                if (totalBytes <= 0L) {
                    tempFile.delete()
                    return@withContext Result.failure(Exception("Downloaded file was empty"))
                }

                if (finalFile.exists()) finalFile.delete()
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }
                Result.success(OfflineDownloadOutcome(finalFile.absolutePath, finalFile.length()))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Offline download failed for ${track.id}", e)
            tempFile.delete()
            Result.failure(e)
        }
    }

    fun deleteDownloadedFile(trackId: String): Boolean {
        val existing = getExistingFile(trackId) ?: return false
        return existing.delete()
    }
}
