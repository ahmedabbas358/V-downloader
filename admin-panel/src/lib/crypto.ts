import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import type { SignedLicensePayload } from "./types";

const DATA_DIR =
  process.env.VERCEL === "1"
    ? path.join(os.tmpdir(), "vdl-admin-data")
    : path.join(process.cwd(), ".data");
const KEY_VAULT_PATH = path.join(DATA_DIR, "ecdsa-signing-key.enc");

function ensureDataDir(): void {
  if (!fs.existsSync(DATA_DIR)) {
    fs.mkdirSync(DATA_DIR, { recursive: true, mode: 0o700 });
  }
}

/**
 * Derives a stable 256-bit AES-GCM master key from ADMIN_MASTER_ENCRYPTION_KEY.
 * In development without an explicit env var, creates and persists a strong random key
 * inside `.data/master.key` (gitignored).
 */
function resolveMasterKey(): Buffer {
  const envKey = process.env.ADMIN_MASTER_ENCRYPTION_KEY?.trim();
  if (envKey && envKey.length >= 16) {
    return crypto.createHash("sha256").update(`vdl-master-v1:${envKey}`).digest();
  }
  if (process.env.NODE_ENV === "production") {
    const fallbackSeed = process.env.ADMIN_SESSION_SECRET?.trim() || "";
    if (fallbackSeed.length >= 16) {
      return crypto.createHash("sha256").update(`vdl-prod-fallback:${fallbackSeed}`).digest();
    }
    throw new Error(
      "ADMIN_MASTER_ENCRYPTION_KEY is required in production to encrypt payment secrets."
    );
  }
  ensureDataDir();
  const localKeyPath = path.join(DATA_DIR, "master.key");
  if (fs.existsSync(localKeyPath)) {
    const hex = fs.readFileSync(localKeyPath, "utf8").trim();
    if (hex.length === 64) return Buffer.from(hex, "hex");
  }
  const generated = crypto.randomBytes(32);
  fs.writeFileSync(localKeyPath, generated.toString("hex"), { mode: 0o600 });
  return generated;
}

export function sha256Hex(input: string | Buffer): string {
  return crypto.createHash("sha256").update(input).digest("hex");
}

export function base64UrlEncode(buf: Buffer | Uint8Array): string {
  return Buffer.from(buf)
    .toString("base64")
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/g, "");
}

export function base64UrlDecode(str: string): Buffer {
  const normalized = str.replace(/-/g, "+").replace(/_/g, "/");
  const pad = normalized.length % 4 === 0 ? "" : "=".repeat(4 - (normalized.length % 4));
  return Buffer.from(normalized + pad, "base64");
}

/**
 * Encrypts sensitive strings (payment credentials, TOTP secret, private key) with AES-256-GCM.
 */
export function encryptSecret(plaintext: string, aad = "vdl-secret-v1"): string {
  if (!plaintext) return "";
  const key = resolveMasterKey();
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
  cipher.setAAD(Buffer.from(aad, "utf8"));
  const encrypted = Buffer.concat([cipher.update(plaintext, "utf8"), cipher.final()]);
  const tag = cipher.getAuthTag();
  return `v1.${base64UrlEncode(iv)}.${base64UrlEncode(tag)}.${base64UrlEncode(encrypted)}`;
}

export function decryptSecret(sealed: string, aad = "vdl-secret-v1"): string {
  if (!sealed) return "";
  const parts = sealed.split(".");
  if (parts.length !== 4 || parts[0] !== "v1") {
    throw new Error("Malformed encrypted secret envelope");
  }
  const key = resolveMasterKey();
  const iv = base64UrlDecode(parts[1]);
  const tag = base64UrlDecode(parts[2]);
  const ciphertext = base64UrlDecode(parts[3]);
  const decipher = crypto.createDecipheriv("aes-256-gcm", key, iv);
  decipher.setAAD(Buffer.from(aad, "utf8"));
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(ciphertext), decipher.final()]).toString("utf8");
}

export function maskSecret(rawOrEncrypted: string, isEncrypted = true): {
  configured: boolean;
  preview: string;
} {
  if (!rawOrEncrypted) return { configured: false, preview: "" };
  try {
    const raw = isEncrypted ? decryptSecret(rawOrEncrypted) : rawOrEncrypted;
    if (!raw) return { configured: false, preview: "" };
    if (raw.length <= 8) return { configured: true, preview: "••••••••" };
    return {
      configured: true,
      preview: `${raw.slice(0, 4)}••••••${raw.slice(-4)}`,
    };
  } catch {
    return { configured: true, preview: "encrypted••••" };
  }
}

