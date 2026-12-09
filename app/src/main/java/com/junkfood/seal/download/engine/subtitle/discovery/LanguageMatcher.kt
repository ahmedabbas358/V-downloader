package com.junkfood.seal.download.engine.subtitle.discovery

import com.junkfood.seal.download.engine.subtitle.model.SubtitleSource
import com.junkfood.seal.download.engine.subtitle.model.SubtitleTrack
import com.junkfood.seal.download.engine.subtitle.model.SubtitleTypePolicy
import java.util.Locale

/**
 * Intelligent Language Matching Engine for Subtitles.
 *
 * Supports:
 * - Exact code matching (e.g. "ar" == "ar", "en-US" == "en-US")
 * - Base language matching (e.g. "ar" matches "ar-SA", "ar-EG", "ar-orig")
 * - Regional fallback (e.g. "ar-SA" falls back to "ar")
 * - Priority resolution: Manual > Auto-Generated > Auto-Translated (unless overridden by policy)
 * - Multi-language query handling ("ar,en", "ar.*", "all")
 */
object LanguageMatcher {

    private val LANGUAGE_NAME_ALIASES = mapOf(
        "العربية" to "ar",
        "arabic" to "ar",
        "انجليزي" to "en",
        "إنجليزية" to "en",
        "الانجليزية" to "en",
        "الإنجليزية" to "en",
        "english" to "en",
        "فرنسي" to "fr",
        "فرنسية" to "fr",
        "الفرنسية" to "fr",
        "french" to "fr",
        "اسباني" to "es",
        "إسباني" to "es",
        "إسبانية" to "es",
        "الإسبانية" to "es",
        "spanish" to "es",
        "ألماني" to "de",
        "ألمانية" to "de",
        "الألمانية" to "de",
        "german" to "de",
        "تركي" to "tr",
        "تركية" to "tr",
        "التركية" to "tr",
        "turkish" to "tr",
        "ياباني" to "ja",
        "يابانية" to "ja",
        "اليابانية" to "ja",
        "japanese" to "ja",
        "كوري" to "ko",
        "كورية" to "ko",
        "الكورية" to "ko",
        "korean" to "ko",
        "صيني" to "zh",
        "صينية" to "zh",
        "الصينية" to "zh",
        "chinese" to "zh",
        "روسي" to "ru",
        "روسية" to "ru",
        "الروسية" to "ru",
        "russian" to "ru",
        "هندي" to "hi",
        "هندية" to "hi",
        "الهندية" to "hi",
        "hindi" to "hi",
        "فارسي" to "fa",
        "فارسية" to "fa",
        "الفارسية" to "fa",
        "persian" to "fa",
        "أردية" to "ur",
        "اردو" to "ur",
        "urdu" to "ur"
    )

    /**
     * Normalizes a language tag to lowercase standard format (e.g. "en_US" -> "en-us", "العربية" -> "ar").
     */
    fun normalizeLangCode(code: String): String {
        val trimmed = code.trim().lowercase(Locale.US).replace('_', '-')
        return LANGUAGE_NAME_ALIASES[trimmed] ?: trimmed
    }

    /**
     * Extracts base language code without country/script variant (e.g. "ar-SA" -> "ar", "zh-Hans" -> "zh").
     */
    fun getBaseLanguageCode(code: String): String {
        val normalized = normalizeLangCode(code)
        return normalized.substringBefore('-')
    }

