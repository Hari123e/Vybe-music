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
 * Legal, zero-key public music discovery and streaming provider.
 *
 * - Primary: Audius Public API v1 (full-length MP3 streams from independent & verified artists).
 * - Fallback: Apple iTunes Search API (30-second AAC previews when Audius has no match or is unreachable).
 *
 * Note: Does NOT scrape YouTube or bypass any platform restrictions.
 */
class OnlineMusicCatalogProvider {

    companion object {
        private const val TAG = "OnlineMusicProvider"
        private const val AUDIUS_BASE = "https://api.audius.co/v1"
        private const val AUDIUS_APP_NAME = "VYBE"
        const val AUDIUS_PREFIX = "audius_"
        const val ITUNES_PREFIX = "itunes_"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun getTrending(genre: String? = null, limit: Int = 25): Result<List<VybeTrack>> =
        withContext(Dispatchers.IO) {
            val audiusGenre = mapToAudiusGenre(genre)
            val audiusResult = fetchAudiusTrending(audiusGenre, limit)
            if (audiusResult.isSuccess && !audiusResult.getOrNull().isNullOrEmpty()) {
                return@withContext audiusResult
            }
            // Fallback to iTunes genre query so Home/Explore always show real playable music
            val fallbackQuery = if (genre.isNullOrBlank() || genre.equals("All", true)) {
                "top hits"
            } else {
                "$genre music"
            }
            val itunesResult = fetchItunesSearch(fallbackQuery, limit.coerceAtMost(20))
            if (itunesResult.isSuccess && !itunesResult.getOrNull().isNullOrEmpty()) {
                itunesResult
            } else {
                audiusResult
            }
        }

    suspend fun search(query: String, limit: Int = 25): Result<List<VybeTrack>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext getTrending(limit = limit)

            val audiusList = fetchAudiusSearch(clean, limit).getOrDefault(emptyList())
            val itunesList = fetchItunesSearch(clean, limit.coerceAtMost(20)).getOrDefault(emptyList())

            // Prefer full-length Audius streams; append iTunes 30s previews for broader mainstream coverage
            val combined = (audiusList + itunesList).distinctBy { "${it.title.lowercase()}|${it.artist.lowercase()}" }
            if (combined.isNotEmpty()) {
                Result.success(combined)
            } else {
                Result.failure(Exception("No playable tracks found for \"$clean\"."))
            }
        }