export interface SigningKeyMaterial {
  privateKeyPem: string;
  publicKeyPem: string;
  /** Raw SPKI DER encoded as Base64Url — ready to paste into Android `LICENSE_PUBLIC_KEY_SPKI_B64` */
  publicKeySpkiBase64: string;
  keyFingerprintSha256: string;
  source: "env" | "local-vault" | "ephemeral";
}

let cachedKeyMaterial: SigningKeyMaterial | null = null;

function buildKeyMaterial(
  privateKeyPem: string,
  source: "env" | "local-vault" | "ephemeral"
): SigningKeyMaterial {
  const privKey = crypto.createPrivateKey(privateKeyPem);
  const pubKey = crypto.createPublicKey(privKey);
  const publicKeyPem = pubKey.export({ type: "spki", format: "pem" }).toString();
  const publicKeyDer = pubKey.export({ type: "spki", format: "der" }) as Buffer;
  const publicKeySpkiBase64 = publicKeyDer.toString("base64");
  const keyFingerprintSha256 = sha256Hex(publicKeyDer);
  return {
    privateKeyPem,
    publicKeyPem,
    publicKeySpkiBase64,
    keyFingerprintSha256,
    source,
  };
}

export function getSigningKeyMaterial(): SigningKeyMaterial {
  if (cachedKeyMaterial) return cachedKeyMaterial;

  const envPem = process.env.VDL_SIGNING_PRIVATE_KEY_PEM?.replace(/\\n/g, "\n").trim();
  if (envPem) {
    try {
      cachedKeyMaterial = buildKeyMaterial(envPem, "env");
      return cachedKeyMaterial;
    } catch {
      console.error("[crypto] Invalid VDL_SIGNING_PRIVATE_KEY_PEM; falling back to ephemeral key.");
    }
  }

  const isEphemeralServerless = process.env.VERCEL === "1";

  try {
    ensureDataDir();
    if (fs.existsSync(KEY_VAULT_PATH)) {
      const sealed = fs.readFileSync(KEY_VAULT_PATH, "utf8").trim();
      const pem = decryptSecret(sealed, "vdl-ecdsa-key-v1");
      cachedKeyMaterial = buildKeyMaterial(pem, isEphemeralServerless ? "ephemeral" : "local-vault");
      return cachedKeyMaterial;
    }
    const { privateKey } = crypto.generateKeyPairSync("ec", {
      namedCurve: "prime256v1",
    });
    const privateKeyPem = privateKey.export({ type: "pkcs8", format: "pem" }).toString();
    fs.writeFileSync(KEY_VAULT_PATH, encryptSecret(privateKeyPem, "vdl-ecdsa-key-v1"), {
      mode: 0o600,
    });
    cachedKeyMaterial = buildKeyMaterial(
      privateKeyPem,
      isEphemeralServerless ? "ephemeral" : "local-vault"
    );
    return cachedKeyMaterial;
  } catch {
    // Serverless read-only FS fallback when VDL_SIGNING_PRIVATE_KEY_PEM was not yet configured
    const { privateKey } = crypto.generateKeyPairSync("ec", {
      namedCurve: "prime256v1",
    });
    const privateKeyPem = privateKey.export({ type: "pkcs8", format: "pem" }).toString();
    cachedKeyMaterial = buildKeyMaterial(privateKeyPem, "ephemeral");
    return cachedKeyMaterial;
  }
}

/**
 * Generates an Android-compatible `VDL1.<b64url(payloadJson)>.<b64url(derSig)>` license key
 * verified locally by `OfflineLicenseVerifier.kt` (`SHA256withECDSA` over P-256).
 */
export function signVdl1License(
  payload: SignedLicensePayload,
  overridePrivateKeyPem?: string
): string {
  const privPem = overridePrivateKeyPem ?? getSigningKeyMaterial().privateKeyPem;
  const payloadB64 = base64UrlEncode(Buffer.from(JSON.stringify(payload), "utf8"));
  const signingInput = `VDL1.${payloadB64}`;
  const signer = crypto.createSign("SHA256");
  signer.update(signingInput, "utf8");
  signer.end();
  const derSignature = signer.sign(privPem);
  return `${signingInput}.${base64UrlEncode(derSignature)}`;
}

/**
 * Verifies a `VDL1` license token against a SPKI Base64 public key.
 */
