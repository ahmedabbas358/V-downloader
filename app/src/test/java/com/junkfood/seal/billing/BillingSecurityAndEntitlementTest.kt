package com.junkfood.seal.billing

import java.io.File
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BillingSecurityAndEntitlementTest {

    private val json = Json { encodeDefaults = true }

    private fun sampleRecord(
        productId: String = ProProductId.YEARLY,
        isLifetime: Boolean = false,
        verifiedAtWallMs: Long = 1_750_000_000_000L,
        verifiedAtElapsedMs: Long = 10_000_000L,
        expiresAtWallMs: Long? = 1_780_000_000_000L,
    ): EntitlementRecord =
        EntitlementRecord(
            productId = productId,
            source = EntitlementSource.PLAY_BILLING_SERVER_VERIFIED,
            isLifetime = isLifetime,
            purchaseTokenHash = "a1b2c3d4e5f6",
            orderIdMasked = "98765432",
            verifiedAtWallMs = verifiedAtWallMs,
            verifiedAtElapsedMs = verifiedAtElapsedMs,
            expiresAtWallMs = expiresAtWallMs,
            packageName = "com.vdownloader.app",
            signingCertSha256 = "deadbeef0123456789",
        )

    private fun generateTestAesCipher(): JvmAesGcmVaultCipher {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        return JvmAesGcmVaultCipher(keyGen.generateKey())
    }

    private fun generateEcP256KeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        return kpg.generateKeyPair()
    }

    private fun signLicenseToken(payload: SignedLicensePayload, keyPair: KeyPair): String {
        val payloadB64 =
            OfflineLicenseVerifier.encodeBase64Url(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
        val signingInput = "VDL1.$payloadB64"
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keyPair.private)
        signer.update(signingInput.toByteArray(Charsets.UTF_8))
        val sigB64 = OfflineLicenseVerifier.encodeBase64Url(signer.sign())
        return "$signingInput.$sigB64"
    }

    @Test
    fun encryptedVault_roundTripSucceedsWithMatchingAad() {
        val tempDir = Files.createTempDirectory("vdl_vault_test").toFile()
        try {
            val vaultFile = File(tempDir, "entitlement.bin")
            val vault = EncryptedEntitlementVault(vaultFile, generateTestAesCipher())
            val binding =
                IntegrityBinding(
                    packageName = "com.vdownloader.app",
                    signingCertSha256 = "cert_hash_abc",
                    installerPackage = "com.android.vending",
                    isDebuggable = false,
                )
            val aad = binding.buildVaultAad("install-salt-1")
            val original = sampleRecord()

            val writeResult = vault.write(original, aad)
            assertTrue("Vault write must succeed", writeResult.isSuccess)
            assertTrue("Encrypted vault file must exist", vaultFile.exists())

            val restored = vault.read(aad)
            assertNotNull("Vault read with matching AAD must succeed", restored)
            assertEquals(original, restored)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun encryptedVault_singleBitTamperFailsAeadAndPurgesFile() {
        val tempDir = Files.createTempDirectory("vdl_vault_tamper").toFile()
        try {
            val vaultFile = File(tempDir, "entitlement.bin")
            val vault = EncryptedEntitlementVault(vaultFile, generateTestAesCipher())
            val aad = "com.vdownloader.app|cert_abc|salt_1".toByteArray(Charsets.UTF_8)

            vault.write(sampleRecord(), aad).getOrThrow()
            val bytes = vaultFile.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x01).toByte()
            vaultFile.writeBytes(bytes)

            val readBack = vault.read(aad)
            assertNull("Tampered ciphertext must fail AEAD verification", readBack)
            assertFalse("Tampered vault file must be purged immediately", vaultFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun encryptedVault_mismatchedAadOrResignedCertFailsAndPurges() {
        val tempDir = Files.createTempDirectory("vdl_vault_aad").toFile()
        try {
            val vaultFile = File(tempDir, "entitlement.bin")
            val vault = EncryptedEntitlementVault(vaultFile, generateTestAesCipher())
            val originalAad = "com.vdownloader.app|official_cert|salt_1".toByteArray(Charsets.UTF_8)
            val resignedAad = "com.vdownloader.app|tampered_cert|salt_1".toByteArray(Charsets.UTF_8)

            vault.write(sampleRecord(), originalAad).getOrThrow()

            val readBack = vault.read(resignedAad)
            assertNull("Copied or re-signed APK with mismatched AAD must fail decryption", readBack)
            assertFalse("Mismatched vault file must be purged", vaultFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun offlineLicenseVerifier_validatesSignedLifetimeAndActiveSubscriptionTokens() {
        val keyPair = generateEcP256KeyPair()
        val spkiB64 = OfflineLicenseVerifier.encodeBase64Url(keyPair.public.encoded)
        val pemSpki =
            "-----BEGIN PUBLIC KEY-----\n$spkiB64\n-----END PUBLIC KEY-----"
        val nowMs = 1_760_000_000_000L

        val lifetimePayload =
            SignedLicensePayload(
                licenseId = "LIC-LT-00012345",
                productId = ProProductId.PRO_YEARLY,
                packageName = "com.vdownloader.app",
                issuedAtMs = nowMs - 86_400_000L,
                expiresAtMs = null,
                isLifetime = true,
            )
        val lifetimeToken = signLicenseToken(lifetimePayload, keyPair)
        val lifetimeRes =
            OfflineLicenseVerifier.verify(
                licenseToken = lifetimeToken,
                publicKeySpkiBase64 = spkiB64,
                expectedPackageName = "com.vdownloader.app",
                nowWallMs = nowMs + 10L * 365L * 86_400_000L,
            )
        assertTrue(lifetimeRes is LicenseVerificationResult.Valid)
        assertEquals(lifetimePayload, (lifetimeRes as LicenseVerificationResult.Valid).payload)

        val yearlyPayload =
            SignedLicensePayload(
                licenseId = "LIC-YR-00099999",
                productId = ProProductId.YEARLY,
                packageName = "com.vdownloader.app",
                issuedAtMs = nowMs - 10_000L,
                expiresAtMs = nowMs + 365L * 86_400_000L,
                isLifetime = false,
            )
        val yearlyToken = signLicenseToken(yearlyPayload, keyPair)
        val yearlyRes =
            OfflineLicenseVerifier.verify(
                licenseToken = yearlyToken,
                publicKeySpkiBase64 = pemSpki,
                expectedPackageName = "com.vdownloader.app",
                nowWallMs = nowMs,
            )
        assertTrue("PEM-wrapped SPKI public key should verify active yearly license", yearlyRes is LicenseVerificationResult.Valid)
    }

    @Test
    fun offlineLicenseVerifier_rejectsTamperedExpiredAndWrongPackageTokens() {
        val keyPair = generateEcP256KeyPair()
        val spkiB64 = OfflineLicenseVerifier.encodeBase64Url(keyPair.public.encoded)
        val nowMs = 1_760_000_000_000L

        val validPayload =
            SignedLicensePayload(
                licenseId = "LIC-YR-00011111",
                productId = ProProductId.YEARLY,
                packageName = "com.vdownloader.app",
                issuedAtMs = nowMs - 10_000L,
                expiresAtMs = nowMs + 10_000_000L,
                isLifetime = false,
            )
        val validToken = signLicenseToken(validPayload, keyPair)

        // 1. Tamper 1 character in payload segment
        val parts = validToken.split('.')
        val flippedChar = if (parts[1][2] == 'A') 'B' else 'A'
        val tamperedPayload = parts[1].substring(0, 2) + flippedChar + parts[1].substring(3)
        val tamperedToken = "${parts[0]}.$tamperedPayload.${parts[2]}"
        val tamperedRes =
            OfflineLicenseVerifier.verify(tamperedToken, spkiB64, "com.vdownloader.app", nowMs)
        assertTrue("Tampered payload must be rejected", tamperedRes is LicenseVerificationResult.Invalid)

        // 2. Expired subscription
        val expiredRes =
            OfflineLicenseVerifier.verify(
                licenseToken = validToken,
                publicKeySpkiBase64 = spkiB64,
                expectedPackageName = "com.vdownloader.app",
                nowWallMs = nowMs + 20_000_000L,
            )
        assertTrue("Expired license must be rejected", expiredRes is LicenseVerificationResult.Invalid)

        // 3. Wrong package name
        val wrongPkgRes =
            OfflineLicenseVerifier.verify(
                licenseToken = validToken,
                publicKeySpkiBase64 = spkiB64,
                expectedPackageName = "com.other.cloned.app",
                nowWallMs = nowMs,
            )
        assertTrue("License bound to different package must be rejected", wrongPkgRes is LicenseVerificationResult.Invalid)
    }

    @Test
    fun base64UrlCodec_roundTripsAcrossAllPaddingModuli() {
        val lengths = listOf(0, 1, 2, 3, 4, 5, 31, 32, 33, 64)
        for (len in lengths) {
            val raw = ByteArray(len) { idx -> ((idx * 37 + 11) and 0xFF).toByte() }
            val encoded = OfflineLicenseVerifier.encodeBase64Url(raw)
            val decoded = OfflineLicenseVerifier.decodeBase64Url(encoded)
            assertArrayEquals("Round-trip failed for length $len", raw, decoded)
        }
    }

    @Test
    fun clockGuard_detectsRollbackMonotonicDriftExpiryAndGraceWindow() {
        val baseWall = 1_760_000_000_000L
        val baseElapsed = 50_000_000L
        val hour = 60L * 60L * 1000L
        val sub =
            sampleRecord(
                isLifetime = false,
                verifiedAtWallMs = baseWall,
                verifiedAtElapsedMs = baseElapsed,
                expiresAtWallMs = baseWall + 30L * 24L * hour,
            )

        // Freshly verified (< 1h) -> Valid, not in offline grace
        assertEquals(
            ClockGuard.ValidationStatus.Valid(inOfflineGrace = false),
            ClockGuard.evaluate(sub, baseWall + 10L * 60_000L, baseElapsed + 10L * 60_000L),
        )

        // 2 hours later -> Valid, marked as offline grace
        assertEquals(
            ClockGuard.ValidationStatus.Valid(inOfflineGrace = true),
            ClockGuard.evaluate(sub, baseWall + 2L * hour, baseElapsed + 2L * hour),
        )

        // Device wall clock moved backwards by 2 hours -> ClockTampered
        val rollback = ClockGuard.evaluate(sub, baseWall - 2L * hour, baseElapsed + 1000L)
        assertTrue("Backward clock must trigger ClockTampered", rollback is ClockGuard.ValidationStatus.ClockTampered)

        // Monotonic elapsed advanced 3 hours while wall clock frozen -> ClockTampered
        val frozenWall = ClockGuard.evaluate(sub, baseWall, baseElapsed + 3L * hour)
        assertTrue("Lagging wall clock vs monotonic uptime must trigger ClockTampered", frozenWall is ClockGuard.ValidationStatus.ClockTampered)

        // Subscription past expiry -> Expired
        val expired =
            ClockGuard.evaluate(sub, baseWall + 31L * 24L * hour, baseElapsed + 31L * 24L * hour)
        assertEquals(ClockGuard.ValidationStatus.Expired, expired)

        // 80 hours offline (> 72h grace) -> GraceExpiredNeedsOnlineCheck
        val graceExpired =
            ClockGuard.evaluate(sub, baseWall + 80L * hour, baseElapsed + 80L * hour)
        assertEquals(ClockGuard.ValidationStatus.GraceExpiredNeedsOnlineCheck, graceExpired)

        // Lifetime verified 30 days ago stays Valid without needing online recheck
        val lifetime =
            sampleRecord(
                productId = ProProductId.PRO_YEARLY,
                isLifetime = true,
                verifiedAtWallMs = baseWall,
                verifiedAtElapsedMs = baseElapsed,
                expiresAtWallMs = null,
            )
        val lifetimeStatus =
            ClockGuard.evaluate(lifetime, baseWall + 30L * 24L * hour, baseElapsed + 30L * 24L * hour)
        assertEquals(ClockGuard.ValidationStatus.Valid(inOfflineGrace = false), lifetimeStatus)
    }

    @Test
    fun proFeatureGate_andChannelHelpersEnforcePolicyCleanly() {
        val activePro =
            EntitlementState.Pro(
                productId = ProProductId.YEARLY,
                source = EntitlementSource.PLAY_BILLING_SERVER_VERIFIED,
                isLifetime = false,
                verifiedAtMs = 1_760_000_000_000L,
                expiresAtMs = 1_790_000_000_000L,
            )

        for (feature in ProFeature.entries) {
            assertTrue(ProFeatureGate.hasAccess(feature, activePro, enforcementEnabled = true))
            assertTrue(ProFeatureGate.hasAccess(feature, activePro, enforcementEnabled = false))
            assertFalse(ProFeatureGate.hasAccess(feature, EntitlementState.Free, enforcementEnabled = true))
            assertTrue(ProFeatureGate.hasAccess(feature, EntitlementState.Free, enforcementEnabled = false))
            assertFalse(
                ProFeatureGate.hasAccess(
                    feature,
                    EntitlementState.Revoked("refunded"),
                    enforcementEnabled = true,
                )
            )
        }

        // Plus tier gets 1080p + Smart Playlist Sync, NOT 4K or Cinema Themes
        val activePlus =
            EntitlementState.Pro(
                productId = ProProductId.PLUS_YEARLY,
                source = EntitlementSource.PLAY_BILLING_SERVER_VERIFIED,
                isLifetime = false,
                verifiedAtMs = 1_760_000_000_000L,
                expiresAtMs = 1_790_000_000_000L,
            )
        assertEquals(PlanTier.PLUS, activePlus.tier)
        assertTrue(ProFeatureGate.hasAccess(ProFeature.FULL_HD_1080, activePlus, enforcementEnabled = true))
        assertTrue(ProFeatureGate.hasAccess(ProFeature.SMART_PLAYLIST_SYNC, activePlus, enforcementEnabled = true))
        assertFalse(ProFeatureGate.hasAccess(ProFeature.ULTRA_HD_4K, activePlus, enforcementEnabled = true))
        assertFalse(ProFeatureGate.hasAccess(ProFeature.CINEMA_THEMES, activePlus, enforcementEnabled = true))

        // No Lifetime SKU in purchasable catalog
        assertTrue(ProProductId.ONE_TIME_IDS.isEmpty())
        assertTrue(ProProductId.PRO_YEARLY in ProProductId.ALL_IDS)
        assertTrue(ProProductId.PLUS_YEARLY in ProProductId.ALL_IDS)

        assertEquals(BillingChannel.PLAY, BillingChannel.fromBuildConfig("PLAY"))
        assertEquals(BillingChannel.FOSS, BillingChannel.fromBuildConfig("FOSS"))
        assertEquals(BillingChannel.DIRECT, BillingChannel.fromBuildConfig("DIRECT"))
        assertEquals(BillingChannel.DIRECT, BillingChannel.fromBuildConfig("unknown"))

        val playBinding = IntegrityBinding("com.vdownloader.app", "cert1", "com.android.vending", false)
        val sideloadBinding = IntegrityBinding("com.vdownloader.app", "cert1", "com.android.packageinstaller", false)
        assertTrue(playBinding.isInstalledFromPlayStore)
        assertFalse(sideloadBinding.isInstalledFromPlayStore)
    }

    @Test
    fun remoteControlPolicy_defaultsClosedForPlayPublishAndEnforcesPlayCompliance() {
        val defaultPolicy = RemoteControlPolicy.DEFAULT_CLOSED
        assertFalse("Monetization must default CLOSED", defaultPolicy.monetizationEnabled)
        assertFalse("Google Play Billing must default CLOSED", defaultPolicy.googlePlayBillingEnabled)
        assertFalse("Pro UI banner must default HIDDEN", defaultPolicy.showProUpgradeUi)
        assertFalse("Direct payments must default CLOSED", defaultPolicy.directPaymentsEnabled)
        assertTrue("Global free mode must default ON", defaultPolicy.globalFreeMode)

        // Even if remote payload attempts directPaymentsEnabled=true, Play channel MUST sanitize it to false
        val unsafeRemote = defaultPolicy.copy(directPaymentsEnabled = true, monetizationEnabled = true)
        assertFalse(unsafeRemote.sanitizeForChannel(BillingChannel.PLAY).directPaymentsEnabled)
        assertTrue(unsafeRemote.sanitizeForChannel(BillingChannel.DIRECT).directPaymentsEnabled)

        // Feature gating with remote monetization ON + per-feature gates + Admin VIP subset grant
        val livePolicy =
            RemoteControlPolicy(
                policyVersion = 5L,
                monetizationEnabled = true,
                googlePlayBillingEnabled = true,
                showProUpgradeUi = true,
                globalFreeMode = false,
                featureGates =
                    mapOf(
                        ProFeature.ULTRA_HD_4K.name to true,
                        ProFeature.CINEMA_THEMES.name to false,
                    ),
            )
        assertFalse(
            ProFeatureGate.hasAccess(
                ProFeature.ULTRA_HD_4K,
                EntitlementState.Free,
                enforcementEnabled = false,
                policy = livePolicy,
            )
        )
        assertTrue(
            ProFeatureGate.hasAccess(
                ProFeature.CINEMA_THEMES,
                EntitlementState.Free,
                enforcementEnabled = false,
                policy = livePolicy,
            )
        )

        val subsetVip =
            EntitlementState.Pro(
                productId = ProProductId.PRO_YEARLY,
                source = EntitlementSource.ADMIN_VIP_GRANT,
                isLifetime = true,
                verifiedAtMs = 1_760_000_000_000L,
                expiresAtMs = null,
                allowedFeatures = listOf(ProFeature.ULTRA_HD_4K.name),
            )
        assertTrue(
            ProFeatureGate.hasAccess(
                ProFeature.ULTRA_HD_4K,
                subsetVip,
                enforcementEnabled = true,
                policy = livePolicy,
            )
        )
        assertFalse(
            ProFeatureGate.hasAccess(
                ProFeature.MEDIA_TRIMMER,
                subsetVip,
                enforcementEnabled = true,
                policy = livePolicy,
            )
        )
    }

    @Test
    fun remotePolicyEnvelopeVerifier_verifiesEcdsaP256AndRejectsTampering() {
        val keyPair = generateEcP256KeyPair()
        val spkiB64 = OfflineLicenseVerifier.encodeBase64Url(keyPair.public.encoded)
        val payload =
            ClientSyncPayload(
                policy =
                    RemoteControlPolicy(
                        policyVersion = 7L,
                        monetizationEnabled = false,
                        googlePlayBillingEnabled = false,
                        showProUpgradeUi = false,
                        globalFreeMode = true,
                    ),
                serverTimeMs = 1_765_000_000_000L,
                vipGrant =
                    RemoteVipGrantPayload(
                        active = true,
                        grantId = "vip_abc123",
                        isLifetime = true,
                        expiresAtMs = null,
                        allowedFeatures = emptyList(),
                        label = "VIP Tester",
                    ),
                revoked = null,
            )
        val payloadB64 =
            OfflineLicenseVerifier.encodeBase64Url(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
        val signingInput = "VDLP1.$payloadB64"
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keyPair.private)
        signer.update(signingInput.toByteArray(Charsets.UTF_8))
        val sigB64 = OfflineLicenseVerifier.encodeBase64Url(signer.sign())
        val envelope = "$signingInput.$sigB64"

        val verified = RemotePolicyEnvelopeVerifier.verifyEnvelope(envelope, spkiB64)
        assertNotNull("Valid VDLP1 envelope must verify cleanly", verified)
        assertEquals(7L, verified?.policy?.policyVersion)
        assertEquals(true, verified?.vipGrant?.active)

        // Tamper 1 character -> MUST fail
        val badChar = if (payloadB64[3] == 'A') 'B' else 'A'
        val tampered = "VDLP1.${payloadB64.substring(0, 3)}$badChar${payloadB64.substring(4)}.$sigB64"
        assertNull("Tampered VDLP1 envelope must be rejected", RemotePolicyEnvelopeVerifier.verifyEnvelope(tampered, spkiB64))

        // Support Device ID & sync endpoint derivation
        assertEquals(
            "VDL-A1B2-C3D4-E5F6",
            RemotePolicyEnvelopeVerifier.formatSupportDeviceId("a1b2c3d4e5f6999988887777"),
        )
        assertEquals(
            "https://admin.vdownloader.app/api/v1/client/sync",
            RemoteControlClient.deriveSyncEndpoint("https://admin.vdownloader.app/api/v1/client/verify"),
        )
    }

    @Test
    fun formatSelectorAndDailyQuota_enforce720pFreeCapAndAntiTamperDailyLimits() {
        // 1. Free tier 720p cap MUST downgrade 4K / 1080p / Best requests to <=720p
        val uncappedPrefs =
            com.junkfood.seal.util.DownloadUtil.DownloadPreferences.EMPTY.copy(videoResolution = 1) // 2160p
        val freeSelector =
            com.junkfood.seal.download.engine.builder.FormatSelectorBuilder.buildFormatSelector(
                uncappedPrefs,
                maxHeightCap = 720,
            )
        assertTrue("Free selector must enforce height<=720", freeSelector.contains("height<=720"))
        assertFalse("Free selector must strip uncapped bv*+ba fallback", freeSelector.contains("/bv*+ba/"))

        val freeSorter =
            com.junkfood.seal.download.engine.builder.FormatSelectorBuilder.toVideoFormatSorter(
                uncappedPrefs,
                maxHeightCap = 720,
            )
        assertTrue("Free sorter must clamp res:2160 down to res:720", freeSorter.contains("res:720"))
        assertFalse(freeSorter.contains("res:2160"))

        val plusSelector =
            com.junkfood.seal.download.engine.builder.FormatSelectorBuilder.buildFormatSelector(
                uncappedPrefs,
                maxHeightCap = 1080,
            )
        assertTrue("Plus selector must enforce height<=1080", plusSelector.contains("height<=1080"))

        // 2. DailyQuotaEngine strong daily cap & anti-clock-rollback reset protection
        val limits = TierLimits.FREE_DEFAULT
        assertEquals(720, limits.maxVideoHeight)
        assertEquals(4, limits.dailyDownloadsLimit)
        assertEquals(1, limits.maxConcurrentDownloads)

        val day1Wall = 1_765_000_000_000L
        var elapsed = 100_000L
        var snap = DailyQuotaSnapshot()

        repeat(4) { idx ->
            val (decision, nextSnap) =
                DailyQuotaEngine.evaluateAndConsume(
                    snapshot = snap,
                    resource = QuotaResource.DOWNLOAD,
                    limits = limits,
                    tier = PlanTier.FREE,
                    nowWallMs = day1Wall + idx * 60_000L,
                    nowElapsedMs = elapsed + idx * 60_000L,
                )
            assertTrue("Download ${idx + 1}/4 should be allowed", decision is DailyQuotaEngine.QuotaDecision.Allowed)
            snap = nextSnap
        }

        // 5th download on Free MUST be blocked
        val (fifthDecision, snapAfterFifth) =
            DailyQuotaEngine.evaluateAndConsume(
                snapshot = snap,
                resource = QuotaResource.DOWNLOAD,
                limits = limits,
                tier = PlanTier.FREE,
                nowWallMs = day1Wall + 300_000L,
                nowElapsedMs = elapsed + 300_000L,
            )
        assertTrue("5th download on Free must exceed daily limit", fifthDecision is DailyQuotaEngine.QuotaDecision.Exceeded)

        // Setting device clock backwards by 2 days to bypass daily quota MUST fail & NOT reset counters!
        val (tamperDecision, snapAfterTamper) =
            DailyQuotaEngine.evaluateAndConsume(
                snapshot = snapAfterFifth,
                resource = QuotaResource.DOWNLOAD,
                limits = limits,
                tier = PlanTier.FREE,
                nowWallMs = day1Wall - 2L * DailyQuotaEngine.DAY_MS,
                nowElapsedMs = elapsed + 400_000L,
            )
        assertTrue("Clock rollback attempt must trigger ClockTampered", tamperDecision is DailyQuotaEngine.QuotaDecision.ClockTampered)
        assertEquals(4, snapAfterTamper.downloadsUsed)

        // Legitimate next UTC day resets quota cleanly
        val day2Wall = day1Wall + DailyQuotaEngine.DAY_MS + 60_000L
        val day2Elapsed = elapsed + DailyQuotaEngine.DAY_MS + 60_000L
        val (day2Decision, day2Snap) =
            DailyQuotaEngine.evaluateAndConsume(
                snapshot = snapAfterFifth,
                resource = QuotaResource.DOWNLOAD,
                limits = limits,
                tier = PlanTier.FREE,
                nowWallMs = day2Wall,
                nowElapsedMs = day2Elapsed,
            )
        assertTrue("Next UTC day legitimately resets Free daily quota", day2Decision is DailyQuotaEngine.QuotaDecision.Allowed)
        assertEquals(1, day2Snap.downloadsUsed)
    }

    @Test
    fun billingErrorSanitizer_stripsUrlsHostnamesHttpCodesAndInternalSecrets() {
        val leaked =
            "HTTP 503 failed at https://v-downloader-admin.vercel.app/api/v1/client/verify due to Google Service Account JSON Blob ETag timeout (10.0.0.5)"
        val cleaned =
            BillingErrorSanitizer.sanitizeUserMessage(
                leaked,
                "Service temporarily unavailable",
            )
        assertFalse("URL must be scrubbed", cleaned.contains("https://"))
        assertFalse("Domain must be scrubbed", cleaned.contains("vercel.app"))
        assertFalse("HTTP status code must be scrubbed", cleaned.contains("503"))
        assertFalse("Internal IP must be scrubbed", cleaned.contains("10.0.0.5"))
        assertFalse(
            "Internal infra keywords must be scrubbed",
            Regex("service account|blob|etag|timeout", RegexOption.IGNORE_CASE).containsMatchIn(cleaned),
        )

        val fallback =
            BillingErrorSanitizer.sanitizeUserMessage(
                "https://secret.railway.app HTTP 500",
                "Verification unavailable",
            )
        assertEquals("Verification unavailable", fallback)
        assertFalse(BillingErrorSanitizer.mapPlayBillingError(3).contains("debug", ignoreCase = true))
    }

    @Test
    fun endpointFailoverResolver_ordersStickyRemoteMirrorsAndDeduplicatesCleanly() {
        val endpoints =
            EndpointFailoverResolver.resolveOrderedVerifyEndpoints(
                primaryVerifyEndpoint = "https://primary.vercel.app/api/v1/client/verify",
                backupEndpointsCsv = "http://insecure.example.com, https://backup-static.fly.dev",
                remoteApiEndpoints =
                    RemoteApiEndpointsConfig(
                        primaryUrl = "https://migrated.up.railway.app",
                        mirrorUrls =
                            listOf(
                                "https://standby.onrender.com",
                                "http://127.0.0.1:3000",
                            ),
                    ),
                stickyHealthyBaseUrl = "https://standby.onrender.com",
            )

        assertEquals(
            listOf(
                "https://standby.onrender.com/api/v1/client/verify",
                "https://migrated.up.railway.app/api/v1/client/verify",
                "https://primary.vercel.app/api/v1/client/verify",
                "https://backup-static.fly.dev/api/v1/client/verify",
            ),
            endpoints,
        )
    }

    @Test
    fun remotePolicyEnvelope_verifiesSignedSubscriptionGrantAndMirrorsAcrossRestart() {
        val kp = generateEcP256KeyPair()
        val spkiB64 = OfflineLicenseVerifier.encodeBase64Url(kp.public.encoded)
        val payload =
            ClientSyncPayload(
                policy =
                    RemoteControlPolicy(
                        policyVersion = 42L,
                        updatedAtMs = 1_796_900_000_000L,
                        monetizationEnabled = true,
                        directPaymentsEnabled = true,
                        maintenanceMode = true,
                        minRequiredVersionCode = 30680,
                        apiEndpoints =
                            RemoteApiEndpointsConfig(
                                primaryUrl = "https://v2.example.com",
                                mirrorUrls = listOf("https://mirror.example.com"),
                            ),
                    ),
                serverTimeMs = 1_796_900_000_500L,
                subscriptionGrant =
                    RemoteSubscriptionGrantPayload(
                        subscriptionId = "sub_ls_001",
                        productId = ProProductId.PRO_YEARLY,
                        provider = "LEMON_SQUEEZY",
                        status = "ACTIVE",
                        expiresAtMs = 1_830_000_000_000L,
                    ),
            )

        val payloadB64 =
            OfflineLicenseVerifier.encodeBase64Url(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
        val signingInput = "VDLP1.$payloadB64"
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(kp.private)
        signer.update(signingInput.toByteArray(Charsets.UTF_8))
        val sigB64 = OfflineLicenseVerifier.encodeBase64Url(signer.sign())
        val envelope = "$signingInput.$sigB64"

        val verified = RemotePolicyEnvelopeVerifier.verifyEnvelope(envelope, spkiB64)
        assertNotNull("Valid VDLP1 envelope must verify cleanly", verified)
        assertEquals(42L, verified!!.policy.policyVersion)
        assertEquals("sub_ls_001", verified.subscriptionGrant?.subscriptionId)
        assertEquals("https://v2.example.com", verified.policy.apiEndpoints.primaryUrl)
        assertFalse(
            "PLAY channel invariant must strip directPaymentsEnabled even if signed true",
            verified.policy.sanitizeForChannel(BillingChannel.PLAY).directPaymentsEnabled,
        )

        val tampered = envelope.replaceRange(10, 12, if (envelope.substring(10, 12) == "AA") "BB" else "AA")
        assertNull("Tampered VDLP1 envelope must be rejected", RemotePolicyEnvelopeVerifier.verifyEnvelope(tampered, spkiB64))
    }

    @Test
    fun transportCryptoBox_hkdfMatchesRfc5869AndRoundTripsEcdhAesGcm() {
        // RFC 5869 Test Case 1 (identical vector to admin-panel/tests/security-and-billing.test.ts)
        val ikm = ByteArray(22) { 0x0b.toByte() }
        val salt = byteArrayOf(0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0a, 0x0b, 0x0c)
        val info = byteArrayOf(
            0xf0.toByte(), 0xf1.toByte(), 0xf2.toByte(), 0xf3.toByte(), 0xf4.toByte(),
            0xf5.toByte(), 0xf6.toByte(), 0xf7.toByte(), 0xf8.toByte(), 0xf9.toByte(),
        )
        val okmHex = TransportCryptoBox.hkdfSha256(ikm, salt, info, 42)
            .joinToString("") { "%02x".format(it) }
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            okmHex,
        )

        val serverKp = generateEcP256KeyPair()
        val serverSpkiB64 = OfflineLicenseVerifier.encodeBase64Url(serverKp.public.encoded)
        val route = "/api/v1/client/checkout"
        val sealed = TransportCryptoBox.sealRequest(
            payloadJson = """{"action":"create_transfer_order","productId":"vdownloader_pro_yearly"}""",
            serverPublicKeySpkiBase64 = serverSpkiB64,
            routePath = route,
            tsMs = 1_797_000_000_000L,
            nonceOverride = "nonce_test_123456",
        )
        assertTrue(sealed.envelope.startsWith("VDLE1."))

        // Simulate server ECDH decrypt
        val parts = sealed.envelope.split('.')
        assertEquals(5, parts.size)
        val ephPub = OfflineLicenseVerifier.decodeSpkiPublicKey(parts[1])
        val iv = OfflineLicenseVerifier.decodeBase64Url(parts[2])
        val tag = OfflineLicenseVerifier.decodeBase64Url(parts[3])
        val ct = OfflineLicenseVerifier.decodeBase64Url(parts[4])

        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(serverKp.private)
        ka.doPhase(ephPub, true)
        val rawSecret = ka.generateSecret()
        val shared = if (rawSecret.size < 32) ByteArray(32 - rawSecret.size) + rawSecret else rawSecret
        val reqKey = TransportCryptoBox.hkdfSha256(shared, iv, "VDLE1-REQ|$route".toByteArray(Charsets.UTF_8), 32)
        val respKey = TransportCryptoBox.hkdfSha256(shared, iv, "VDLR1-RESP|$route|nonce_test_123456".toByteArray(Charsets.UTF_8), 32)

        val decCipher = Cipher.getInstance("AES/GCM/NoPadding")
        decCipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(reqKey, "AES"), GCMParameterSpec(128, iv))
        decCipher.updateAAD("VDLE1|$route".toByteArray(Charsets.UTF_8))
        val plaintext = decCipher.doFinal(ct + tag).toString(Charsets.UTF_8)
        assertTrue(plaintext.contains("vdownloader_pro_yearly"))
        assertTrue(plaintext.contains("nonce_test_123456"))

        // Simulate server VDLR1 response encrypt
        val respIv = ByteArray(12) { (it + 7).toByte() }
        val encRespCipher = Cipher.getInstance("AES/GCM/NoPadding")
        encRespCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(respKey, "AES"), GCMParameterSpec(128, respIv))
        encRespCipher.updateAAD("VDLR1|$route".toByteArray(Charsets.UTF_8))
        val respSealed = encRespCipher.doFinal("""{"ok":true,"orderCode":"VMP-ABCD-2345"}""".toByteArray(Charsets.UTF_8))
        val respCt = respSealed.copyOfRange(0, respSealed.size - 16)
        val respTag = respSealed.copyOfRange(respSealed.size - 16, respSealed.size)
        val respEnvelope = listOf(
            "VDLR1",
            OfflineLicenseVerifier.encodeBase64Url(respIv),
            OfflineLicenseVerifier.encodeBase64Url(respTag),
            OfflineLicenseVerifier.encodeBase64Url(respCt),
        ).joinToString(".")
        val decResp = TransportCryptoBox.openResponseStrict(
            responseBodyRaw = """{"r":"$respEnvelope"}""",
            responseKey = sealed.responseKey,
            routePath = route,
        )
        assertTrue(decResp.contains("VMP-ABCD-2345"))

        // Wrong route AAD must throw
        val wrongRouteFailed = runCatching {
            TransportCryptoBox.openResponseStrict("""{"r":"$respEnvelope"}""", sealed.responseKey, "/api/v1/client/sync")
        }.isFailure
        assertTrue("Wrong route AAD must fail decryption", wrongRouteFailed)

        // Plaintext downgrade must throw when responseKey != null
        val downgradeFailed = runCatching {
            TransportCryptoBox.openResponseStrict("""{"ok":true}""", sealed.responseKey, route)
        }.isFailure
        assertTrue("Plaintext downgrade must be refused", downgradeFailed)
    }
}
