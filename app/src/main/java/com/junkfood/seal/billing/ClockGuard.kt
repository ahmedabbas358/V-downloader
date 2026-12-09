package com.junkfood.seal.billing

/**
 * Evaluates subscription expiry, offline grace window (72h), and monotonic clock integrity
 * to prevent device clock rollback exploits.
 */
object ClockGuard {

    const val DEFAULT_OFFLINE_GRACE_MS: Long = 72L * 60L * 60L * 1000L
    const val CLOCK_ROLLBACK_TOLERANCE_MS: Long = 5L * 60L * 1000L

    sealed interface ValidationStatus {
        data class Valid(val inOfflineGrace: Boolean) : ValidationStatus

        data class ClockTampered(val reason: String) : ValidationStatus

        data object Expired : ValidationStatus

        data object GraceExpiredNeedsOnlineCheck : ValidationStatus
    }

    fun evaluate(
        record: EntitlementRecord,
        nowWallMs: Long,
        nowElapsedMs: Long,
        offlineGraceMs: Long = DEFAULT_OFFLINE_GRACE_MS,
    ): ValidationStatus {
        // 1. Detect backward wall clock tampering
        if (nowWallMs + CLOCK_ROLLBACK_TOLERANCE_MS < record.verifiedAtWallMs) {
            return ValidationStatus.ClockTampered("Device clock moved backwards past last verified time")
        }

        // 2. If device has not rebooted (monotonic elapsed advanced), ensure wall clock did not lag behind elapsed
        val elapsedDelta = nowElapsedMs - record.verifiedAtElapsedMs
        if (elapsedDelta > 0L) {
            val wallDelta = nowWallMs - record.verifiedAtWallMs
            if (wallDelta + CLOCK_ROLLBACK_TOLERANCE_MS < elapsedDelta) {
                return ValidationStatus.ClockTampered("Wall clock lags behind monotonic uptime")
            }
        }

        // 3. Lifetime purchases verified cryptographically never expire
        if (record.isLifetime) {
            return ValidationStatus.Valid(inOfflineGrace = false)
        }

        // 4. Subscription expiry check
        val expiresAt = record.expiresAtWallMs
        if (expiresAt != null && nowWallMs > expiresAt) {
            return ValidationStatus.Expired
        }

        // 5. Offline grace check since last authoritative verification
        val elapsedSinceVerify = (nowWallMs - record.verifiedAtWallMs).coerceAtLeast(0L)
        if (elapsedSinceVerify > offlineGraceMs) {
            return ValidationStatus.GraceExpiredNeedsOnlineCheck
        }

        return ValidationStatus.Valid(inOfflineGrace = elapsedSinceVerify > 60L * 60L * 1000L)
    }
}