    /**
     * Converts a normalized BCP-47 tag into canonical case for case-sensitive extractors:
     * - 2/3-letter language subtag: lowercase ("zh", "ar")
     * - 4-letter script subtag: TitleCase ("Hant", "Hans", "Latn")
     * - 2-letter region subtag (after first segment): UPPERCASE ("EG", "SA", "US", "BR")
     * - "orig" / numeric / other subtags: lowercase
     */
    fun canonicalizeBcp47Case(code: String): String {
        val parts = normalizeLangCode(code).split('-').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        return parts.mapIndexed { index, part ->
            when {
                index == 0 -> part.lowercase(Locale.US)
                part.equals("orig", ignoreCase = true) -> "orig"
                part.length == 4 && part.all { it.isLetter() } ->
                    part.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) }
                part.length == 2 && part.all { it.isLetter() } -> part.uppercase(Locale.US)
                else -> part
            }
        }.joinToString("-")
    }

    private val LEGACY_SIMPLE_WILDCARD = Regex("^[a-zA-Z]{2,3}\\.\\*$")

    /**
     * Strict tag matcher respecting aliases, exact subtags (e.g. "zh-Hant" != "zh-Hans"),
     * bare-code regional variants (e.g. "ar" -> "ar", "ar-SA", "ar-orig"), and explicit wildcards.
     */
    fun matchesLanguageTag(candidateCode: String, query: String): Boolean {
        val trimmedCandidate = candidateCode.trim()
        val trimmedQuery = query.trim()
        if (trimmedCandidate.isEmpty() || trimmedQuery.isEmpty()) return false

        val effectiveQuery =
            if (LEGACY_SIMPLE_WILDCARD.matches(trimmedQuery)) {
                trimmedQuery.removeSuffix(".*")
            } else {
                trimmedQuery
            }

        val normCandidate = normalizeLangCode(trimmedCandidate)
        val normQuery = normalizeLangCode(effectiveQuery)
        if (normQuery == "all") return true

        if (effectiveQuery.contains('*') || effectiveQuery.contains('.') || effectiveQuery.startsWith('^')) {
            val regexPattern =
                if (effectiveQuery.contains('*') && !effectiveQuery.contains(".*")) {
                    effectiveQuery.replace("*", ".*")
                } else {
                    effectiveQuery
                }
            val cleanPattern = regexPattern.removePrefix("^").removeSuffix("$")
            val regex = runCatching { Regex("(?i)^$cleanPattern$") }.getOrNull()
            if (regex != null) {
                return regex.matches(trimmedCandidate) || regex.matches(normCandidate)
            }
        }

        if (normCandidate == normQuery || trimmedCandidate.equals(effectiveQuery, ignoreCase = true)) {
            return true
        }

        return if (normQuery.contains('-')) {
            // Specific subtag requested: allow "-orig" variant of that exact subtag, not unrelated subtags
            !normQuery.endsWith("-orig") && normCandidate == "$normQuery-orig"
        } else {
            // Bare language code requested: match hyphenated subtags/regions (e.g. "ar-SA", "ar-orig"), never "arn"/"arc"
            normCandidate.startsWith("$normQuery-")
        }
    }

    fun matchesAnyLanguageTag(candidateCode: String, requestedLangs: String): Boolean {
        val trimmed = requestedLangs.trim()
        if (trimmed.isEmpty() || trimmed.equals("all", ignoreCase = true)) return true
        return trimmed.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .any { query -> matchesLanguageTag(candidateCode, query) }
    }

    /**
     * Matches raw subtitle codes (e.g. from VideoInfo.subtitles.keys or automaticCaptions.keys)
     * against a user language pattern (e.g. "ar.*,en.*,.*-orig", "ar,en", "العربية").
     */
    fun matchLanguageCodes(availableCodes: Collection<String>, query: String): Set<String> {
        if (availableCodes.isEmpty() || query.isBlank()) return emptySet()
        val queries = query.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val matched = linkedSetOf<String>()

        for (rawCode in availableCodes) {
            if (queries.any { q -> matchesLanguageTag(rawCode, q) }) {
                matched.add(rawCode)
            }
        }
        return matched
    }

    /**
     * Matches requested languages against available tracks in inventory.
     *
     * @param requestedLangs Comma-separated or single language query (e.g., "ar", "ar,en", "all")
     * @param availableTracks List of all available tracks
     * @param policy User preference policy (ORIGINAL, MANUAL, AUTOMATIC, TRANSLATED, ANY)
     * @param allowAutoCaptions Whether auto-generated captions are permitted
     * @param allowTranslatedSubtitles Whether auto-translated subtitles are permitted
     * @return Ordered list of best matching [SubtitleTrack]s (no duplicates)
     */
    fun matchTracks(
        requestedLangs: String,
        availableTracks: List<SubtitleTrack>,
        policy: SubtitleTypePolicy = SubtitleTypePolicy.ANY,
        allowAutoCaptions: Boolean = true,
        allowTranslatedSubtitles: Boolean = true,
    ): List<SubtitleTrack> {
        if (availableTracks.isEmpty()) return emptyList()

        val trimmed = requestedLangs.trim()
        val isAll = trimmed.isEmpty() || trimmed.equals("all", ignoreCase = true)

        val candidateTracks = availableTracks.filter { track ->
            when (track.source) {
                SubtitleSource.MANUAL -> true
                SubtitleSource.AUTO_GENERATED -> allowAutoCaptions
                SubtitleSource.TRANSLATED -> allowTranslatedSubtitles
                SubtitleSource.UNKNOWN -> true
            }
        }

        if (isAll) {
            val nonTranslated = candidateTracks.filter { it.source != SubtitleSource.TRANSLATED }
            return filterByPolicy(nonTranslated.ifEmpty { candidateTracks }, policy)
        }

        val queries = trimmed.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val matchedTracks = mutableListOf<SubtitleTrack>()

        for (query in queries) {
            val matchesForQuery = findBestMatchesForQuery(query, candidateTracks, policy)
            for (track in matchesForQuery) {
                if (!matchedTracks.contains(track)) {
                    matchedTracks.add(track)
                }
            }
        }

        return matchedTracks
    }

    private fun findBestMatchesForQuery(
        query: String,
        candidateTracks: List<SubtitleTrack>,
        policy: SubtitleTypePolicy
    ): List<SubtitleTrack> {
        val cleanQuery =
            if (LEGACY_SIMPLE_WILDCARD.matches(query.trim())) {
                query.trim().removeSuffix(".*")
            } else {
                query.trim()
            }
        val normQuery = normalizeLangCode(cleanQuery)
        val baseQuery = getBaseLanguageCode(normQuery)

        // 1. Explicit wildcard / regex query check (e.g. ".*-ar", "ar-.*", "^en")
        if (cleanQuery.contains("*") || cleanQuery.contains(".") || cleanQuery.startsWith("^")) {
            val regexPattern =
                if (cleanQuery.contains("*") && !cleanQuery.contains(".*")) {
                    cleanQuery.replace("*", ".*")
                } else {
                    cleanQuery
                }
            val anchoredPattern = regexPattern.removePrefix("^").removeSuffix("$")
            val regex = runCatching { Regex("(?i)^$anchoredPattern$") }.getOrNull()
            if (regex != null) {
                val wildMatches = candidateTracks.filter { regex.matches(it.languageCode) }
                if (wildMatches.isNotEmpty()) {
                    return filterBestByPolicy(wildMatches, policy)
                }
            }
        }

        val hasSubtag = normQuery.contains('-')
        val variantMatches: (SubtitleTrack) -> Boolean = { track ->
            matchesLanguageTag(track.languageCode, cleanQuery)
        }

        if (policy != SubtitleTypePolicy.ANY) {
            // Specific policy filtering
            val exactMatches = candidateTracks.filter { normalizeLangCode(it.languageCode) == normQuery }
            if (exactMatches.isNotEmpty()) {
                val filtered = filterByPolicy(exactMatches, policy)
                if (filtered.isNotEmpty()) return filtered
            }

            val strictVariants = candidateTracks.filter(variantMatches)
            if (strictVariants.isNotEmpty()) {
                val filtered = filterByPolicy(strictVariants, policy)
                if (filtered.isNotEmpty()) return filtered
            }

            return emptyList()
        }

        // 5-Tier Canonical Subtitle Resolution Policy:
        // Tier 1: Exact Manual
        val exactManual = candidateTracks.filter {
            normalizeLangCode(it.languageCode) == normQuery && it.source == SubtitleSource.MANUAL
        }
        if (exactManual.isNotEmpty()) return exactManual.take(1)

        // Tier 2: Manual Variant (e.g. ar-SA, ar-EG for bare ar query; only exact subtag-orig when subtag specified)
        val manualVariant = candidateTracks.filter {
            variantMatches(it) && it.source == SubtitleSource.MANUAL
        }
        if (manualVariant.isNotEmpty()) {
            return listOf(manualVariant.minByOrNull { it.languageCode.length }!!)
        }

        // Tier 3: Exact Automatic
        val exactAuto = candidateTracks.filter {
            normalizeLangCode(it.languageCode) == normQuery && it.source == SubtitleSource.AUTO_GENERATED
        }
        if (exactAuto.isNotEmpty()) return exactAuto.take(1)

        // Tier 4: Automatic Variant
        val autoVariant = candidateTracks.filter {
            variantMatches(it) && it.source == SubtitleSource.AUTO_GENERATED
        }
        if (autoVariant.isNotEmpty()) {
            return listOf(autoVariant.minByOrNull { it.languageCode.length }!!)
        }

        // Tier 5: Translated subtitle (if allowed in candidateTracks)
        val translated = candidateTracks.filter {
            variantMatches(it) && it.source == SubtitleSource.TRANSLATED
        }
        if (translated.isNotEmpty()) {
            return listOf(translated.minByOrNull { it.languageCode.length }!!)
        }

        // Tier 6: Regional fallback if user requested "ar-SA" (not script tag like zh-Hans/zh-Hant) and only bare "ar" exists
        if (hasSubtag && !normQuery.startsWith("zh-")) {
            val fallbackMatches = candidateTracks.filter {
                normalizeLangCode(it.languageCode) == baseQuery
            }
            if (fallbackMatches.isNotEmpty()) {
                return fallbackMatches.take(1)
            }
        }

        return emptyList()
    }

    private fun filterByPolicy(
        tracks: List<SubtitleTrack>,
        policy: SubtitleTypePolicy
    ): List<SubtitleTrack> {
        if (tracks.isEmpty()) return emptyList()

        return when (policy) {
            SubtitleTypePolicy.ORIGINAL -> {
                val originals = tracks.filter { it.isOriginal && it.source == SubtitleSource.MANUAL }
                originals.ifEmpty { tracks.filter { it.isOriginal } }.ifEmpty { tracks }
            }
            SubtitleTypePolicy.MANUAL -> {
                tracks.filter { it.source == SubtitleSource.MANUAL }
            }
            SubtitleTypePolicy.AUTOMATIC -> {
                tracks.filter { it.source == SubtitleSource.AUTO_GENERATED }
            }
            SubtitleTypePolicy.TRANSLATED -> {
                tracks.filter { it.source == SubtitleSource.TRANSLATED }
            }
            SubtitleTypePolicy.ANY -> {
                // Group by base language and take the best track for each language
                val bestTracks = mutableListOf<SubtitleTrack>()
                val groupedByLang = tracks.groupBy { getBaseLanguageCode(it.languageCode) }
                for ((_, langTracks) in groupedByLang) {
                    val best = langTracks.minWithOrNull(
                        compareBy<SubtitleTrack> {
                            when (it.source) {
                                SubtitleSource.MANUAL -> 0
                                SubtitleSource.AUTO_GENERATED -> 1
                                SubtitleSource.TRANSLATED -> 2
                                SubtitleSource.UNKNOWN -> 3
                            }
                        }.thenByDescending { it.isOriginal }
                        .thenBy { it.languageCode.length }
                    )
                    if (best != null) {
                        bestTracks.add(best)
                    }
                }
                
                bestTracks.sortedWith(
                    compareBy<SubtitleTrack> {
                        when (it.source) {
                            SubtitleSource.MANUAL -> 0
                            SubtitleSource.AUTO_GENERATED -> 1
                            SubtitleSource.TRANSLATED -> 2
                            SubtitleSource.UNKNOWN -> 3
                        }
                    }.thenByDescending { it.isOriginal }
                    .thenBy { it.languageCode.length }
                )
            }
        }
    }

    private fun filterBestByPolicy(
        tracks: List<SubtitleTrack>,
        policy: SubtitleTypePolicy,
    ): List<SubtitleTrack> {
        val policyFiltered = filterByPolicy(tracks, policy)
        if (policy != SubtitleTypePolicy.ANY || policyFiltered.isEmpty()) {
            return policyFiltered
        }
        val bestPriority = policyFiltered.minOf { sourcePriority(it.source) }
        return policyFiltered
            .filter { sourcePriority(it.source) == bestPriority }
            .sortedWith(compareByDescending<SubtitleTrack> { it.isOriginal }.thenBy { it.languageCode.length })
    }

    private fun sourcePriority(source: SubtitleSource): Int =
        when (source) {
            SubtitleSource.MANUAL -> 0
            SubtitleSource.AUTO_GENERATED -> 1
            SubtitleSource.TRANSLATED -> 2
            SubtitleSource.UNKNOWN -> 3
        }
}
