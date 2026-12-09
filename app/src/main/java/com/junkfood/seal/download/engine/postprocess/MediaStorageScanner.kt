package com.junkfood.seal.download.engine.postprocess

import android.media.MediaScannerConnection
import android.util.Log
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.download.engine.resilience.FileCollisionResolver
import com.junkfood.seal.util.FileUtil
import java.io.File

/**
 * MediaStorageScanner
 *
 * Scans the download directory for files that match a completed download task,
 * registers them with the Android MediaStore, and returns the matched file paths.
 *
 * Design Principles:
 * - Sort matches by lastModified descending to always prefer the newest file.
 * - For generic titles (social media), rely exclusively on Video ID matching.
 * - Fallback to recently modified files (configurable window) if no name match found.
 * - Properly filter subtitle files from video/audio files.
 *
 * FIX: Added configurable [windowMinutes] for the "recent file" fallback (default 10 min
 *      instead of 5 min) to correctly pick up files from slow/large downloads.
 */
object MediaStorageScanner {

    private const val TAG = "MediaStorageScanner"

    /** Regex patterns */
    private val SUBTITLE_REGEX = Regex("(?i)\\.(lrc|vtt|srt|ass|json3|srv\\d?|ttml|sub|ssa)$")
    private val THUMBNAIL_REGEX = Regex("(?i)\\.(jpe?g|png|webp|bmp)$")
    private val AUDIO_REGEX = Regex("(?i)\\.(mp3|aac|opus|m4a|ogg|flac|wav)$")

