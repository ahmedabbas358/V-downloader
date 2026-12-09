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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Pure policy evaluator separating feature gating logic from Android framework state.
 */
object ProFeatureGate {
    fun hasAccess(
        feature: ProFeature,
        entitlementState: EntitlementState,
        enforcementEnabled: Boolean = BuildConfig.PRO_ENFORCEMENT_ENABLED,
    ): Boolean {
        if (entitlementState is EntitlementState.Pro) return true
        return !enforcementEnabled
    }
}

/**
 * Single source of truth for V-Downloader Pro monetization, encrypted entitlement storage,
 * anti-tamper integrity verification, and channel-isolated billing gateways.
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

    private val vaultAad: ByteArray by lazy { integrityBinding.buildVaultAad(installSalt) }

    private val vault: EncryptedEntitlementVault by lazy {
        EncryptedEntitlementVault(
            vaultFile = File(context.noBackupFilesDir, VAULT_FILE_NAME),
            cipher = AndroidKeyStoreVaultCipher(),
        )
    }

    private val verificationClient: ReceiptVerificationClient by lazy {
        ReceiptVerificationClient(endpointUrl = BuildConfig.ENTITLEMENT_VERIFY_ENDPOINT)
    }

    private val gateway: BillingGateway by lazy { createChannelGateway() }

    private val mutableEntitlementState = MutableStateFlow<EntitlementState>(EntitlementState.Free)
    val entitlementStateFlow: StateFlow<EntitlementState> = mutableEntitlementState.asStateFlow()

    val isProActiveFlow: StateFlow<Boolean> =
        entitlementStateFlow
            .map { it is EntitlementState.Pro }
            .stateIn(scope, SharingStarted.Eagerly, false)

    val productsFlow: StateFlow<List<BillingProduct>>
        get() = gateway.productsFlow

    val isStoreConnectedFlow: StateFlow<Boolean>
        get() = gateway.isConnectedFlow

    fun initialize() {
        scope.launch {
            restoreFromEncryptedVault()
            gateway.startConnection()
        }
    }

    fun hasAccess(feature: ProFeature): Boolean =
        ProFeatureGate.hasAccess(
            feature = feature,
            entitlementState = mutableEntitlementState.value,
            enforcementEnabled = enforcementEnabled,
        )

    suspend fun launchPurchase(activity: Activity, productId: String): PurchaseOutcome =
        gateway.launchPurchase(activity, productId)

    suspend fun activateSignedLicense(licenseKey: String): PurchaseOutcome {
        if (channel == BillingChannel.PLAY) {
            return PurchaseOutcome.Unavailable("Google Play builds use Play Store billing")
        }
        return gateway.activateSignedLicense(licenseKey)
    }

    suspend fun restorePurchases(): Boolean {
        val synced = gateway.queryAndSyncPurchases().getOrNull()
        if (synced != null) {
            persistAndActivate(synced)
            return true
        }
        restoreFromEncryptedVault()
        return mutableEntitlementState.value is EntitlementState.Pro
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
        when (val status = ClockGuard.evaluate(cached, nowWall, nowElapsed)) {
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
            )
    }

    private fun handleRevoked(reason: String) {
        vault.clear()
        mutableEntitlementState.value = EntitlementState.Revoked(reason)
    }

    private fun createChannelGateway(): BillingGateway {
        if (channel == BillingChannel.PLAY) {
            val saltHash = AppIntegrityVerifier.sha256Hex(installSalt.toByteArray(Charsets.UTF_8))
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
                        saltHash,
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
    }
}
