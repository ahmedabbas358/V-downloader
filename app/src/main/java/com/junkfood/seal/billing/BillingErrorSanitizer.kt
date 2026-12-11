package com.junkfood.seal.billing

/**
 * Strips URLs, hostnames, internal status codes, cryptographic/infrastructure identifiers,
 * and raw exception traces before presenting billing or verification errors to users.
 */
object BillingErrorSanitizer {
    private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val HOST_REGEX =
        Regex(
            """\b[a-z0-9.-]+\.(?:vercel\.app|railway\.app|onrender\.com|fly\.dev|workers\.dev|googleapis\.com|stripe\.com|lemonsqueezy\.com|paddle\.com|neon\.tech|supabase\.co)\b""",
            RegexOption.IGNORE_CASE,
        )
    private val IPV4_REGEX = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b""")
    private val INTERNAL_TOKEN_REGEX =
        Regex(
            """\b(?:HTTP\s*\d{3}|status\s*\d{3}|service\s+account|rtdn|vdl_[a-z0-9_]+|master\s+key|keystore|aead|ecdsa|stacktrace|socket|timeout|ssl|tls|json|etag|blob|postgres|neon)\b""",
            RegexOption.IGNORE_CASE,
        )

    fun sanitizeUserMessage(raw: String?, fallback: String): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return fallback

        val scrubbed =
            trimmed
                .replace(URL_REGEX, "")
                .replace(HOST_REGEX, "")
                .replace(IPV4_REGEX, "")
                .replace(INTERNAL_TOKEN_REGEX, "")
                .replace(Regex("""\(\s*\)"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .trim(':', '-', '.', ',', ';')

        // If stripping internal tokens leaves empty or non-descriptive noise, return the safe fallback.
        if (scrubbed.length < 4) return fallback
        return scrubbed.take(140)
    }

    fun sanitizeRevokedReason(raw: String?): String =
        sanitizeUserMessage(raw, "Subscription is no longer active")

    fun mapPlayBillingError(responseCode: Int): String =
        when (responseCode) {
            -2 -> "Store service is currently unavailable on this device"
            -1 -> "Unable to connect to the store right now"
            1 -> "Checkout was canceled"
            2 -> "Store service is temporarily unavailable; please try again"
            3 -> "Store billing is unavailable for this account"
            4 -> "Selected plan is not available right now"
            5 -> "Unable to start purchase flow right now"
            6 -> "Store encountered a temporary verification error"
            7 -> "This plan is already owned; tap Restore purchases"
            8 -> "Action could not be completed on this purchase"
            else -> "Unable to complete purchase at the moment"
        }
}
