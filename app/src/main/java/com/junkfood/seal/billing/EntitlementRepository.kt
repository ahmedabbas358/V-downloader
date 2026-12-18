package com.junkfood.seal.billing

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.junkfood.seal.BuildConfig
import com.tencent.mmkv.MMKV
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Pure policy evaluator combining remote kill-switches, global free mode,
 * multi-tier hierarchy (Free 720p < Plus 1080p < Pro 4K), per-feature gates,
 * and Admin VIP entitlements.
 */
object ProFeatureGate {
    fun resolveTier(entitlementState: EntitlementState): PlanTier =
        when (entitlementState) {
            is EntitlementState.Pro -> entitlementState.tier
            else -> PlanTier.FREE
        }

    fun isEnforcementActive(
        enforcementEnabled: Boolean = BuildConfig.PRO_ENFORCEMENT_ENABLED,
        policy: RemoteControlPolicy = RemoteControlPolicy.DEFAULT_CLOSED,
    ): Boolean {
        if (policy.updatedAtMs > 0L && policy.globalFreeMode) return false
        return enforcementEnabled || (policy.monetizationEnabled && !policy.globalFreeMode)
    }

    fun resolveLimits(
        entitlementState: EntitlementState,
        enforcementEnabled: Boolean = BuildConfig.PRO_ENFORCEMENT_ENABLED,
        policy: RemoteControlPolicy = RemoteControlPolicy.DEFAULT_CLOSED,
    ): TierLimits {
        if (!isEnforcementActive(enforcementEnabled, policy)) {
            return TierLimits.UNRESTRICTED
        }
        return policy.tierLimits.limitsForTier(resolveTier(entitlementState))
    }

    fun hasAccess(
        feature: ProFeature,
        entitlementState: EntitlementState,
        enforcementEnabled: Boolean = BuildConfig.PRO_ENFORCEMENT_ENABLED,
        policy: RemoteControlPolicy = RemoteControlPolicy.DEFAULT_CLOSED,
    ): Boolean {
        if (!isEnforcementActive(enforcementEnabled, policy)) return true

        val userTier = resolveTier(entitlementState)
        if (entitlementState is EntitlementState.Pro) {
            if (entitlementState.allowedFeatures.isNotEmpty() && feature.name in entitlementState.allowedFeatures) {
                return true
            }
            if (entitlementState.allowedFeatures.isEmpty() && userTier.ordinal >= feature.minimumTier.ordinal) {
                return true
            }
        }

        val featureExplicitlyGated = policy.featureGates[feature.name]
        if (featureExplicitlyGated == false) return true

        return false
    }
}

/**
 * Safe process-wide bridge allowing core non-UI download subsystems ([FormatSelectorBuilder],
 * [DownloadCommandBuilder], [DownloadQueueManager]) to enforce tier quality caps and daily
 * quotas cleanly in production while remaining 100% isolated/noop in headless JVM unit tests.
 */
object EntitlementRuntimeBridge {
    private fun repository(): EntitlementRepository? =
        runCatching {
            org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<EntitlementRepository>()
        }.getOrNull()

    fun maxVideoHeightCap(): Int =
        repository()?.activeMaxVideoHeight() ?: Int.MAX_VALUE

    fun clampConcurrency(requested: Int): Int =
        repository()?.activeMaxConcurrentDownloads(requested) ?: requested.coerceAtLeast(1)

    fun tryConsumeQuota(resource: QuotaResource, amount: Int = 1): DailyQuotaEngine.QuotaDecision =
        repository()?.tryConsumeDailyQuota(resource, amount)
            ?: DailyQuotaEngine.QuotaDecision.Allowed(0, Int.MAX_VALUE, Int.MAX_VALUE)

    fun canUseFeature(feature: ProFeature): Boolean =
        repository()?.hasAccess(feature) ?: true

    fun currentTier(): PlanTier =
        repository()?.effectiveTier() ?: PlanTier.FREE
}

