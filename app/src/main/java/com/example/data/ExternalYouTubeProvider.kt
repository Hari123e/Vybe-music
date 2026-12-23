package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

interface ExternalMusicProvider {
    val providerName: String
    val isConfigured: Boolean
    suspend fun search(query: String): Result<List<ExternalMusicResult>>
}

/**
 * Compliant official YouTube Data API v3 discovery adapter.
 * Does NOT extract audio streams, bypass ads, or circumvent background restrictions.
 * Playback always opens the official YouTube experience.
 */
class YouTubeDataApiProvider(
    private val apiKey: String
) : ExternalMusicProvider {

    override val providerName: String = "YouTube"
    override val isConfigured: Boolean get() = apiKey.isNotBlank()

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun search(query: String): Result<List<ExternalMusicResult>> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("YouTube Data API v3 key is not configured. Add YOUTUBE_API_KEY in AI Studio Secrets or your backend proxy.")
            )
        }
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext Result.success(emptyList())

        try {
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val url = "https://www.googleapis.com/youtube/v3/search" +
                "?part=snippet&type=video&videoCategoryId=10&maxResults=12&q=$encoded&key=$apiKey"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        Exception("YouTube API returned HTTP ${response.code}")
                    )
                }
                val json = JSONObject(body)
                val items = json.optJSONArray("items") ?: return@withContext Result.success(emptyList())
                val results = buildList {
                    for (i in 0 until items.length()) {
                        val item = items.getJSONObject(i)
                        val videoId = item.optJSONObject("id")?.optString("videoId").orEmpty()
                        val snippet = item.optJSONObject("snippet") ?: continue
                        val thumb = snippet.optJSONObject("thumbnails")
                            ?.optJSONObject("high")?.optString("url")
                            ?: snippet.optJSONObject("thumbnails")?.optJSONObject("default")?.optString("url").orEmpty()
                        if (videoId.isNotBlank()) {
                            add(
                                ExternalMusicResult(
                                    videoId = videoId,
                                    title = snippet.optString("title", "Untitled"),
                                    channelTitle = snippet.optString("channelTitle", "YouTube"),
                                    thumbnailUrl = thumb
                                )
                            )
                        }
                    }
                }
                Result.success(results)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getTrendingMusic(maxResults: Int = 12): Result<List<ExternalMusicResult>> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.success(emptyList())
        }
        try {
            val url = "https://www.googleapis.com/youtube/v3/videos" +
                "?part=snippet&chart=mostPopular&videoCategoryId=10&maxResults=$maxResults&key=$apiKey"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        Exception("YouTube Trending API returned HTTP ${response.code}")
                    )
                }
                val json = JSONObject(body)
                val items = json.optJSONArray("items") ?: return@withContext Result.success(emptyList())
                val results = buildList {
                    for (i in 0 until items.length()) {
                        val item = items.getJSONObject(i)
                        val videoId = item.optString("id").trim()
                        val snippet = item.optJSONObject("snippet") ?: continue
                        val thumb = snippet.optJSONObject("thumbnails")
                            ?.optJSONObject("high")?.optString("url")
                            ?: snippet.optJSONObject("thumbnails")?.optJSONObject("default")?.optString("url").orEmpty()
                        if (videoId.isNotBlank()) {
                            add(
                                ExternalMusicResult(
                                    videoId = videoId,
                                    title = snippet.optString("title", "Untitled"),
                                    channelTitle = snippet.optString("channelTitle", "YouTube"),
                                    thumbnailUrl = thumb
                                )
                            )
                        }
                    }
                }
                Result.success(results)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
