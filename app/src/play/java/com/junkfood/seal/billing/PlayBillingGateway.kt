package com.junkfood.seal.billing

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.junkfood.seal.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Production Google Play Billing Library v7 gateway compiled ONLY in the `play` flavor.
 *
 * Security & Compliance Guarantees:
 * - Strictly honors Google Play Payments Policy (no external license key bypass).
 * - Never unlocks Pro on `PurchaseState.PENDING`.
 * - Acknowledges every verified purchase promptly (preventing 3-day auto-refund).
 * - Validates purchases against [ReceiptVerificationClient] when backend endpoint is configured.
 * - Binds `obfuscatedAccountId` to the installation cryptographic salt hash.
 */
class PlayBillingGateway(
    private val context: Context,
    private val integrityBinding: IntegrityBinding,
    private val installSaltHash: String,
    private val verificationClient: ReceiptVerificationClient,
    private val callback: BillingGatewayCallback,
) : BillingGateway {

    override val channel: BillingChannel = BillingChannel.PLAY

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val productDetailsCache = mutableMapOf<String, ProductDetails>()
    private var reconnectAttempt = 0

    private val mutableProducts = MutableStateFlow(BillingProductsCatalog.defaultReferenceProducts())
    override val productsFlow: StateFlow<List<BillingProduct>> = mutableProducts.asStateFlow()

    private val mutableConnected = MutableStateFlow(false)
    override val isConnectedFlow: StateFlow<Boolean> = mutableConnected.asStateFlow()

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    scope.launch {
                        purchases.forEach { purchase -> processPurchase(purchase) }
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                Log.d(TAG, "User canceled Play Billing flow")
            }
            else -> {
                Log.w(TAG, "Play Billing update error ${billingResult.responseCode}: ${billingResult.debugMessage}")
            }
        }
    }

    private val billingClient: BillingClient =
        BillingClient.newBuilder(context)
            .setListener(purchasesUpdatedListener)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .enablePrepaidPlans()
                    .build()
            )
            .build()

    override fun startConnection() {
        if (billingClient.isReady) {
            mutableConnected.value = true
            return
        }
        runCatching {
            billingClient.startConnection(
                object : BillingClientStateListener {
                    override fun onBillingSetupFinished(billingResult: BillingResult) {
                        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            reconnectAttempt = 0
                            mutableConnected.value = true
                            scope.launch {
                                refreshCatalog()
                                queryAndSyncPurchases()
                            }
                        } else {
                            mutableConnected.value = false
                            Log.w(TAG, "Play Billing setup failed: ${billingResult.debugMessage}")
                        }
                    }

                    override fun onBillingServiceDisconnected() {
                        mutableConnected.value = false
                        scheduleReconnect()
                    }
                }
            )
        }.onFailure { th ->
            Log.e(TAG, "Failed to start Play Billing connection", th)
            mutableConnected.value = false
        }
    }

    private fun scheduleReconnect() {
        if (reconnectAttempt >= MAX_RECONNECT_ATTEMPTS) return
        val backoffMs = (1_500L shl reconnectAttempt).coerceAtMost(30_000L)
        reconnectAttempt++
        scope.launch {
            delay(backoffMs)
            startConnection()
        }
    }

    override suspend fun refreshCatalog() {
        if (!billingClient.isReady) return
        val queried = mutableListOf<BillingProduct>()

        // 1. Subscriptions
        val subsParams =
            QueryProductDetailsParams.newBuilder()
                .setProductList(
                    ProProductId.SUBSCRIPTION_IDS.map { id ->
                        QueryProductDetailsParams.Product.newBuilder()
                            .setProductId(id)
                            .setProductType(BillingClient.ProductType.SUBS)
                            .build()
                    }
                )
                .build()
        val subsResult = runCatching { billingClient.queryProductDetails(subsParams) }.getOrNull()
        subsResult?.productDetailsList.orEmpty().forEach { details ->
            productDetailsCache[details.productId] = details
            val bestOffer = selectPreferredOffer(details)
            val phases = bestOffer?.pricingPhases?.pricingPhaseList.orEmpty()
            val paidPhase = phases.lastOrNull()
            val hasTrial = phases.any { it.priceAmountMicros == 0L }
            queried.add(
                BillingProduct(
                    productId = details.productId,
                    isSubscription = true,
                    formattedPrice = paidPhase?.formattedPrice.orEmpty(),
                    billingPeriodLabel = if (details.productId == ProProductId.YEARLY) "/yr" else "/mo",
                    hasFreeTrial = hasTrial,
                    trialLabel = if (hasTrial) "7d" else "",
                    isBestValue = details.productId == ProProductId.YEARLY,
                    isStoreBacked = true,
                )
            )
        }

        // 2. Lifetime One-Time In-App Product
        val inAppParams =
            QueryProductDetailsParams.newBuilder()
                .setProductList(
                    ProProductId.ONE_TIME_IDS.map { id ->
                        QueryProductDetailsParams.Product.newBuilder()
                            .setProductId(id)
                            .setProductType(BillingClient.ProductType.INAPP)
                            .build()
                    }
                )
                .build()
        val inAppResult = runCatching { billingClient.queryProductDetails(inAppParams) }.getOrNull()
        inAppResult?.productDetailsList.orEmpty().forEach { details ->
            productDetailsCache[details.productId] = details
            val price = details.oneTimePurchaseOfferDetails?.formattedPrice.orEmpty()
            queried.add(
                BillingProduct(
                    productId = details.productId,
                    isSubscription = false,
                    formattedPrice = price,
                    billingPeriodLabel = "",
                    hasFreeTrial = false,
                    isBestValue = false,
                    isStoreBacked = true,
                )
            )
        }

        if (queried.isNotEmpty()) {
            val ordered =
                listOf(ProProductId.YEARLY, ProProductId.MONTHLY, ProProductId.LIFETIME)
                    .mapNotNull { id -> queried.firstOrNull { it.productId == id } }
            mutableProducts.value = ordered
        }
    }

    override suspend fun queryAndSyncPurchases(): Result<EntitlementRecord?> = runCatching {
        if (!billingClient.isReady) return@runCatching null

        val subsPurchases =
            billingClient.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
            )
        val inAppPurchases =
            billingClient.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            )

        val allActive =
            (subsPurchases.purchasesList + inAppPurchases.purchasesList).filter { purchase ->
                purchase.products.any { it in ProProductId.ALL_IDS }
            }

        var latestRecord: EntitlementRecord? = null
        for (purchase in allActive) {
            val rec = processPurchase(purchase)
            if (rec != null) {
                latestRecord = rec
            }
        }
        latestRecord
    }

    override suspend fun launchPurchase(activity: Activity, productId: String): PurchaseOutcome {
        if (!billingClient.isReady) {
            startConnection()
            return PurchaseOutcome.Unavailable("Google Play Billing is connecting. Please try again.")
        }
        val details =
            productDetailsCache[productId]
                ?: run {
                    refreshCatalog()
                    productDetailsCache[productId]
                }
                ?: return PurchaseOutcome.Unavailable(
                    "Product '$productId' is not yet published in Google Play Console."
                )

        val productDetailsParamsBuilder =
            BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
        if (details.productType == BillingClient.ProductType.SUBS) {
            val offerToken =
                selectPreferredOffer(details)?.offerToken
                    ?: return PurchaseOutcome.Unavailable("No active subscription offer found")
            productDetailsParamsBuilder.setOfferToken(offerToken)
        }

        val flowParams =
            BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productDetailsParamsBuilder.build()))
                .setObfuscatedAccountId(installSaltHash.take(64))
                .build()

        val result =
            withContext(Dispatchers.Main) {
                billingClient.launchBillingFlow(activity, flowParams)
            }
        return when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> PurchaseOutcome.Launched
            BillingClient.BillingResponseCode.USER_CANCELED -> PurchaseOutcome.Canceled
            else -> PurchaseOutcome.Failed(result.debugMessage.ifBlank { "Billing error ${result.responseCode}" })
        }
    }

    private suspend fun processPurchase(purchase: Purchase): EntitlementRecord? {
        val productId = purchase.products.firstOrNull { it in ProProductId.ALL_IDS } ?: return null
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            callback.onPurchasePending()
            return null
        }
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) {
            return null
        }

        val isSubscription = productId in ProProductId.SUBSCRIPTION_IDS
        val serverOutcome =
            verificationClient.verifyPurchase(
                ReceiptVerificationRequest(
                    purchaseToken = purchase.purchaseToken,
                    productId = productId,
                    isSubscription = isSubscription,
                    packageName = integrityBinding.packageName,
                    signingCertSha256 = integrityBinding.signingCertSha256,
                    appVersionCode = BuildConfig.VERSION_CODE,
                    installIdHash = installSaltHash,
                )
            )

        val resolvedSource: EntitlementSource
        val resolvedIsLifetime: Boolean
        val resolvedExpiresAt: Long?

        when (serverOutcome) {
            is ReceiptVerificationOutcome.RejectedByServer -> {
                callback.onEntitlementRevoked(serverOutcome.reason)
                return null
            }
            is ReceiptVerificationOutcome.VerifiedByServer -> {
                resolvedSource = EntitlementSource.PLAY_BILLING_SERVER_VERIFIED
                resolvedIsLifetime = serverOutcome.isLifetime || !isSubscription
                resolvedExpiresAt = serverOutcome.expiresAtMs
            }
            is ReceiptVerificationOutcome.EndpointNotConfigured,
            is ReceiptVerificationOutcome.NetworkUnavailable -> {
                resolvedSource = EntitlementSource.PLAY_BILLING_LOCAL
                resolvedIsLifetime = !isSubscription
                resolvedExpiresAt =
                    if (!isSubscription) null
                    else System.currentTimeMillis() + DEFAULT_LOCAL_SUB_WINDOW_MS
            }
        }

        if (!purchase.isAcknowledged) {
            val ackParams =
                AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
            val ackResult = billingClient.acknowledgePurchase(ackParams)
            if (ackResult.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.w(TAG, "Acknowledge failed (${ackResult.responseCode}): ${ackResult.debugMessage}")
                return null
            }
        }

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val record =
            EntitlementRecord(
                productId = productId,
                source = resolvedSource,
                isLifetime = resolvedIsLifetime,
                purchaseTokenHash =
                    AppIntegrityVerifier.sha256Hex(purchase.purchaseToken.toByteArray(Charsets.UTF_8)),
                orderIdMasked = purchase.orderId.orEmpty().takeLast(8),
                verifiedAtWallMs = nowWall,
                verifiedAtElapsedMs = nowElapsed,
                expiresAtWallMs = resolvedExpiresAt,
                packageName = integrityBinding.packageName,
                signingCertSha256 = integrityBinding.signingCertSha256,
            )
        callback.onRecordVerified(record)
        return record
    }

    private fun selectPreferredOffer(details: ProductDetails): ProductDetails.SubscriptionOfferDetails? {
        val offers = details.subscriptionOfferDetails.orEmpty()
        return offers.firstOrNull { offer ->
            offer.pricingPhases.pricingPhaseList.any { it.priceAmountMicros == 0L }
        } ?: offers.firstOrNull()
    }

    override fun endConnection() {
        mutableConnected.value = false
        runCatching { billingClient.endConnection() }
    }

    companion object {
        private const val TAG = "PlayBillingGateway"
        private const val MAX_RECONNECT_ATTEMPTS = 5
        private const val DEFAULT_LOCAL_SUB_WINDOW_MS = 32L * 24L * 60L * 60L * 1000L
    }
}
