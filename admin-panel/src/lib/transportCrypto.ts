import crypto from "node:crypto";
import { base64UrlDecode, base64UrlEncode, getSigningKeyMaterial } from "./crypto.ts";

const REQ_PREFIX = "VDLE1";
const RESP_PREFIX = "VDLR1";
const MAX_CLOCK_SKEW_MS = 5 * 60 * 1000;
const MAX_REPLAY_ENTRIES = 10_000;

const seenNonces = new Map<string, number>();

function getTransportPrivateKeyPem(overridePem?: string): string {
  if (overridePem?.trim()) return overridePem.trim();
  const dedicated = process.env.VDL_TRANSPORT_PRIVATE_KEY_PEM?.trim();
  if (dedicated) {
    return dedicated.includes("BEGIN") ? dedicated.replace(/\\n/g, "\n") : dedicated;
  }
  return getSigningKeyMaterial().privateKeyPem;
}

/**
 * Pure RFC 5869 HKDF-SHA256 implementation (matches Android pure-Kotlin implementation bit-for-bit).
 */
export function hkdfSha256(
  ikm: Buffer,
  salt: Buffer,
  info: Buffer,
  length = 32
): Buffer {
  const effectiveSalt = salt.length > 0 ? salt : Buffer.alloc(32, 0);
  const prk = crypto.createHmac("sha256", effectiveSalt).update(ikm).digest();
  const blocks: Buffer[] = [];
  let prev = Buffer.alloc(0);
  let counter = 1;
  while (Buffer.concat(blocks).length < length) {
    const hmac = crypto.createHmac("sha256", prk);
    hmac.update(prev);
    hmac.update(info);
    hmac.update(Buffer.from([counter]));
    prev = hmac.digest();
    blocks.push(prev);
    counter += 1;
  }
  return Buffer.concat(blocks).subarray(0, length);
}

function recordNonceAndCheckReplay(nonce: string, nowMs: number): boolean {
  if (seenNonces.size > MAX_REPLAY_ENTRIES) {
    for (const [k, exp] of seenNonces.entries()) {
      if (exp <= nowMs) seenNonces.delete(k);
    }
    if (seenNonces.size > MAX_REPLAY_ENTRIES) {
      const oldestKey = seenNonces.keys().next().value;
      if (oldestKey) seenNonces.delete(oldestKey);
    }
  }
  const existingExp = seenNonces.get(nonce);
  if (existingExp && existingExp > nowMs) return true; // Replay detected!
  seenNonces.set(nonce, nowMs + MAX_CLOCK_SKEW_MS + 60_000);
  return false;
}

export interface EncryptedTransportContext {
  encrypted: true;
  responseKey: Buffer;
  routePath: string;
  nonce: string;
  encryptJson: (payload: unknown, status?: number, extraHeaders?: Record<string, string>) => Response;
}

export type DecodedClientTransport<T> =
  | {
      ok: true;
      encrypted: true;
      data: T;
      ctx: EncryptedTransportContext;
      toResponse: (payload: unknown, status?: number, extraHeaders?: Record<string, string>) => Response;
    }
  | {
      ok: true;
      encrypted: false;
      data: T;
      toResponse: (payload: unknown, status?: number, extraHeaders?: Record<string, string>) => Response;
    }
  | {
      ok: false;
      reason: string;
    };

/**
 * Encrypts a response payload with AES-256-GCM bound to the request's derived ephemeral response key.
 */
export function sealTransportResponse(
  payload: unknown,
  responseKey: Buffer,
  routePath: string
): string {
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", responseKey, iv);
  cipher.setAAD(Buffer.from(`${RESP_PREFIX}|${routePath}`, "utf8"));
  const ct = Buffer.concat([cipher.update(JSON.stringify(payload), "utf8"), cipher.final()]);
  const tag = cipher.getAuthTag();
  return [RESP_PREFIX, base64UrlEncode(iv), base64UrlEncode(tag), base64UrlEncode(ct)].join(".");
}