export function verifyVdl1License(
  token: string,
  publicKeySpkiBase64?: string,
  nowMs = Date.now()
): { valid: true; payload: SignedLicensePayload } | { valid: false; reason: string } {
  const spki = publicKeySpkiBase64 ?? getSigningKeyMaterial().publicKeySpkiBase64;
  const parts = token.trim().split(".");
  if (parts.length !== 3 || parts[0] !== "VDL1") {
    return { valid: false, reason: "Malformed VDL1 token" };
  }
  try {
    const pubKey = crypto.createPublicKey({
      key: base64UrlDecode(spki),
      format: "der",
      type: "spki",
    });
    const verifier = crypto.createVerify("SHA256");
    verifier.update(`${parts[0]}.${parts[1]}`, "utf8");
    verifier.end();
    const ok = verifier.verify(pubKey, base64UrlDecode(parts[2]));
    if (!ok) return { valid: false, reason: "Invalid ECDSA signature" };

    const payload = JSON.parse(base64UrlDecode(parts[1]).toString("utf8")) as SignedLicensePayload;
    if (!payload.isLifetime && (payload.expiresAtMs == null || nowMs > payload.expiresAtMs)) {
      return { valid: false, reason: "License expired" };
    }
    return { valid: true, payload };
  } catch (err) {
    return { valid: false, reason: err instanceof Error ? err.message : "Verification error" };
  }
}

/**
 * Signs an arbitrary JSON response envelope for Android `RemoteControlClient.kt`.
 * Format: `VDLP1.<b64url(payloadJson)>.<b64url(derSig)>`
 */
export function signRemoteEnvelope<T>(payload: T, overridePrivateKeyPem?: string): {
  envelope: string;
  payloadB64: string;
  signatureB64: string;
} {
  const privPem = overridePrivateKeyPem ?? getSigningKeyMaterial().privateKeyPem;
  const payloadB64 = base64UrlEncode(Buffer.from(JSON.stringify(payload), "utf8"));
  const signingInput = `VDLP1.${payloadB64}`;
  const signer = crypto.createSign("SHA256");
  signer.update(signingInput, "utf8");
  signer.end();
  const signatureB64 = base64UrlEncode(signer.sign(privPem));
  return {
    envelope: `${signingInput}.${signatureB64}`,
    payloadB64,
    signatureB64,
  };
}

export function verifyRemoteEnvelope<T>(
  envelope: string,
  publicKeySpkiBase64?: string
): { valid: true; payload: T } | { valid: false; reason: string } {
  const spki = publicKeySpkiBase64 ?? getSigningKeyMaterial().publicKeySpkiBase64;
  const parts = envelope.trim().split(".");
  if (parts.length !== 3 || parts[0] !== "VDLP1") {
    return { valid: false, reason: "Malformed VDLP1 envelope" };
  }
  try {
    const pubKey = crypto.createPublicKey({
      key: base64UrlDecode(spki),
      format: "der",
      type: "spki",
    });
    const verifier = crypto.createVerify("SHA256");
    verifier.update(`${parts[0]}.${parts[1]}`, "utf8");
    verifier.end();
    if (!verifier.verify(pubKey, base64UrlDecode(parts[2]))) {
      return { valid: false, reason: "Invalid envelope signature" };
    }
    const payload = JSON.parse(base64UrlDecode(parts[1]).toString("utf8")) as T;
    return { valid: true, payload };
  } catch (err) {
    return { valid: false, reason: err instanceof Error ? err.message : "Envelope error" };
  }
}

/**
 * Formats an installIdHash (64-char hex) into the human-copyable Support ID shown in Android AboutPage.
 * Example: `VDL-A1B2-C3D4-E5F6`
 */
export function formatSupportDeviceId(installIdHash: string): string {
  const clean = installIdHash.replace(/[^a-fA-F0-9]/g, "").toUpperCase().slice(0, 12);
  if (clean.length < 12) return installIdHash.toUpperCase();
  return `VDL-${clean.slice(0, 4)}-${clean.slice(4, 8)}-${clean.slice(8, 12)}`;
}

export function normalizeDeviceIdentifier(input: string): string {
  const trimmed = input.trim().toLowerCase();
  if (!trimmed) return "";
  if (trimmed.startsWith("vdl-")) {
    return trimmed.replace(/^vdl-/, "").replace(/-/g, "");
  }
  return trimmed;
}

export function deviceIdentifiersMatch(stored: string, incomingHash: string): boolean {
  const a = normalizeDeviceIdentifier(stored);
  const b = normalizeDeviceIdentifier(incomingHash);
  if (!a || !b) return false;
  if (a === b) return true;
  // Support matching short 12-char Support Device ID (`VDL-XXXX-XXXX-XXXX`) against full 64-char SHA-256
  if (a.length === 12 && b.startsWith(a)) return true;
  if (b.length === 12 && a.startsWith(b)) return true;
  return false;
}
