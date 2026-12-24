package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class CloudUploadOutcome(
    val canonicalId: String,
    val audioDownloadUrl: String,
    val artworkDownloadUrl: String,
    val sizeBytes: Long
)

/**
 * Uploads imported local audio files and cover artwork thumbnails to Cloudinary's free tier
 * using an unsigned upload preset so every signed-in VYBE account can stream them via HTTPS.
 *
 * Configure CLOUDINARY_CLOUD_NAME and CLOUDINARY_UPLOAD_PRESET in AI Studio Secrets
 * (or GitHub Actions Secrets for GitHub-built APKs). No API secret is stored in the app.
 */
class VybeCloudUploadManager(
    private val appContext: Context,
    private val cloudName: String = BuildConfig.CLOUDINARY_CLOUD_NAME,
    private val uploadPreset: String = BuildConfig.CLOUDINARY_UPLOAD_PRESET
) {

    companion object {
        private const val TAG = "VybeCloudUpload"
        private const val MAX_UPLOAD_BYTES = 100L * 1024L * 1024L // Cloudinary free tier audio cap (100 MB)
        private const val MAX_ARTWORK_BYTES = 10L * 1024L * 1024L
        private const val CHUNK_BYTES = 8192L
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.MINUTES)
        .readTimeout(2, TimeUnit.MINUTES)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val isConfigured: Boolean
        get() = cloudName.isNotBlank() && uploadPreset.isNotBlank()

    private fun stageLocalFile(audioUri: Uri, canonicalId: String, ext: String): Result<File> {
        return try {
            val cacheDir = File(appContext.cacheDir, "vybe_upload_staging").apply { mkdirs() }
            val tempFile = File(cacheDir, "${canonicalId}_${System.currentTimeMillis()}.$ext")
            val input = appContext.contentResolver.openInputStream(audioUri)
                ?: return Result.failure(
                    IllegalStateException("Could not read the selected audio file on this device. Please re-pick the file and try again.")
                )
            input.use { src ->
                tempFile.outputStream().use { dst ->
                    var total = 0L
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = src.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_UPLOAD_BYTES) {
                            tempFile.delete()
                            return Result.failure(IllegalArgumentException("File exceeds Cloudinary's 100 MB free-tier upload limit."))
                        }
                        dst.write(buf, 0, read)
                    }
                }
            }
            if (!tempFile.isFile || tempFile.length() <= 0L) {
                tempFile.delete()
                return Result.failure(IllegalStateException("Selected audio file appears empty (0 bytes)."))
            }
            Result.success(tempFile)
        } catch (e: SecurityException) {
            Result.failure(
                IllegalStateException("Permission to read the selected file expired. Please re-select the file using the picker.", e)
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private class ProgressFileRequestBody(
        private val file: File,
        private val contentType: MediaType?,
        private val onProgress: (Int) -> Unit
    ) : RequestBody() {
        override fun contentType(): MediaType? = contentType
        override fun contentLength(): Long = file.length()
        override fun writeTo(sink: BufferedSink) {
            val total = file.length().coerceAtLeast(1L)
            var uploaded = 0L
            var lastReported = -1
            file.source().use { source ->
                var read: Long
                while (source.read(sink.buffer, CHUNK_BYTES).also { read = it } != -1L) {
                    uploaded += read
                    sink.flush()
                    val pct = ((95L * uploaded) / total).toInt().coerceIn(1, 95)
                    if (pct != lastReported) {
                        lastReported = pct
                        onProgress(pct)
                    }
                }
            }
        }
    }

    private fun executeCloudinaryUpload(
        file: File,
        mimeType: String,
        resourceType: String,
        folder: String,
        publicId: String?,
        onProgress: (Int) -> Unit
    ): Result<JSONObject> {
        val cleanCloud = cloudName.trim()
        val cleanPreset = uploadPreset.trim()
        val endpoint = "https://api.cloudinary.com/v1_1/$cleanCloud/$resourceType/upload"

        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("upload_preset", cleanPreset)
            .addFormDataPart("folder", folder)
            .addFormDataPart(
                "file",
                file.name,
                ProgressFileRequestBody(file, mimeType.toMediaTypeOrNull(), onProgress)
            )

        if (!publicId.isNullOrBlank()) {
            bodyBuilder.addFormDataPart("public_id", publicId)
        }

        val request = Request.Builder()
            .url(endpoint)
            .post(bodyBuilder.build())
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorMsg = runCatching {
                        JSONObject(rawBody).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { "HTTP ${response.code}" }
                    Log.e(TAG, "Cloudinary $resourceType upload failed (${response.code}): $errorMsg")
                    Result.failure(CloudinaryHttpException(response.code, errorMsg))
                } else {
                    Result.success(JSONObject(rawBody))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloudinary network upload error", e)
            Result.failure(e)
        }
    }

    private class CloudinaryHttpException(
        val code: Int,
        val serverMessage: String
    ) : Exception(serverMessage)

    suspend fun uploadLocalAudio(
        item: LocalAudioItem,
        canonicalId: String,
        onProgress: (Int) -> Unit = {}
    ): Result<CloudUploadOutcome> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Cloudinary is not configured yet. Add CLOUDINARY_CLOUD_NAME and CLOUDINARY_UPLOAD_PRESET in AI Studio Secrets (or GitHub Secrets) and rebuild."
                )
            )
        }
        if (item.sizeBytes > MAX_UPLOAD_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException("File exceeds Cloudinary's 100 MB free-tier upload limit.")
            )
        }
        val audioUri = runCatching { Uri.parse(item.uriString) }.getOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid local audio URI."))

        val ext = item.codec.lowercase().ifBlank { "mp3" }.replace(Regex("[^a-z0-9]"), "").ifBlank { "mp3" }
        val stagedFile = if (audioUri.scheme == "content") {
            stageLocalFile(audioUri, canonicalId, ext).getOrElse { return@withContext Result.failure(it) }
        } else {
            val f = audioUri.path?.let { File(it) }
            if (f != null && f.isFile && f.length() > 0L) f
            else return@withContext Result.failure(IllegalStateException("Local audio file could not be found on this device."))
        }
        val shouldDeleteStaged = audioUri.scheme == "content"

        try {
            // Cloudinary serves audio files under resource_type = "video"
            val audioMime = item.mimeType.ifBlank { "audio/mpeg" }
            var uploadResult = executeCloudinaryUpload(
                file = stagedFile,
                mimeType = audioMime,
                resourceType = "video",
                folder = "vybe_tracks",
                publicId = canonicalId,
                onProgress = onProgress
            )

            // Retry once without custom public_id if the unsigned preset disallows naming overrides
            val firstErr = uploadResult.exceptionOrNull()
            if (firstErr is CloudinaryHttpException &&
                firstErr.serverMessage.contains("public_id", ignoreCase = true)
            ) {
                Log.w(TAG, "Unsigned preset rejected public_id; retrying with auto-generated ID")
                uploadResult = executeCloudinaryUpload(
                    file = stagedFile,
                    mimeType = audioMime,
                    resourceType = "video",
                    folder = "vybe_tracks",
                    publicId = null,
                    onProgress = onProgress
                )
            }

            val json = uploadResult.getOrElse { err ->
                val friendly = when (err) {
                    is CloudinaryHttpException -> when {
                        err.serverMessage.contains("upload preset", ignoreCase = true) ->
                            "Cloudinary upload preset \"$uploadPreset\" was not found or is not set to Unsigned. Check Settings → Upload → Upload presets."
                        err.serverMessage.contains("cloud_name", ignoreCase = true) || err.code == 404 ->
                            "Cloudinary cloud name \"$cloudName\" was not found. Check CLOUDINARY_CLOUD_NAME in Secrets."
                        err.code == 401 || err.code == 403 ->
                            "Cloudinary rejected the upload (${err.serverMessage}). Make sure the Upload Preset is set to Unsigned."
                        else -> "Cloudinary upload failed: ${err.serverMessage}"
                    }
                    else -> err.localizedMessage ?: "Cloudinary upload failed."
                }
                return@withContext Result.failure(Exception(friendly, err))
            }

            val audioDownloadUrl = json.optString("secure_url")
                .ifBlank { json.optString("url").replaceFirst("http://", "https://") }
            if (audioDownloadUrl.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("Cloudinary upload completed without returning a playable HTTPS URL.")
                )
            }
            val uploadedBytes = json.optLong("bytes", stagedFile.length()).takeIf { it > 0L } ?: stagedFile.length()

            // Upload cover artwork thumbnail if local; never fail the track upload if artwork fails
            var artworkUrl = item.artworkUri
            if (item.artworkUri.startsWith("file://")) {
                val localArt = File(item.artworkUri.removePrefix("file://"))
                if (localArt.isFile && localArt.length() in 1L..MAX_ARTWORK_BYTES) {
                    val artRes = executeCloudinaryUpload(
                        file = localArt,
                        mimeType = "image/jpeg",
                        resourceType = "image",
                        folder = "vybe_artwork",
                        publicId = null,
                        onProgress = {}
                    )
                    artRes.getOrNull()?.let { artJson ->
                        val secureArt = artJson.optString("secure_url")
                        if (secureArt.isNotBlank()) artworkUrl = secureArt
                    }
                }
            } else if (!artworkUrl.startsWith("http")) {
                artworkUrl = ""
            }

            onProgress(100)
            Result.success(
                CloudUploadOutcome(
                    canonicalId = canonicalId,
                    audioDownloadUrl = audioDownloadUrl,
                    artworkDownloadUrl = artworkUrl,
                    sizeBytes = uploadedBytes
                )
            )
        } finally {
            if (shouldDeleteStaged) {
                runCatching { stagedFile.delete() }
            }
        }
    }

    fun isCloudStorageUrl(url: String): Boolean {
        val clean = url.trim().lowercase()
        return clean.startsWith("https://res.cloudinary.com/") ||
            clean.startsWith("https://firebasestorage.googleapis.com/") ||
            clean.startsWith("https://storage.googleapis.com/")
    }

    /**
     * Checks whether a cloud audio URL still exists via a lightweight HTTP HEAD request.
     * Returns false only on confirmed 404/410 or legacy local URIs so offline glitches never
     * falsely mark healthy tracks as deleted.
     */
    suspend fun checkCloudAudioExists(streamUrl: String): Boolean = withContext(Dispatchers.IO) {
        if (streamUrl.isBlank()) return@withContext false
        if (streamUrl.startsWith("content://") || streamUrl.startsWith("file://")) return@withContext false
        if (!isCloudStorageUrl(streamUrl)) return@withContext true

        val request = Request.Builder()
            .url(streamUrl)
            .head()
            .build()
        return@withContext try {
            httpClient.newCall(request).execute().use { resp ->
                resp.code != 404 && resp.code != 410
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            true
        }
    }
}