    /**
     * Scans the download directory for files matching the completed download.
     *
     * @param title          The video/subtitle title
     * @param downloadDir    The directory where files were downloaded
     * @param isSubtitleOnly Whether this was a subtitle-only download
     * @param videoId        Optional video ID for precise matching
     * @param windowMinutes  How many minutes back to look for recently modified files (fallback)
     * @return List of matched file paths, sorted newest-first
     */
    fun scanAndRegister(
        title: String,
        downloadDir: String,
        isSubtitleOnly: Boolean = false,
        videoId: String? = null,
        windowMinutes: Int = 10,
        downloadStartTime: Long? = null,
    ): List<String> {
        val cleanTitleStr = title
            .removePrefix("[Subtitle] ")
            .replace(Regex("^(\\d+\\s*-\\s*|#\\d+\\s*)"), "")
            .trim()
        val rawCleaned = FileUtil.cleanFileName(title.removePrefix("[Subtitle] "))
        val cleanedTitle = FileUtil.cleanFileName(cleanTitleStr)
        val normalizedTitle = cleanTitleStr.lowercase(java.util.Locale.US)
            .replace(Regex("[^a-z0-9\\u0600-\\u06FF\\s]"), "").trim()
        val titleWords = normalizedTitle.split("\\s+".toRegex()).filter { it.length >= 2 }
        val effectiveCutoff = downloadStartTime ?: (System.currentTimeMillis() - (windowMinutes * 60 * 1000L))

        val isGeneric = FileCollisionResolver.isGenericTitle(title)

        val targetDir = File(downloadDir)
        if (!targetDir.exists()) return emptyList()

        // Collect all candidate files
        val allFiles = targetDir.walkTopDown()
            .filter { file ->
                file.isFile &&
                !file.name.endsWith(".part", ignoreCase = true) &&
                !file.name.endsWith(".ytdl", ignoreCase = true) &&
                !file.name.endsWith(".tmp", ignoreCase = true) &&
                file.length() > (if (isSubtitleOnly) 5L else 512L)
            }
            .toList()

        // 1. Primary matching
        val matchedFiles = allFiles.filter { file ->
            val name = file.name
            val path = file.absolutePath
            val normalizedName = name.lowercase(java.util.Locale.US)
                .replace(Regex("[^a-z0-9\\u0600-\\u06FF\\s]"), "").trim()

            val isSubFile = SUBTITLE_REGEX.containsMatchIn(name)
            if (isSubtitleOnly && !isSubFile) return@filter false
            if (!isSubtitleOnly && isSubFile) return@filter false

            var isMatch = false

            // Match by Video ID (highest confidence, always works)
            if (!videoId.isNullOrBlank() && videoId.length >= 4 &&
                (name.contains(videoId) || path.contains(videoId))) {
                isMatch = true
            }

            // Match by title (ONLY if not generic)
            if (!isMatch && !isGeneric) {
                if ((cleanedTitle.length >= 4 && (path.contains(cleanTitleStr) || name.contains(cleanedTitle))) ||
                    (rawCleaned.length >= 4 && (path.contains(rawCleaned) || name.contains(rawCleaned)))) {
                    isMatch = true
                }
            } else if (!isMatch && isGeneric && file.lastModified() >= effectiveCutoff) {
                // For generic titles (social media), only match files downloaded during this task session
                if (cleanedTitle.length >= 4 && (name.contains(cleanedTitle) || path.contains(cleanTitleStr))) {
                    isMatch = true
                }
            }

            // Match by normalized words (ONLY for non-generic titles)
            if (!isMatch && !isGeneric && titleWords.size >= 2) {
                val matchedCount = titleWords.count { normalizedName.contains(it) }
                if (matchedCount >= (titleWords.size * 0.8).toInt().coerceAtLeast(2)) {
                    isMatch = true
                }
            }

            isMatch
        }
        .sortedByDescending { it.lastModified() }
        .map { it.absolutePath }
        .toMutableList()

        // 2. Fallback: recently modified files within the current download session (excluding files stamped for another videoId)
        if (matchedFiles.isEmpty()) {
            Log.w(TAG, "No title/ID match for '$title'. Falling back to files modified after cutoff ($effectiveCutoff).")
            val recentlyModified = allFiles.filter { file ->
                val name = file.name
                val embeddedId = Regex("""\[([a-zA-Z0-9_-]{6,})]""").find(name)?.groupValues?.get(1)
                val belongsToOtherVideo =
                    !videoId.isNullOrBlank() &&
                        videoId.length >= 6 &&
                        !embeddedId.isNullOrBlank() &&
                        !embeddedId.equals(videoId, ignoreCase = true)
                val isSubFile = SUBTITLE_REGEX.containsMatchIn(name)
                val typeMatches = if (isSubtitleOnly) isSubFile
                    else !isSubFile && !THUMBNAIL_REGEX.containsMatchIn(name)
                !belongsToOtherVideo && typeMatches && file.lastModified() >= effectiveCutoff
            }
            .sortedByDescending { it.lastModified() }
            .map { it.absolutePath }

            matchedFiles.addAll(recentlyModified)
            if (recentlyModified.isNotEmpty()) {
                Log.d(TAG, "Fallback found ${recentlyModified.size} recent file(s)")
            }
        }

        // 3. Register with MediaStore
        if (matchedFiles.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(
                    context,
                    matchedFiles.toTypedArray(),
                    null,
                    null
                )
            } catch (e: Exception) {
                Log.e(TAG, "MediaScannerConnection error: ${e.message}")
            }
        }

        // 4. Remove thumbnails/subtitles from non-subtitle results
        matchedFiles.removeAll {
            THUMBNAIL_REGEX.containsMatchIn(it) ||
            (!isSubtitleOnly && SUBTITLE_REGEX.containsMatchIn(it))
        }

        // 5. Final sort: newest first
        matchedFiles.sortByDescending { File(it).lastModified() }

        Log.d(TAG, "scanAndRegister: found ${matchedFiles.size} file(s) for '$title' in '$downloadDir'")
        return matchedFiles
    }

    /**
     * Convenience: scan a single file and register it with MediaStore.
     */
    fun scanSingleFile(file: File) {
        if (!file.exists()) return
        try {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                null,
                null
            )
        } catch (e: Exception) {
            Log.e(TAG, "scanSingleFile error: ${e.message}")
        }
    }
}
