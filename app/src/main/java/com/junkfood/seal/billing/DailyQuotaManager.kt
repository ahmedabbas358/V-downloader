package com.junkfood.seal.billing

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class QuotaResource {
    DOWNLOAD,
    SUBTITLE,
    PLAYLIST_ITEM,
    MEDIA_TRIM,
}

@Serializable
data class DailyQuotaSnapshot(
    val dayIndex: Long = 0L,
    val downloadsUsed: Int = 0,
    val subtitlesUsed: Int = 0,
    val playlistItemsUsed: Int = 0,
    val trimsUsed: Int = 0,
    val lastWallMs: Long = 0L,
    val lastElapsedMs: Long = 0L,
    val clockTampered: Boolean = false,
) {
    fun usedFor(resource: QuotaResource): Int =
        when (resource) {
            QuotaResource.DOWNLOAD -> downloadsUsed
            QuotaResource.SUBTITLE -> subtitlesUsed
            QuotaResource.PLAYLIST_ITEM -> playlistItemsUsed
            QuotaResource.MEDIA_TRIM -> trimsUsed
        }
}

/**
 * Anti-tamper daily quota evaluator paired with monotonic elapsed-time rollback detection.
 * Prevents bypassing daily limits by rolling device wall clock backwards or forwards repeatedly.
 */
object DailyQuotaEngine {
    const val DAY_MS: Long = 86_400_000L
    const val CLOCK_ROLLBACK_TOLERANCE_MS: Long = ClockGuard.CLOCK_ROLLBACK_TOLERANCE_MS

    sealed interface QuotaDecision {
        data class Allowed(val used: Int, val limit: Int, val remaining: Int) : QuotaDecision

        data class Exceeded(
            val resource: QuotaResource,
            val used: Int,
            val limit: Int,
            val tier: PlanTier,
        ) : QuotaDecision

        data class ClockTampered(val reason: String) : QuotaDecision
    }

    /**
     * Normalizes snapshot for current timestamp; resets daily counters ONLY when day advances
     * forward legitimately without clock rollback.
     */
    fun rollDayIfValid(
        snapshot: DailyQuotaSnapshot,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): DailyQuotaSnapshot {
        val currentDay = (nowWallMs / DAY_MS).coerceAtLeast(0L)
        if (snapshot.lastWallMs == 0L) {
            return snapshot.copy(
                dayIndex = currentDay,
                lastWallMs = nowWallMs,
                lastElapsedMs = nowElapsedMs,
                clockTampered = false,
            )
        }

        // Detect backward wall clock tampering
        if (nowWallMs + CLOCK_ROLLBACK_TOLERANCE_MS < snapshot.lastWallMs) {
            return snapshot.copy(clockTampered = true)
        }

        // Detect monotonic lag (wall clock frozen while uptime advanced)
        val elapsedDelta = nowElapsedMs - snapshot.lastElapsedMs
        if (elapsedDelta > 0L) {
            val wallDelta = nowWallMs - snapshot.lastWallMs
            if (wallDelta + CLOCK_ROLLBACK_TOLERANCE_MS < elapsedDelta) {
                return snapshot.copy(clockTampered = true)
            }
        }

        // Legitimate forward day boundary -> reset daily counters cleanly
        if (currentDay > snapshot.dayIndex) {
            return DailyQuotaSnapshot(
                dayIndex = currentDay,
                downloadsUsed = 0,
                subtitlesUsed = 0,
                playlistItemsUsed = 0,
                trimsUsed = 0,
                lastWallMs = nowWallMs,
                lastElapsedMs = nowElapsedMs,
                clockTampered = false,
            )
        }

        return snapshot.copy(
            lastWallMs = maxOf(snapshot.lastWallMs, nowWallMs),
            lastElapsedMs = maxOf(snapshot.lastElapsedMs, nowElapsedMs),
            clockTampered = false,
        )
    }