/**
 * Helper for tests / tooling to build a `VDLE1` encrypted client request envelope
 * using the server's pinned SPKI public key (ECDH P-256 + HKDF-SHA256 + AES-256-GCM).
 */
export function sealClientTransportRequest(
  payload: unknown,
  serverPublicKeySpkiBase64: string,
  routePath: string,
  options: { tsMs?: number; nonce?: string } = {}
): { envelope: string; responseKey: Buffer; nonce: string } {
  const { publicKey: ephPub, privateKey: ephPriv } = crypto.generateKeyPairSync("ec", {
    namedCurve: "prime256v1",
  });
  const serverPub = crypto.createPublicKey({
    key: Buffer.from(serverPublicKeySpkiBase64.replace(/-----[^-]+-----|\s+/g, ""), "base64"),
    format: "der",
    type: "spki",
  });
  const sharedSecret = crypto.diffieHellman({ privateKey: ephPriv, publicKey: serverPub });
  const iv = crypto.randomBytes(12);
  const nonce = options.nonce || base64UrlEncode(crypto.randomBytes(16));
  const ts = options.tsMs ?? Date.now();
  const reqKey = hkdfSha256(sharedSecret, iv, Buffer.from(`${REQ_PREFIX}-REQ|${routePath}`, "utf8"));
  const responseKey = hkdfSha256(
    sharedSecret,
    iv,
    Buffer.from(`${RESP_PREFIX}-RESP|${routePath}|${nonce}`, "utf8")
  );
  const cipher = crypto.createCipheriv("aes-256-gcm", reqKey, iv);
  cipher.setAAD(Buffer.from(`${REQ_PREFIX}|${routePath}`, "utf8"));
  const inner = JSON.stringify({ ts, nonce, payload });
  const ct = Buffer.concat([cipher.update(inner, "utf8"), cipher.final()]);
  const tag = cipher.getAuthTag();
  const ephPubSpki = ephPub.export({ type: "spki", format: "der" }) as Buffer;
  const envelope = [
    REQ_PREFIX,
    base64UrlEncode(ephPubSpki),
    base64UrlEncode(iv),
    base64UrlEncode(tag),
    base64UrlEncode(ct),
  ].join(".");
  return { envelope, responseKey, nonce };
}

export function openTransportResponse<T>(
  envelope: string,
  responseKey: Buffer,
  routePath: string
): T {
  const parts = envelope.trim().split(".");
  if (parts.length !== 4 || parts[0] !== RESP_PREFIX) {
    throw new Error("Malformed VDLR1 envelope");
  }
  const iv = base64UrlDecode(parts[1]);
  const tag = base64UrlDecode(parts[2]);
  const ct = base64UrlDecode(parts[3]);
  const decipher = crypto.createDecipheriv("aes-256-gcm", responseKey, iv);
  decipher.setAAD(Buffer.from(`${RESP_PREFIX}|${routePath}`, "utf8"));
  decipher.setAuthTag(tag);
  const pt = Buffer.concat([decipher.update(ct), decipher.final()]).toString("utf8");
  return JSON.parse(pt) as T;
}

/**
 * Unwraps a `VDLE1` encrypted client envelope with strict clock-skew + nonce replay checks.
 */
