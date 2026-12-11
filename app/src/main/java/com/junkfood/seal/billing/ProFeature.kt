package com.junkfood.seal.billing

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/**
 * Subscription tiers (Lifetime intentionally removed in favor of sustainable Plus & Pro plans).
 * - [FREE]: Max 720p + strict daily quotas (4 downloads/day, 3 subs/day, 1x concurrency)
 * - [PLUS]: Max 1080p Full HD + expanded daily quotas (25 downloads/day, 3x concurrency)
 * - [PRO]: 4K/2K Ultra HD + Power fair-use quotas (150+/day, 8x concurrency, all Studio tools)
 */
enum class PlanTier {
    FREE,
    PLUS,
    PRO,
}

@Serializable
data class TierLimits(
    val maxVideoHeight: Int,
    val dailyDownloadsLimit: Int,
    val dailySubtitlesLimit: Int,
    val dailyPlaylistItemsLimit: Int,
    val dailyTrimsLimit: Int,
    val maxConcurrentDownloads: Int,
) {
    companion object {
        val FREE_DEFAULT =
            TierLimits(
                maxVideoHeight = 720,
                dailyDownloadsLimit = 4,
                dailySubtitlesLimit = 3,
                dailyPlaylistItemsLimit = 5,
                dailyTrimsLimit = 1,
                maxConcurrentDownloads = 1,
            )

        val PLUS_DEFAULT =
            TierLimits(
                maxVideoHeight = 1080,
                dailyDownloadsLimit = 25,
                dailySubtitlesLimit = 20,
                dailyPlaylistItemsLimit = 50,
                dailyTrimsLimit = 10,
                maxConcurrentDownloads = 3,
            )

        val PRO_DEFAULT =
            TierLimits(
                maxVideoHeight = 4320,
                dailyDownloadsLimit = 150,
                dailySubtitlesLimit = 150,
                dailyPlaylistItemsLimit = 500,
                dailyTrimsLimit = 100,
                maxConcurrentDownloads = 8,
            )

        val UNRESTRICTED =
            TierLimits(
                maxVideoHeight = Int.MAX_VALUE,
                dailyDownloadsLimit = Int.MAX_VALUE,
                dailySubtitlesLimit = Int.MAX_VALUE,
                dailyPlaylistItemsLimit = Int.MAX_VALUE,
                dailyTrimsLimit = Int.MAX_VALUE,
                maxConcurrentDownloads = 10,
            )
    }
}

/**
 * Product SKUs matching Google Play Console & Direct License catalog.
 * No Lifetime SKU is sold; instead users choose Plus (1080p) or Pro (4K + All Tools).
 */
object ProProductId {
    const val PLUS_MONTHLY = "vdownloader_plus_monthly"
    const val PLUS_YEARLY = "vdownloader_plus_yearly"
    const val PRO_MONTHLY = "vdownloader_pro_monthly"
    const val PRO_YEARLY = "vdownloader_pro_yearly"

    // Backward-compatible aliases so existing billing/test references resolve cleanly
    const val MONTHLY = PRO_MONTHLY
    const val YEARLY = PRO_YEARLY

    val SUBSCRIPTION_IDS: List<String> =
        listOf(PRO_YEARLY, PLUS_YEARLY, PRO_MONTHLY, PLUS_MONTHLY)
    val ONE_TIME_IDS: List<String> = emptyList()
    val ALL_IDS: List<String> = SUBSCRIPTION_IDS

    fun tierForProductId(productId: String): PlanTier =
        when (productId) {
            PLUS_MONTHLY, PLUS_YEARLY -> PlanTier.PLUS
            PRO_MONTHLY, PRO_YEARLY -> PlanTier.PRO
            else -> PlanTier.PRO
        }
}

enum class BillingChannel {
    PLAY,
    DIRECT,
    FOSS;

    companion object {
        fun fromBuildConfig(value: String): BillingChannel =
            when (value.uppercase()) {
                "PLAY" -> PLAY
                "FOSS" -> FOSS
                else -> DIRECT
            }
    }
}

