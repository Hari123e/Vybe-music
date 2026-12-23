package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Full-length, legal, zero-key public music streaming provider powered by Audius Public API v1.
 *
 * - Always prioritizes FULL-LENGTH streamable MP3 tracks (filters out short clips & unstreamable tracks).
 * - Does NOT mix in 30-second iTunes previews so listeners get complete songs.
 * - Retains read-only iTunes lookup strictly so previously saved playlist entries still resolve.
 */
class OnlineMusicCatalogProvider {

    companion object {
        private const val TAG = "OnlineMusicProvider"
        private const val AUDIUS_BASE = "https://api.audius.co/v1"
        private const val AUDIUS_APP_NAME = "VYBE"
        private const val USER_AGENT = "VYBE-Android/1.0"
        private const val MIN_FULL_TRACK_SECONDS = 45L
        const val AUDIUS_PREFIX = "audius_"
        const val ITUNES_PREFIX = "itunes_"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun getTrending(genre: String? = null, limit: Int = 25): Result<List<VybeTrack>> =
        withContext(Dispatchers.IO) {
            val clean = genre?.trim().orEmpty()
            if (clean.isEmpty() || clean.equals("All", true)) {
                val week = fetchAudiusTrending(genre = null, time = "week", limit = limit)
                if (week.isSuccess && !week.getOrNull().isNullOrEmpty()) return@withContext week
                return@withContext fetchAudiusTrending(genre = null, time = "month", limit = limit)
            }

            // 1. Try official Audius genre filter for exact supported genres
            val officialGenre = mapToAudiusGenre(clean)
            if (officialGenre != null) {
                val byGenre = fetchAudiusTrending(genre = officialGenre, time = "month", limit = limit)
                if (byGenre.isSuccess && !byGenre.getOrNull().isNullOrEmpty()) return@withContext byGenre
            }

            // 2. Fallback to Audius full-text search for mood chips like Lo-Fi, Focus, Relax, Workout
            val moodQuery = mapMoodToSearchQuery(clean)
            val bySearch = fetchAudiusSearch(moodQuery, limit)
            if (bySearch.isSuccess && !bySearch.getOrNull().isNullOrEmpty()) return@withContext bySearch

            // 3. Final fallback: unfiltered Audius monthly trending (still FULL-LENGTH songs, never 30s previews!)
            fetchAudiusTrending(genre = null, time = "month", limit = limit)
        }

    suspend fun search(query: String, limit: Int = 25): Result<List<VybeTrack>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext getTrending(limit = limit)

            val audiusResult = fetchAudiusSearch(clean, limit)
            val tracks = audiusResult.getOrDefault(emptyList())
            if (tracks.isNotEmpty()) {
                Result.success(tracks)
            } else {
                audiusResult.takeIf { it.isFailure }
                    ?: Result.failure(Exception("No full-length streams found for \"$clean\" on Audius. Try the YouTube tab to play it directly in VYBE."))
            }
        }