export function openClientTransportRequest<T>(
  envelope: string,
  routePath: string,
  options: { overridePrivateKeyPem?: string; nowMs?: number; skipReplayCache?: boolean } = {}
): DecodedClientTransport<T> {
  const parts = envelope.trim().split(".");
  if (parts.length !== 5 || parts[0] !== REQ_PREFIX) {
    return { ok: false, reason: "Malformed encrypted envelope" };
  }
  try {
    const serverPrivPem = getTransportPrivateKeyPem(options.overridePrivateKeyPem);
    const serverPriv = crypto.createPrivateKey(serverPrivPem);
    const ephPubDer = base64UrlDecode(parts[1]);
    const iv = base64UrlDecode(parts[2]);
    const tag = base64UrlDecode(parts[3]);
    const ct = base64UrlDecode(parts[4]);

    if (iv.length !== 12 || tag.length !== 16) {
      return { ok: false, reason: "Invalid GCM nonce/tag length" };
    }

    const ephPub = crypto.createPublicKey({ key: ephPubDer, format: "der", type: "spki" });
    const sharedSecret = crypto.diffieHellman({ privateKey: serverPriv, publicKey: ephPub });
    const reqKey = hkdfSha256(sharedSecret, iv, Buffer.from(`${REQ_PREFIX}-REQ|${routePath}`, "utf8"));

    const decipher = crypto.createDecipheriv("aes-256-gcm", reqKey, iv);
    decipher.setAAD(Buffer.from(`${REQ_PREFIX}|${routePath}`, "utf8"));
    decipher.setAuthTag(tag);
    const plaintext = Buffer.concat([decipher.update(ct), decipher.final()]).toString("utf8");
    const parsed = JSON.parse(plaintext) as { ts?: number; nonce?: string; payload?: T };

    const nowMs = options.nowMs ?? Date.now();
    if (
      typeof parsed.ts !== "number" ||
      Math.abs(nowMs - parsed.ts) > MAX_CLOCK_SKEW_MS
    ) {
      return { ok: false, reason: "Expired transport timestamp" };
    }
    if (typeof parsed.nonce !== "string" || parsed.nonce.length < 12 || parsed.nonce.length > 128) {
      return { ok: false, reason: "Invalid transport nonce" };
    }
    if (!options.skipReplayCache && recordNonceAndCheckReplay(parsed.nonce, nowMs)) {
      return { ok: false, reason: "Replayed request rejected" };
    }

    const responseKey = hkdfSha256(
      sharedSecret,
      iv,
      Buffer.from(`${RESP_PREFIX}-RESP|${routePath}|${parsed.nonce}`, "utf8")
    );
    const encryptJson = (
      payload: unknown,
      status = 200,
      extraHeaders: Record<string, string> = {}
    ): Response => {
      const sealed = sealTransportResponse(payload, responseKey, routePath);
      return Response.json(
        { r: sealed },
        {
          status,
          headers: {
            "Cache-Control": "no-store",
            "X-VDL-Enc": RESP_PREFIX,
            ...extraHeaders,
          },
        }
      );
    };

    return {
      ok: true,
      encrypted: true,
      data: parsed.payload as T,
      ctx: {
        encrypted: true,
        responseKey,
        routePath,
        nonce: parsed.nonce,
        encryptJson,
      },
      toResponse: encryptJson,
    };
  } catch {
    return { ok: false, reason: "Transport decryption failed" };
  }
}

export async function decodeIncomingClientRequest<T>(
  request: Request,
  routePath: string,
  requireEncrypted = false
): Promise<DecodedClientTransport<T>> {
  const rawBody = await request.text().catch(() => "");
  const trimmed = rawBody.trim();
  if (!trimmed) {
    return { ok: false, reason: "Empty body" };
  }

  let envelopeStr = "";
  if (trimmed.startsWith(`${REQ_PREFIX}.`)) {
    envelopeStr = trimmed;
  } else {
    try {
      const parsed = JSON.parse(trimmed) as { e?: unknown };
      if (typeof parsed?.e === "string" && parsed.e.startsWith(`${REQ_PREFIX}.`)) {
        envelopeStr = parsed.e;
      } else if (!requireEncrypted) {
        return {
          ok: true,
          encrypted: false,
          data: parsed as T,
          toResponse: (payload, status = 200, extraHeaders = {}) =>
            Response.json(payload, {
              status,
              headers: { "Cache-Control": "no-store", ...extraHeaders },
            }),
        };
      }
    } catch {
      return { ok: false, reason: "Malformed JSON" };
    }
  }

  if (envelopeStr) {
    return openClientTransportRequest<T>(envelopeStr, routePath);
  }
  return { ok: false, reason: "Encrypted transport required" };
}
