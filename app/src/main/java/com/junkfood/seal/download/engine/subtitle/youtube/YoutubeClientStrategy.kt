package com.junkfood.seal.download.engine.subtitle.youtube

import com.junkfood.seal.download.engine.subtitle.model.SubtitleFailure

/**
 * YouTube Player Client types recognized by yt-dlp.
 */
enum class YoutubeClient(val identifier: String) {
    ANDROID("android"),
    ANDROID_SDKLESS("android_sdkless"),
    ANDROID_VR("android_vr"),
    IOS("ios"),
    IOS_PRODUCER("ios_producer"),
    VISIONOS("visionos"),
    WEB("web"),
    WEB_EMBEDDED("web_embedded"),
    MWEB("mweb"),
    ANDROID_EMBED("android_embedded"),
    TV("tv"),
    TV_DOWNGRADED("tv_downgraded"),
    TV_SAMSUNG("tv_samsung"),
    TV_SIMPLY("tv_simply"),
    TV_EMBED("tv_embedded"),
    DEFAULT("default"),
    EXCLUDE_WEB("-web");

    override fun toString(): String = identifier
}

/**
 * ExtractionContext holds contextual parameters for choosing the optimal client.
 */
data class ExtractionContext(
    val videoId: String? = null,
    val isSubtitleOnly: Boolean = false,
    val hasCookies: Boolean = false,
    val isAgeRestricted: Boolean = false,
    val attemptNumber: Int = 1
)

/**
 * Dynamic YouTube Client Selection & Fallback Strategy.
 *
 * Avoids rigid hardcoding of a single client.
 * Adapts client ordering upon HTTP 403, bot detection, or PO token requirements.
 */
object YoutubeClientStrategy {

    // Let yt-dlp select its maintained healthy default clients (e.g. tv_samsung, visionos,
    // tv_downgraded, android_sdkless) while explicitly excluding "web" to avoid SABR/PO-Token
    // failures and yt-dlp 2026.12.06 UnboundLocalError when webpage_client ("web") is requested.
    private val DEFAULT_CHAIN = listOf(
        YoutubeClient.DEFAULT,
        YoutubeClient.EXCLUDE_WEB,
    )

    private val FALLBACK_CHAINS = listOf(
        listOf(YoutubeClient.DEFAULT, YoutubeClient.EXCLUDE_WEB),
        listOf(
            YoutubeClient.TV_SAMSUNG,
            YoutubeClient.VISIONOS,
            YoutubeClient.TV_DOWNGRADED,
            YoutubeClient.WEB_EMBEDDED,
            YoutubeClient.IOS_PRODUCER,
            YoutubeClient.DEFAULT,
            YoutubeClient.EXCLUDE_WEB,
        ),
        listOf(
            YoutubeClient.TV,
            YoutubeClient.WEB_EMBEDDED,
            YoutubeClient.IOS_PRODUCER,
            YoutubeClient.ANDROID_SDKLESS,
            YoutubeClient.DEFAULT,
            YoutubeClient.EXCLUDE_WEB,
        ),
        listOf(
            YoutubeClient.VISIONOS,
            YoutubeClient.TV_DOWNGRADED,
            YoutubeClient.MWEB,
            YoutubeClient.DEFAULT,
            YoutubeClient.EXCLUDE_WEB,
        ),
    )

    /**
     * Builds the yt-dlp --extractor-args string for YouTube client strategy.
     *
     * When [subtitleOnly] is true, skips JS player download/solver, ytcfg configs, initial_data,
     * and HLS/DASH manifests while intentionally keeping `webpage` intact so `translationLanguages`
     * and `automatic_captions` remain 100% available across all clients.
     */
    fun buildExtractorArgs(
        context: ExtractionContext = ExtractionContext(),
        clientChain: List<YoutubeClient> = getClientChainForAttempt(context.attemptNumber),
        skipTranslatedSubs: Boolean = false,
        subtitleOnly: Boolean = context.isSubtitleOnly,
    ): String {
        val clientString = clientChain.distinct().joinToString(",") { it.identifier }
        val parts = mutableListOf("player_client=$clientString")
        if (subtitleOnly) {
            parts.add("player_skip=configs,js,initial_data")
        }
        val skipTargets = buildList {
            if (skipTranslatedSubs) add("translated_subs")
            if (subtitleOnly) {
                add("hls")
                add("dash")
            }
        }
        if (skipTargets.isNotEmpty()) {
            parts.add("skip=${skipTargets.joinToString(",")}")
        }
        return "youtube:${parts.joinToString(";")}"
    }

    /**
     * Returns the ordered client chain for a given retry attempt.
     */
    fun getClientChainForAttempt(attempt: Int): List<YoutubeClient> {
        val index = (attempt - 1).coerceIn(0, FALLBACK_CHAINS.lastIndex)
        return FALLBACK_CHAINS[index]
    }

    /**
     * Returns a resilient fallback client chain for retry attempts after primary failure.
     */
    fun getFallbackClientChain(): List<YoutubeClient> =
        listOf(
            YoutubeClient.WEB_EMBEDDED,
            YoutubeClient.TV_DOWNGRADED,
            YoutubeClient.IOS_PRODUCER,
            YoutubeClient.TV_SIMPLY,
            YoutubeClient.ANDROID_VR,
            YoutubeClient.DEFAULT,
            YoutubeClient.EXCLUDE_WEB,
        )

    /**
     * Determines the next client chain strategy if a specific failure occurred.
     */
    fun getNextStrategyForFailure(
        currentAttempt: Int,
        failure: SubtitleFailure
    ): List<YoutubeClient>? {
        val nextAttempt = currentAttempt + 1
        if (nextAttempt > FALLBACK_CHAINS.size) return null

        return when (failure) {
            is SubtitleFailure.PrivateVideo -> {
                getFallbackClientChain()
            }
            is SubtitleFailure.Http403 -> {
                listOf(
                    YoutubeClient.VISIONOS,
                    YoutubeClient.TV_SAMSUNG,
                    YoutubeClient.TV_DOWNGRADED,
                    YoutubeClient.IOS_PRODUCER,
                    YoutubeClient.DEFAULT,
                    YoutubeClient.EXCLUDE_WEB,
                )
            }
            is SubtitleFailure.PoTokenRequired -> {
                listOf(
                    YoutubeClient.VISIONOS,
                    YoutubeClient.TV_SAMSUNG,
                    YoutubeClient.TV_DOWNGRADED,
                    YoutubeClient.IOS_PRODUCER,
                    YoutubeClient.DEFAULT,
                    YoutubeClient.EXCLUDE_WEB,
                )
            }
            is SubtitleFailure.Http429 -> {
                // Keep same or backoff
                null
            }
            else -> {
                getClientChainForAttempt(nextAttempt)
            }
        }
    }
}
