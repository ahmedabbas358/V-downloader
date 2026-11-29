package com.junkfood.seal.util

import android.net.Uri
import android.util.Log
import java.net.URI
import java.util.regex.Pattern

/**
 * SocialMediaUrlNormalizer
 *
 * Provides specialized extraction, sanitization, canonical routing,
 * and tracking-parameter removal for all social media platforms:
 * - Instagram (Reels, Posts, Carousels, Stories, Share links, Threads)
 * - TikTok (Standard, vm.tiktok.com, vt.tiktok.com, t/ shortlinks)
 * - Facebook (Reels, Watch, Share links fb.watch, fb.com)
 * - Twitter / X (x.com, twitter.com, mobile.twitter.com)
 * - YouTube (Shorts, Watch, youtu.be, live)
 * - Pinterest, Snapchat, Reddit, LinkedIn, Douyin, Bilibili
 */
object SocialMediaUrlNormalizer {

    private const val TAG = "SocialMediaUrlNormalizer"

    private val TRACKING_PARAMS = setOf(
        "igsh", "si", "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "fbclid", "mibextid", "feature", "s", "ref", "ref_src", "app", "context",
        "share_id", "xmt", "is_from_webapp", "sender_device", "sender_web_id",
        "rdid", "share_url", "sub_confirmation", "_r", "_t", "t", "checksum", "sec_uid",
        "u_code", "preview_pb", "sharer_language", "sfnsn", "eav", "paipv"
    )

    private val URL_REGEX = Pattern.compile(
        """((?:https?://|(?:www\.|m\.|vm\.|vt\.|music\.)?(?:youtube\.com|youtu\.be|instagram\.com|instagr\.am|ddinstagram\.com|tiktok\.com|facebook\.com|fb\.watch|fb\.com|x\.com|twitter\.com|vxtwitter\.com|fxtwitter\.com|fixupx\.com|threads\.net|threads\.com|reddit\.com|redd\.it|vimeo\.com|soundcloud\.com|pinterest\.com|twitch\.tv|bilibili\.com)/)[^\s<>"'{}|\\^`\u200E\u200F،؟؛]+)""",
        Pattern.CASE_INSENSITIVE
    )

    private fun stripBidiAndPunctuation(raw: String): String {
        return raw
            .replace(Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069]"), "")
            .trim()
            .trimEnd('.', ',', '!', ';', ':', ')', ']', '}', '>', '"', '\'', '،', '؟', '؛')
            .trimStart('(', '[', '{', '<', '"', '\'')
    }

    /**
     * Extracts all valid HTTP/HTTPS URLs from any text blob (e.g. copied share text with captions,
     * hashtags, Arabic text, emojis), cleans and normalizes them.
     */
    fun extractAndNormalizeUrls(input: String, firstMatchOnly: Boolean = false): List<String> {
        if (input.isBlank()) return emptyList()
        val matcher = URL_REGEX.matcher(input)
        val list = mutableListOf<String>()

        while (matcher.find()) {
            val raw = matcher.group(1).orEmpty()
            val normalized = normalizeUrl(raw)
            if (normalized.isNotBlank()) {
                list.add(normalized)
                if (firstMatchOnly) break
            }
        }
        return list
    }

    /**
     * Normalizes a social media URL into a clean canonical format that yt-dlp extractors can handle natively.
     */
    fun normalizeUrl(rawUrl: String): String {
        var url = stripBidiAndPunctuation(rawUrl)
        if (url.isBlank()) return url
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            if (url.contains('.') && url.contains('/')) {
                url = "https://$url"
            } else {
                return url
            }
        }

        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: "https"
            val host = uri.host?.lowercase() ?: return cleanTrackingQueryParamsFallback(url)
            var path = uri.path ?: ""
            val rawQuery = uri.rawQuery

            // 1. Instagram Normalization
            if (host.contains("instagram.com") || host == "instagr.am" || host.contains("ddinstagram.com")) {
                path = path.replace("/share/reel/", "/reel/")
                    .replace("/share/p/", "/p/")
                    .replace("/reels/", "/reel/")
                val canonicalHost = "www.instagram.com"
                val cleanQuery = cleanQueryString(rawQuery)
                val queryPart = if (cleanQuery.isNotEmpty()) "?$cleanQuery" else ""
                return "$scheme://$canonicalHost$path$queryPart"
            }

