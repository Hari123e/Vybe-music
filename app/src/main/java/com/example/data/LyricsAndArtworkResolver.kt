package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Resolves real time-synced/plain lyrics from LRCLIB (free, zero-key public lyrics database)
 * and persists/fetches real album artwork thumbnails for imported local audio files.
 *
 * Uses zero storage permissions (saves extracted/cached covers to app-private filesDir).
 * Does NOT generate or fabricate copyrighted song lyrics.
 */
class LyricsAndArtworkResolver(private val appContext: Context) {

    companion object {
        private const val TAG = "LyricsArtResolver"
        private const val LRCLIB_BASE = "https://lrclib.net/api"
        private const val ART_DIR = "vybe_artwork"
        private const val USER_AGENT = "VYBE-Android/1.0 (https://github.com/vybe-music)"
        private val LRC_LINE_REGEX = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?]\\s*(.*)")
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun artDir(): File {
        val dir = File(appContext.filesDir, ART_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Persists embedded cover art bytes extracted by MediaMetadataRetriever into private storage
     * and returns a Coil-loadable file:// URI string.
     */
    suspend fun saveEmbeddedArtwork(uriKey: String, bytes: ByteArray?): String = withContext(Dispatchers.IO) {
        if (bytes == null || bytes.isEmpty()) return@withContext ""
        return@withContext try {
            val safeName = "local_${uriKey.hashCode().toUInt()}.jpg"
            val file = File(artDir(), safeName)
            file.writeBytes(bytes)
            "file://${file.absolutePath}"
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving embedded artwork", e)
            ""
        }
    }

    /**
     * Fetches a real high-resolution cover thumbnail URL (artwork ONLY, never 30s audio previews)
     * from Audius first, falling back to iTunes Search artwork metadata.
     */
    suspend fun findArtworkUrl(title: String, artist: String): String = withContext(Dispatchers.IO) {
        val cleanTitle = cleanSearchText(title)
        val cleanArtist = artist.takeUnless {
            it.isBlank() || it.equals("Unknown Artist", true) || it.equals("Independent Artist", true)
        }.orEmpty()
        val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (query.isEmpty()) return@withContext ""

        // 1. Try iTunes metadata artwork (cleanest studio album covers, artwork URL only)
        fetchItunesArtwork(query)?.let { return@withContext it }

        // 2. Fallback to Audius track artwork
        fetchAudiusArtwork(query)?.let { return@withContext it }

        ""
    }

    private fun fetchItunesArtwork(query: String): String? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encoded&entity=song&limit=3"
            val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val art100 = obj.optString("artworkUrl100").trim()
                    if (art100.startsWith("http")) {
                        return art100.replace("100x100bb", "600x600bb")
                    }
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "iTunes artwork lookup failed for $query", e)
            null
        }
    }

    private fun fetchAudiusArtwork(query: String): String? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://api.audius.co/v1/tracks/search?query=$encoded&app_name=VYBE&limit=3"
            val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("data") ?: return null
                for (i in 0 until arr.length()) {
                    val artwork = arr.optJSONObject(i)?.optJSONObject("artwork") ?: continue
                    val urlFound = artwork.optString("480x480").takeIf { it.startsWith("http") }
                        ?: artwork.optString("1000x1000").takeIf { it.startsWith("http") }
                        ?: artwork.optString("150x150").takeIf { it.startsWith("http") }
                    if (urlFound != null) return urlFound
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audius artwork lookup failed for $query", e)
            null
        }
    }

    /**
     * Fetches real time-synced or plain lyrics from LRCLIB.
     */
    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L
    ): TrackLyricsResult? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanSearchText(title)
        val cleanArtist = artist.takeUnless {
            it.isBlank() || it.equals("Unknown Artist", true) || it.equals("Independent Artist", true)
        }.orEmpty()
        if (cleanTitle.isEmpty()) return@withContext null

        // 1. Exact lookup when we have an artist name
        if (cleanArtist.isNotBlank()) {
            val exactParams = buildString {
                append("track_name=${URLEncoder.encode(cleanTitle, "UTF-8")}")
                append("&artist_name=${URLEncoder.encode(cleanArtist, "UTF-8")}")
                if (album.isNotBlank() && !album.equals("Local Import", true) && !album.equals("Full Track", true)) {
                    append("&album_name=${URLEncoder.encode(album, "UTF-8")}")
                }
                if (durationMs > 10_000L) {
                    append("&duration=${durationMs / 1000L}")
                }
            }
            fetchLrclibObject("$LRCLIB_BASE/get?$exactParams")?.let { return@withContext it }
        }

        // 2. Fuzzy search fallback (great for slightly messy filenames or missing artist tags)
        val q = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ").trim()
        fetchLrclibSearch(q)
    }

    private fun fetchLrclibObject(url: String): TrackLyricsResult? {
        return try {
            val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                parseLrclibEntry(JSONObject(res.body?.string().orEmpty()))
            }
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB exact lookup failed", e)
            null
        }
    }

    private fun fetchLrclibSearch(query: String): TrackLyricsResult? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "$LRCLIB_BASE/search?q=$encoded"
            val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val arr = JSONArray(res.body?.string().orEmpty())
                for (i in 0 until arr.length()) {
                    val parsed = parseLrclibEntry(arr.optJSONObject(i) ?: continue)
                    if (parsed != null && (parsed.syncedLines.isNotEmpty() || parsed.plainLyrics.isNotBlank())) {
                        return parsed
                    }
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB search failed for $query", e)
            null
        }
    }

    private fun parseLrclibEntry(obj: JSONObject): TrackLyricsResult? {
        val syncedRaw = obj.optString("syncedLyrics").trim()
        val plainRaw = obj.optString("plainLyrics").trim()
        val isInstrumental = obj.optBoolean("instrumental", false)
        if (!isInstrumental && syncedRaw.isEmpty() && plainRaw.isEmpty()) return null

        val syncedLines = if (syncedRaw.isNotEmpty()) parseLrc(syncedRaw) else emptyList()
        return TrackLyricsResult(
            detectedTitle = obj.optString("trackName").trim(),
            detectedArtist = obj.optString("artistName").trim(),
            syncedLines = syncedLines,
            plainLyrics = plainRaw,
            sourceLabel = when {
                isInstrumental -> "Instrumental"
                syncedLines.isNotEmpty() -> "Synced Lyrics · LRCLIB"
                else -> "Lyrics · LRCLIB"
            },
            isInstrumental = isInstrumental
        )
    }

    private fun parseLrc(lrc: String): List<SyncedLyricLine> {
        return lrc.lineSequence()
            .mapNotNull { raw ->
                val match = LRC_LINE_REGEX.matchEntire(raw.trim()) ?: return@mapNotNull null
                val mins = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val secs = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val text = match.groupValues[4].trim()
                if (text.isEmpty()) return@mapNotNull null
                SyncedLyricLine(timestampMs = mins * 60_000L + secs * 1_000L + millis, text = text)
            }
            .sortedBy { it.timestampMs }
            .toList()
    }

    fun cleanSearchText(raw: String): String {
        return raw
            .replace(Regex("\\.(mp3|flac|wav|m4a|aac|ogg|opus|webm)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\((?:official|audio|video|lyric|lyrics|hd|hq|320kbps|ft\\..*?|feat\\..*?)\\)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\[(?:official|audio|video|lyric|lyrics|hd|hq|320kbps)]", RegexOption.IGNORE_CASE), " ")
            .replace('_', ' ')
            .replace(Regex("^\\d{1,3}[\\s.\\-_]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