    fun evaluateAndConsume(
        snapshot: DailyQuotaSnapshot,
        resource: QuotaResource,
        amount: Int = 1,
        limits: TierLimits,
        tier: PlanTier,
        nowWallMs: Long,
        nowElapsedMs: Long,
        consume: Boolean = true,
    ): Pair<QuotaDecision, DailyQuotaSnapshot> {
        val safeAmount = amount.coerceAtLeast(1)
        val normalized = rollDayIfValid(snapshot, nowWallMs, nowElapsedMs)
        if (normalized.clockTampered) {
            return QuotaDecision.ClockTampered("Device clock rollback detected; daily reset frozen") to
                normalized
        }

        val limit = limitForResource(limits, resource)
        if (limit == Int.MAX_VALUE) {
            return QuotaDecision.Allowed(used = 0, limit = limit, remaining = Int.MAX_VALUE) to
                normalized
        }

        val used = normalized.usedFor(resource)
        if (used + safeAmount > limit) {
            return QuotaDecision.Exceeded(resource = resource, used = used, limit = limit, tier = tier) to
                normalized
        }

        if (!consume) {
            return QuotaDecision.Allowed(
                used = used,
                limit = limit,
                remaining = (limit - used).coerceAtLeast(0),
            ) to normalized
        }

        val updated =
            when (resource) {
                QuotaResource.DOWNLOAD -> normalized.copy(downloadsUsed = used + safeAmount)
                QuotaResource.SUBTITLE -> normalized.copy(subtitlesUsed = used + safeAmount)
                QuotaResource.PLAYLIST_ITEM ->
                    normalized.copy(playlistItemsUsed = used + safeAmount)
                QuotaResource.MEDIA_TRIM -> normalized.copy(trimsUsed = used + safeAmount)
            }
        val newUsed = updated.usedFor(resource)
        return QuotaDecision.Allowed(
            used = newUsed,
            limit = limit,
            remaining = (limit - newUsed).coerceAtLeast(0),
        ) to updated
    }

    fun limitForResource(limits: TierLimits, resource: QuotaResource): Int =
        when (resource) {
            QuotaResource.DOWNLOAD -> limits.dailyDownloadsLimit
            QuotaResource.SUBTITLE -> limits.dailySubtitlesLimit
            QuotaResource.PLAYLIST_ITEM -> limits.dailyPlaylistItemsLimit
            QuotaResource.MEDIA_TRIM -> limits.dailyTrimsLimit
        }
}

/**
 * Hardware-encrypted AEAD persistence for [DailyQuotaSnapshot].
 * Any file modification or AAD mismatch triggers immediate verification failure and counter preservation.
 */
class DailyQuotaVault(
    private val quotaFile: File,
    private val cipher: VaultCipher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun read(aad: ByteArray): DailyQuotaSnapshot {
        if (!quotaFile.exists() || !quotaFile.isFile) return DailyQuotaSnapshot()
        return runCatching {
            val plaintext = cipher.decrypt(quotaFile.readBytes(), aad)
            json.decodeFromString<DailyQuotaSnapshot>(plaintext.toString(Charsets.UTF_8))
        }.getOrElse {
            // If someone tampered with the quota file, fail closed by setting maxed-out counters for today
            DailyQuotaSnapshot(
                downloadsUsed = 9999,
                subtitlesUsed = 9999,
                playlistItemsUsed = 9999,
                trimsUsed = 9999,
                clockTampered = true,
            )
        }
    }

    @Synchronized
    fun write(snapshot: DailyQuotaSnapshot, aad: ByteArray): Result<Unit> = runCatching {
        quotaFile.parentFile?.mkdirs()
        val plaintext = json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
        val sealed = cipher.encrypt(plaintext, aad)
        val tmp = File(quotaFile.parentFile, "${quotaFile.name}.tmp")
        tmp.writeBytes(sealed)
        if (quotaFile.exists()) quotaFile.delete()
        if (!tmp.renameTo(quotaFile)) {
            tmp.copyTo(quotaFile, overwrite = true)
            tmp.delete()
        }
    }
}
