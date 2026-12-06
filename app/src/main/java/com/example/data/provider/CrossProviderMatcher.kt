package com.example.data.provider

import com.example.domain.model.ApiProvider
import com.example.domain.model.CrossProviderMatchCandidate
import com.example.domain.model.CrossProviderResolution
import com.example.domain.model.MangaMedia
import kotlin.math.abs

object CrossProviderMatcher {

    private const val AUTO_MATCH_THRESHOLD = 0.80f
    private const val CANDIDATE_THRESHOLD = 0.42f

    fun resolveMatch(
        source: MangaMedia,
        targetProvider: ApiProvider,
        candidates: List<MangaMedia>,
    ): CrossProviderResolution {
        if (source.provider == targetProvider) {
            return CrossProviderResolution.Matched(source, 1.0f)
        }

        // 1. Exact external provider ID match takes highest precedence
        val knownTargetId = source.externalIds.idFor(targetProvider)
        if (!knownTargetId.isNullOrBlank()) {
            candidates.firstOrNull { it.originalId == knownTargetId }?.let { exact ->
                val merged = exact.copy(externalIds = exact.externalIds.mergedWith(source.externalIds))
                return CrossProviderResolution.Matched(merged, 1.0f)
            }
        }

        if (candidates.isEmpty()) return CrossProviderResolution.NotFound

        val scored = candidates.map { candidate ->
            val (score, reason) = scoreCandidate(source, candidate)
            val merged = candidate.copy(externalIds = candidate.externalIds.mergedWith(source.externalIds))
            CrossProviderMatchCandidate(media = merged, confidence = score, reason = reason)
        }
            .filter { it.confidence >= CANDIDATE_THRESHOLD }
            .sortedByDescending { it.confidence }

        if (scored.isEmpty()) return CrossProviderResolution.NotFound

        val top = scored.first()
        val runnerUp = scored.getOrNull(1)
        val isAmbiguous = runnerUp != null && (top.confidence - runnerUp.confidence) < 0.08f && top.confidence < 0.94f

        return if (top.confidence >= AUTO_MATCH_THRESHOLD && !isAmbiguous) {
            CrossProviderResolution.Matched(top.media, top.confidence)
        } else {
            CrossProviderResolution.NeedsConfirmation(
                sourceMedia = source,
                targetProvider = targetProvider,
                candidates = scored.take(4),
            )
        }
    }

    fun scoreCandidate(source: MangaMedia, candidate: MangaMedia): Pair<Float, String> {
        val sourceTitles = listOf(source.titleEnglish, source.titleRomaji, source.titleNative)
            .map(::normalizeTitle)
            .filter { it.isNotBlank() }
            .distinct()
        val candTitles = listOf(candidate.titleEnglish, candidate.titleRomaji, candidate.titleNative)
            .map(::normalizeTitle)
            .filter { it.isNotBlank() }
            .distinct()

        var titleScore = 0f
        var exactTitle = false
        for (st in sourceTitles) {
            for (ct in candTitles) {
                val sim = when {
                    st == ct -> {
                        exactTitle = true
                        1.0f
                    }
                    st.contains(ct) || ct.contains(st) -> {
                        val ratio = minOf(st.length, ct.length).toFloat() / maxOf(st.length, ct.length).toFloat()
                        0.68f + (ratio * 0.20f)
                    }
                    else -> tokenJaccard(st, ct) * 0.85f
                }
                if (sim > titleScore) titleScore = sim
            }
        }

        var bonus = 0f
        val reasons = mutableListOf<String>()
        if (exactTitle) reasons += "Exact title"
        else if (titleScore >= 0.65f) reasons += "Similar title"

        if (source.startYear != null && candidate.startYear != null) {
            when {
                source.startYear == candidate.startYear -> {
                    bonus += 0.08f
                    reasons += "Same year (${source.startYear})"
                }
                abs(source.startYear - candidate.startYear) == 1 -> bonus += 0.03f
                abs(source.startYear - candidate.startYear) > 3 -> bonus -= 0.12f
            }
        }

        if (source.kind == candidate.kind) {
            bonus += 0.05f
            reasons += source.kind.label
        } else if (
            (source.kind.name == "LIGHT_NOVEL") != (candidate.kind.name == "LIGHT_NOVEL")
        ) {
            bonus -= 0.18f
        }

        val srcAuthors = source.authors.map { normalizeAuthor(it) }.filter { it.isNotBlank() }.toSet()
        val candAuthors = candidate.authors.map { normalizeAuthor(it) }.filter { it.isNotBlank() }.toSet()
        if (srcAuthors.isNotEmpty() && candAuthors.isNotEmpty()) {
            val authorOverlap = srcAuthors.any { sa ->
                candAuthors.any { ca -> sa == ca || sa.contains(ca) || ca.contains(sa) }
            }
            if (authorOverlap) {
                bonus += 0.12f
                reasons += "Author match"
            }
        }

        val finalScore = (titleScore + bonus).coerceIn(0f, 1.0f)
        val reason = reasons.take(3).joinToString(" • ").ifBlank { "Title similarity" }
        return finalScore to reason
    }

    private fun normalizeTitle(raw: String): String = raw
        .lowercase()
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun normalizeAuthor(raw: String): String = raw
        .substringBefore('(')
        .lowercase()
        .replace(Regex("[^a-z\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun tokenJaccard(a: String, b: String): Float {
        val ta = a.split(' ').filter { it.length > 1 }.toSet()
        val tb = b.split(' ').filter { it.length > 1 }.toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0f
        val inter = ta.intersect(tb).size.toFloat()
        val union = ta.union(tb).size.toFloat()
        return if (union == 0f) 0f else inter / union
    }
}
