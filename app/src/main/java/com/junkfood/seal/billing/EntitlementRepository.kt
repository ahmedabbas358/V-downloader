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
 * per-feature gates, and cryptographic Pro / Admin VIP entitlements.
 */
object ProFeatureGate {
    fun hasAccess(
        feature: ProFeature,
        entitlementState: EntitlementState,
        enforcementEnabled: Boolean = BuildConfig.PRO_ENFORCEMENT_ENABLED,
        policy: RemoteControlPolicy = RemoteControlPolicy.DEFAULT_CLOSED,
    ): Boolean {
        // 1. Admin Remote Global Free Mode or Default-Closed mode (safe for Play Store publishing)
        if (policy.updatedAtMs > 0L && policy.globalFreeMode) return true
        if (!enforcementEnabled && !policy.monetizationEnabled) return true

        // 2. Active Pro or Admin VIP Free Grant
        if (entitlementState is EntitlementState.Pro) {
            if (entitlementState.allowedFeatures.isEmpty()) return true
            return feature.name in entitlementState.allowedFeatures
        }

        // 3. Per-feature granular gate from Admin Control Panel (false = feature remains free)
        val featureExplicitlyGated = policy.featureGates[feature.name]
        if (featureExplicitlyGated == false) return true

        return false
    }
}

/**
 * Single source of truth for V-Downloader Pro monetization, hardware-encrypted entitlement &
 * policy storage, signed remote control sync, anti-tamper integrity verification, and
 * channel-isolated billing gateways.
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

    /**
     * Human-copyable privacy-safe Support/Device ID (`VDL-XXXX-XXXX-XXXX`)
     * for 1-click VIP Free Access grants from the Admin Control Panel.
     */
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

    private val verificationClient: ReceiptVerificationClient by lazy {
        ReceiptVerificationClient(endpointUrl = BuildConfig.ENTITLEMENT_VERIFY_ENDPOINT)
    }

    private val remoteControlClient: RemoteControlClient by lazy {
        RemoteControlClient(
            verifyEndpointUrl = BuildConfig.ENTITLEMENT_VERIFY_ENDPOINT,
            publicKeySpkiBase64 = BuildConfig.LICENSE_PUBLIC_KEY_SPKI_B64,
        )
    }

    private val gateway: BillingGateway by lazy { createChannelGateway() }

    private val mutableRemotePolicy =
        MutableStateFlow(RemoteControlPolicy.DEFAULT_CLOSED.sanitizeForChannel(channel))
    val remotePolicyFlow: StateFlow<RemoteControlPolicy> = mutableRemotePolicy.asStateFlow()

    private val mutableEntitlementState = MutableStateFlow<EntitlementState>(EntitlementState.Free)
    val entitlementStateFlow: StateFlow<EntitlementState> = mutableEntitlementState.asStateFlow()

    val isProActiveFlow: StateFlow<Boolean> =
        entitlementStateFlow
            .map { it is EntitlementState.Pro }
            .stateIn(scope, SharingStarted.Eagerly, false)

    /**
     * Controls whether the Pro Upgrade banner/drawer item is visible to the user.
     * Defaults to `false` until opened from the Admin Control Panel (safe Play Store submission).
     */
    val showProUpgradeUiFlow: StateFlow<Boolean> =
        combine(remotePolicyFlow, entitlementStateFlow) { policy, state ->
            policy.showProUpgradeUi || state is EntitlementState.Pro
        }.stateIn(scope, SharingStarted.Eagerly, false)

    val isGooglePlayBillingOpenFlow: StateFlow<Boolean> =
        remotePolicyFlow
            .map { it.googlePlayBillingEnabled }
            .stateIn(scope, SharingStarted.Eagerly, false)

    val productsFlow: StateFlow<List<BillingProduct>>
        get() = gateway.productsFlow

    val isStoreConnectedFlow: StateFlow<Boolean>
        get() = gateway.isConnectedFlow

    fun initialize() {
        scope.launch {
            restoreCachedPolicy()
            restoreFromEncryptedVault()
            gateway.startConnection()
            syncRemoteControl()
        }
    }

    suspend fun syncRemoteControl() {
        val synced =
            remoteControlClient.sync(
                installIdHash = installIdHash,
                channel = channel,
                binding = integrityBinding,
                appVersionCode = BuildConfig.VERSION_CODE,
            ) ?: return

        val sanitizedPolicy = synced.policy.sanitizeForChannel(channel)
        mutableRemotePolicy.value = sanitizedPolicy
        policyVault.write(sanitizedPolicy, vaultAad).onFailure { th ->
            Log.w(TAG, "Failed writing encrypted policy vault", th)
        }

        // Admin immediate revocation overrides any cached local entitlement
        if (synced.revoked?.isRevoked == true) {
            handleRevoked(synced.revoked.reason.ifBlank { "Revoked by administrator" })
            return
        }

        // Admin VIP Free Access grant activates Pro immediately with zero payment required
        val vip = synced.vipGrant
        if (vip != null && vip.active) {
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            val vipRecord =
                EntitlementRecord(
                    productId =
                        if (vip.isLifetime) ProProductId.LIFETIME else ProProductId.YEARLY,
                    source = EntitlementSource.ADMIN_VIP_GRANT,
                    isLifetime = vip.isLifetime,
                    purchaseTokenHash =
                        AppIntegrityVerifier.sha256Hex("vip:${vip.grantId}".toByteArray(Charsets.UTF_8)),
                    orderIdMasked = vip.grantId.takeLast(8),
                    verifiedAtWallMs = nowWall,
                    verifiedAtElapsedMs = nowElapsed,
                    expiresAtWallMs = vip.expiresAtMs,
                    packageName = integrityBinding.packageName,
                    signingCertSha256 = integrityBinding.signingCertSha256,
                    allowedFeatures = vip.allowedFeatures,
                )
            persistAndActivate(vipRecord)
        }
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
            return PurchaseOutcome.Unavailable(
                "Google Play Billing is currently closed in Admin Control Panel"
            )
        }
        return gateway.launchPurchase(activity, productId)
    }

    suspend fun activateSignedLicense(licenseKey: String): PurchaseOutcome {
        if (channel == BillingChannel.PLAY) {
            return PurchaseOutcome.Unavailable("Google Play builds use Play Store billing")
        }
        return gateway.activateSignedLicense(licenseKey)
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
            mutableEntitlementState.value = EntitlementState.Revoked("Integrity binding mismatch")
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

    private suspend fun persistAndActivate(record: EntitlementRecord) {
        vault.write(record, vaultAad).onFailure { th ->
            Log.e(TAG, "Failed writing encrypted entitlement vault", th)
        }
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
            )
    }

    private fun handleRevoked(reason: String) {
        vault.clear()
        mutableEntitlementState.value = EntitlementState.Revoked(reason)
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
                            }

                            override fun onEntitlementRevoked(reason: String) {
                                handleRevoked(reason)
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
        private const val VAULT_FILE_NAME = "vdl_entitlement_v1.bin"
        private const val POLICY_FILE_NAME = "vdl_remote_policy_v1.bin"
    }
}
