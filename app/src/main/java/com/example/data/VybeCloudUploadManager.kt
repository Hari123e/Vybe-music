package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.storage
import com.google.firebase.storage.storageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.File

data class CloudUploadOutcome(
    val canonicalId: String,
    val audioDownloadUrl: String,
    val artworkDownloadUrl: String,
    val sizeBytes: Long
)

/**
 * Uploads imported local audio files and extracted cover artwork to Firebase Storage
 * so other signed-in devices can stream them from VYBE Cloud.
 *
 * Requires Firebase Storage to be enabled in the Firebase Console for this project.
 */
class VybeCloudUploadManager(private val appContext: Context) {

    companion object {
        private const val TAG = "VybeCloudUpload"
        private const val MAX_UPLOAD_BYTES = 100L * 1024L * 1024L // 100 MB safety cap
    }

    suspend fun uploadLocalAudio(
        item: LocalAudioItem,
        canonicalId: String,
        onProgress: (Int) -> Unit = {}
    ): Result<CloudUploadOutcome> {
        if (item.sizeBytes > MAX_UPLOAD_BYTES) {
            return Result.failure(IllegalArgumentException("File exceeds 100 MB cloud upload limit."))
        }
        val audioUri = runCatching { Uri.parse(item.uriString) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid local audio URI."))

        return try {
            val storage = Firebase.storage
            val ext = item.codec.lowercase().ifBlank { "mp3" }.replace(Regex("[^a-z0-9]"), "")
            val audioRef = storage.reference.child("vybe_tracks/$canonicalId.$ext")

            val metadata = storageMetadata {
                contentType = item.mimeType.ifBlank { "audio/mpeg" }
                setCustomMetadata("title", item.title.take(120))
                setCustomMetadata("artist", item.artist.take(120))
            }

            val uploadTask = audioRef.putFile(audioUri, metadata)
            uploadTask.addOnProgressListener { snapshot ->
                val total = snapshot.totalByteCount
                if (total > 0L) {
                    val pct = ((100L * snapshot.bytesTransferred) / total).toInt().coerceIn(0, 99)
                    onProgress(pct)
                }
            }
            val snap = uploadTask.await()
            val audioDownloadUrl = audioRef.downloadUrl.await().toString()

            // Upload cover artwork thumbnail if local or keep existing HTTPS URL
            var artworkUrl = item.artworkUri
            if (item.artworkUri.startsWith("file://")) {
                val localArt = File(item.artworkUri.removePrefix("file://"))
                if (localArt.isFile && localArt.length() in 1L..(10L * 1024L * 1024L)) {
                    runCatching {
                        val artRef = storage.reference.child("vybe_artwork/$canonicalId.jpg")
                        artRef.putFile(
                            Uri.fromFile(localArt),
                            storageMetadata { contentType = "image/jpeg" }
                        ).await()
                        artworkUrl = artRef.downloadUrl.await().toString()
                    }.onFailure { artErr ->
                        Log.w(TAG, "Artwork upload skipped for $canonicalId", artErr)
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
                    sizeBytes = snap.totalByteCount.takeIf { it > 0L } ?: item.sizeBytes
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: StorageException) {
            Log.e(TAG, "Firebase Storage upload failed for ${item.title}", e)
            val msg = when (e.errorCode) {
                StorageException.ERROR_BUCKET_NOT_FOUND,
                StorageException.ERROR_PROJECT_NOT_FOUND ->
                    "Firebase Storage is not enabled yet. Open Firebase Console → Build → Storage → Get started, then retry."
                StorageException.ERROR_NOT_AUTHORIZED ->
                    "Upload blocked by Firebase Storage rules. Allow authenticated/admin writes to vybe_tracks/ in Firebase Console → Storage → Rules."
                else -> e.localizedMessage ?: "Cloud storage upload failed."
            }
            Result.failure(Exception(msg, e))
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected upload failure for ${item.title}", e)
            Result.failure(e)
        }
    }

    fun isFirebaseStorageUrl(url: String): Boolean {
        val clean = url.trim().lowercase()
        return clean.startsWith("https://firebasestorage.googleapis.com/") ||
            clean.startsWith("https://storage.googleapis.com/") ||
            clean.startsWith("gs://")
    }

    /**
     * Checks whether a Firebase Storage audio object still exists.
     * Returns false only when Storage confirms the object is missing (404 / not found),
     * and true otherwise so transient offline errors do not falsely flag healthy tracks.
     */
    suspend fun checkCloudAudioExists(streamUrl: String): Boolean {
        if (streamUrl.isBlank()) return false
        if (streamUrl.startsWith("content://") || streamUrl.startsWith("file://")) return false
        if (!isFirebaseStorageUrl(streamUrl)) return true
        return try {
            Firebase.storage.getReferenceFromUrl(streamUrl).metadata.await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: StorageException) {
            when (e.errorCode) {
                StorageException.ERROR_OBJECT_NOT_FOUND,
                StorageException.ERROR_BUCKET_NOT_FOUND,
                StorageException.ERROR_PROJECT_NOT_FOUND -> false
                else -> true
            }
        } catch (_: Exception) {
            true
        }
    }

    suspend fun refreshDownloadUrl(streamUrl: String): String? {
        if (!isFirebaseStorageUrl(streamUrl)) return null
        return try {
            Firebase.storage.getReferenceFromUrl(streamUrl).downloadUrl.await().toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not refresh download URL", e)
            null
        }
    }

    suspend fun deleteCloudFilesForTrack(streamUrl: String, artworkUrl: String) {
        val storage = runCatching { Firebase.storage }.getOrNull() ?: return
        listOf(streamUrl, artworkUrl)
            .filter { isFirebaseStorageUrl(it) }
            .distinct()
            .forEach { url ->
                try {
                    storage.getReferenceFromUrl(url).delete().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: StorageException) {
                    if (e.errorCode != StorageException.ERROR_OBJECT_NOT_FOUND) {
                        Log.w(TAG, "Could not delete Storage file for $url", e)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Unexpected error deleting Storage file for $url", e)
                }
            }
    }
}