    suspend fun searchBestMatch(query: String): VybeTrack? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext null
        fetchAudiusSearch(clean, limit = 5).getOrNull()?.firstOrNull()
    }

    suspend fun resolveTrackById(trackId: String): VybeTrack? = withContext(Dispatchers.IO) {
        when {
            trackId.startsWith(AUDIUS_PREFIX) -> {
                fetchAudiusTrackById(trackId.removePrefix(AUDIUS_PREFIX))
            }
            trackId.startsWith(ITUNES_PREFIX) -> {
                // Legacy compatibility only for already-saved playlist items
                fetchLegacyItunesTrackById(trackId.removePrefix(ITUNES_PREFIX))
            }
            else -> null
        }
    }

    private fun mapToAudiusGenre(genre: String): String? = when (genre.lowercase()) {
        "electronic", "edm", "synth", "house", "techno" -> "Electronic"
        "hip-hop", "hip hop", "rap" -> "Hip-Hop/Rap"
        "ambient" -> "Ambient"
        "pop" -> "Pop"
        "indie", "alternative" -> "Alternative"
        "rock" -> "Rock"
        "jazz" -> "Jazz"
        "classical" -> "Classical"
        "r&b", "soul" -> "R&B/Soul"
        "latin" -> "Latin"
        else -> null
    }

    private fun mapMoodToSearchQuery(mood: String): String = when (mood.lowercase()) {
        "lo-fi", "lofi" -> "lofi chill beat"
        "relax" -> "chill relax acoustic"
        "energize" -> "energetic dance electronic"
        "focus" -> "focus study instrumental"
        "workout" -> "workout gym electronic hip hop"
        "ambient" -> "ambient atmospheric synth"
        "indie" -> "indie alternative"
        else -> mood
    }

    private fun fetchAudiusTrending(genre: String?, time: String, limit: Int): Result<List<VybeTrack>> {
        val encodedGenre = genre?.let { "&genre=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
        val url = "$AUDIUS_BASE/tracks/trending?app_name=$AUDIUS_APP_NAME&time=$time&limit=$limit$encodedGenre"
        return executeAudiusList(url)
    }

    private fun fetchAudiusSearch(query: String, limit: Int): Result<List<VybeTrack>> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$AUDIUS_BASE/tracks/search?query=$encoded&app_name=$AUDIUS_APP_NAME&limit=$limit"
        return executeAudiusList(url)
    }

    private fun fetchAudiusTrackById(rawId: String): VybeTrack? {
        return try {
            val url = "$AUDIUS_BASE/tracks/$rawId?app_name=$AUDIUS_APP_NAME"
            val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val data = JSONObject(res.body?.string().orEmpty()).optJSONObject("data") ?: return null
                parseAudiusTrack(data, requireMinDuration = false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audius lookup failed for $rawId", e)
            null
        }
    }

    private fun executeAudiusList(url: String): Result<List<VybeTrack>> {
        return try {
            val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).get().build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return Result.failure(Exception("Audius API returned HTTP ${res.code}"))
                }
                val arr = JSONObject(body).optJSONArray("data") ?: return Result.success(emptyList())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        parseAudiusTrack(obj, requireMinDuration = true)?.let { add(it) }
                    }
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audius request failed: $url", e)
            Result.failure(e)
        }
    }

    private fun parseAudiusTrack(obj: JSONObject, requireMinDuration: Boolean): VybeTrack? {
        val rawId = obj.optString("id").trim()
        if (rawId.isEmpty()) return null
        if (obj.has("is_streamable") && !obj.optBoolean("is_streamable", true)) return null
        if (obj.optBoolean("is_unlisted", false)) return null

        val durationSec = obj.optLong("duration", 0L)
        if (requireMinDuration && durationSec in 1 until MIN_FULL_TRACK_SECONDS) return null

        val title = obj.optString("title").trim().ifBlank { return null }
        val user = obj.optJSONObject("user")
        val artist = user?.optString("name")?.trim().orEmpty().ifBlank { "Independent Artist" }
        val artworkObj = obj.optJSONObject("artwork")
        val artworkUrl = artworkObj?.optString("480x480")?.takeIf { it.startsWith("http") }
            ?: artworkObj?.optString("1000x1000")?.takeIf { it.startsWith("http") }
            ?: artworkObj?.optString("150x150")?.takeIf { it.startsWith("http") }
            .orEmpty()
        val genre = obj.optString("genre").trim().ifBlank { "Electronic" }
        val mood = obj.optString("mood").trim()
        val playCount = obj.optLong("play_count", 0L)
        val streamUrl = "$AUDIUS_BASE/tracks/$rawId/stream?app_name=$AUDIUS_APP_NAME"

        return VybeTrack(
            id = "$AUDIUS_PREFIX$rawId",
            title = title,
            artist = artist,
            album = mood.ifBlank { "Full Track" },
            releaseDate = obj.optString("release_date").take(10),
            genre = genre,
            language = "Full Stream",
            description = obj.optString("description").take(400),
            durationMs = durationSec * 1000L,
            codec = "MP3",
            bitrateKbps = 320L,
            sampleRateHz = 44100L,
            bitDepth = 16L,
            sourceFormat = "FULL",
            qualityTier = AudioQualityTier.HIGH.name,
            streamUrl = streamUrl,
            artworkUrl = artworkUrl,
            licenseType = "Audius Full-Length Stream",
            rightsHolder = artist,
            licenseStatus = "AUDIUS",
            published = false,
            trending = playCount > 5000L,
            downloadable = obj.optBoolean("is_downloadable", false),
            playCount = playCount
        )
    }

    private fun fetchLegacyItunesTrackById(rawId: String): VybeTrack? {
        return try {
            val url = "https://itunes.apple.com/lookup?id=$rawId&entity=song"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return null
                val obj = arr.optJSONObject(0) ?: return null
                val previewUrl = obj.optString("previewUrl").trim()
                if (!previewUrl.startsWith("http")) return null
                val title = obj.optString("trackName").trim().ifBlank { return null }
                val artist = obj.optString("artistName").trim().ifBlank { "Artist" }
                val art100 = obj.optString("artworkUrl100").trim()
                VybeTrack(
                    id = "$ITUNES_PREFIX$rawId",
                    title = title,
                    artist = artist,
                    album = obj.optString("collectionName").trim(),
                    genre = obj.optString("primaryGenreName").trim().ifBlank { "Music" },
                    durationMs = 30_000L,
                    codec = "AAC",
                    bitrateKbps = 256L,
                    sourceFormat = "PREVIEW",
                    qualityTier = AudioQualityTier.HIGH.name,
                    streamUrl = previewUrl,
                    artworkUrl = if (art100.isNotBlank()) art100.replace("100x100bb", "600x600bb") else "",
                    licenseType = "iTunes 30s Preview",
                    rightsHolder = artist,
                    licenseStatus = "PREVIEW"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Legacy iTunes lookup failed for $rawId", e)
            null
        }
    }
}
