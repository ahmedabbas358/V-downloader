import crypto from "node:crypto";
import { z } from "zod";
import { decryptSecret, encryptSecret, sha256Hex } from "./crypto.ts";
import type { VaultSnapshot } from "./types.ts";

const BACKUP_PREFIX = "VDLB1";
const BACKUP_AAD = Buffer.from("vdl-portable-vault-backup-v1", "utf8");
const PBKDF2_ITERATIONS = 120_000;

interface DecryptedSecretOverlay {
  adminTotpSecret?: string;
  gpServiceAccountJson?: string;
  gpRtdnBearerToken?: string;
  stripeSecretKey?: string;
  stripeWebhookSecret?: string;
  lsApiKey?: string;
  lsWebhookSecret?: string;
  paddleApiKey?: string;
  paddleWebhookSecret?: string;
  vercelToken?: string;
  vercelDeployHookUrl?: string;
}

interface BackupEnvelopePayload {
  formatVersion: 1;
  exportedAtMs: number;
  sourceDriver: string;
  sourceHost: string;
  sha256: string;
  snapshot: VaultSnapshot;
  portableSecrets?: DecryptedSecretOverlay;
}

const BackupPayloadSchema = z.object({
  formatVersion: z.literal(1),
  exportedAtMs: z.number().int().positive(),
  sourceDriver: z.string().max(80),
  sourceHost: z.string().max(240),
  sha256: z.string().length(64),
  snapshot: z.object({
    policy: z.record(z.unknown()),
    providers: z.record(z.unknown()),
    platformHosting: z.record(z.unknown()),
    security: z.record(z.unknown()),
    subscriptions: z.array(z.record(z.unknown())),
    comps: z.array(z.record(z.unknown())),
    manualPayments: z.array(z.record(z.unknown())),
    auditLogs: z.array(z.record(z.unknown())),
  }),
  portableSecrets: z.record(z.string()).optional(),
});