enum class ProFeature(val minimumTier: PlanTier) {
    FULL_HD_1080(PlanTier.PLUS),
    ULTRA_HD_4K(PlanTier.PRO),
    SMART_PLAYLIST_SYNC(PlanTier.PLUS),
    UNLIMITED_CONCURRENCY(PlanTier.PRO),
    PRO_SUBTITLE_SUITE(PlanTier.PRO),
    CINEMA_THEMES(PlanTier.PRO),
    MEDIA_TRIMMER(PlanTier.PRO),
    CUSTOM_COMMANDS(PlanTier.PRO),
}

@Serializable
enum class EntitlementSource {
    NONE,
    PLAY_BILLING_LOCAL,
    PLAY_BILLING_SERVER_VERIFIED,
    DIRECT_SIGNED_LICENSE,
    SERVER_SUBSCRIPTION_SYNC,
    ADMIN_VIP_GRANT,
}

@Serializable
data class EntitlementRecord(
    val productId: String,
    val source: EntitlementSource,
    val isLifetime: Boolean,
    val purchaseTokenHash: String,
    val orderIdMasked: String,
    val verifiedAtWallMs: Long,
    val verifiedAtElapsedMs: Long,
    val expiresAtWallMs: Long?,
    val packageName: String,
    val signingCertSha256: String,
    val allowedFeatures: List<String> = emptyList(),
)

sealed interface EntitlementState {
    data object Free : EntitlementState

    data object VerificationPending : EntitlementState

    data class Pro(
        val productId: String,
        val source: EntitlementSource,
        val isLifetime: Boolean,
        val verifiedAtMs: Long,
        val expiresAtMs: Long?,
        val isInOfflineGrace: Boolean = false,
        val orderIdMasked: String = "",
        val allowedFeatures: List<String> = emptyList(),
        val tier: PlanTier = ProProductId.tierForProductId(productId),
    ) : EntitlementState

    data class Revoked(val reason: String) : EntitlementState
}

data class BillingProduct(
    val productId: String,
    val isSubscription: Boolean,
    val formattedPrice: String,
    val billingPeriodLabel: String = "",
    val hasFreeTrial: Boolean = false,
    val trialLabel: String = "",
    val isBestValue: Boolean = false,
    val isStoreBacked: Boolean = false,
    val tier: PlanTier = ProProductId.tierForProductId(productId),
)

sealed interface PurchaseOutcome {
    data object Launched : PurchaseOutcome

    data object Pending : PurchaseOutcome

    data class Activated(val productId: String) : PurchaseOutcome

    data object Canceled : PurchaseOutcome

    data class Unavailable(val message: String) : PurchaseOutcome

    data class Failed(val message: String) : PurchaseOutcome
}

sealed interface BillingNoticeEvent {
    data class PurchaseActivated(
        val productId: String,
        val tier: PlanTier,
        val viaVipGrant: Boolean = false,
    ) : BillingNoticeEvent

    data object PurchasePending : BillingNoticeEvent

    data object PurchaseCanceled : BillingNoticeEvent

    data class PurchaseUnavailable(val reason: String) : BillingNoticeEvent

    data class PurchaseFailed(val reason: String) : BillingNoticeEvent

    data class EntitlementRevoked(val reason: String) : BillingNoticeEvent
}

interface BillingGatewayCallback {
    fun onRecordVerified(record: EntitlementRecord)

    fun onPurchasePending()

    fun onEntitlementRevoked(reason: String)

    fun onPurchaseCanceled() {}

    fun onPurchaseFailed(reason: String) {}
}

interface BillingGateway {
    val channel: BillingChannel
    val productsFlow: StateFlow<List<BillingProduct>>
    val isConnectedFlow: StateFlow<Boolean>

    fun startConnection()

    suspend fun refreshCatalog()

    suspend fun queryAndSyncPurchases(): Result<EntitlementRecord?>

    suspend fun launchPurchase(activity: Activity, productId: String): PurchaseOutcome

    suspend fun activateSignedLicense(licenseKey: String): PurchaseOutcome =
        PurchaseOutcome.Unavailable("License keys are not supported on this distribution channel")

    fun endConnection()
}
