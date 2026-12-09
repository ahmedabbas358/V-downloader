package com.junkfood.seal.billing

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/**
 * Product SKUs matching Google Play Console & Direct License catalog.
 */
object ProProductId {
    const val MONTHLY = "vdownloader_pro_monthly"
    const val YEARLY = "vdownloader_pro_yearly"
    const val LIFETIME = "vdownloader_pro_lifetime"

    val SUBSCRIPTION_IDS: List<String> = listOf(MONTHLY, YEARLY)
    val ONE_TIME_IDS: List<String> = listOf(LIFETIME)
    val ALL_IDS: List<String> = SUBSCRIPTION_IDS + ONE_TIME_IDS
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

enum class ProFeature {
    ULTRA_HD_4K,
    SMART_PLAYLIST_SYNC,
    UNLIMITED_CONCURRENCY,
    PRO_SUBTITLE_SUITE,
    CINEMA_THEMES,
    MEDIA_TRIMMER,
    CUSTOM_COMMANDS,
}

@Serializable
enum class EntitlementSource {
    NONE,
    PLAY_BILLING_LOCAL,
    PLAY_BILLING_SERVER_VERIFIED,
    DIRECT_SIGNED_LICENSE,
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
)

sealed interface PurchaseOutcome {
    data object Launched : PurchaseOutcome

    data object Pending : PurchaseOutcome

    data class Activated(val productId: String) : PurchaseOutcome

    data object Canceled : PurchaseOutcome

    data class Unavailable(val message: String) : PurchaseOutcome

    data class Failed(val message: String) : PurchaseOutcome
}

interface BillingGatewayCallback {
    fun onRecordVerified(record: EntitlementRecord)

    fun onPurchasePending()

    fun onEntitlementRevoked(reason: String)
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
