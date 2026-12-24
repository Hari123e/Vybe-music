package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class VybeFirestoreRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    companion object {
        const val BOOTSTRAPPED_ADMIN_EMAIL = "h4hareesh123@gmail.com"
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing VYBE cloud data.")

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
        return cleaned.ifBlank { "id_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
            .also { require(SAFE_ID_REGEX.matches(it)) }
    }

    private fun <T> Flow<T>.guardFirestoreErrors(
        operationType: OperationType,
        path: String,
        expectedUid: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    suspend fun checkIsAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        if (user.isEmailVerified && user.email.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)) {
            return true
        }
        return try {
            val snap = db.collection("admins").document(user.uid).get().await()
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun ensureUserProfile(): Result<UserProfile> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val user = auth.currentUser!!
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "VYBE Listener").take(100),
                    "email" to user.email?.take(256),
                    "photoUrl" to user.photoUrl?.toString()?.take(1000),
                    "preferredQuality" to AudioQualityTier.HIGH.name,
                    "streamingNetworkMode" to StreamingNetworkMode.AUTO.name,
                    "downloadQuality" to AudioQualityTier.HIGH.name,
                    "wifiOnlyHiRes" to true,
                    "cacheLimitMb" to 1024L,
                    "crossfadeSeconds" to 3L,
                    "volumeNormalization" to true,
                    "totalListeningSeconds" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            val updated = docRef.get().await()
            val profile = updated.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfile(userId = uid, displayName = user.displayName ?: "VYBE Listener")
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").document(uid).snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.GET, "users/$uid", uid)
        )
    }

    suspend fun syncAudioSettingsToProfile(settings: AudioSettingsState): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "preferredQuality" to settings.audioQuality.name,
                    "streamingNetworkMode" to settings.networkMode.name,
                    "downloadQuality" to settings.downloadQuality.name,
                    "wifiOnlyHiRes" to settings.wifiOnlyHiRes,
                    "cacheLimitMb" to settings.cacheLimitMb.toLong(),
                    "crossfadeSeconds" to settings.crossfadeSeconds.toLong(),
                    "volumeNormalization" to settings.volumeNormalization,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Catalogue Observations (Aligned with firestore.rules) ---

    fun observePublishedTracks(): Flow<List<VybeTrack>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("tracks")
                .whereEqualTo("published", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybeTrack::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, "tracks", uid)
        )
    }

    fun observeAllTracksAdmin(): Flow<List<VybeTrack>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("tracks")
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybeTrack::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, "tracks", uid)
        )
    }

    fun observePublishedAlbums(): Flow<List<VybeAlbum>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("albums")
                .whereEqualTo("published", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybeAlbum::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, "albums", uid)
        )
    }

    // --- User Library ---

    fun observeLikedTracks(): Flow<List<LikedTrackRecord>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").document(uid).collection("likedTracks")
                .snapshots()
                .map { snap ->
                    snap.toObjects(LikedTrackRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, "users/$uid/likedTracks", uid)
        )
    }

    suspend fun toggleLike(track: VybeTrack, currentlyLiked: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeTrackId = sanitizeDocId(track.id)
        val path = "users/$uid/likedTracks/$safeTrackId"
        return try {
            val docRef = db.collection("users").document(uid).collection("likedTracks").document(safeTrackId)
            if (currentlyLiked) {
                docRef.delete().await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "trackId" to safeTrackId,
                    "title" to track.title.take(200),
                    "artist" to track.artist.take(200),
                    "album" to track.album.take(200),
                    "artworkUrl" to track.artworkUrl.take(2000),
                    "durationMs" to track.durationMs.coerceIn(0L, 86400000L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeHistory(): Flow<List<ListeningHistoryEntry>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").document(uid).collection("listeningHistory")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ListeningHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .guardFirestoreErrors(OperationType.LIST, "users/$uid/listeningHistory", uid)
        )
    }

    suspend fun recordPlayback(
        track: VybeTrack,
        source: PlaybackSource,
        playedDurationMs: Long = 0L
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val entryId = "h_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val path = "users/$uid/listeningHistory/$entryId"
        return try {
            val safeTrackId = sanitizeDocId(track.id)
            val payload = mapOf(
                "userId" to uid,
                "trackId" to safeTrackId,
                "title" to track.title.take(200).ifBlank { "Untitled" },
                "artist" to track.artist.take(200).ifBlank { "Unknown" },
                "genre" to track.genre.take(80),
                "sourceType" to source.name,
                "playedDurationMs" to playedDurationMs.coerceIn(0L, 86400000L),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("listeningHistory").document(entryId).set(payload).await()

            if (source == PlaybackSource.VYBE_CLOUD && track.published) {
                runCatching {
                    db.collection("tracks").document(safeTrackId).update(
                        mapOf(
                            "playCount" to FieldValue.increment(1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observePlaylists(): Flow<List<UserPlaylist>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").document(uid).collection("playlists")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserPlaylist::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, "users/$uid/playlists", uid)
        )
    }

    suspend fun createPlaylist(
        title: String,
        description: String = "",
        mood: String = "",
        trackIds: List<String> = emptyList()
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(120)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Playlist title is required"))
        val docRef = db.collection("users").document(uid).collection("playlists").document()
        return try {
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "description" to description.trim().take(600),
                "mood" to mood.trim().take(60),
                "trackIds" to trackIds.take(100),
                "sharedPublicly" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updatePlaylistTracks(playlistId: String, trackIds: List<String>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = sanitizeDocId(playlistId)
        val docRef = db.collection("users").document(uid).collection("playlists").document(safeId)
        return try {
            docRef.update(
                mapOf(
                    "trackIds" to trackIds.distinct().take(100),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = sanitizeDocId(playlistId)
        val docRef = db.collection("users").document(uid).collection("playlists").document(safeId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeDownloads(): Flow<List<DownloadRecord>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").document(uid).collection("downloads")
                .snapshots()
                .map { snap ->
                    snap.toObjects(DownloadRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .guardFirestoreErrors(OperationType.LIST, "users/$uid/downloads", uid)
        )
    }

    suspend fun saveDownloadRecord(track: VybeTrack, quality: AudioQualityTier, localPath: String, sizeBytes: Long, status: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = sanitizeDocId(track.id)
        val docRef = db.collection("users").document(uid).collection("downloads").document(safeId)
        return try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "qualityTier" to quality.name,
                        "localPath" to localPath.take(1000),
                        "sizeBytes" to sizeBytes.coerceIn(0L, 2147483648L),
                        "status" to status,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "trackId" to safeId,
                        "title" to track.title.take(200),
                        "artist" to track.artist.take(200),
                        "qualityTier" to quality.name,
                        "localPath" to localPath.take(1000),
                        "sizeBytes" to sizeBytes.coerceIn(0L, 2147483648L),
                        "status" to status,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteDownloadRecord(trackId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = sanitizeDocId(trackId)
        val docRef = db.collection("users").document(uid).collection("downloads").document(safeId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    // --- Copyright Claims ---

    suspend fun submitCopyrightClaim(trackId: String, trackTitle: String, reason: String, contactEmail: String): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanReason = reason.trim()
        if (cleanReason.length < 5) return Result.failure(IllegalArgumentException("Please provide at least 5 characters explaining the claim."))
        val docRef = db.collection("copyrightClaims").document()
        return try {
            docRef.set(
                mapOf(
                    "reporterUid" to uid,
                    "trackId" to trackId.take(128),
                    "trackTitle" to trackTitle.trim().take(200).ifBlank { "Untitled Track" },
                    "reason" to cleanReason.take(2000),
                    "contactEmail" to contactEmail.trim().take(256),
                    "status" to "OPEN",
                    "resolutionNote" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeAllClaimsAdmin(): Flow<List<CopyrightClaimRecord>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("copyrightClaims")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CopyrightClaimRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, "copyrightClaims", uid)
        )
    }

    suspend fun updateClaimStatus(claimId: String, status: String, note: String): Result<Unit> {
        val safeId = sanitizeDocId(claimId)
        val docRef = db.collection("copyrightClaims").document(safeId)
        return try {
            requireUserId()
            docRef.update(
                mapOf(
                    "status" to status,
                    "resolutionNote" to note.trim().take(1000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAudit("UPDATE_CLAIM_$status", "COPYRIGHT_CLAIM", safeId, note.take(500))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    // --- Admin Owner Catalogue & Pipeline ---

    suspend fun fetchExistingCloudTracksForDedup(isAdmin: Boolean): List<VybeTrack> {
        return try {
            val snap = if (isAdmin) {
                db.collection("tracks").get().await()
            } else {
                db.collection("tracks").whereEqualTo("published", true).get().await()
            }
            snap.toObjects(VybeTrack::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun publishTrackFromAdmin(
        track: VybeTrack,
        existingTrackId: String? = null,
        canonicalId: String? = null
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (track.title.isBlank() || track.artist.isBlank() || track.streamUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("Title, artist, and stream URL/URI are required."))
        }
        val cleanUrl = track.streamUrl.trim()
        if (cleanUrl.startsWith("content://") || cleanUrl.startsWith("file://")) {
            return Result.failure(
                IllegalArgumentException(
                    "Device-local URIs cannot be published to VYBE Cloud because other accounts cannot play them. Upload the file to Firebase Storage first."
                )
            )
        }
        val resolvedDocId = when {
            !existingTrackId.isNullOrBlank() -> sanitizeDocId(existingTrackId)
            !canonicalId.isNullOrBlank() -> sanitizeDocId(canonicalId)
            else -> SongDuplicateDetector.canonicalTrackId(track.title, track.artist)
        }
        val docRef = db.collection("tracks").document(resolvedDocId)
        return try {
            if (existingTrackId.isNullOrBlank()) {
                val existingCloud = fetchExistingCloudTracksForDedup(isAdmin = true)
                val duplicate = SongDuplicateDetector.findSimilarTrack(
                    title = track.title,
                    artist = track.artist,
                    durationMs = track.durationMs,
                    existingTracks = existingCloud
                )
                if (duplicate != null) {
                    return Result.failure(
                        IllegalStateException(
                            "Skipped duplicate: \"${duplicate.title}\" by ${duplicate.artist} is already in VYBE Cloud."
                        )
                    )
                }
            }
            val baseMap = mutableMapOf<String, Any>(
                "title" to track.title.trim().take(200),
                "artist" to track.artist.trim().take(200),
                "album" to track.album.trim().take(200),
                "releaseDate" to track.releaseDate.trim().take(40),
                "genre" to track.genre.trim().take(80).ifBlank { "Electronic" },
                "language" to track.language.trim().take(60).ifBlank { "Instrumental" },
                "description" to track.description.trim().take(2000),
                "durationMs" to track.durationMs.coerceIn(0L, 86400000L),
                "codec" to track.codec.trim().take(40),
                "bitrateKbps" to track.bitrateKbps.coerceIn(0L, 20000L),
                "sampleRateHz" to track.sampleRateHz.coerceIn(0L, 384000L),
                "bitDepth" to track.bitDepth.coerceIn(0L, 64L),
                "sourceFormat" to track.sourceFormat.trim().take(40),
                "qualityTier" to track.qualityTier.trim().take(40).ifBlank { AudioQualityTier.HIGH.name },
                "streamUrl" to track.streamUrl.trim().take(2000),
                "artworkUrl" to track.artworkUrl.trim().take(2000),
                "lyrics" to track.lyrics.take(20000),
                "licenseType" to track.licenseType.trim().take(120),
                "rightsHolder" to track.rightsHolder.trim().take(200),
                "licenseStatus" to track.licenseStatus.trim().take(40).ifBlank { "VERIFIED" },
                "published" to track.published,
                "featured" to track.featured,
                "trending" to track.trending,
                "downloadable" to track.downloadable,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (existingTrackId.isNullOrBlank()) {
                baseMap["playCount"] = 0L
                baseMap["uploadedByUid"] = uid
                baseMap["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(baseMap).await()
                logAudit(if (track.published) "CREATE_PUBLISHED_TRACK" else "CREATE_DRAFT_TRACK", "TRACK", docRef.id, track.title)
            } else {
                docRef.update(baseMap).await()
                logAudit("UPDATE_TRACK", "TRACK", docRef.id, track.title)
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateTrackStreamUrl(trackId: String, streamUrl: String): Result<Unit> {
        val safeId = sanitizeDocId(trackId)
        val docRef = db.collection("tracks").document(safeId)
        return try {
            requireUserId()
            docRef.update(
                mapOf(
                    "streamUrl" to streamUrl.trim().take(2000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleTrackFlag(trackId: String, field: String, value: Boolean): Result<Unit> {
        require(field in setOf("published", "featured", "trending", "downloadable"))
        val safeId = sanitizeDocId(trackId)
        val docRef = db.collection("tracks").document(safeId)
        return try {
            requireUserId()
            docRef.update(mapOf(field to value, "updatedAt" to FieldValue.serverTimestamp())).await()
            logAudit("SET_${field.uppercase()}_${value}", "TRACK", safeId, "$field=$value")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteTrack(trackId: String, title: String): Result<Unit> {
        val safeId = sanitizeDocId(trackId)
        val docRef = db.collection("tracks").document(safeId)
        return try {
            requireUserId()
            docRef.delete().await()
            logAudit("DELETE_TRACK", "TRACK", safeId, "Deleted $title")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun createUploadJob(
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        codec: String,
        bitrateKbps: Long,
        durationMs: Long,
        status: UploadJobStatus,
        progress: Long,
        trackId: String = "",
        errorMessage: String = ""
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("uploadJobs").document()
        return try {
            docRef.set(
                mapOf(
                    "fileName" to fileName.take(300),
                    "mimeType" to mimeType.take(120),
                    "sizeBytes" to sizeBytes.coerceIn(0L, 2147483648L),
                    "extractedCodec" to codec.take(40),
                    "extractedBitrateKbps" to bitrateKbps.coerceIn(0L, 20000L),
                    "extractedDurationMs" to durationMs.coerceIn(0L, 86400000L),
                    "status" to status.name,
                    "progressPercent" to progress.coerceIn(0L, 100L),
                    "errorMessage" to errorMessage.take(1000),
                    "trackId" to trackId.take(128),
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeUploadJobsAdmin(): Flow<List<UploadJobRecord>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("uploadJobs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UploadJobRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, "uploadJobs", uid)
        )
    }

    fun observeAuditLogsAdmin(): Flow<List<AuditLogRecord>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("auditLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(40)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AuditLogRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .guardFirestoreErrors(OperationType.LIST, "auditLogs", uid)
        )
    }

    suspend fun logAudit(action: String, targetType: String, targetId: String, details: String) {
        val user = auth.currentUser ?: return
        runCatching {
            db.collection("auditLogs").document().set(
                mapOf(
                    "actorUid" to user.uid,
                    "actorEmail" to (user.email ?: "").take(256),
                    "action" to action.take(120),
                    "targetType" to targetType.take(60),
                    "targetId" to targetId.take(128),
                    "details" to details.take(2000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }
}
