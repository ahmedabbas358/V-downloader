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
data class DirectTransferMethodInfo(
    val id: String = "",
    val nameAr: String = "",
    val nameEn: String = "",
    val accountIdentifier: String = "",
    val accountHolderName: String = "",
    val currency: String = "USD",
    val instructionsAr: String = "",
    val instructionsEn: String = "",
    val enabled: Boolean = true,
) {
    fun displayName(isArabic: Boolean): String =
        if (isArabic) nameAr.ifBlank { nameEn } else nameEn.ifBlank { nameAr }

    fun displayInstructions(isArabic: Boolean): String =
        if (isArabic) instructionsAr.ifBlank { instructionsEn } else instructionsEn.ifBlank { instructionsAr }
}

@Serializable
data class DirectPaymentMethodsInfo(
    val stripeEnabled: Boolean = false,
    val lemonSqueezyEnabled: Boolean = false,
    val paddleEnabled: Boolean = false,
    val manualEnabled: Boolean = false,
    val manualMethodsLabel: String = "",
    val manualInstructionsAr: String = "",
    val manualInstructionsEn: String = "",
    val transferMethods: List<DirectTransferMethodInfo> = emptyList(),
) {
    val hasInstantGateway: Boolean
        get() = stripeEnabled || lemonSqueezyEnabled || paddleEnabled

    val hasAnyDirectMethod: Boolean
        get() = hasInstantGateway || manualEnabled || transferMethods.any { it.enabled }
}

@Serializable
data class ClientTransferOrderStatus(
    val id: String = "",
    val orderCode: String = "",
    val productId: String = "",
    val methodLabel: String = "",
    val amountUsdCents: Int = 0,
    val currency: String = "USD",
    val status: String = "PENDING",
    val referenceCode: String = "",
    val rejectionReason: String = "",
    val createdAtMs: Long = 0L,
    val reviewedAtMs: Long? = null,
    val expiresAtMs: Long? = null,
)

@Serializable
internal data class DirectCheckoutOptionsWireResponse(
    val ok: Boolean = false,
    val directPaymentsEnabled: Boolean = false,
    val paymentPhase: String = "DIRECT_LOCAL_ONLY",
    val methods: DirectPaymentMethodsInfo = DirectPaymentMethodsInfo(),
)

@Serializable
internal data class DirectTransferOrderWireResponse(
    val ok: Boolean = false,
    val mode: String = "",
    val orderCode: String = "",
    val requestId: String = "",
    val productId: String = "",
    val amountUsdCents: Int = 0,
    val currency: String = "USD",
    val expiresAtMs: Long? = null,
    val rail: DirectTransferMethodInfo? = null,
    val code: String = "",
    val error: String = "",
)

@Serializable
internal data class DirectOrdersListWireResponse(
    val ok: Boolean = false,
    val orders: List<ClientTransferOrderStatus> = emptyList(),
)

@Serializable
internal data class DirectSessionWireResponse(
    val ok: Boolean = false,
    val mode: String = "",
    val provider: String = "",
    val checkoutUrl: String = "",
    val requestId: String = "",
    val orderCode: String = "",
    val referenceCode: String = "",
    val code: String = "",
    val error: String = "",
)

@Serializable
private data class DirectOptionsRequest(
    val action: String = "get_options",
    val channel: String,
    val packageName: String,
    val installIdHash: String,
)

@Serializable
private data class DirectCreateOrderRequest(
    val action: String = "create_transfer_order",
    val channel: String,
    val packageName: String,
    val installIdHash: String,
    val productId: String,
    val methodId: String,
)

@Serializable
private data class DirectOrderStatusRequest(
    val action: String = "get_order_status",
    val channel: String,
    val packageName: String,
    val installIdHash: String,
)

