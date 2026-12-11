import crypto from "node:crypto";
import { decryptSecret } from "./crypto.ts";

/**
 * Verifies Lemon Squeezy `X-Signature` HMAC-SHA256 hex digest with timing-safe equality.
 */
export function verifyLemonSqueezySignature(
  rawBody: string,
  signatureHex: string | null,
  webhookSecretEnc: string
): boolean {
  if (!signatureHex || !webhookSecretEnc) return false;
  try {
    const secret = decryptSecret(webhookSecretEnc);
    const expected = crypto.createHmac("sha256", secret).update(rawBody, "utf8").digest();
    const actual = Buffer.from(signatureHex.trim(), "hex");
    if (expected.length !== actual.length) return false;
    return crypto.timingSafeEqual(expected, actual);
  } catch {
    return false;
  }
}

/**
 * Verifies Paddle Billing `Paddle-Signature: ts=<unix>;h1=<hex>` with replay window check.
 */
export function verifyPaddleWebhookSignature(
  rawBody: string,
  paddleSigHeader: string | null,
  webhookSecretEnc: string,
  toleranceSec = 300
): boolean {
  if (!paddleSigHeader || !webhookSecretEnc) return false;
  try {
    const secret = decryptSecret(webhookSecretEnc);
    const parts = Object.fromEntries(
      paddleSigHeader.split(";").map((kv) => {
        const idx = kv.indexOf("=");
        return idx > 0 ? [kv.slice(0, idx).trim(), kv.slice(idx + 1).trim()] : ["", ""];
      })
    );
    const ts = Number(parts.ts);
    const h1 = parts.h1;
    if (!ts || !h1) return false;
    if (Math.abs(Math.floor(Date.now() / 1000) - ts) > toleranceSec) return false;

    const expected = crypto.createHmac("sha256", secret).update(`${ts}:${rawBody}`, "utf8").digest();
    const actual = Buffer.from(h1, "hex");
    if (expected.length !== actual.length) return false;
    return crypto.timingSafeEqual(expected, actual);
  } catch {
    return false;
  }
}