/**
 * Single source of truth for V-Downloader Pro monetization, multi-tier enforcement (Free 720p,
 * Plus 1080p, Pro 4K), hardware-encrypted entitlement/policy/quota vaults, signed remote control
 * sync, anti-tamper integrity verification, and channel-isolated billing gateways.
 */
class EntitlementRepository(
    private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val channel: BillingChannel = BillingChannel.fromBuildConfig(BuildConfig.BILLING_CHANNEL)
    val enforcementEnabled: Boolean = BuildConfig.PRO_ENFORCEMENT_ENABLED

    private val integrityBinding: IntegrityBinding by lazy {
        AppIntegrityVerifier.captureBinding(context)
    }

    private val installSalt: String by lazy {
        val kv = MMKV.defaultMMKV()
        val existing = kv.decodeString(KEY_INSTALL_SALT).orEmpty()
        if (existing.isNotBlank()) {
            existing
        } else {
            val fresh = UUID.randomUUID().toString()
            kv.encode(KEY_INSTALL_SALT, fresh)
            fresh
        }
    }

    val installIdHash: String by lazy {
        AppIntegrityVerifier.sha256Hex(installSalt.toByteArray(Charsets.UTF_8))
    }

    val supportDeviceId: String by lazy {
        RemotePolicyEnvelopeVerifier.formatSupportDeviceId(installIdHash)
    }

    private val vaultAad: ByteArray by lazy { integrityBinding.buildVaultAad(installSalt) }
    private val keystoreCipher: AndroidKeyStoreVaultCipher by lazy { AndroidKeyStoreVaultCipher() }

    private val vault: EncryptedEntitlementVault by lazy {
        EncryptedEntitlementVault(
            vaultFile = File(context.noBackupFilesDir, VAULT_FILE_NAME),
            cipher = keystoreCipher,
        )
    }

    private val policyVault: EncryptedPolicyVault by lazy {
        EncryptedPolicyVault(
            policyFile = File(context.noBackupFilesDir, POLICY_FILE_NAME),
            cipher = keystoreCipher,
        )
    }

    private val quotaVault: DailyQuotaVault by lazy {
        DailyQuotaVault(
            quotaFile = File(context.noBackupFilesDir, QUOTA_FILE_NAME),
            cipher = keystoreCipher,
        )
    }

    private val mmkv by lazy { MMKV.defaultMMKV() }

    @Volatile
    private var stickyHealthyBaseUrl: String = ""

    private fun orderedVerifyEndpoints(): List<String> =
        EndpointFailoverResolver.resolveOrderedVerifyEndpoints(
            primaryVerifyEndpoint = BuildConfig.ENTITLEMENT_VERIFY_ENDPOINT,
            backupEndpointsCsv = BuildConfig.ENTITLEMENT_BACKUP_ENDPOINTS,
            remoteApiEndpoints = mutableRemotePolicy.value.apiEndpoints,
            stickyHealthyBaseUrl = stickyHealthyBaseUrl.ifBlank { null },
        )

    private fun rememberHealthyBaseUrl(baseOrigin: String) {
        val clean = EndpointFailoverResolver.toBaseOrigin(baseOrigin)
        if (clean.isBlank() || clean == stickyHealthyBaseUrl) return
        stickyHealthyBaseUrl = clean
        runCatching { mmkv.encode(KEY_STICKY_ENDPOINT, clean) }
    }

    private val verificationClient: ReceiptVerificationClient by lazy {
        ReceiptVerificationClient(
            endpointUrl = BuildConfig.ENTITLEMENT_VERIFY_ENDPOINT,
            endpointsProvider = ::orderedVerifyEndpoints,
            onHealthyBaseUrlSelected = ::rememberHealthyBaseUrl,
            publicKeySpkiBase64 = BuildConfig.LICENSE_PUBLIC_KEY_SPKI_B64,
        )
    }

    private val remoteControlClient: RemoteControlClient by lazy {
        RemoteControlClient(
            verifyEndpointUrl = BuildConfig.ENTITLEMENT_VERIFY_ENDPOINT,
            publicKeySpkiBase64 = BuildConfig.LICENSE_PUBLIC_KEY_SPKI_B64,
            endpointsProvider = ::orderedVerifyEndpoints,
            onHealthyBaseUrlSelected = ::rememberHealthyBaseUrl,
        )
    }

    private val directCheckoutClient: DirectCheckoutClient by lazy {
        DirectCheckoutClient(
            defaultVerifyEndpointUrl = BuildConfig.ENTITLEMENT_VERIFY_ENDPOINT,
            endpointsProvider = ::orderedVerifyEndpoints,
            onHealthyBaseUrlSelected = ::rememberHealthyBaseUrl,
            publicKeySpkiBase64 = BuildConfig.LICENSE_PUBLIC_KEY_SPKI_B64,
        )
    }

    private val mutableDirectMethods = MutableStateFlow<DirectPaymentMethodsInfo?>(null)
    val directPaymentMethodsFlow: StateFlow<DirectPaymentMethodsInfo?> =
        mutableDirectMethods.asStateFlow()

    private val mutableDirectOrders = MutableStateFlow<List<ClientTransferOrderStatus>>(emptyList())
    val directOrdersFlow: StateFlow<List<ClientTransferOrderStatus>> =
        mutableDirectOrders.asStateFlow()

    private val gateway: BillingGateway by lazy { createChannelGateway() }

    private val mutableRemotePolicy =
        MutableStateFlow(RemoteControlPolicy.DEFAULT_CLOSED.sanitizeForChannel(channel))
    val remotePolicyFlow: StateFlow<RemoteControlPolicy> = mutableRemotePolicy.asStateFlow()

    private val mutableEntitlementState = MutableStateFlow<EntitlementState>(EntitlementState.Free)
    val entitlementStateFlow: StateFlow<EntitlementState> = mutableEntitlementState.asStateFlow()

    private val mutableQuotaSnapshot = MutableStateFlow(DailyQuotaSnapshot())
    val quotaSnapshotFlow: StateFlow<DailyQuotaSnapshot> = mutableQuotaSnapshot.asStateFlow()

    private val mutableBillingNotice = MutableStateFlow<BillingNoticeEvent?>(null)
    val billingNoticeFlow: StateFlow<BillingNoticeEvent?> = mutableBillingNotice.asStateFlow()

    fun consumeBillingNotice() {
        mutableBillingNotice.value = null
    }

    val isProActiveFlow: StateFlow<Boolean> =
        entitlementStateFlow
            .map { it is EntitlementState.Pro }
            .stateIn(scope, SharingStarted.Eagerly, false)

    val currentTierFlow: StateFlow<PlanTier> =
        entitlementStateFlow
            .map { ProFeatureGate.resolveTier(it) }
            .stateIn(scope, SharingStarted.Eagerly, PlanTier.FREE)

    /**
     * Controls whether the Pro Upgrade banner/drawer item is visible to the user.
     * Defaults to `false` until opened from the Admin Control Panel (safe Play Store submission).
     */
    val showProUpgradeUiFlow: StateFlow<Boolean> =
        combine(remotePolicyFlow, entitlementStateFlow) { policy, state ->
            policy.showProUpgradeUi || state is EntitlementState.Pro
        }.stateIn(scope, SharingStarted.Eagerly, false)

    val productsFlow: StateFlow<List<BillingProduct>>
        get() = gateway.productsFlow

    val isStoreConnectedFlow: StateFlow<Boolean>
        get() = gateway.isConnectedFlow

    fun initialize() {
        scope.launch {
            stickyHealthyBaseUrl =
                runCatching { mmkv.decodeString(KEY_STICKY_ENDPOINT).orEmpty() }.getOrDefault("")
            restoreCachedPolicy()
            restoreFromEncryptedVault()
            refreshQuotaSnapshot()
            gateway.startConnection()
            syncRemoteControl()
        }
    }

    fun effectiveTier(): PlanTier = ProFeatureGate.resolveTier(mutableEntitlementState.value)

    fun isEnforcementActive(): Boolean =
        ProFeatureGate.isEnforcementActive(enforcementEnabled, mutableRemotePolicy.value)

    fun activeTierLimits(): TierLimits =
        ProFeatureGate.resolveLimits(
            entitlementState = mutableEntitlementState.value,
            enforcementEnabled = enforcementEnabled,
            policy = mutableRemotePolicy.value,
        )

    fun activeMaxVideoHeight(): Int = activeTierLimits().maxVideoHeight

    fun activeMaxConcurrentDownloads(requested: Int): Int {
        val cap = activeTierLimits().maxConcurrentDownloads
        return requested.coerceIn(1, cap)
    }

    @Synchronized
    fun refreshQuotaSnapshot(): DailyQuotaSnapshot {
        val loaded = quotaVault.read(vaultAad)
        val rolled =
            DailyQuotaEngine.rollDayIfValid(
                snapshot = loaded,
                nowWallMs = System.currentTimeMillis(),
                nowElapsedMs = SystemClock.elapsedRealtime(),
            )
        mutableQuotaSnapshot.value = rolled
        return rolled
    }

    @Synchronized
    fun tryConsumeDailyQuota(
        resource: QuotaResource,
        amount: Int = 1,
    ): DailyQuotaEngine.QuotaDecision {
        val limits = activeTierLimits()
        val currentSnap = quotaVault.read(vaultAad)
        val (decision, updatedSnap) =
            DailyQuotaEngine.evaluateAndConsume(
                snapshot = currentSnap,
                resource = resource,
                amount = amount,
                limits = limits,
                tier = effectiveTier(),
                nowWallMs = System.currentTimeMillis(),
                nowElapsedMs = SystemClock.elapsedRealtime(),
                consume = true,
            )
        mutableQuotaSnapshot.value = updatedSnap
        if (decision is DailyQuotaEngine.QuotaDecision.Allowed) {
            quotaVault.write(updatedSnap, vaultAad)
        }
        return decision
    }

    suspend fun syncRemoteControl() {
        val synced =
            remoteControlClient.sync(
                installIdHash = installIdHash,
                channel = channel,
                binding = integrityBinding,
                appVersionCode = BuildConfig.VERSION_CODE,
            ) ?: return

        val incomingMerged =
            synced.apiEndpoints?.let { ep ->
                synced.policy.copy(apiEndpoints = ep)
            } ?: synced.policy
        val sanitizedPolicy = incomingMerged.sanitizeForChannel(channel)

        val currentCached = mutableRemotePolicy.value
        if (
            currentCached.updatedAtMs > 0L &&
                sanitizedPolicy.policyVersion < currentCached.policyVersion &&
                sanitizedPolicy.updatedAtMs <= currentCached.updatedAtMs
        ) {
            Log.w(
                TAG,
                "Ignored stale policy rollback attempt v${sanitizedPolicy.policyVersion} < v${currentCached.policyVersion}",
            )
            return
        }

        mutableRemotePolicy.value = sanitizedPolicy
        policyVault.write(sanitizedPolicy, vaultAad).onFailure { th ->
            Log.w(TAG, "Failed writing encrypted policy vault", th)
        }

        if (channel != BillingChannel.PLAY && sanitizedPolicy.directPaymentsEnabled) {
            mutableDirectMethods.value =
                directCheckoutClient.fetchOptions(
                    channel = channel,
                    packageName = integrityBinding.packageName,
                    installIdHash = installIdHash,
                )
            mutableDirectOrders.value =
                directCheckoutClient.fetchOrderStatuses(
                    channel = channel,
                    packageName = integrityBinding.packageName,
                    installIdHash = installIdHash,
                )
        } else {
            mutableDirectMethods.value = null
            mutableDirectOrders.value = emptyList()
        }

        if (synced.revoked?.isRevoked == true) {
            val prevState = mutableEntitlementState.value
            val lastRevokedNotified = runCatching { mmkv.decodeLong(KEY_LAST_REVOKED_NOTIFIED, 0L) }.getOrDefault(0L)
            val revokedAtMs = synced.revoked.revokedAtMs.takeIf { it > 0L } ?: synced.serverTimeMs
            val shouldNotify = prevState is EntitlementState.Pro || revokedAtMs > lastRevokedNotified
            if (shouldNotify) {
                runCatching { mmkv.encode(KEY_LAST_REVOKED_NOTIFIED, revokedAtMs) }
            }
            handleRevoked(
                reason = BillingErrorSanitizer.sanitizeRevokedReason(synced.revoked.reason),
                emitNotice = shouldNotify,
            )
            return
        }

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val effectiveClockNow = maxOf(nowWall, synced.serverTimeMs)

        // 1. Authoritative paid/trialing subscription synced from server ledger (Stripe / LemonSqueezy / Paddle / Manual / Play)
        val subGrant = synced.subscriptionGrant
        if (
            subGrant != null &&
                subGrant.subscriptionId.isNotBlank() &&
                (subGrant.status.equals("ACTIVE", ignoreCase = true) ||
                    subGrant.status.equals("TRIALING", ignoreCase = true)) &&
                (subGrant.expiresAtMs == null || subGrant.expiresAtMs > effectiveClockNow)
        ) {
            val signedOk =
                if (
                    channel != BillingChannel.PLAY &&
                        subGrant.signedLicenseKey.isNotBlank() &&
                        BuildConfig.LICENSE_PUBLIC_KEY_SPKI_B64.isNotBlank()
                ) {
                    OfflineLicenseVerifier.verify(
                        licenseToken = subGrant.signedLicenseKey,
                        publicKeySpkiBase64 = BuildConfig.LICENSE_PUBLIC_KEY_SPKI_B64,
                        expectedPackageName = integrityBinding.packageName,
                        nowWallMs = effectiveClockNow,
                    ) is LicenseVerificationResult.Valid
                } else {
                    true
                }

            if (signedOk) {
                val targetProduct = subGrant.productId.ifBlank { ProProductId.PRO_YEARLY }
                val tokenHash =
                    AppIntegrityVerifier.sha256Hex(
                        "sub:${subGrant.subscriptionId}".toByteArray(Charsets.UTF_8)
                    )
                val prevState = mutableEntitlementState.value
                val isNewSync =
                    prevState !is EntitlementState.Pro ||
                        prevState.productId != targetProduct ||
                        (prevState.source != EntitlementSource.SERVER_SUBSCRIPTION_SYNC &&
                            prevState.source != EntitlementSource.PLAY_BILLING_SERVER_VERIFIED)
                val subRecord =
                    EntitlementRecord(
                        productId = targetProduct,
                        source = EntitlementSource.SERVER_SUBSCRIPTION_SYNC,
                        isLifetime = subGrant.expiresAtMs == null,
                        purchaseTokenHash = tokenHash,
                        orderIdMasked = subGrant.subscriptionId.takeLast(8),
                        verifiedAtWallMs = nowWall,
                        verifiedAtElapsedMs = nowElapsed,
                        expiresAtWallMs = subGrant.expiresAtMs,
                        packageName = integrityBinding.packageName,
                        signingCertSha256 = integrityBinding.signingCertSha256,
                    )
                persistAndActivate(subRecord, emitNotice = isNewSync)
                return
            }
        }

        // 2. Manual VIP Free Comp Grant
        val vip = synced.vipGrant
        if (vip != null && vip.active && (vip.expiresAtMs == null || vip.expiresAtMs > effectiveClockNow)) {
            val targetProduct =
                if (vip.tier.equals("PLUS", ignoreCase = true)) ProProductId.PLUS_YEARLY
                else ProProductId.PRO_YEARLY
            val tokenHash =
                AppIntegrityVerifier.sha256Hex("vip:${vip.grantId}".toByteArray(Charsets.UTF_8))
            val prevState = mutableEntitlementState.value
            val isNewGrant =
                prevState !is EntitlementState.Pro ||
                    prevState.source != EntitlementSource.ADMIN_VIP_GRANT ||
                    prevState.productId != targetProduct
            val vipRecord =
                EntitlementRecord(
                    productId = targetProduct,
                    source = EntitlementSource.ADMIN_VIP_GRANT,
                    isLifetime = vip.isLifetime,
                    purchaseTokenHash = tokenHash,
                    orderIdMasked = vip.grantId.takeLast(8),
                    verifiedAtWallMs = nowWall,
                    verifiedAtElapsedMs = nowElapsed,
                    expiresAtWallMs = vip.expiresAtMs,
                    packageName = integrityBinding.packageName,
                    signingCertSha256 = integrityBinding.signingCertSha256,
                    allowedFeatures = vip.allowedFeatures,
                )
            persistAndActivate(vipRecord, emitNotice = isNewGrant)
            return
        }

        // 3. Fail closed when server has neither active subscription nor active VIP grant
        val currentState = mutableEntitlementState.value
        if (
            currentState is EntitlementState.Pro &&
                (currentState.source == EntitlementSource.ADMIN_VIP_GRANT ||
                    currentState.source == EntitlementSource.SERVER_SUBSCRIPTION_SYNC)
        ) {
            vault.clear()
            mutableEntitlementState.value = EntitlementState.Free
        }
    }

    suspend fun createDirectTransferOrder(
        productId: String,
        methodId: String,
    ): DirectCheckoutOutcome {
        if (channel == BillingChannel.PLAY) {
            return DirectCheckoutOutcome.Unavailable("Direct checkout is unavailable on this channel")
        }
        if (!mutableRemotePolicy.value.directPaymentsEnabled) {
            return DirectCheckoutOutcome.Unavailable("Direct transfers are currently unavailable")
        }
        val outcome =
            directCheckoutClient.createTransferOrder(
                channel = channel,
                packageName = integrityBinding.packageName,
                installIdHash = installIdHash,
                productId = productId,
                methodId = methodId,
            )
        if (outcome is DirectCheckoutOutcome.TransferOrderCreated) {
            refreshDirectOrders()
        }
        return outcome
    }

    suspend fun refreshDirectOrders() {
        if (channel == BillingChannel.PLAY) {
            mutableDirectOrders.value = emptyList()
            return
        }
        mutableDirectOrders.value =
            directCheckoutClient.fetchOrderStatuses(
                channel = channel,
                packageName = integrityBinding.packageName,
                installIdHash = installIdHash,
            )
    }

    suspend fun submitDirectManualTransfer(
        productId: String,
        payerName: String,
        payerContact: String,
        methodLabel: String,
        referenceCode: String,
        orderCode: String = "",
        methodId: String = "",
    ): DirectCheckoutOutcome {
        if (channel == BillingChannel.PLAY) {
            return DirectCheckoutOutcome.Unavailable("Manual checkout is unavailable on this channel")
        }
        if (!mutableRemotePolicy.value.directPaymentsEnabled) {
            return DirectCheckoutOutcome.Unavailable("Local transfers are currently unavailable")
        }
        val outcome =
            directCheckoutClient.submitManualTransfer(
                channel = channel,
                packageName = integrityBinding.packageName,
                installIdHash = installIdHash,
                productId = productId,
                payerName = payerName,
                payerContact = payerContact,
                methodLabel = methodLabel,
                referenceCode = referenceCode,
                orderCode = orderCode,
                methodId = methodId,
            )
        if (outcome is DirectCheckoutOutcome.ManualSubmitted) {
            refreshDirectOrders()
        }
        return outcome
    }

    fun hasAccess(feature: ProFeature): Boolean =
        ProFeatureGate.hasAccess(
            feature = feature,
            entitlementState = mutableEntitlementState.value,
            enforcementEnabled = enforcementEnabled,
            policy = mutableRemotePolicy.value,
        )

    suspend fun launchPurchase(activity: Activity, productId: String): PurchaseOutcome {
        val policy = mutableRemotePolicy.value
        if (channel == BillingChannel.PLAY && !policy.googlePlayBillingEnabled) {
            val outcome =
                PurchaseOutcome.Unavailable(
                    "In-app billing is temporarily unavailable"
                )
            mutableBillingNotice.value = BillingNoticeEvent.PurchaseUnavailable(outcome.message)
            return outcome
        }
        val outcome = gateway.launchPurchase(activity, productId)
        emitNoticeForOutcome(outcome)
        return outcome
    }

    suspend fun activateSignedLicense(licenseKey: String): PurchaseOutcome {
        if (channel == BillingChannel.PLAY) {
            val outcome = PurchaseOutcome.Unavailable("Google Play builds use Play Store billing")
            mutableBillingNotice.value = BillingNoticeEvent.PurchaseUnavailable(outcome.message)
            return outcome
        }
        val outcome = gateway.activateSignedLicense(licenseKey)
        emitNoticeForOutcome(outcome)
        return outcome
    }

    private fun emitNoticeForOutcome(outcome: PurchaseOutcome) {
        when (outcome) {
            PurchaseOutcome.Launched -> Unit
            PurchaseOutcome.Pending -> {
                mutableEntitlementState.value = EntitlementState.VerificationPending
                mutableBillingNotice.value = BillingNoticeEvent.PurchasePending
            }
            is PurchaseOutcome.Activated -> {
                mutableBillingNotice.value =
                    BillingNoticeEvent.PurchaseActivated(
                        productId = outcome.productId,
                        tier = ProProductId.tierForProductId(outcome.productId),
                    )
            }
            PurchaseOutcome.Canceled -> {
                mutableBillingNotice.value = BillingNoticeEvent.PurchaseCanceled
            }
            is PurchaseOutcome.Unavailable -> {
                mutableBillingNotice.value =
                    BillingNoticeEvent.PurchaseUnavailable(
                        BillingErrorSanitizer.sanitizeUserMessage(
                            outcome.message,
                            "Payment option is currently unavailable",
                        )
                    )
            }
            is PurchaseOutcome.Failed -> {
                mutableBillingNotice.value =
                    BillingNoticeEvent.PurchaseFailed(
                        BillingErrorSanitizer.sanitizeUserMessage(
                            outcome.message,
                            "Unable to verify purchase",
                        )
                    )
            }
        }
    }

    suspend fun restorePurchases(): Boolean {
        syncRemoteControl()
        if (mutableEntitlementState.value is EntitlementState.Pro) return true
        val synced = gateway.queryAndSyncPurchases().getOrNull()
        if (synced != null) {
            persistAndActivate(synced)
            return true
        }
        restoreFromEncryptedVault()
        return mutableEntitlementState.value is EntitlementState.Pro
    }

    private fun restoreCachedPolicy() {
        val cached = policyVault.read(vaultAad) ?: return
        mutableRemotePolicy.value = cached.sanitizeForChannel(channel)
    }

    private fun restoreFromEncryptedVault() {
        val cached = vault.read(vaultAad)
        if (cached == null) {
            mutableEntitlementState.value = EntitlementState.Free
            return
        }
        if (
            cached.packageName != integrityBinding.packageName ||
                cached.signingCertSha256 != integrityBinding.signingCertSha256
        ) {
            Log.w(TAG, "Vault integrity binding mismatch; purging entitlement")
            vault.clear()
            mutableEntitlementState.value =
                EntitlementState.Revoked("Access verification could not be confirmed on this device")
            return
        }

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val graceMs = mutableRemotePolicy.value.offlineGraceMs
        when (val status = ClockGuard.evaluate(cached, nowWall, nowElapsed, offlineGraceMs = graceMs)) {
            is ClockGuard.ValidationStatus.Valid -> {
                mutableEntitlementState.value =
                    EntitlementState.Pro(
                        productId = cached.productId,
                        source = cached.source,
                        isLifetime = cached.isLifetime,
                        verifiedAtMs = cached.verifiedAtWallMs,
                        expiresAtMs = cached.expiresAtWallMs,
                        isInOfflineGrace = status.inOfflineGrace,
                        orderIdMasked = cached.orderIdMasked,
                        allowedFeatures = cached.allowedFeatures,
                    )
            }
            is ClockGuard.ValidationStatus.ClockTampered -> {
                Log.w(TAG, "Clock tamper detected: ${status.reason}")
                mutableEntitlementState.value = EntitlementState.Free
            }
            ClockGuard.ValidationStatus.Expired -> {
                vault.clear()
                mutableEntitlementState.value = EntitlementState.Free
            }
            ClockGuard.ValidationStatus.GraceExpiredNeedsOnlineCheck -> {
                mutableEntitlementState.value = EntitlementState.Free
            }
        }
    }

    private suspend fun persistAndActivate(
        record: EntitlementRecord,
        emitNotice: Boolean = true,
    ) {
        vault.write(record, vaultAad).onFailure { th ->
            Log.e(TAG, "Failed writing encrypted entitlement vault", th)
        }
        val tier = ProProductId.tierForProductId(record.productId)
        mutableEntitlementState.value =
            EntitlementState.Pro(
                productId = record.productId,
                source = record.source,
                isLifetime = record.isLifetime,
                verifiedAtMs = record.verifiedAtWallMs,
                expiresAtMs = record.expiresAtWallMs,
                isInOfflineGrace = false,
                orderIdMasked = record.orderIdMasked,
                allowedFeatures = record.allowedFeatures,
                tier = tier,
            )
        if (emitNotice) {
            mutableBillingNotice.value =
                BillingNoticeEvent.PurchaseActivated(
                    productId = record.productId,
                    tier = tier,
                    viaVipGrant = record.source == EntitlementSource.ADMIN_VIP_GRANT,
                )
        }
    }

    private fun handleRevoked(reason: String, emitNotice: Boolean = true) {
        val safeReason = BillingErrorSanitizer.sanitizeRevokedReason(reason)
        vault.clear()
        mutableEntitlementState.value = EntitlementState.Revoked(safeReason)
        if (emitNotice) {
            mutableBillingNotice.value = BillingNoticeEvent.EntitlementRevoked(safeReason)
        }
    }

    private fun createChannelGateway(): BillingGateway {
        if (channel == BillingChannel.PLAY) {
            val playGateway =
                runCatching {
                    val clazz = Class.forName("com.junkfood.seal.billing.PlayBillingGateway")
                    val ctor =
                        clazz.getConstructor(
                            Context::class.java,
                            IntegrityBinding::class.java,
                            String::class.java,
                            ReceiptVerificationClient::class.java,
                            BillingGatewayCallback::class.java,
                        )
                    val callback =
                        object : BillingGatewayCallback {
                            override fun onRecordVerified(record: EntitlementRecord) {
                                scope.launch { persistAndActivate(record) }
                            }

                            override fun onPurchasePending() {
                                mutableEntitlementState.value = EntitlementState.VerificationPending
                                mutableBillingNotice.value = BillingNoticeEvent.PurchasePending
                            }

                            override fun onEntitlementRevoked(reason: String) {
                                handleRevoked(reason)
                            }

                            override fun onPurchaseCanceled() {
                                mutableBillingNotice.value = BillingNoticeEvent.PurchaseCanceled
                            }

                            override fun onPurchaseFailed(reason: String) {
                                mutableBillingNotice.value = BillingNoticeEvent.PurchaseFailed(reason)
                            }
                        }
                    ctor.newInstance(
                        context,
                        integrityBinding,
                        installIdHash,
                        verificationClient,
                        callback,
                    ) as BillingGateway
                }.onFailure { th ->
                    Log.w(TAG, "PlayBillingGateway unavailable, falling back safely", th)
                }.getOrNull()

            if (playGateway != null) return playGateway
        }
        return DirectLicenseBillingGateway(
            channel = channel,
            integrityBinding = integrityBinding,
            onRecordVerified = { rec -> persistAndActivate(rec) },
        )
    }

    companion object {
        private const val TAG = "EntitlementRepository"
        private const val KEY_INSTALL_SALT = "entitlement_install_salt_v1"
        private const val KEY_STICKY_ENDPOINT = "entitlement_sticky_base_v1"
        private const val KEY_LAST_REVOKED_NOTIFIED = "entitlement_last_revoked_at_ms"
        private const val VAULT_FILE_NAME = "vdl_entitlement_v1.bin"
        private const val POLICY_FILE_NAME = "vdl_remote_policy_v1.bin"
        private const val QUOTA_FILE_NAME = "vdl_daily_quota_v1.bin"
    }
}
