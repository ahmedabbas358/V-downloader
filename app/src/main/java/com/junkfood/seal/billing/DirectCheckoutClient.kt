package com.junkfood.seal.billing

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class DirectPaymentMethodsInfo(
    val stripeEnabled: Boolean = false,
    val lemonSqueezyEnabled: Boolean = false,
    val paddleEnabled: Boolean = false,
    val manualEnabled: Boolean = false,
    val manualMethodsLabel: String = "",
    val manualInstructionsAr: String = "",
    val manualInstructionsEn: String = "",
) {
    val hasInstantGateway: Boolean
        get() = stripeEnabled || lemonSqueezyEnabled || paddleEnabled

    val hasAnyDirectMethod: Boolean
        get() = hasInstantGateway || manualEnabled
}

@Serializable
internal data class DirectCheckoutOptionsWireResponse(
    val ok: Boolean = false,
    val directPaymentsEnabled: Boolean = false,
    val methods: DirectPaymentMethodsInfo = DirectPaymentMethodsInfo(),
)

@Serializable
internal data class DirectSessionWireResponse(
    val ok: Boolean = false,
    val mode: String = "",
    val provider: String = "",
    val checkoutUrl: String = "",
    val requestId: String = "",
    val referenceCode: String = "",
)

@Serializable
private data class DirectOptionsRequest(
    val action: String = "get_options",
    val channel: String,
    val packageName: String,
    val installIdHash: String,
)

@Serializable
private data class DirectInstantSessionRequest(
    val action: String = "create_instant_session",
    val channel: String,
    val packageName: String,
    val installIdHash: String,
    val productId: String,
    val preferredProvider: String = "AUTO",
)

@Serializable
private data class DirectManualPaymentSubmitRequest(
    val action: String = "submit_manual_payment",
    val channel: String,
    val packageName: String,
    val installIdHash: String,
    val productId: String,
    val payerName: String,
    val payerContact: String,
    val methodLabel: String,
    val referenceCode: String,
)

sealed interface DirectCheckoutOutcome {
    data class RedirectReady(val checkoutUrl: String, val provider: String) : DirectCheckoutOutcome

    data class ManualSubmitted(val requestId: String, val referenceCode: String) : DirectCheckoutOutcome

    data class Unavailable(val reason: String) : DirectCheckoutOutcome
}

/**
 * Resilient multi-endpoint HTTPS client for non-Play direct instant checkout & local payment submission.
 */
class DirectCheckoutClient(
    private val defaultVerifyEndpointUrl: String,
    private val endpointsProvider: () -> List<String> = { listOf(defaultVerifyEndpointUrl) },
    private val onHealthyBaseUrlSelected: (String) -> Unit = {},
    private val httpClient: OkHttpClient = defaultHttpClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun fetchOptions(
        channel: BillingChannel,
        packageName: String,
        installIdHash: String,
    ): DirectPaymentMethodsInfo? = withContext(Dispatchers.IO) {
        if (channel == BillingChannel.PLAY) return@withContext null
        val payload =
            json.encodeToString(
                DirectOptionsRequest(
                    channel = channel.name,
                    packageName = packageName,
                    installIdHash = installIdHash,
                )
            )
        postWithFailover(payload) { raw ->
            val parsed = json.decodeFromString<DirectCheckoutOptionsWireResponse>(raw)
            if (parsed.ok && parsed.directPaymentsEnabled) parsed.methods else null
        }
    }

    suspend fun createInstantSession(
        channel: BillingChannel,
        packageName: String,
        installIdHash: String,
        productId: String,
        preferredProvider: String = "AUTO",
    ): DirectCheckoutOutcome = withContext(Dispatchers.IO) {
        if (channel == BillingChannel.PLAY) {
            return@withContext DirectCheckoutOutcome.Unavailable("Checkout is unavailable on this channel")
        }
        val payload =
            json.encodeToString(
                DirectInstantSessionRequest(
                    channel = channel.name,
                    packageName = packageName,
                    installIdHash = installIdHash,
                    productId = productId,
                    preferredProvider = preferredProvider,
                )
            )
        postWithFailover(payload) { raw ->
            val parsed = json.decodeFromString<DirectSessionWireResponse>(raw)
            if (parsed.ok && parsed.checkoutUrl.startsWith("https://", ignoreCase = true)) {
                DirectCheckoutOutcome.RedirectReady(parsed.checkoutUrl, parsed.provider)
            } else {
                null
            }
        } ?: DirectCheckoutOutcome.Unavailable("Payment checkout is temporarily unavailable")
    }

    suspend fun submitManualTransfer(
        channel: BillingChannel,
        packageName: String,
        installIdHash: String,
        productId: String,
        payerName: String,
        payerContact: String,
        methodLabel: String,
        referenceCode: String,
    ): DirectCheckoutOutcome = withContext(Dispatchers.IO) {
        if (channel == BillingChannel.PLAY) {
            return@withContext DirectCheckoutOutcome.Unavailable("Checkout is unavailable on this channel")
        }
        val payload =
            json.encodeToString(
                DirectManualPaymentSubmitRequest(
                    channel = channel.name,
                    packageName = packageName,
                    installIdHash = installIdHash,
                    productId = productId,
                    payerName = payerName.trim(),
                    payerContact = payerContact.trim(),
                    methodLabel = methodLabel.trim(),
                    referenceCode = referenceCode.trim(),
                )
            )
        postWithFailover(payload) { raw ->
            val parsed = json.decodeFromString<DirectSessionWireResponse>(raw)
            if (parsed.ok && parsed.requestId.isNotBlank()) {
                DirectCheckoutOutcome.ManualSubmitted(parsed.requestId, parsed.referenceCode)
            } else {
                null
            }
        } ?: DirectCheckoutOutcome.Unavailable("Could not submit transfer request right now")
    }

    private inline fun <T> postWithFailover(
        encodedJson: String,
        crossinline parser: (String) -> T?,
    ): T? {
        val candidates =
            endpointsProvider()
                .map { EndpointFailoverResolver.toCheckoutEndpoint(it) }
                .filter { it.isNotBlank() }
                .ifEmpty {
                    listOf(EndpointFailoverResolver.toCheckoutEndpoint(defaultVerifyEndpointUrl))
                        .filter { it.isNotBlank() }
                }

        for (checkoutUrl in candidates) {
            val result =
                runCatching {
                    val body = encodedJson.toRequestBody("application/json; charset=utf-8".toMediaType())
                    val req =
                        Request.Builder()
                            .url(checkoutUrl)
                            .post(body)
                            .header("Accept", "application/json")
                            .build()
                    httpClient.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@use null
                        val raw = res.body?.string().orEmpty()
                        if (raw.isBlank()) return@use null
                        parser(raw)
                    }
                }.getOrNull()
            if (result != null) {
                val base = EndpointFailoverResolver.toBaseOrigin(checkoutUrl)
                if (base.isNotBlank()) onHealthyBaseUrlSelected(base)
                return result
            }
        }
        return null
    }

    companion object {
        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(7, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
