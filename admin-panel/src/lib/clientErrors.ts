export type OpaqueClientErrorCode =
  | "BAD_REQUEST"
  | "CLIENT_REJECTED"
  | "RATE_LIMITED"
  | "CHECKOUT_DISABLED"
  | "CHECKOUT_UNAVAILABLE"
  | "BILLING_UNAVAILABLE"
  | "PURCHASE_REJECTED"
  | "SUBSCRIPTION_INACTIVE"
  | "SERVER_ERROR";

/**
 * Strips URLs, hostnames, internal provider keys, status codes, and stack artifacts
 * before returning any error or revocation string to unauthenticated client endpoints.
 */
export function sanitizeClientErrorText(raw: string | undefined | null, fallback = "Unable to complete verification"): string {
  if (!raw || !raw.trim()) return fallback;
  const cleaned = raw
    .replace(/https?:\/\/\S+/gi, "[endpoint]")
    .replace(/\b[a-z0-9.-]+\.(?:vercel\.app|railway\.app|onrender\.com|fly\.dev|workers\.dev|googleapis\.com|stripe\.com)\b/gi, "[service]")
    .replace(/\b(?:service account|rtdn|vdl_vault|master key|vercel|postgres|neon|blob|etag|stack|exception)\b/gi, "service")
    .replace(/\s+/g, " ")
    .trim();
  return cleaned ? cleaned.slice(0, 140) : fallback;
}

export function clientOpaqueJsonError(
  status: number,
  code: OpaqueClientErrorCode,
  extra?: Record<string, unknown>
) {
  const safeMessageByCode: Record<OpaqueClientErrorCode, string> = {
    BAD_REQUEST: "Invalid request parameters",
    CLIENT_REJECTED: "Client verification failed",
    RATE_LIMITED: "Too many requests; please wait briefly",
    CHECKOUT_DISABLED: "Direct checkout is currently unavailable",
    CHECKOUT_UNAVAILABLE: "Payment gateway is temporarily unavailable",
    BILLING_UNAVAILABLE: "Verification service is temporarily unavailable",
    PURCHASE_REJECTED: "Purchase could not be confirmed",
    SUBSCRIPTION_INACTIVE: "Subscription is no longer active",
    SERVER_ERROR: "Service temporarily unavailable",
  };
  return Response.json(
    {
      ok: false,
      code,
      error: safeMessageByCode[code],
      ...(extra ?? {}),
    },
    { status }
  );
}