@Serializable
private data class DirectManualPaymentSubmitRequest(
    val action: String = "submit_manual_payment",
    val channel: String,
    val packageName: String,
    val installIdHash: String,
    val orderCode: String = "",
    val methodId: String = "",
    val productId: String,
    val payerName: String,
    val payerContact: String,
    val methodLabel: String,
    val referenceCode: String,
)

sealed interface DirectCheckoutOutcome {
    data class RedirectReady(val checkoutUrl: String, val provider: String) : DirectCheckoutOutcome

    data class TransferOrderCreated(
        val orderCode: String,
        val requestId: String,
        val productId: String,
        val amountUsdCents: Int,
        val currency: String,
        val expiresAtMs: Long?,
        val rail: DirectTransferMethodInfo?,
    ) : DirectCheckoutOutcome

    data class ManualSubmitted(
        val requestId: String,
        val referenceCode: String,
        val orderCode: String = "",
    ) : DirectCheckoutOutcome

    data class DuplicateReference(val reason: String) : DirectCheckoutOutcome

    data class Unavailable(val reason: String) : DirectCheckoutOutcome
}

/**
 * E2E-encrypted (`VDLE1`/`VDLR1`) multi-endpoint HTTPS client for the Cardless Direct Payment
 * Engine (non-Play distribution channels ONLY — strictly blocked for `BillingChannel.PLAY`).
 */
