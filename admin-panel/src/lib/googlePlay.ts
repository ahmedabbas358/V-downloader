import crypto from "node:crypto";
import { base64UrlEncode, decryptSecret } from "./crypto";
import type { GooglePlayProviderConfig, StripeProviderConfig } from "./types";

interface GoogleServiceAccount {
  client_email: string;
  private_key: string;
  token_uri?: string;
}

const GOOGLE_SCOPE = "https://www.googleapis.com/auth/androidpublisher";

async function fetchGoogleAccessToken(sa: GoogleServiceAccount): Promise<string> {
  const nowSec = Math.floor(Date.now() / 1000);
  const tokenUri = sa.token_uri || "https://oauth2.googleapis.com/token";
  const headerB64 = base64UrlEncode(Buffer.from(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claimB64 = base64UrlEncode(
    Buffer.from(
      JSON.stringify({
        iss: sa.client_email,
        scope: GOOGLE_SCOPE,
        aud: tokenUri,
        iat: nowSec,
        exp: nowSec + 3600,
      })
    )
  );
  const signingInput = `${headerB64}.${claimB64}`;
  const signer = crypto.createSign("RSA-SHA256");
  signer.update(signingInput, "utf8");
  signer.end();
  const signatureB64 = base64UrlEncode(signer.sign(sa.private_key));
  const assertion = `${signingInput}.${signatureB64}`;

  const response = await fetch(tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!response.ok) {
    throw new Error(`Google OAuth token exchange failed (HTTP ${response.status})`);
  }
  const data = (await response.json()) as { access_token?: string };
  if (!data.access_token) throw new Error("Missing access_token in Google OAuth response");
  return data.access_token;
}

function parseServiceAccount(config: GooglePlayProviderConfig): GoogleServiceAccount | null {
  if (!config.serviceAccountJsonEnc) return null;
  try {
    const raw = decryptSecret(config.serviceAccountJsonEnc);
    const parsed = JSON.parse(raw) as GoogleServiceAccount;
    if (!parsed.client_email || !parsed.private_key) return null;
    return parsed;
  } catch {
    return null;
  }
}

export interface GooglePlayVerifyResult {
  configured: boolean;
  verified: boolean;
  isLifetime: boolean;
  expiresAtMs: number | null;
  orderId: string;
  revokedReason?: string;
}

/**
 * Verifies a Google Play Billing purchase token directly against Google Play Developer API v3.
 */
export async function verifyGooglePlayPurchase(
  config: GooglePlayProviderConfig,
  params: { purchaseToken: string; productId: string; isSubscription: boolean; packageName: string }
): Promise<GooglePlayVerifyResult> {
  const sa = parseServiceAccount(config);
  if (!sa) {
    return {
      configured: false,
      verified: false,
      isLifetime: !params.isSubscription,
      expiresAtMs: null,
      orderId: "",
    };
  }

  const accessToken = await fetchGoogleAccessToken(sa);
  const pkg = encodeURIComponent(params.packageName || config.packageName);
  const token = encodeURIComponent(params.purchaseToken);

  if (params.isSubscription) {
    const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${pkg}/purchases/subscriptionsv2/tokens/${token}`;
    const res = await fetch(url, {
      headers: { Authorization: `Bearer ${accessToken}` },
    });
    if (!res.ok) {
      return {
        configured: true,
        verified: false,
        isLifetime: false,
        expiresAtMs: null,
        orderId: "",
        revokedReason: `Google Play Developer API rejected subscription (HTTP ${res.status})`,
      };
    }
    const body = (await res.json()) as {
      subscriptionState?: string;
      latestOrderId?: string;
      lineItems?: Array<{ productId?: string; expiryTime?: string }>;
    };
    const state = body.subscriptionState || "";
    const active =
      state === "SUBSCRIPTION_STATE_ACTIVE" ||
      state === "SUBSCRIPTION_STATE_IN_GRACE_PERIOD";
    const items = Array.isArray(body.lineItems) ? body.lineItems : [];
    const matchingItem = items.find((item) => item.productId === params.productId);
    if (items.length > 0 && !matchingItem) {
      return {
        configured: true,
        verified: false,
        isLifetime: false,
        expiresAtMs: null,
        orderId: body.latestOrderId || "",
        revokedReason: `Google Play SKU mismatch: token does not grant ${params.productId}`,
      };
    }
    const expiryIso = matchingItem?.expiryTime ?? items[0]?.expiryTime;
    const expiresAtMs = expiryIso ? Date.parse(expiryIso) : null;
    return {
      configured: true,
      verified: active,
      isLifetime: false,
      expiresAtMs: Number.isFinite(expiresAtMs) ? expiresAtMs : null,
      orderId: body.latestOrderId || "",
      revokedReason: active ? undefined : `Google Play subscription state: ${state}`,
    };
  }

  const product = encodeURIComponent(params.productId);
  const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${pkg}/purchases/products/${product}/tokens/${token}`;
  const res = await fetch(url, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (!res.ok) {
    return {
      configured: true,
      verified: false,
      isLifetime: true,
      expiresAtMs: null,
      orderId: "",
      revokedReason: `Google Play product lookup failed (HTTP ${res.status})`,
    };
  }
  const body = (await res.json()) as { purchaseState?: number; orderId?: string };
  const purchased = body.purchaseState === 0;
  return {
    configured: true,
    verified: purchased,
    isLifetime: true,
    expiresAtMs: null,
    orderId: body.orderId || "",
    revokedReason: purchased ? undefined : "Google Play one-time purchase canceled or pending",
  };
}

/**
 * Triggers upstream Google Play subscription revocation when Admin revokes a Play subscription
 * and a Google Service Account is configured.
 */
export async function revokeGooglePlaySubscriptionUpstream(
  config: GooglePlayProviderConfig,
  purchaseTokenEnc: string
): Promise<{ attempted: boolean; ok: boolean; message: string }> {
  const sa = parseServiceAccount(config);
  if (!sa || !purchaseTokenEnc) {
    return {
      attempted: false,
      ok: true,
      message: "Revoked in V-Downloader Admin Ledger (no upstream Google Service Account token attached)",
    };
  }
  try {
    const rawToken = decryptSecret(purchaseTokenEnc, "vdl-purchase-token-v1");
    const accessToken = await fetchGoogleAccessToken(sa);
    const pkg = encodeURIComponent(config.packageName);
    const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${pkg}/purchases/subscriptionsv2/tokens/${encodeURIComponent(
      rawToken
    )}:revoke`;
    const res = await fetch(url, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ revocationContext: { fullRefund: {} } }),
    });
    if (!res.ok) {
      return {
        attempted: true,
        ok: false,
        message: `Google Play revoke API returned HTTP ${res.status}`,
      };
    }
    return {
      attempted: true,
      ok: true,
      message: "Successfully revoked & refunded upstream in Google Play",
    };
  } catch (err) {
    return {
      attempted: true,
      ok: false,
      message: err instanceof Error ? err.message : "Upstream Google Play revoke error",
    };
  }
}

/**
 * Verifies Stripe webhook signature (`Stripe-Signature: t=...,v1=...`) with timing-safe comparison.
 */
export function verifyStripeWebhookSignature(
  rawBody: string,
  stripeSigHeader: string | null,
  stripeConfig: StripeProviderConfig,
  toleranceSec = 300
): boolean {
  if (!stripeSigHeader || !stripeConfig.webhookSecretEnc) return false;
  try {
    const secret = decryptSecret(stripeConfig.webhookSecretEnc);
    const parts = Object.fromEntries(
      stripeSigHeader.split(",").map((kv) => {
        const idx = kv.indexOf("=");
        return idx > 0 ? [kv.slice(0, idx).trim(), kv.slice(idx + 1).trim()] : ["", ""];
      })
    );
    const timestamp = Number(parts.t);
    const sigHex = parts.v1;
    if (!timestamp || !sigHex) return false;
    const ageSec = Math.abs(Math.floor(Date.now() / 1000) - timestamp);
    if (ageSec > toleranceSec) return false;

    const expected = crypto
      .createHmac("sha256", secret)
      .update(`${timestamp}.${rawBody}`, "utf8")
      .digest();
    const actual = Buffer.from(sigHex, "hex");
    if (expected.length !== actual.length) return false;
    return crypto.timingSafeEqual(expected, actual);
  } catch {
    return false;
  }
}