    suspend fun searchBestMatch(query: String): VybeTrack? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext null
        val audiusMatch = fetchAudiusSearch(clean, limit = 3).getOrNull()?.firstOrNull()
        if (audiusMatch != null) return@withContext audiusMatch
        fetchItunesSearch(clean, limit = 3).getOrNull()?.firstOrNull()
    }

    suspend fun resolveTrackById(trackId: String): VybeTrack? = withContext(Dispatchers.IO) {
        when {
            trackId.startsWith(AUDIUS_PREFIX) -> {
                val rawId = trackId.removePrefix(AUDIUS_PREFIX)
                fetchAudiusTrackById(rawId)
            }
            trackId.startsWith(ITUNES_PREFIX) -> {
                val rawId = trackId.removePrefix(ITUNES_PREFIX)
                fetchItunesTrackById(rawId)
            }
            else -> null
        }
    }

    private fun mapToAudiusGenre(genre: String?): String? {
        if (genre.isNullOrBlank() || genre.equals("All", true)) return null
        return when (genre.trim().lowercase()) {
            "electronic", "edm", "synth", "house", "techno" -> "Electronic"
            "hip-hop", "hip hop", "rap" -> "Hip-Hop/Rap"
            "lo-fi", "lofi", "chill", "relax" -> "Lo-Fi"
            "ambient", "focus", "study" -> "Ambient"
            "pop", "energize" -> "Pop"
            "indie", "alternative" -> "Alternative"
            "rock", "workout" -> "Rock"
            "jazz" -> "Jazz"
            "classical" -> "Classical"
            "r&b", "soul" -> "R&B/Soul"
            "latin" -> "Latin"
            else -> null
        }
    }

    private fun fetchAudiusTrending(genre: String?, limit: Int): Result<List<VybeTrack>> {
        val encodedGenre = genre?.let { "&genre=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
        val url = "$AUDIUS_BASE/tracks/trending?app_name=$AUDIUS_APP_NAME&limit=$limit$encodedGenre"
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
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val data = JSONObject(res.body?.string().orEmpty()).optJSONObject("data") ?: return null
                parseAudiusTrack(data)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audius lookup failed for $rawId", e)
            null
        }
    }

    private fun executeAudiusList(url: String): Result<List<VybeTrack>> {
        return try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return Result.failure(Exception("Audius API returned HTTP ${res.code}"))
                }
                val arr = JSONObject(body).optJSONArray("data") ?: return Result.success(emptyList())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        parseAudiusTrack(obj)?.let { add(it) }
                    }
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audius request failed: $url", e)
            Result.failure(e)
        }
    }

    private fun parseAudiusTrack(obj: JSONObject): VybeTrack? {
        val rawId = obj.optString("id").trim()
        if (rawId.isEmpty()) return null
        if (obj.has("is_streamable") && !obj.optBoolean("is_streamable", true)) return null
        if (obj.optBoolean("is_unlisted", false)) return null

        val title = obj.optString("title").trim().ifBlank { return null }
        val user = obj.optJSONObject("user")
        val artist = user?.optString("name")?.trim().orEmpty().ifBlank { "Independent Artist" }
        val artworkObj = obj.optJSONObject("artwork")
        val artworkUrl = artworkObj?.optString("480x480")?.takeIf { it.startsWith("http") }
            ?: artworkObj?.optString("1000x1000")?.takeIf { it.startsWith("http") }
            ?: artworkObj?.optString("150x150")?.takeIf { it.startsWith("http") }
            .orEmpty()
        val durationSec = obj.optLong("duration", 0L)
        val genre = obj.optString("genre").trim().ifBlank { "Electronic" }
        val mood = obj.optString("mood").trim()
        val playCount = obj.optLong("play_count", 0L)
        val streamUrl = "$AUDIUS_BASE/tracks/$rawId/stream?app_name=$AUDIUS_APP_NAME"

        return VybeTrack(
            id = "$AUDIUS_PREFIX$rawId",
            title = title,
            artist = artist,
            album = mood.ifBlank { "Audius Stream" },
            releaseDate = obj.optString("release_date").take(10),
            genre = genre,
            language = "Stream",
            description = obj.optString("description").take(400),
            durationMs = durationSec * 1000L,
            codec = "MP3",
            bitrateKbps = 320L,
            sampleRateHz = 44100L,
            bitDepth = 16L,
            sourceFormat = "STREAM",
            qualityTier = AudioQualityTier.HIGH.name,
            streamUrl = streamUrl,
            artworkUrl = artworkUrl,
            licenseType = "Audius Public Stream",
            rightsHolder = artist,
            licenseStatus = "AUDIUS",
            published = false,
            trending = playCount > 5000L,
            downloadable = false,
            playCount = playCount
        )
    }

    private fun fetchItunesSearch(query: String, limit: Int): Result<List<VybeTrack>> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=$limit"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return Result.failure(Exception("iTunes API returned HTTP ${res.code}"))
                }
                val arr = JSONObject(body).optJSONArray("results") ?: return Result.success(emptyList())
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        parseItunesTrack(obj)?.let { add(it) }
                    }
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Log.w(TAG, "iTunes search failed: $query", e)
            Result.failure(e)
        }
    }

    private fun fetchItunesTrackById(rawId: String): VybeTrack? {
        return try {
            val url = "https://itunes.apple.com/lookup?id=$rawId&entity=song"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return null
                val obj = arr.optJSONObject(0) ?: return null
                parseItunesTrack(obj)
            }
        } catch (e: Exception) {
            Log.w(TAG, "iTunes lookup failed for $rawId", e)
            null
        }
    }

    private fun parseItunesTrack(obj: JSONObject): VybeTrack? {
        val rawId = obj.optLong("trackId", 0L)
        if (rawId <= 0L) return null
        val previewUrl = obj.optString("previewUrl").trim()
        if (!previewUrl.startsWith("http")) return null
        val title = obj.optString("trackName").trim().ifBlank { return null }
        val artist = obj.optString("artistName").trim().ifBlank { "Artist" }
        val album = obj.optString("collectionName").trim()
        val art100 = obj.optString("artworkUrl100").trim()
        val artworkUrl = if (art100.isNotBlank()) art100.replace("100x100bb", "600x600bb") else ""
        val genre = obj.optString("primaryGenreName").trim().ifBlank { "Music" }

        return VybeTrack(
            id = "$ITUNES_PREFIX$rawId",
            title = title,
            artist = artist,
            album = album,
            releaseDate = obj.optString("releaseDate").take(10),
            genre = genre,
            language = "Preview",
            durationMs = 30_000L,
            codec = "AAC",
            bitrateKbps = 256L,
            sampleRateHz = 44100L,
            bitDepth = 16L,
            sourceFormat = "PREVIEW",
            qualityTier = AudioQualityTier.HIGH.name,
            streamUrl = previewUrl,
            artworkUrl = artworkUrl,
            licenseType = "iTunes 30s Official Preview",
            rightsHolder = artist,
            licenseStatus = "PREVIEW",
            published = false,
            downloadable = false
        )
    }
}