class DirectCheckoutClient(
    private val defaultVerifyEndpointUrl: String,
    private val endpointsProvider: () -> List<String> = { listOf(defaultVerifyEndpointUrl) },
    private val onHealthyBaseUrlSelected: (String) -> Unit = {},
    private val httpClient: OkHttpClient = defaultHttpClient,
    private val publicKeySpkiBase64: String = "",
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
        postWithFailover(payload) { _, raw ->
            val parsed = json.decodeFromString<DirectCheckoutOptionsWireResponse>(raw)
            if (parsed.ok && parsed.directPaymentsEnabled) parsed.methods else null
        }
    }

    suspend fun createTransferOrder(
        channel: BillingChannel,
        packageName: String,
        installIdHash: String,
        productId: String,
        methodId: String,
    ): DirectCheckoutOutcome = withContext(Dispatchers.IO) {
        if (channel == BillingChannel.PLAY) {
            return@withContext DirectCheckoutOutcome.Unavailable("Checkout is unavailable on this channel")
        }
        val payload =
            json.encodeToString(
                DirectCreateOrderRequest(
                    channel = channel.name,
                    packageName = packageName,
                    installIdHash = installIdHash,
                    productId = productId,
                    methodId = methodId.ifBlank { "manual" },
                )
            )
        postWithFailover(payload) { statusCode, raw ->
            val parsed = runCatching {
                json.decodeFromString<DirectTransferOrderWireResponse>(raw)
            }.getOrNull() ?: return@postWithFailover null
            if (statusCode in 200..299 && parsed.ok && parsed.orderCode.isNotBlank()) {
                DirectCheckoutOutcome.TransferOrderCreated(
                    orderCode = parsed.orderCode,
                    requestId = parsed.requestId,
                    productId = parsed.productId.ifBlank { productId },
                    amountUsdCents = parsed.amountUsdCents,
                    currency = parsed.currency,
                    expiresAtMs = parsed.expiresAtMs,
                    rail = parsed.rail,
                )
            } else if (statusCode == 403 || statusCode == 429) {
                DirectCheckoutOutcome.Unavailable("Direct checkout is currently unavailable")
            } else {
                null
            }
        } ?: DirectCheckoutOutcome.Unavailable("Could not create transfer order right now")
    }

    suspend fun fetchOrderStatuses(
        channel: BillingChannel,
        packageName: String,
        installIdHash: String,
    ): List<ClientTransferOrderStatus> = withContext(Dispatchers.IO) {
        if (channel == BillingChannel.PLAY || installIdHash.isBlank()) return@withContext emptyList()
        val payload =
            json.encodeToString(
                DirectOrderStatusRequest(
                    channel = channel.name,
                    packageName = packageName,
                    installIdHash = installIdHash,
                )
            )
        postWithFailover(payload) { statusCode, raw ->
            if (statusCode !in 200..299) return@postWithFailover null
            val parsed = json.decodeFromString<DirectOrdersListWireResponse>(raw)
            if (parsed.ok) parsed.orders else null
        }.orEmpty()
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
        orderCode: String = "",
        methodId: String = "",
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
                    orderCode = orderCode.trim().uppercase(),
                    methodId = methodId.trim(),
                    productId = productId,
                    payerName = payerName.trim(),
                    payerContact = payerContact.trim(),
                    methodLabel = methodLabel.trim(),
                    referenceCode = referenceCode.trim(),
                )
            )
        postWithFailover(payload) { statusCode, raw ->
            val parsed = runCatching {
                json.decodeFromString<DirectSessionWireResponse>(raw)
            }.getOrNull() ?: return@postWithFailover null
            when {
                statusCode in 200..299 && parsed.ok && parsed.requestId.isNotBlank() ->
                    DirectCheckoutOutcome.ManualSubmitted(
                        requestId = parsed.requestId,
                        referenceCode = parsed.referenceCode,
                        orderCode = parsed.orderCode,
                    )
                statusCode == 409 || parsed.code == "DUPLICATE_REFERENCE" ->
                    DirectCheckoutOutcome.DuplicateReference(
                        "This transfer reference was already used or expired"
                    )
                statusCode == 403 || statusCode == 429 ->
                    DirectCheckoutOutcome.Unavailable("Unable to submit transfer right now")
                else -> null
            }
        } ?: DirectCheckoutOutcome.Unavailable("Could not submit transfer request right now")
    }

    private inline fun <T> postWithFailover(
        encodedJson: String,
        crossinline parser: (statusCode: Int, decodedJson: String) -> T?,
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
                    val sealed =
                        if (publicKeySpkiBase64.isNotBlank()) {
                            runCatching {
                                TransportCryptoBox.sealRequest(
                                    payloadJson = encodedJson,
                                    serverPublicKeySpkiBase64 = publicKeySpkiBase64,
                                    routePath = CHECKOUT_ROUTE_PATH,
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                    if (publicKeySpkiBase64.isNotBlank() && sealed == null) {
                        return@runCatching null
                    }

                    val body =
                        (sealed?.bodyJson ?: encodedJson).toRequestBody(
                            "application/json; charset=utf-8".toMediaType()
                        )
                    val req =
                        Request.Builder()
                            .url(checkoutUrl)
                            .post(body)
                            .header("Accept", "application/json")
                            .header(
                                TransportCryptoBox.HEADER_CLIENT_ID,
                                TransportCryptoBox.CLIENT_HEADER_VALUE,
                            )
                            .apply {
                                if (sealed != null) {
                                    header(TransportCryptoBox.HEADER_ENC_VERSION, "VDLE1")
                                }
                            }
                            .build()
                    httpClient.newCall(req).execute().use { res ->
                        val raw = res.body?.string().orEmpty()
                        if (raw.isBlank()) return@use null
                        if (!res.isSuccessful && res.code !in listOf(403, 409, 429)) return@use null
                        val decoded =
                            if (sealed != null && raw.trimStart().startsWith("{\"r\"")) {
                                TransportCryptoBox.openResponse(raw, sealed.responseKey, CHECKOUT_ROUTE_PATH)
                            } else if (res.isSuccessful) {
                                TransportCryptoBox.openResponseStrict(
                                    raw,
                                    sealed?.responseKey,
                                    CHECKOUT_ROUTE_PATH,
                                )
                            } else {
                                raw
                            }
                        parser(res.code, decoded)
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
        internal const val CHECKOUT_ROUTE_PATH = "/api/v1/client/checkout"

        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(7, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