            // 2. Facebook Normalization
            if (host.contains("facebook.com") || host == "fb.watch" || host == "fb.com" || host.contains("fb.me")) {
                val canonicalHost = if (host == "fb.watch") "fb.watch" else "www.facebook.com"
                val cleanQuery = cleanQueryString(rawQuery)
                val queryPart = if (cleanQuery.isNotEmpty()) "?$cleanQuery" else ""
                return "$scheme://$canonicalHost$path$queryPart"
            }

            // 3. TikTok Normalization
            if (host.contains("tiktok.com")) {
                val cleanQuery = cleanQueryString(rawQuery)
                val queryPart = if (cleanQuery.isNotEmpty()) "?$cleanQuery" else ""
                return "$scheme://$host$path$queryPart"
            }

            // 4. Twitter / X Normalization (handles vxtwitter/fxtwitter/fixupx mirror links too)
            if (host == "x.com" || host.contains("twitter.com") || host == "vxtwitter.com" || host == "fxtwitter.com" || host == "fixupx.com" || host == "twittpr.com") {
                val cleanQuery = cleanQueryString(rawQuery)
                val queryPart = if (cleanQuery.isNotEmpty()) "?$cleanQuery" else ""
                return "$scheme://x.com$path$queryPart"
            }

            // 5. Threads Normalization (supports both threads.net and threads.com)
            if (host.contains("threads.net") || host.contains("threads.com")) {
                val cleanQuery = cleanQueryString(rawQuery)
                val queryPart = if (cleanQuery.isNotEmpty()) "?$cleanQuery" else ""
                return "$scheme://www.threads.net$path$queryPart"
            }

            // 6. YouTube Normalization (preserve music.youtube.com & ?t= timestamp)
            if (host.contains("youtube.com") || host == "youtu.be") {
                val cleanQuery =
                    cleanQueryString(
                        rawQuery,
                        stripListParam = false,
                        preserveTimestampParam = true,
                    )
                val queryPart = if (cleanQuery.isNotEmpty()) "?$cleanQuery" else ""
                val canonicalHost = when {
                    host == "youtu.be" -> "youtu.be"
                    host == "music.youtube.com" -> "music.youtube.com"
                    else -> "www.youtube.com"
                }
                return "$scheme://$canonicalHost$path$queryPart"
            }

            // 7. Generic cleaning (preserve ?t= on video hosts like twitch.tv / vimeo.com)
            val preserveTimestamp = host.contains("twitch.tv") || host.contains("vimeo.com")
            val cleanQuery = cleanQueryString(rawQuery, preserveTimestampParam = preserveTimestamp)
            val queryPart = if (cleanQuery.isNotEmpty()) "?$cleanQuery" else ""
            "$scheme://$host$path$queryPart"
        } catch (e: Exception) {
            Log.w(TAG, "URI parsing failed for $url, falling back to regex cleaner: ${e.message}")
            cleanTrackingQueryParamsFallback(url)
        }
    }

    private fun cleanQueryString(
        rawQuery: String?,
        stripListParam: Boolean = false,
        preserveTimestampParam: Boolean = false,
    ): String {
        if (rawQuery.isNullOrBlank()) return ""
        return rawQuery.split("&")
            .filter { param ->
                if (param.isBlank()) return@filter false
                val key = param.substringBefore("=").lowercase().trim()
                if (stripListParam && (key == "list" || key == "index" || key == "pp")) return@filter false
                if (preserveTimestampParam && key == "t") return@filter true
                key !in TRACKING_PARAMS && !key.startsWith("utm_")
            }
            .joinToString("&")
    }

    private fun cleanTrackingQueryParamsFallback(url: String): String {
        val qIndex = url.indexOf('?')
        if (qIndex == -1) return url
        val base = url.substring(0, qIndex)
        val query = url.substring(qIndex + 1)
        val cleanQuery = cleanQueryString(query)
        return if (cleanQuery.isNotEmpty()) "$base?$cleanQuery" else base
    }
}
