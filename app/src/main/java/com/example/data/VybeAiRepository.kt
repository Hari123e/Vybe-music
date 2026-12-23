package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "VybeAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class VybeAiRepository {

    private val mixesSchema = Schema.obj(
        properties = mapOf(
            "mixes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Futuristic playlist or mix name"),
                        "mood" to Schema.string(description = "Primary mood label"),
                        "rationale" to Schema.string(description = "Brief 1-sentence reason why it fits the listener"),
                        "trackTitles" to Schema.array(
                            items = Schema.string(),
                            description = "3 to 5 track titles selected from the provided catalogue or inspired discovery suggestions"
                        )
                    )
                ),
                description = "Exactly 3 curated music mix suggestions"
            )
        )
    )

    private fun buildMixConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = mixesSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryMixModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildMixConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackMixModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildMixConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryMixModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackMixModel) }
    }

    suspend fun generateSmartMixes(
        moodPrompt: String,
        catalogueTracks: List<VybeTrack>,
        recentHistory: List<ListeningHistoryEntry>
    ): Result<List<AiMixSuggestion>> {
        return try {
            val catalogueSummary = if (catalogueTracks.isEmpty()) {
                "No published cloud tracks yet. Suggest atmospheric genres/styles and artist directions for the listener to upload or explore."
            } else {
                catalogueTracks.take(25).joinToString("\n") {
                    "- ${it.title} by ${it.artist} (${it.genre}, ${it.language})"
                }
            }
            val historySummary = if (recentHistory.isEmpty()) {
                "No listening history recorded yet."
            } else {
                recentHistory.take(15).joinToString(", ") { "${it.title} (${it.artist})" }
            }

            val prompt = """
                You are VYBE's intelligent music curator.
                User mood / request: "${moodPrompt.ifBlank { "Personalized daily discovery mixes" }}"
                Recent listening history: $historySummary
                Available VYBE catalogue:
                $catalogueSummary

                Create exactly 3 distinct, sophisticated, ad-free listening mixes tailored to this listener.
                Prefer referencing actual titles from the available VYBE catalogue whenever available.
            """.trimIndent()

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("AI curator returned an empty response."))
            }

            val root = JSONObject(jsonString)
            val arr = root.getJSONArray("mixes")
            val mixes = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val titlesArr = obj.getJSONArray("trackTitles")
                    val titles = (0 until titlesArr.length()).map { titlesArr.getString(it) }
                    add(
                        AiMixSuggestion(
                            title = obj.getString("title"),
                            mood = obj.getString("mood"),
                            rationale = obj.getString("rationale"),
                            trackTitles = titles
                        )
                    )
                }
            }
            Result.success(mixes)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI mix generation timed out", e)
            Result.failure(Exception("AI discovery timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI mix generation failed", e)
            Result.failure(e)
        }
    }
}
