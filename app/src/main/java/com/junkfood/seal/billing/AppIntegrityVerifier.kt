package com.junkfood.seal.billing

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

data class IntegrityBinding(
    val packageName: String,
    val signingCertSha256: String,
    val installerPackage: String,
    val isDebuggable: Boolean,
) {
    val isInstalledFromPlayStore: Boolean
        get() = installerPackage == "com.android.vending"

    fun buildVaultAad(installSalt: String): ByteArray =
        "$packageName|$signingCertSha256|$installSalt".toByteArray(Charsets.UTF_8)
}

/**
 * Extracts runtime application signing certificate fingerprint and install metadata
 * to cryptographically bind local entitlement storage to this exact app signature.
 */
object AppIntegrityVerifier {

    fun captureBinding(context: Context): IntegrityBinding {
        val packageName = context.packageName
        val certHash = resolveSigningCertSha256(context)
        val installer = resolveInstallerPackage(context)
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return IntegrityBinding(
            packageName = packageName,
            signingCertSha256 = certHash,
            installerPackage = installer,
            isDebuggable = debuggable,
        )
    }

    @Suppress("DEPRECATION")
    private fun resolveSigningCertSha256(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val rawCertBytes: ByteArray? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    val signingInfo = info.signingInfo
                    val signatures =
                        if (signingInfo == null) null
                        else if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
                        else signingInfo.signingCertificateHistory
                    signatures?.firstOrNull()?.toByteArray()
                } else {
                    val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                    info.signatures?.firstOrNull()?.toByteArray()
                }
            if (rawCertBytes == null || rawCertBytes.isEmpty()) {
                "unknown-cert"
            } else {
                sha256Hex(rawCertBytes)
            }
        }.getOrDefault("unknown-cert")
    }

    @Suppress("DEPRECATION")
    private fun resolveInstallerPackage(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(context.packageName).installingPackageName.orEmpty()
            } else {
                pm.getInstallerPackageName(context.packageName).orEmpty()
            }
        }.getOrDefault("")
    }

    fun sha256Hex(input: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
