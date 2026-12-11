package com.junkfood.seal.billing

import android.app.Activity
import android.os.SystemClock
import com.junkfood.seal.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object BillingProductsCatalog {
    /**
     * Multi-tier Plus (1080p) + Pro (4K & All Studio Tools) catalog without Lifetime.
     */
    fun defaultReferenceProducts(): List<BillingProduct> =
        listOf(
            BillingProduct(
                productId = ProProductId.PRO_YEARLY,
                isSubscription = true,
                formattedPrice = "$19.99",
                billingPeriodLabel = "/yr",
                hasFreeTrial = true,
                trialLabel = "7d",
                isBestValue = true,
                isStoreBacked = false,
                tier = PlanTier.PRO,
            ),
            BillingProduct(
                productId = ProProductId.PLUS_YEARLY,
                isSubscription = true,
                formattedPrice = "$9.99",
                billingPeriodLabel = "/yr",
                hasFreeTrial = false,
                isBestValue = false,
                isStoreBacked = false,
                tier = PlanTier.PLUS,
            ),
            BillingProduct(
                productId = ProProductId.PRO_MONTHLY,
                isSubscription = true,
                formattedPrice = "$2.99",
                billingPeriodLabel = "/mo",
                hasFreeTrial = false,
                isBestValue = false,
                isStoreBacked = false,
                tier = PlanTier.PRO,
            ),
        )
}

/**
 * Distribution-safe billing gateway for non-Play builds (`generic`, `githubPreview`, `fdroid`).
 * Contains zero proprietary Google Play Services dependencies and verifies signed `VDL1`
 * asymmetric ECDSA P-256 license keys locally.
 */
class DirectLicenseBillingGateway(
    override val channel: BillingChannel,
    private val integrityBinding: IntegrityBinding,
    private val publicKeySpkiBase64: String = BuildConfig.LICENSE_PUBLIC_KEY_SPKI_B64,
    private val onRecordVerified: suspend (EntitlementRecord) -> Unit,
) : BillingGateway {

    private val mutableProducts = MutableStateFlow(BillingProductsCatalog.defaultReferenceProducts())
    override val productsFlow: StateFlow<List<BillingProduct>> = mutableProducts.asStateFlow()

    private val mutableConnected = MutableStateFlow(true)
    override val isConnectedFlow: StateFlow<Boolean> = mutableConnected.asStateFlow()

    override fun startConnection() {
        mutableConnected.value = true
    }

    override suspend fun refreshCatalog() {
        mutableProducts.value = BillingProductsCatalog.defaultReferenceProducts()
    }

    override suspend fun queryAndSyncPurchases(): Result<EntitlementRecord?> = Result.success(null)

    override suspend fun launchPurchase(activity: Activity, productId: String): PurchaseOutcome =
        PurchaseOutcome.Unavailable("Direct builds use cryptographically signed VDL1 license keys")

    override suspend fun activateSignedLicense(licenseKey: String): PurchaseOutcome {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        return when (
            val verification =
                OfflineLicenseVerifier.verify(
                    licenseToken = licenseKey,
                    publicKeySpkiBase64 = publicKeySpkiBase64,
                    expectedPackageName = integrityBinding.packageName,
                    nowWallMs = nowWall,
                )
        ) {
            is LicenseVerificationResult.Valid -> {
                val payload = verification.payload
                val record =
                    EntitlementRecord(
                        productId = payload.productId,
                        source = EntitlementSource.DIRECT_SIGNED_LICENSE,
                        isLifetime = payload.isLifetime,
                        purchaseTokenHash =
                            AppIntegrityVerifier.sha256Hex(payload.licenseId.toByteArray(Charsets.UTF_8)),
                        orderIdMasked = payload.licenseId.takeLast(8),
                        verifiedAtWallMs = nowWall,
                        verifiedAtElapsedMs = nowElapsed,
                        expiresAtWallMs = payload.expiresAtMs,
                        packageName = integrityBinding.packageName,
                        signingCertSha256 = integrityBinding.signingCertSha256,
                    )
                onRecordVerified(record)
                PurchaseOutcome.Activated(payload.productId)
            }
            is LicenseVerificationResult.Invalid ->
                PurchaseOutcome.Failed(
                    BillingErrorSanitizer.sanitizeUserMessage(
                        verification.reason,
                        "License key could not be verified",
                    )
                )
        }
    }

    override fun endConnection() {
        mutableConnected.value = false
    }
}