function base64UrlEncode(buf: Buffer): string {
  return buf.toString("base64").replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function base64UrlDecode(str: string): Buffer {
  const normalized = str.replace(/-/g, "+").replace(/_/g, "/");
  const pad = (4 - (normalized.length % 4)) % 4;
  return Buffer.from(normalized + "=".repeat(pad), "base64");
}

function getBackupMasterFallbackSecret(): string {
  const candidates = [
    process.env.VDL_VAULT_MASTER_KEY?.trim(),
    process.env.VDL_ADMIN_SECRET?.trim(),
    process.env.VDL_SIGNING_PRIVATE_KEY_PEM?.trim(),
  ].filter(Boolean) as string[];
  return candidates[0] || "vdl-dev-backup-fallback-master-secret";
}

function deriveBackupKey(secret: string, salt: Buffer): Buffer {
  return crypto.pbkdf2Sync(secret, salt, PBKDF2_ITERATIONS, 32, "sha256");
}

function tryDecrypt(encValue: string | undefined, aad?: string): string | undefined {
  if (!encValue || !encValue.trim()) return undefined;
  try {
    return decryptSecret(encValue, aad);
  } catch {
    return undefined;
  }
}

function collectPortableSecrets(snapshot: VaultSnapshot): DecryptedSecretOverlay {
  return {
    adminTotpSecret: tryDecrypt(snapshot.security.totpSecretEnc),
    gpServiceAccountJson: tryDecrypt(snapshot.providers.googlePlay.serviceAccountJsonEnc),
    gpRtdnBearerToken: tryDecrypt(snapshot.providers.googlePlay.rtdnBearerTokenEnc),
    stripeSecretKey: tryDecrypt(snapshot.providers.stripe.secretKeyEnc),
    stripeWebhookSecret: tryDecrypt(snapshot.providers.stripe.webhookSecretEnc),
    lsApiKey: tryDecrypt(snapshot.providers.lemonSqueezy.apiKeyEnc),
    lsWebhookSecret: tryDecrypt(snapshot.providers.lemonSqueezy.webhookSecretEnc),
    paddleApiKey: tryDecrypt(snapshot.providers.paddle.apiKeyEnc),
    paddleWebhookSecret: tryDecrypt(snapshot.providers.paddle.webhookSecretEnc),
    vercelToken: tryDecrypt(snapshot.platformHosting.vercelTokenEnc, "vdl-platform-hosting-v1"),
    vercelDeployHookUrl: tryDecrypt(
      snapshot.platformHosting.vercelDeployHookUrlEnc,
      "vdl-platform-hosting-v1"
    ),
  };
}

/**
 * Produces an authenticated, AES-256-GCM encrypted portable backup (`VDLB1...`).
 * When a migration passphrase >= 8 chars is given, the bundle can be restored cleanly onto ANY host
 * even with a different `VDL_VAULT_MASTER_KEY` and re-encrypts gateway secrets automatically.
 */
export function exportEncryptedVaultBackup(
  snapshot: VaultSnapshot,
  options: {
    passphrase?: string;
    sourceDriver: string;
    sourceHost?: string;
  }
): string {
  const pass = options.passphrase?.trim() ?? "";
  if (pass && pass.length < 8) {
    throw new Error("كلمة مرور النسخ الاحتياطي يجب أن لا تقل عن 8 أحرف.");
  }

  const mode = pass ? "passphrase" : "master";
  const secretInput = pass || getBackupMasterFallbackSecret();
  const salt = crypto.randomBytes(16);
  const key = deriveBackupKey(secretInput, salt);
  const iv = crypto.randomBytes(12);

  const canonicalSnapshot = JSON.stringify(snapshot);
  const inner: BackupEnvelopePayload = {
    formatVersion: 1,
    exportedAtMs: Date.now(),
    sourceDriver: options.sourceDriver,
    sourceHost: (options.sourceHost ?? "").slice(0, 200),
    sha256: sha256Hex(canonicalSnapshot),
    snapshot,
    portableSecrets: collectPortableSecrets(snapshot),
  };

  const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
  cipher.setAAD(BACKUP_AAD);
  const encrypted = Buffer.concat([
    cipher.update(JSON.stringify(inner), "utf8"),
    cipher.final(),
  ]);
  const tag = cipher.getAuthTag();

  return [
    BACKUP_PREFIX,
    mode,
    base64UrlEncode(salt),
    base64UrlEncode(iv),
    base64UrlEncode(tag),
    base64UrlEncode(encrypted),
  ].join(".");
}

function reEncryptPortableOverlay(
  snapshot: VaultSnapshot,
  overlay?: DecryptedSecretOverlay
): VaultSnapshot {
  if (!overlay) return snapshot;
  const cloned = structuredClone(snapshot);
  if (overlay.adminTotpSecret) {
    cloned.security.totpSecretEnc = encryptSecret(overlay.adminTotpSecret);
  }
  if (overlay.gpServiceAccountJson) {
    cloned.providers.googlePlay.serviceAccountJsonEnc = encryptSecret(overlay.gpServiceAccountJson);
  }
  if (overlay.gpRtdnBearerToken) {
    cloned.providers.googlePlay.rtdnBearerTokenEnc = encryptSecret(overlay.gpRtdnBearerToken);
  }
  if (overlay.stripeSecretKey) {
    cloned.providers.stripe.secretKeyEnc = encryptSecret(overlay.stripeSecretKey);
  }
  if (overlay.stripeWebhookSecret) {
    cloned.providers.stripe.webhookSecretEnc = encryptSecret(overlay.stripeWebhookSecret);
  }
  if (overlay.lsApiKey) {
    cloned.providers.lemonSqueezy.apiKeyEnc = encryptSecret(overlay.lsApiKey);
  }
  if (overlay.lsWebhookSecret) {
    cloned.providers.lemonSqueezy.webhookSecretEnc = encryptSecret(overlay.lsWebhookSecret);
  }
  if (overlay.paddleApiKey) {
    cloned.providers.paddle.apiKeyEnc = encryptSecret(overlay.paddleApiKey);
  }
  if (overlay.paddleWebhookSecret) {
    cloned.providers.paddle.webhookSecretEnc = encryptSecret(overlay.paddleWebhookSecret);
  }
  if (overlay.vercelToken) {
    cloned.platformHosting.vercelTokenEnc = encryptSecret(
      overlay.vercelToken,
      "vdl-platform-hosting-v1"
    );
  }
  if (overlay.vercelDeployHookUrl) {
    cloned.platformHosting.vercelDeployHookUrlEnc = encryptSecret(
      overlay.vercelDeployHookUrl,
      "vdl-platform-hosting-v1"
    );
  }
  return cloned;
}

export function decryptAndValidateVaultBackup(
  bundle: string,
  passphrase?: string
): {
  exportedAtMs: number;
  sourceDriver: string;
  sourceHost: string;
  snapshot: VaultSnapshot;
} {
  const parts = bundle.trim().split(".");
  if (parts.length !== 6 || parts[0] !== BACKUP_PREFIX) {
    throw new Error("صيغة ملف النسخ الاحتياطي غير صالحة (يتطلب ملف VDLB1).");
  }

  const mode = parts[1];
  if (mode !== "passphrase" && mode !== "master") {
    throw new Error("نوع تشفير النسخة الاحتياطية غير مدعوم.");
  }

  const pass = passphrase?.trim() ?? "";
  if (mode === "passphrase" && !pass) {
    throw new Error("هذه النسخة محمية بكلمة مرور، يرجى إدخال كلمة المرور لفك التشفير.");
  }

  const salt = base64UrlDecode(parts[2]);
  const iv = base64UrlDecode(parts[3]);
  const tag = base64UrlDecode(parts[4]);
  const ciphertext = base64UrlDecode(parts[5]);

  const secretInput = mode === "passphrase" ? pass : getBackupMasterFallbackSecret();
  const key = deriveBackupKey(secretInput, salt);

  let jsonStr = "";
  try {
    const decipher = crypto.createDecipheriv("aes-256-gcm", key, iv);
    decipher.setAAD(BACKUP_AAD);
    decipher.setAuthTag(tag);
    jsonStr = Buffer.concat([decipher.update(ciphertext), decipher.final()]).toString("utf8");
  } catch {
    throw new Error("فشل فك التشفير: كلمة المرور غير صحيحة أو تم العبث بملف النسخة الاحتياطية.");
  }

  const parsedJson = JSON.parse(jsonStr) as unknown;
  const parsed = BackupPayloadSchema.safeParse(parsedJson);
  if (!parsed.success) {
    throw new Error("بنية البيانات داخل النسخة الاحتياطية غير صالحة.");
  }

  const data = parsed.data as unknown as BackupEnvelopePayload;
  const computedHash = sha256Hex(JSON.stringify(data.snapshot));
  if (computedHash !== data.sha256) {
    throw new Error("فشل التحقق من بصمة التكامل SHA-256 للنسخة الاحتياطية.");
  }

  return {
    exportedAtMs: data.exportedAtMs,
    sourceDriver: data.sourceDriver,
    sourceHost: data.sourceHost,
    snapshot: reEncryptPortableOverlay(data.snapshot, data.portableSecrets),
  };
}

export function buildMigrationEnvChecklist(publicKeySpkiBase64: string): string {
  return [
    "# V-Media Pro — Portable Host Migration Environment Variables",
    "# Copy these keys when migrating from Vercel to Railway / Render / Fly.io / VPS",
    "VDL_ADMIN_USER=admin",
    "VDL_ADMIN_PASSWORD=<YOUR_STRONG_PASSWORD>",
    "VDL_ADMIN_SECRET=<32_PLUS_RANDOM_HEX_CHARS>",
    "VDL_VAULT_MASTER_KEY=<32_PLUS_RANDOM_HEX_CHARS>",
    "VDL_SIGNING_PRIVATE_KEY_PEM=<YOUR_EC_P256_PRIVATE_KEY_PEM>",
    `# Matching SPKI Public Key pinned in Android APK: ${publicKeySpkiBase64}`,
    "VDL_PACKAGE_NAME=com.vdownloader.app",
    "# Database (Recommended for multi-host active-active migration):",
    "DATABASE_URL=postgresql://user:password@host:5432/vdownloader?sslmode=require",
    "# Or keep Vercel Blob on Vercel:",
    "# BLOB_READ_WRITE_TOKEN=<VERCEL_BLOB_TOKEN>",
  ].join("\n");
}
