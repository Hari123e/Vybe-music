package com.example.data

import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Prevents duplicate or near-identical songs from being added to VYBE Cloud or local imports.
 * Combines normalized metadata canonicalization (deterministic SHA-256 doc IDs),
 * fuzzy title/artist similarity, and duration proximity checks.
 */
object SongDuplicateDetector {

    private val STRIP_EXT_REGEX = Regex("\\.(mp3|flac|wav|m4a|aac|ogg|opus|webm)$", RegexOption.IGNORE_CASE)
    private val STRIP_TAGS_REGEX = Regex(
        "\\((?:official|audio|video|lyric|lyrics|hd|hq|remaster(?:ed)?|live|320kbps|128kbps|ft\\..*?|feat\\..*?)\\)" +
            "|\\[(?:official|audio|video|lyric|lyrics|hd|hq|remaster(?:ed)?|live|320kbps|128kbps)]",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_TRACK_NUM_REGEX = Regex("^\\d{1,3}[\\s.\\-_]+")
    private val FEAT_REGEX = Regex("\\b(?:feat|ft|featuring)\\.?\\s+.*$", RegexOption.IGNORE_CASE)
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun normalizeTitle(raw: String): String {
        return raw
            .lowercase()
            .let { STRIP_EXT_REGEX.replace(it, "") }
            .let { STRIP_TAGS_REGEX.replace(it, " ") }
            .let { LEADING_TRACK_NUM_REGEX.replace(it, "") }
            .let { FEAT_REGEX.replace(it, " ") }
            .let { NON_ALNUM_REGEX.replace(it, " ") }
            .let { MULTI_SPACE_REGEX.replace(it, " ") }
            .trim()
    }

    fun normalizeArtist(raw: String): String {
        val cleaned = raw
            .lowercase()
            .let { FEAT_REGEX.replace(it, " ") }
            .let { NON_ALNUM_REGEX.replace(it, " ") }
            .let { MULTI_SPACE_REGEX.replace(it, " ") }
            .trim()
        return if (cleaned in setOf("unknown artist", "unknown", "artist", "device owner")) "" else cleaned
    }

    /**
     * Generates a deterministic Firestore document ID from normalized artist + title
     * so exact duplicate tracks cannot coexist as separate documents in VYBE Cloud.
     */
    fun canonicalTrackId(title: String, artist: String): String {
        val key = "${normalizeArtist(artist)}|${normalizeTitle(title)}"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(20)
        return "cloud_$hex"
    }

    /**
     * Returns the matching existing VybeTrack if the candidate is identical or very similar,
     * otherwise null.
     */
    fun findSimilarTrack(
        title: String,
        artist: String,
        durationMs: Long = 0L,
        existingTracks: List<VybeTrack>,
        ignoreTrackId: String? = null
    ): VybeTrack? {
        val cTitle = normalizeTitle(title)
        val cArtist = normalizeArtist(artist)
        if (cTitle.isEmpty()) return null
        val cCanonical = canonicalTrackId(title, artist)

        for (existing in existingTracks) {
            if (ignoreTrackId != null && existing.id == ignoreTrackId) continue

            // 1. Exact canonical document ID match
            if (existing.id == cCanonical) return existing

            val eTitle = normalizeTitle(existing.title)
            val eArtist = normalizeArtist(existing.artist)
            if (eTitle.isEmpty()) continue

            // 2. Exact normalized title + exact/overlapping artist (or both unknown)
            val sameArtist = (cArtist.isEmpty() && eArtist.isEmpty()) ||
                (cArtist.isNotEmpty() && eArtist.isNotEmpty() &&
                    (cArtist == eArtist || cArtist.contains(eArtist) || eArtist.contains(cArtist) ||
                        similarity(cArtist, eArtist) >= 0.78))

            if (cTitle == eTitle && sameArtist) return existing

            // 3. Fuzzy title similarity with matching artist
            val titleSim = similarity(cTitle, eTitle)
            if (sameArtist && titleSim >= 0.84) return existing

            // 4. Same artist + duration within ±3s + moderate title similarity (e.g. "(Acoustic)" / "(Remaster)" variants)
            val closeDuration = durationMs > 15_000L && existing.durationMs > 15_000L &&
                abs(durationMs - existing.durationMs) <= 3_000L
            if (sameArtist && closeDuration && titleSim >= 0.60) return existing

            // 5. Nearly identical title + nearly identical duration even when one file is missing artist tag
            if ((cArtist.isEmpty() || eArtist.isEmpty()) && closeDuration && titleSim >= 0.90) {
                return existing
            }
        }
        return null
    }

    fun findSimilarLocal(
        candidate: LocalAudioItem,
        existingLocals: List<LocalAudioItem>
    ): LocalAudioItem? {
        val asTracks = existingLocals.map { it.toVybeTrack() }
        val match = findSimilarTrack(
            title = candidate.title,
            artist = candidate.artist,
            durationMs = candidate.durationMs,
            existingTracks = asTracks
        ) ?: return null
        return existingLocals.firstOrNull { it.toVybeTrack().id == match.id }
    }

    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dist = levenshtein(a, b)
        val levSim = 1.0 - dist.toDouble() / maxLen.toDouble()
        val tokenSim = tokenJaccard(a, b)
        return max(levSim, tokenSim)
    }

    private fun tokenJaccard(a: String, b: String): Double {
        val sa = a.split(" ").filter { it.length > 1 }.toSet()
        val sb = b.split(" ").filter { it.length > 1 }.toSet()
        if (sa.isEmpty() || sb.isEmpty()) return 0.0
        val inter = sa.intersect(sb).size.toDouble()
        val union = sa.union(sb).size.toDouble()
        return if (union == 0.0) 0.0 else inter / union
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }
}
