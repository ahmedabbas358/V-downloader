import { AsyncLocalStorage } from "node:async_hooks";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import {
  BlobNotFoundError,
  BlobPreconditionFailedError,
  get as getBlob,
  head as headBlob,
  put as putBlob,
} from "@vercel/blob";
import { neon } from "@neondatabase/serverless";
import {
  decryptAndValidateVaultBackup,
  exportEncryptedVaultBackup,
} from "./backup.ts";
import {
  decryptSecret,
  deviceIdentifiersMatch,
  encryptSecret,
  maskSecret,
  sha256Hex,
  signVdl1License,
} from "./crypto.ts";
import { validatePublicMigrationUrl } from "./platform.ts";
import {
  DEFAULT_ADMIN_SECURITY_STATE,
  DEFAULT_PAYMENT_PROVIDERS_VAULT,
  DEFAULT_PLATFORM_HOSTING_CONFIG,
  DEFAULT_REMOTE_CONTROL_POLICY,
  type AdminSecurityState,
  type ApiEndpointsConfig,
  type AuditLogEntry,
  type BillingChannel,
  type CompGrantType,
  type CompScope,
  type FreeCompGrant,
  type ManualPaymentRequest,
  type PaymentProviderId,
  type PaymentProvidersVault,
  type PlatformHostingConfig,
  type ProFeature,
  type ProProductId,
  type RemoteControlPolicy,
  type RemoteSubscriptionGrantPayload,
  type SubscriptionRecord,
  type SubscriptionStatus,
  type VaultSnapshot,
} from "./types.ts";

const DATA_DIR =
  process.env.VERCEL === "1"
    ? path.join(os.tmpdir(), "vdl-admin-data")
    : path.join(process.cwd(), ".data");
const VAULT_FILE = path.join(DATA_DIR, "vdl-admin-vault.enc");
const BLOB_VAULT_PATHNAME = "vdl-admin-vault.enc";

function hasVercelBlob(): boolean {
  return Boolean(
    process.env.BLOB_READ_WRITE_TOKEN?.trim() || process.env.BLOB_STORE_ID?.trim()
  );
}

function createEmptySnapshot(): VaultSnapshot {
  return {
    policy: structuredClone(DEFAULT_REMOTE_CONTROL_POLICY),
    providers: structuredClone(DEFAULT_PAYMENT_PROVIDERS_VAULT),
    platformHosting: structuredClone(DEFAULT_PLATFORM_HOSTING_CONFIG),
    security: structuredClone(DEFAULT_ADMIN_SECURITY_STATE),
    subscriptions: [],
    comps: [],
    manualPayments: [],
    auditLogs: [],
  };
}

let sqlClient: ReturnType<typeof neon> | null = null;
let schemaBootstrapped = false;

function getSql() {
  const url = process.env.DATABASE_URL?.trim();
  if (!url) return null;
  if (!sqlClient) {
    sqlClient = neon(url);
  }
  return sqlClient;
}

async function ensurePostgresSchema(): Promise<void> {
  const sql = getSql();
  if (!sql || schemaBootstrapped) return;
  await sql`
    CREATE TABLE IF NOT EXISTS vdl_kv_state (
      state_key TEXT PRIMARY KEY,
      payload_json JSONB NOT NULL,
      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    )
  `;
  schemaBootstrapped = true;
}

interface SnapshotReadResult {
  snapshot: VaultSnapshot;
  etag: string | null;
  exists: boolean;
}

interface MutationScope {
  meta: { etag: string | null; exists: boolean } | null;
}

const mutationStorage = new AsyncLocalStorage<MutationScope>();
let fileQueue: Promise<unknown> = Promise.resolve();

function normalizeHeaderEtag(raw: string | undefined | null): string | null {
  if (!raw) return null;
  const cleaned = raw.trim().replace(/^W\//i, "").replace(/^"+|"+$/g, "");
  return cleaned || null;
}

function enqueueExclusive<T>(fn: () => Promise<T>): Promise<T> {
  const runWithCasRetry = async (): Promise<T> => {
    const maxAttempts = getSql() || hasVercelBlob() ? 5 : 1;
    let lastErr: unknown = null;
    for (let attempt = 0; attempt < maxAttempts; attempt++) {
      try {
        return await mutationStorage.run({ meta: null }, fn);
      } catch (err) {
        if (attempt + 1 < maxAttempts && isPreconditionError(err)) {
          lastErr = err;
          await new Promise((r) => setTimeout(r, 40 + Math.floor(Math.random() * 100)));
          continue;
        }
        throw err;
      }
    }
    throw lastErr ?? new Error("Concurrent vault write conflict");
  };
  const next = fileQueue.then(runWithCasRetry, runWithCasRetry);
  fileQueue = next.then(
    () => undefined,
    () => undefined
  );
  return next;
}

export class ManualPaymentConflictError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "ManualPaymentConflictError";
  }
}

function isNotFoundError(err: unknown): boolean {
  if (err instanceof BlobNotFoundError) return true;
  if (err && typeof err === "object") {
    const code = (err as { code?: unknown }).code;
    const status = (err as { status?: unknown }).status;
    const name = (err as { name?: unknown }).name;
    if (code === "ENOENT" || status === 404 || name === "BlobNotFoundError") return true;
  }
  return false;
}

class PgPreconditionFailedError extends Error {
  status = 412;
  constructor() {
    super("Postgres optimistic lock conflict");
    this.name = "PgPreconditionFailedError";
  }
}

function isPreconditionError(err: unknown): boolean {
  if (err instanceof BlobPreconditionFailedError || err instanceof PgPreconditionFailedError) {
    return true;
  }
  if (err && typeof err === "object") {
    const status = (err as { status?: unknown }).status;
    const name = (err as { name?: unknown }).name;
    const msg = (err as { message?: unknown }).message;
    if (
      status === 412 ||
      name === "BlobPreconditionFailedError" ||
      (typeof msg === "string" && /precondition|already exists|if-match/i.test(msg))
    ) {
      return true;
    }
  }
  return false;
}

async function readSnapshotWithMeta(forMutation = false): Promise<SnapshotReadResult> {
  const sql = getSql();
  if (sql) {
    await ensurePostgresSchema();
    let rows = (await sql`
      SELECT
        payload_json,
        to_char(updated_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS ver
      FROM vdl_kv_state
      WHERE state_key = 'root_snapshot_v1'
    `) as Array<{ payload_json: VaultSnapshot; ver?: string }>;
    if (rows.length === 0) {
      const initial = createEmptySnapshot();
      await sql`
        INSERT INTO vdl_kv_state (state_key, payload_json)
        VALUES ('root_snapshot_v1', ${JSON.stringify(initial)}::jsonb)
        ON CONFLICT (state_key) DO NOTHING
      `;
      rows = (await sql`
        SELECT
          payload_json,
          to_char(updated_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS ver
        FROM vdl_kv_state
        WHERE state_key = 'root_snapshot_v1'
      `) as Array<{ payload_json: VaultSnapshot; ver?: string }>;
      if (rows.length === 0) {
        return { snapshot: initial, etag: null, exists: false };
      }
    }
    return {
      snapshot: mergeDefaults(rows[0].payload_json),
      etag: rows[0].ver ?? null,
      exists: true,
    };
  }

  if (hasVercelBlob()) {
    try {
      const result = await getBlob(BLOB_VAULT_PATHNAME, {
        access: "private",
        useCache: false,
      });
      if (!result) {
        return { snapshot: createEmptySnapshot(), etag: null, exists: false };
      }
      if (result.statusCode !== 200 || !result.stream) {
        throw new Error(`Unexpected Vercel Blob status (${result.statusCode}) while reading vault.`);
      }
      const sealed = (await new Response(result.stream).text()).trim();
      if (!sealed) {
        throw new Error("Vercel Blob vault payload is empty; refusing to reset vault.");
      }
      const jsonText = decryptSecret(sealed, "vdl-admin-vault-v1");
      // get() returns CDN HTTP header ETag (often quoted W/"..." and rejected by x-if-match),
      // whereas head(blob.url) returns the canonical store API ETag required for put({ ifMatch }).
      let canonicalEtag = normalizeHeaderEtag(result.blob?.etag);
      if (forMutation && result.blob?.url) {
        try {
          const headResult = await headBlob(result.blob.url);
          canonicalEtag = headResult.etag || canonicalEtag;
        } catch (headErr) {
          if (isNotFoundError(headErr)) {
            return { snapshot: createEmptySnapshot(), etag: null, exists: false };
          }
          // Fall through with normalized header ETag if head fails transiently
        }
      }
      return {
        snapshot: mergeDefaults(JSON.parse(jsonText) as Partial<VaultSnapshot>),
        etag: canonicalEtag,
        exists: true,
      };
    } catch (err) {
      if (isNotFoundError(err)) {
        return { snapshot: createEmptySnapshot(), etag: null, exists: false };
      }
      throw err;
    }
  }

  // Encrypted local file store (AES-256-GCM)
  if (!fs.existsSync(VAULT_FILE)) {
    return { snapshot: createEmptySnapshot(), etag: null, exists: false };
  }
  const sealed = fs.readFileSync(VAULT_FILE, "utf8").trim();
  if (!sealed) {
    throw new Error("Local encrypted vault file is empty; refusing to overwrite.");
  }
  const jsonText = decryptSecret(sealed, "vdl-admin-vault-v1");
  return {
    snapshot: mergeDefaults(JSON.parse(jsonText) as Partial<VaultSnapshot>),
    etag: null,
    exists: true,
  };
}

async function readSnapshot(): Promise<VaultSnapshot> {
  const scope = mutationStorage.getStore();
  const meta = await readSnapshotWithMeta(Boolean(scope));
  if (scope) {
    scope.meta = { etag: meta.etag, exists: meta.exists };
  }
  return meta.snapshot;
}

async function writeSnapshot(snapshot: VaultSnapshot): Promise<void> {
  const sql = getSql();
  const scope = mutationStorage.getStore();
  const meta = scope?.meta ?? null;
  if (sql) {
    await ensurePostgresSchema();
    if (meta?.exists && meta.etag) {
      const updated = (await sql`
        UPDATE vdl_kv_state
        SET payload_json = ${JSON.stringify(snapshot)}::jsonb, updated_at = NOW()
        WHERE state_key = 'root_snapshot_v1'
          AND to_char(updated_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') = ${meta.etag}
        RETURNING state_key
      `) as Array<{ state_key: string }>;
      if (updated.length === 0) {
        throw new PgPreconditionFailedError();
      }
      return;
    }
    await sql`
      INSERT INTO vdl_kv_state (state_key, payload_json, updated_at)
      VALUES ('root_snapshot_v1', ${JSON.stringify(snapshot)}::jsonb, NOW())
      ON CONFLICT (state_key)
      DO UPDATE SET payload_json = EXCLUDED.payload_json, updated_at = NOW()
    `;
    return;
  }

  const sealed = encryptSecret(JSON.stringify(snapshot), "vdl-admin-vault-v1");

  if (hasVercelBlob()) {
    if (meta && meta.exists && meta.etag) {
      await putBlob(BLOB_VAULT_PATHNAME, sealed, {
        access: "private",
        addRandomSuffix: false,
        allowOverwrite: true,
        ifMatch: meta.etag,
        contentType: "text/plain; charset=utf-8",
      });
    } else if (meta && !meta.exists) {
      await putBlob(BLOB_VAULT_PATHNAME, sealed, {
        access: "private",
        addRandomSuffix: false,
        allowOverwrite: false,
        contentType: "text/plain; charset=utf-8",
      });
    } else {
      await putBlob(BLOB_VAULT_PATHNAME, sealed, {
        access: "private",
        addRandomSuffix: false,
        allowOverwrite: true,
        contentType: "text/plain; charset=utf-8",
      });
    }
    return;
  }

  if (!fs.existsSync(DATA_DIR)) {
    fs.mkdirSync(DATA_DIR, { recursive: true, mode: 0o700 });
  }
  const tmpPath = `${VAULT_FILE}.tmp.${process.pid}.${Date.now()}`;
  fs.writeFileSync(tmpPath, sealed, { mode: 0o600 });
  fs.renameSync(tmpPath, VAULT_FILE);
}

function mergeDefaults(raw: Partial<VaultSnapshot>): VaultSnapshot {
  const base = createEmptySnapshot();
  return {
    policy: {
      ...base.policy,
      ...(raw.policy ?? {}),
      featureGates: {
        ...base.policy.featureGates,
        ...(raw.policy?.featureGates ?? {}),
      },
      tierLimits: {
        ...base.policy.tierLimits,
        ...(raw.policy?.tierLimits ?? {}),
      },
      pricingDisplay: {
        ...base.policy.pricingDisplay,
        ...(raw.policy?.pricingDisplay ?? {}),
      },
      apiEndpoints: {
        primaryUrl: raw.policy?.apiEndpoints?.primaryUrl ?? "",
        mirrorUrls: Array.isArray(raw.policy?.apiEndpoints?.mirrorUrls)
          ? raw.policy.apiEndpoints.mirrorUrls.filter((u): u is string => typeof u === "string")
          : [],
      },
    },
    providers: {
      googlePlay: { ...base.providers.googlePlay, ...(raw.providers?.googlePlay ?? {}) },
      appleStore: {
        ...(base.providers.appleStore ?? DEFAULT_PAYMENT_PROVIDERS_VAULT.appleStore!),
        ...(raw.providers?.appleStore ?? {}),
      },
      stripe: { ...base.providers.stripe, ...(raw.providers?.stripe ?? {}) },
      lemonSqueezy: { ...base.providers.lemonSqueezy, ...(raw.providers?.lemonSqueezy ?? {}) },
      paddle: { ...base.providers.paddle, ...(raw.providers?.paddle ?? {}) },
      manualLocal: {
        ...base.providers.manualLocal,
        ...(raw.providers?.manualLocal ?? {}),
        transferMethods: Array.isArray(raw.providers?.manualLocal?.transferMethods)
          ? raw.providers.manualLocal.transferMethods
          : [],
      },
    },
    platformHosting: {
      ...base.platformHosting,
      ...(raw.platformHosting ?? {}),
    },
    security: { ...base.security, ...(raw.security ?? {}) },
    subscriptions: Array.isArray(raw.subscriptions) ? raw.subscriptions : [],
    comps: Array.isArray(raw.comps) ? raw.comps : [],
    manualPayments: Array.isArray(raw.manualPayments) ? raw.manualPayments : [],
    auditLogs: Array.isArray(raw.auditLogs) ? raw.auditLogs : [],
  };
}

function newId(prefix: string): string {
  return `${prefix}_${crypto.randomBytes(6).toString("hex")}`;
}

function appendAuditInPlace(
  snap: VaultSnapshot,
  entry: Omit<AuditLogEntry, "id" | "timestampMs">
): void {
  snap.auditLogs.unshift({
    id: newId("aud"),
    timestampMs: Date.now(),
    ...entry,
  });
  if (snap.auditLogs.length > 500) {
    snap.auditLogs.length = 500;
  }
}

export function getStorageMode(): "neon-postgres" | "vercel-blob" | "encrypted-local-vault" {
  if (process.env.DATABASE_URL?.trim()) return "neon-postgres";
  if (hasVercelBlob()) return "vercel-blob";
  return "encrypted-local-vault";
}

// ============================================================================
// Security & Audit
// ============================================================================

export async function getAdminSecurityState(): Promise<AdminSecurityState> {
  const snap = await readSnapshot();
  return snap.security;
}

export async function updateAdminSecurityState(
  updater: (current: AdminSecurityState) => AdminSecurityState,
  audit: Omit<AuditLogEntry, "id" | "timestampMs">
): Promise<AdminSecurityState> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    snap.security = { ...updater(snap.security), updatedAtMs: Date.now() };
    appendAuditInPlace(snap, audit);
    await writeSnapshot(snap);
    return snap.security;
  });
}

export async function recordAuditEvent(
  entry: Omit<AuditLogEntry, "id" | "timestampMs">
): Promise<void> {
  await enqueueExclusive(async () => {
    const snap = await readSnapshot();
    appendAuditInPlace(snap, entry);
    await writeSnapshot(snap);
  });
}

export async function listAuditLogs(limit = 120): Promise<AuditLogEntry[]> {
  const snap = await readSnapshot();
  return snap.auditLogs.slice(0, limit);
}

// ============================================================================
// Master Remote Control Policy
// ============================================================================

function buildSafePolicyEndpoints(hosting: PlatformHostingConfig): ApiEndpointsConfig {
  const candidates = [hosting.productionBaseUrl, hosting.standbyApiBaseUrl]
    .map((u) => (u || "").trim().replace(/\/+$/, ""))
    .filter(Boolean);
  const validUrls: string[] = [];
  for (const rawUrl of candidates) {
    if (validatePublicMigrationUrl(rawUrl).valid && !validUrls.includes(rawUrl)) {
      validUrls.push(rawUrl);
    }
  }
  const envProd = process.env.VERCEL_PROJECT_PRODUCTION_URL
    ? `https://${process.env.VERCEL_PROJECT_PRODUCTION_URL.replace(/\/+$/, "")}`
    : "";
  const primaryUrl = validUrls[0] || envProd || "";
  const mirrorUrls = validUrls.slice(1);
  return { primaryUrl, mirrorUrls };
}

function withResolvedEndpoints(snap: VaultSnapshot): RemoteControlPolicy {
  const computed = buildSafePolicyEndpoints(snap.platformHosting);
  const mergedMirrors = Array.from(
    new Set([...(snap.policy.apiEndpoints?.mirrorUrls ?? []), ...computed.mirrorUrls])
  ).filter((u) => u && u !== (snap.policy.apiEndpoints?.primaryUrl || computed.primaryUrl));
  return {
    ...snap.policy,
    apiEndpoints: {
      primaryUrl: snap.policy.apiEndpoints?.primaryUrl || computed.primaryUrl,
      mirrorUrls: mergedMirrors,
    },
  };
}

export async function getRemoteControlPolicy(): Promise<RemoteControlPolicy> {
  const snap = await readSnapshot();
  return withResolvedEndpoints(snap);
}

export async function updateRemoteControlPolicy(
  patch: Partial<Omit<RemoteControlPolicy, "policyVersion" | "updatedAtMs">>,
  actor: string,
  ipAddress: string
): Promise<RemoteControlPolicy> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const prev = snap.policy;
    const next: RemoteControlPolicy = {
      ...prev,
      ...patch,
      featureGates: {
        ...prev.featureGates,
        ...(patch.featureGates ?? {}),
      },
      tierLimits: {
        ...prev.tierLimits,
        ...(patch.tierLimits ?? {}),
      },
      pricingDisplay: {
        ...prev.pricingDisplay,
        ...(patch.pricingDisplay ?? {}),
      },
      apiEndpoints: {
        primaryUrl: patch.apiEndpoints?.primaryUrl ?? prev.apiEndpoints?.primaryUrl ?? "",
        mirrorUrls: patch.apiEndpoints?.mirrorUrls ?? prev.apiEndpoints?.mirrorUrls ?? [],
      },
      policyVersion: prev.policyVersion + 1,
      updatedAtMs: Date.now(),
    };
    snap.policy = next;

    // Keep Google Play & Apple App Store provider toggles synchronized with policy
    if (typeof patch.googlePlayBillingEnabled === "boolean") {
      snap.providers.googlePlay.enabled = patch.googlePlayBillingEnabled;
      snap.providers.googlePlay.updatedAtMs = Date.now();
    }
    if (typeof patch.appleStoreBillingEnabled === "boolean") {
      const curApple = snap.providers.appleStore ?? DEFAULT_PAYMENT_PROVIDERS_VAULT.appleStore!;
      snap.providers.appleStore = {
        ...curApple,
        enabled: patch.appleStoreBillingEnabled,
        updatedAtMs: Date.now(),
      };
    }

    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "POLICY_UPDATED",
      targetType: "remote_policy",
      targetId: `v${next.policyVersion}`,
      summary: `تحديث سياسة التحكم: الدفع=${next.monetizationEnabled ? "مفعل" : "مغلق"} · دفع جوجل=${
        next.googlePlayBillingEnabled ? "مفعل" : "مغلق"
      } · واجهة الترقية=${next.showProUpgradeUi ? "ظاهرة" : "مخفية"} · المجانية الشاملة=${
        next.globalFreeMode ? "مفعلة" : "مغلقة"
      }${next.maintenanceMode ? " · وضع الصيانة=مفعل" : ""}`,
      metadata: {
        monetizationEnabled: next.monetizationEnabled,
        googlePlayBillingEnabled: next.googlePlayBillingEnabled,
        showProUpgradeUi: next.showProUpgradeUi,
        globalFreeMode: next.globalFreeMode,
        maintenanceMode: next.maintenanceMode,
        minRequiredVersionCode: next.minRequiredVersionCode,
      },
    });
    await writeSnapshot(snap);
    return withResolvedEndpoints(snap);
  });
}

// ============================================================================
// Subscriptions & Payment Cancellation / Revocation
// ============================================================================

export async function listSubscriptions(): Promise<SubscriptionRecord[]> {
  const snap = await readSnapshot();
  return snap.subscriptions.sort((a, b) => b.updatedAtMs - a.updatedAtMs);
}

export async function getSubscriptionById(id: string): Promise<SubscriptionRecord | null> {
  const snap = await readSnapshot();
  return snap.subscriptions.find((s) => s.id === id) ?? null;
}

export async function createOrUpsertSubscription(
  input: {
    userIdentifier: string;
    installIdHash?: string;
    channel: BillingChannel;
    provider: PaymentProviderId;
    productId: ProProductId;
    status: SubscriptionStatus;
    amountUsdCents: number;
    currency?: string;
    orderId?: string;
    purchaseTokenHash?: string;
    rawPurchaseToken?: string;
    autoRenew?: boolean;
    expiresAtMs?: number | null;
    notes?: string;
  },
  actor: string,
  ipAddress: string
): Promise<SubscriptionRecord> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const now = Date.now();
    let existingIndex = input.purchaseTokenHash
      ? snap.subscriptions.findIndex((s) => s.purchaseTokenHash === input.purchaseTokenHash)
      : -1;
    if (existingIndex < 0 && input.orderId?.trim()) {
      const normalizedOrder = input.orderId.trim();
      existingIndex = snap.subscriptions.findIndex(
        (s) => s.orderId === normalizedOrder && s.provider === input.provider
      );
    }

    if (existingIndex >= 0) {
      const existing = snap.subscriptions[existingIndex];
      const reactivated = input.status === "ACTIVE" || input.status === "TRIALING";
      const updated: SubscriptionRecord = {
        ...existing,
        userIdentifier: input.userIdentifier || existing.userIdentifier,
        installIdHash: input.installIdHash || existing.installIdHash,
        status: input.status,
        productId: input.productId,
        amountUsdCents: input.amountUsdCents || existing.amountUsdCents,
        autoRenew: input.autoRenew ?? existing.autoRenew,
        expiresAtMs: input.expiresAtMs !== undefined ? input.expiresAtMs : existing.expiresAtMs,
        canceledAtMs: reactivated ? null : existing.canceledAtMs,
        cancelReason: reactivated ? "" : existing.cancelReason,
        notes: input.notes ?? existing.notes,
        updatedAtMs: now,
      };
      snap.subscriptions[existingIndex] = updated;
      await writeSnapshot(snap);
      return updated;
    }

    const record: SubscriptionRecord = {
      id: newId("sub"),
      userIdentifier: input.userIdentifier.trim(),
      installIdHash: (input.installIdHash ?? "").trim(),
      channel: input.channel,
      provider: input.provider,
      productId: input.productId,
      status: input.status,
      amountUsdCents: Math.max(0, Math.round(input.amountUsdCents)),
      currency: (input.currency || "USD").toUpperCase(),
      orderId: input.orderId?.trim() || `VDL-${Date.now().toString(36).toUpperCase()}`,
      purchaseTokenHash: input.purchaseTokenHash?.trim() || "",
      rawPurchaseTokenEncrypted: input.rawPurchaseToken
        ? encryptSecret(input.rawPurchaseToken, "vdl-purchase-token-v1")
        : "",
      autoRenew: input.autoRenew ?? true,
      startedAtMs: now,
      expiresAtMs: input.expiresAtMs ?? null,
      canceledAtMs: null,
      cancelReason: "",
      notes: input.notes?.trim() || "",
      updatedAtMs: now,
    };

    snap.subscriptions.unshift(record);
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "SUBSCRIPTION_CREATED",
      targetType: "subscription",
      targetId: record.id,
      summary: `إنشاء اشتراك ${record.productId} لـ ${record.userIdentifier} (${record.provider})`,
    });
    await writeSnapshot(snap);
    return record;
  });
}

export async function mutateSubscription(
  id: string,
  action: "CANCEL_AUTO_RENEW" | "REVOKE_IMMEDIATE" | "REFUND_AND_REVOKE" | "REACTIVATE" | "EXTEND_DAYS" | "CONVERT_VIP_FREE",
  opts: { reason?: string; extendDays?: number; notes?: string },
  actor: string,
  ipAddress: string
): Promise<SubscriptionRecord | null> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const idx = snap.subscriptions.findIndex((s) => s.id === id);
    if (idx < 0) return null;
    const current = snap.subscriptions[idx];
    const now = Date.now();
    let next = { ...current, updatedAtMs: now };
    let auditSummary = "";

    switch (action) {
      case "CANCEL_AUTO_RENEW":
        next.autoRenew = false;
        next.status = "CANCELED";
        next.canceledAtMs = now;
        next.cancelReason = opts.reason || "إلغاء التجديد التلقائي من الإدارة";
        auditSummary = `إلغاء التجديد التلقائي للاشتراك ${current.orderId} (${current.userIdentifier})`;
        break;
      case "REVOKE_IMMEDIATE":
        next.autoRenew = false;
        next.status = "REVOKED";
        next.canceledAtMs = now;
        next.expiresAtMs = now;
        next.cancelReason = opts.reason || "إلغاء فوري وإيقاف الصلاحية من الإدارة";
        auditSummary = `إلغاء فوري وإيقاف الاشتراك ${current.orderId} (${current.userIdentifier})`;
        break;
      case "REFUND_AND_REVOKE":
        next.autoRenew = false;
        next.status = "REFUNDED";
        next.canceledAtMs = now;
        next.expiresAtMs = now;
        next.cancelReason = opts.reason || "استرداد الدفعة وإلغاء الاشتراك من الإدارة";
        auditSummary = `استرداد وإلغاء المدفوعات للاشتراك ${current.orderId} (${current.userIdentifier})`;
        break;
      case "REACTIVATE":
        next.status = "ACTIVE";
        next.canceledAtMs = null;
        next.cancelReason = "";
        if (!next.expiresAtMs || next.expiresAtMs < now) {
          next.expiresAtMs = now + 30 * 24 * 60 * 60 * 1000;
        }
        auditSummary = `إعادة تفعيل الاشتراك ${current.orderId} (${current.userIdentifier})`;
        break;
      case "EXTEND_DAYS": {
        const days = Math.max(1, Math.min(3650, opts.extendDays || 30));
        const base = Math.max(now, next.expiresAtMs ?? now);
        next.expiresAtMs = base + days * 24 * 60 * 60 * 1000;
        next.status = "ACTIVE";
        auditSummary = `تمديد الاشتراك ${current.orderId} بمقدار ${days} يوماً`;
        break;
      }
      case "CONVERT_VIP_FREE":
        next.provider = "VIP_COMP";
        next.productId = "vdownloader_pro_yearly";
        next.status = "ACTIVE";
        next.amountUsdCents = 0;
        next.autoRenew = false;
        next.expiresAtMs = null;
        next.canceledAtMs = null;
        next.cancelReason = "";
        auditSummary = `تحويل ${current.userIdentifier} إلى منحة مجانية VIP عبر الإدارة`;
        break;
    }

    if (opts.notes !== undefined) next.notes = opts.notes;
    snap.subscriptions[idx] = next;
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: `SUBSCRIPTION_${action}`,
      targetType: "subscription",
      targetId: next.id,
      summary: auditSummary,
    });
    await writeSnapshot(snap);
    return next;
  });
}

export async function findSubscriptionByTokenHash(tokenHash: string): Promise<SubscriptionRecord | null> {
  if (!tokenHash) return null;
  const snap = await readSnapshot();
  return snap.subscriptions.find((s) => s.purchaseTokenHash === tokenHash) ?? null;
}

// ============================================================================
// Granular Free Access / VIP Comps ("اجعلها مجانية لمن أريد")
// ============================================================================

export async function listCompGrants(): Promise<FreeCompGrant[]> {
  const snap = await readSnapshot();
  return snap.comps.sort((a, b) => b.createdAtMs - a.createdAtMs);
}

export async function createCompGrant(
  input: {
    recipientName: string;
    recipientEmail?: string;
    installIdHash?: string;
    scope: CompScope;
    allowedFeatures: ProFeature[];
    grantType: CompGrantType;
    durationDays?: number | null;
    reason?: string;
  },
  actor: string,
  ipAddress: string
): Promise<FreeCompGrant> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const now = Date.now();
    const isLifetime = input.grantType === "FOREVER_VIP" || !input.durationDays;
    const expiresAtMs = isLifetime ? null : now + input.durationDays! * 24 * 60 * 60 * 1000;
    const id = newId("vip");
    const packageName = snap.providers.googlePlay.packageName || process.env.VDL_PACKAGE_NAME || "com.vdownloader.app";

    const signedLicenseKey = signVdl1License({
      licenseId: id.toUpperCase(),
      productId: "vdownloader_pro_yearly",
      packageName,
      issuedAtMs: now,
      expiresAtMs,
      isLifetime,
    });

    const grant: FreeCompGrant = {
      id,
      recipientName: input.recipientName.trim(),
      recipientEmail: (input.recipientEmail ?? "").trim(),
      installIdHash: (input.installIdHash ?? "").trim(),
      scope: input.scope,
      allowedFeatures: input.scope === "ALL_PRO_FEATURES" ? [] : input.allowedFeatures,
      grantType: input.grantType,
      expiresAtMs,
      signedLicenseKey,
      active: true,
      revokedAtMs: null,
      reason: (input.reason ?? "").trim() || "منحة مجانية من الإدارة",
      createdBy: actor,
      createdAtMs: now,
    };

    snap.comps.unshift(grant);
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "FREE_COMP_GRANTED",
      targetType: "comp_grant",
      targetId: grant.id,
      summary: `منح وصول مجاني (${grant.grantType}) إلى ${grant.recipientName}${
        grant.installIdHash ? ` [${grant.installIdHash}]` : ""
      }`,
    });
    await writeSnapshot(snap);
    return grant;
  });
}

export async function revokeCompGrant(
  id: string,
  reason: string,
  actor: string,
  ipAddress: string
): Promise<FreeCompGrant | null> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const idx = snap.comps.findIndex((c) => c.id === id);
    if (idx < 0) return null;
    const next: FreeCompGrant = {
      ...snap.comps[idx],
      active: false,
      revokedAtMs: Date.now(),
      reason: reason || snap.comps[idx].reason,
    };
    snap.comps[idx] = next;
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "FREE_COMP_REVOKED",
      targetType: "comp_grant",
      targetId: next.id,
      summary: `إلغاء الوصول المجاني عن ${next.recipientName}`,
    });
    await writeSnapshot(snap);
    return next;
  });
}

function buildSignedSubLicense(snap: VaultSnapshot, sub: SubscriptionRecord): string {
  if (sub.channel !== "DIRECT") return "";
  const existingManual = snap.manualPayments.find(
    (m) => m.status === "APPROVED" && m.referenceCode === sub.orderId && m.issuedLicenseKey
  );
  if (existingManual?.issuedLicenseKey) return existingManual.issuedLicenseKey;
  const packageName = snap.providers.googlePlay.packageName || "com.vdownloader.app";
  return signVdl1License({
    licenseId: `SUB-${sub.id.toUpperCase()}`,
    productId: sub.productId,
    packageName,
    issuedAtMs: sub.startedAtMs,
    expiresAtMs: sub.expiresAtMs,
    isLifetime: false,
  });
}

export function resolveDeviceEntitlementFromSnapshot(
  snap: VaultSnapshot,
  installIdHash: string
): {
  vipGrant: FreeCompGrant | null;
  subscriptionGrant: RemoteSubscriptionGrantPayload | null;
  revokedRecord: { reason: string; revokedAtMs: number } | null;
} {
  if (!installIdHash) {
    return { vipGrant: null, subscriptionGrant: null, revokedRecord: null };
  }
  const now = Date.now();

  const activeComp = snap.comps.find(
    (c) =>
      c.active &&
      deviceIdentifiersMatch(c.installIdHash, installIdHash) &&
      (c.expiresAtMs == null || c.expiresAtMs > now)
  );
  if (activeComp) {
    return { vipGrant: activeComp, subscriptionGrant: null, revokedRecord: null };
  }

  const activeDeviceSubs = snap.subscriptions
    .filter(
      (s) =>
        (s.status === "ACTIVE" || s.status === "TRIALING") &&
        deviceIdentifiersMatch(s.installIdHash, installIdHash) &&
        (s.expiresAtMs == null || s.expiresAtMs > now)
    )
    .sort((a, b) => b.updatedAtMs - a.updatedAtMs);

  const latestActiveSub = activeDeviceSubs[0] ?? null;

  const activeVipSub = activeDeviceSubs.find((s) => s.provider === "VIP_COMP");
  if (activeVipSub) {
    return {
      vipGrant: {
        id: activeVipSub.id,
        recipientName: activeVipSub.userIdentifier,
        recipientEmail: "",
        installIdHash: activeVipSub.installIdHash,
        scope: "ALL_PRO_FEATURES",
        allowedFeatures: [],
        grantType: "FOREVER_VIP",
        expiresAtMs: activeVipSub.expiresAtMs,
        signedLicenseKey: "",
        active: true,
        revokedAtMs: null,
        reason: "VIP Subscription",
        createdBy: "admin",
        createdAtMs: activeVipSub.startedAtMs,
      },
      subscriptionGrant: null,
      revokedRecord: null,
    };
  }

  if (latestActiveSub) {
    const subscriptionGrant: RemoteSubscriptionGrantPayload = {
      subscriptionId: latestActiveSub.id,
      productId: latestActiveSub.productId,
      provider: latestActiveSub.provider,
      status: latestActiveSub.status,
      expiresAtMs: latestActiveSub.expiresAtMs,
      signedLicenseKey: buildSignedSubLicense(snap, latestActiveSub),
      updatedAtMs: latestActiveSub.updatedAtMs,
    };

    const isPlus =
      latestActiveSub.productId === "vdownloader_plus_monthly" ||
      latestActiveSub.productId === "vdownloader_plus_yearly";

    return {
      vipGrant:
        latestActiveSub.channel === "DIRECT"
          ? {
              id: latestActiveSub.id,
              recipientName: latestActiveSub.userIdentifier,
              recipientEmail: "",
              installIdHash: latestActiveSub.installIdHash,
              scope: "ALL_PRO_FEATURES",
              allowedFeatures: [],
              grantType: latestActiveSub.expiresAtMs == null ? "FOREVER_VIP" : "TIME_LIMITED",
              expiresAtMs: latestActiveSub.expiresAtMs,
              signedLicenseKey: subscriptionGrant.signedLicenseKey,
              active: true,
              revokedAtMs: null,
              reason: isPlus ? "PLUS" : "PRO",
              createdBy: "billing",
              createdAtMs: latestActiveSub.startedAtMs,
            }
          : null,
      subscriptionGrant,
      revokedRecord: null,
    };
  }

  const latestRevokedSub = snap.subscriptions
    .filter(
      (s) =>
        (s.status === "REVOKED" || s.status === "REFUNDED") &&
        deviceIdentifiersMatch(s.installIdHash, installIdHash)
    )
    .sort((a, b) => (b.canceledAtMs || b.updatedAtMs) - (a.canceledAtMs || a.updatedAtMs))[0];

  if (latestRevokedSub) {
    return {
      vipGrant: null,
      subscriptionGrant: null,
      revokedRecord: {
        reason: latestRevokedSub.cancelReason || "Subscription is no longer active",
        revokedAtMs: latestRevokedSub.canceledAtMs || latestRevokedSub.updatedAtMs,
      },
    };
  }

  const revokedComp = snap.comps
    .filter(
      (c) =>
        !c.active &&
        c.revokedAtMs != null &&
        deviceIdentifiersMatch(c.installIdHash, installIdHash)
    )
    .sort((a, b) => (b.revokedAtMs ?? 0) - (a.revokedAtMs ?? 0))[0];
  if (revokedComp) {
    return {
      vipGrant: null,
      subscriptionGrant: null,
      revokedRecord: {
        reason: revokedComp.reason || "Access grant revoked",
        revokedAtMs: revokedComp.revokedAtMs || Date.now(),
      },
    };
  }

  return { vipGrant: null, subscriptionGrant: null, revokedRecord: null };
}

export async function resolveClientDeviceEntitlement(installIdHash: string): Promise<{
  vipGrant: FreeCompGrant | null;
  subscriptionGrant: RemoteSubscriptionGrantPayload | null;
  revokedRecord: { reason: string; revokedAtMs: number } | null;
}> {
  if (!installIdHash) {
    return { vipGrant: null, subscriptionGrant: null, revokedRecord: null };
  }
  const snap = await readSnapshot();
  return resolveDeviceEntitlementFromSnapshot(snap, installIdHash);
}

export async function getClientSyncBundle(installIdHash: string): Promise<{
  policy: RemoteControlPolicy;
  entitlement: {
    vipGrant: FreeCompGrant | null;
    subscriptionGrant: RemoteSubscriptionGrantPayload | null;
    revokedRecord: { reason: string; revokedAtMs: number } | null;
  };
}> {
  const snap = await readSnapshot();
  return {
    policy: withResolvedEndpoints(snap),
    entitlement: resolveDeviceEntitlementFromSnapshot(snap, installIdHash),
  };
}

export async function getClientVerifyBundle(
  tokenHash: string,
  installIdHash?: string
): Promise<{
  existingSub: SubscriptionRecord | null;
  deviceEntitlement: {
    vipGrant: FreeCompGrant | null;
    subscriptionGrant: RemoteSubscriptionGrantPayload | null;
    revokedRecord: { reason: string; revokedAtMs: number } | null;
  };
  policy: RemoteControlPolicy;
  providers: PaymentProvidersVault;
}> {
  const snap = await readSnapshot();
  return {
    existingSub: tokenHash
      ? snap.subscriptions.find((s) => s.purchaseTokenHash === tokenHash) ?? null
      : null,
    deviceEntitlement: installIdHash
      ? resolveDeviceEntitlementFromSnapshot(snap, installIdHash)
      : { vipGrant: null, subscriptionGrant: null, revokedRecord: null },
    policy: withResolvedEndpoints(snap),
    providers: snap.providers,
  };
}

export async function getReportsDataBundle(): Promise<{
  subscriptions: SubscriptionRecord[];
  comps: FreeCompGrant[];
  manualPayments: ManualPaymentRequest[];
}> {
  const snap = await readSnapshot();
  return {
    subscriptions: [...snap.subscriptions].sort((a, b) => b.updatedAtMs - a.updatedAtMs),
    comps: [...snap.comps].sort((a, b) => b.createdAtMs - a.createdAtMs),
    manualPayments: [...snap.manualPayments].sort((a, b) => b.createdAtMs - a.createdAtMs),
  };
}

// ============================================================================
// Payment Providers Vault (AES-256-GCM at rest, strictly masked in API reads)
// ============================================================================

export async function getRawPaymentProvidersVault(): Promise<PaymentProvidersVault> {
  const snap = await readSnapshot();
  return snap.providers;
}

export async function getMaskedPaymentProviders() {
  const v = await getRawPaymentProvidersVault();
  const ap = v.appleStore ?? DEFAULT_PAYMENT_PROVIDERS_VAULT.appleStore!;
  return {
    googlePlay: {
      enabled: v.googlePlay.enabled,
      packageName: v.googlePlay.packageName,
      plusMonthlySku: v.googlePlay.plusMonthlySku,
      plusYearlySku: v.googlePlay.plusYearlySku,
      monthlySku: v.googlePlay.monthlySku,
      yearlySku: v.googlePlay.yearlySku,
      autoRevokeOnCancel: v.googlePlay.autoRevokeOnCancel,
      testMode: v.googlePlay.testMode,
      serviceAccount: maskSecret(v.googlePlay.serviceAccountJsonEnc),
      rtdnBearerToken: maskSecret(v.googlePlay.rtdnBearerTokenEnc),
      updatedAtMs: v.googlePlay.updatedAtMs,
    },
    appleStore: {
      enabled: ap.enabled,
      bundleId: ap.bundleId,
      plusMonthlySku: ap.plusMonthlySku,
      plusYearlySku: ap.plusYearlySku,
      monthlySku: ap.monthlySku,
      yearlySku: ap.yearlySku,
      issuerId: ap.issuerId,
      keyId: ap.keyId,
      privateKeyP8: maskSecret(ap.privateKeyP8Enc),
      testMode: ap.testMode,
      updatedAtMs: ap.updatedAtMs,
    },
    stripe: {
      enabled: v.stripe.enabled,
      directChannelOnly: true,
      publishableKey: v.stripe.publishableKey,
      secretKey: maskSecret(v.stripe.secretKeyEnc),
      webhookSecret: maskSecret(v.stripe.webhookSecretEnc),
      plusMonthlyPriceId: v.stripe.plusMonthlyPriceId ?? "",
      plusYearlyPriceId: v.stripe.plusYearlyPriceId ?? "",
      monthlyPriceId: v.stripe.monthlyPriceId,
      yearlyPriceId: v.stripe.yearlyPriceId,
      lifetimePriceId: v.stripe.lifetimePriceId,
      updatedAtMs: v.stripe.updatedAtMs,
    },
    lemonSqueezy: {
      enabled: v.lemonSqueezy.enabled,
      directChannelOnly: true,
      storeId: v.lemonSqueezy.storeId,
      apiKey: maskSecret(v.lemonSqueezy.apiKeyEnc),
      webhookSecret: maskSecret(v.lemonSqueezy.webhookSecretEnc),
      plusMonthlyVariantId: v.lemonSqueezy.plusMonthlyVariantId ?? "",
      plusYearlyVariantId: v.lemonSqueezy.plusYearlyVariantId ?? "",
      monthlyVariantId: v.lemonSqueezy.monthlyVariantId,
      yearlyVariantId: v.lemonSqueezy.yearlyVariantId,
      lifetimeVariantId: v.lemonSqueezy.lifetimeVariantId,
      updatedAtMs: v.lemonSqueezy.updatedAtMs,
    },
    paddle: {
      enabled: v.paddle.enabled,
      directChannelOnly: true,
      vendorId: v.paddle.vendorId,
      apiKey: maskSecret(v.paddle.apiKeyEnc),
      webhookSecret: maskSecret(v.paddle.webhookSecretEnc),
      checkoutBaseUrl: v.paddle.checkoutBaseUrl ?? "",
      plusMonthlyPriceId: v.paddle.plusMonthlyPriceId ?? "",
      plusYearlyPriceId: v.paddle.plusYearlyPriceId ?? "",
      monthlyPriceId: v.paddle.monthlyPriceId ?? "",
      yearlyPriceId: v.paddle.yearlyPriceId ?? "",
      updatedAtMs: v.paddle.updatedAtMs,
    },
    manualLocal: {
      enabled: v.manualLocal.enabled,
      directChannelOnly: true,
      methodsLabel: v.manualLocal.methodsLabel,
      instructionsAr: v.manualLocal.instructionsAr,
      instructionsEn: v.manualLocal.instructionsEn,
      transferMethods: Array.isArray(v.manualLocal.transferMethods)
        ? v.manualLocal.transferMethods
        : [],
      updatedAtMs: v.manualLocal.updatedAtMs,
    },
  };
}

export async function updatePaymentProviderConfig(
  provider: "googlePlay" | "appleStore" | "stripe" | "lemonSqueezy" | "paddle" | "manualLocal",
  patch: Record<string, unknown>,
  actor: string,
  ipAddress: string
) {
  await enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const now = Date.now();

    if (provider === "appleStore") {
      const cur = snap.providers.appleStore ?? DEFAULT_PAYMENT_PROVIDERS_VAULT.appleStore!;
      const enabled = typeof patch.enabled === "boolean" ? patch.enabled : cur.enabled;
      snap.providers.appleStore = {
        ...cur,
        enabled,
        bundleId: typeof patch.bundleId === "string" ? patch.bundleId.trim() : cur.bundleId,
        plusMonthlySku: typeof patch.plusMonthlySku === "string" ? patch.plusMonthlySku.trim() : cur.plusMonthlySku,
        plusYearlySku: typeof patch.plusYearlySku === "string" ? patch.plusYearlySku.trim() : cur.plusYearlySku,
        monthlySku: typeof patch.monthlySku === "string" ? patch.monthlySku.trim() : cur.monthlySku,
        yearlySku: typeof patch.yearlySku === "string" ? patch.yearlySku.trim() : cur.yearlySku,
        issuerId: typeof patch.issuerId === "string" ? patch.issuerId.trim() : cur.issuerId,
        keyId: typeof patch.keyId === "string" ? patch.keyId.trim() : cur.keyId,
        privateKeyP8Enc:
          typeof patch.privateKeyP8 === "string" && patch.privateKeyP8.trim()
            ? encryptSecret(patch.privateKeyP8.trim())
            : cur.privateKeyP8Enc,
        testMode: typeof patch.testMode === "boolean" ? patch.testMode : cur.testMode,
        updatedAtMs: now,
      };
      if (snap.policy.appleStoreBillingEnabled !== enabled) {
        snap.policy.appleStoreBillingEnabled = enabled;
        snap.policy.policyVersion += 1;
        snap.policy.updatedAtMs = now;
      }
    } else if (provider === "googlePlay") {
      const cur = snap.providers.googlePlay;
      const enabled = typeof patch.enabled === "boolean" ? patch.enabled : cur.enabled;
      snap.providers.googlePlay = {
        ...cur,
        enabled,
        packageName: typeof patch.packageName === "string" ? patch.packageName.trim() : cur.packageName,
        plusMonthlySku: typeof patch.plusMonthlySku === "string" ? patch.plusMonthlySku.trim() : cur.plusMonthlySku,
        plusYearlySku: typeof patch.plusYearlySku === "string" ? patch.plusYearlySku.trim() : cur.plusYearlySku,
        monthlySku: typeof patch.monthlySku === "string" ? patch.monthlySku.trim() : cur.monthlySku,
        yearlySku: typeof patch.yearlySku === "string" ? patch.yearlySku.trim() : cur.yearlySku,
        autoRevokeOnCancel:
          typeof patch.autoRevokeOnCancel === "boolean"
            ? patch.autoRevokeOnCancel
            : cur.autoRevokeOnCancel,
        testMode: typeof patch.testMode === "boolean" ? patch.testMode : cur.testMode,
        serviceAccountJsonEnc:
          typeof patch.serviceAccountJson === "string" && patch.serviceAccountJson.trim()
            ? encryptSecret(patch.serviceAccountJson.trim())
            : cur.serviceAccountJsonEnc,
        rtdnBearerTokenEnc:
          typeof patch.rtdnBearerToken === "string" && patch.rtdnBearerToken.trim()
            ? encryptSecret(patch.rtdnBearerToken.trim())
            : cur.rtdnBearerTokenEnc,
        updatedAtMs: now,
      };
      // Mirror Google Play switch into RemoteControlPolicy atomically!
      if (snap.policy.googlePlayBillingEnabled !== enabled) {
        snap.policy.googlePlayBillingEnabled = enabled;
        snap.policy.policyVersion += 1;
        snap.policy.updatedAtMs = now;
      }
    } else if (provider === "stripe") {
      const cur = snap.providers.stripe;
      snap.providers.stripe = {
        ...cur,
        enabled: typeof patch.enabled === "boolean" ? patch.enabled : cur.enabled,
        publishableKey:
          typeof patch.publishableKey === "string" ? patch.publishableKey.trim() : cur.publishableKey,
        secretKeyEnc:
          typeof patch.secretKey === "string" && patch.secretKey.trim()
            ? encryptSecret(patch.secretKey.trim())
            : cur.secretKeyEnc,
        webhookSecretEnc:
          typeof patch.webhookSecret === "string" && patch.webhookSecret.trim()
            ? encryptSecret(patch.webhookSecret.trim())
            : cur.webhookSecretEnc,
        monthlyPriceId:
          typeof patch.monthlyPriceId === "string" ? patch.monthlyPriceId.trim() : cur.monthlyPriceId,
        yearlyPriceId:
          typeof patch.yearlyPriceId === "string" ? patch.yearlyPriceId.trim() : cur.yearlyPriceId,
        plusMonthlyPriceId:
          typeof patch.plusMonthlyPriceId === "string"
            ? patch.plusMonthlyPriceId.trim()
            : cur.plusMonthlyPriceId ?? "",
        plusYearlyPriceId:
          typeof patch.plusYearlyPriceId === "string"
            ? patch.plusYearlyPriceId.trim()
            : cur.plusYearlyPriceId ?? "",
        lifetimePriceId:
          typeof patch.lifetimePriceId === "string" ? patch.lifetimePriceId.trim() : cur.lifetimePriceId,
        updatedAtMs: now,
      };
    } else if (provider === "lemonSqueezy") {
      const cur = snap.providers.lemonSqueezy;
      snap.providers.lemonSqueezy = {
        ...cur,
        enabled: typeof patch.enabled === "boolean" ? patch.enabled : cur.enabled,
        storeId: typeof patch.storeId === "string" ? patch.storeId.trim() : cur.storeId,
        apiKeyEnc:
          typeof patch.apiKey === "string" && patch.apiKey.trim()
            ? encryptSecret(patch.apiKey.trim())
            : cur.apiKeyEnc,
        webhookSecretEnc:
          typeof patch.webhookSecret === "string" && patch.webhookSecret.trim()
            ? encryptSecret(patch.webhookSecret.trim())
            : cur.webhookSecretEnc,
        plusMonthlyVariantId:
          typeof patch.plusMonthlyVariantId === "string"
            ? patch.plusMonthlyVariantId.trim()
            : cur.plusMonthlyVariantId ?? "",
        plusYearlyVariantId:
          typeof patch.plusYearlyVariantId === "string"
            ? patch.plusYearlyVariantId.trim()
            : cur.plusYearlyVariantId ?? "",
        monthlyVariantId:
          typeof patch.monthlyVariantId === "string"
            ? patch.monthlyVariantId.trim()
            : cur.monthlyVariantId,
        yearlyVariantId:
          typeof patch.yearlyVariantId === "string"
            ? patch.yearlyVariantId.trim()
            : cur.yearlyVariantId,
        lifetimeVariantId:
          typeof patch.lifetimeVariantId === "string"
            ? patch.lifetimeVariantId.trim()
            : cur.lifetimeVariantId,
        updatedAtMs: now,
      };
    } else if (provider === "paddle") {
      const cur = snap.providers.paddle;
      snap.providers.paddle = {
        ...cur,
        enabled: typeof patch.enabled === "boolean" ? patch.enabled : cur.enabled,
        vendorId: typeof patch.vendorId === "string" ? patch.vendorId.trim() : cur.vendorId,
        apiKeyEnc:
          typeof patch.apiKey === "string" && patch.apiKey.trim()
            ? encryptSecret(patch.apiKey.trim())
            : cur.apiKeyEnc,
        webhookSecretEnc:
          typeof patch.webhookSecret === "string" && patch.webhookSecret.trim()
            ? encryptSecret(patch.webhookSecret.trim())
            : cur.webhookSecretEnc,
        checkoutBaseUrl:
          typeof patch.checkoutBaseUrl === "string"
            ? patch.checkoutBaseUrl.trim()
            : cur.checkoutBaseUrl ?? "",
        plusMonthlyPriceId:
          typeof patch.plusMonthlyPriceId === "string"
            ? patch.plusMonthlyPriceId.trim()
            : cur.plusMonthlyPriceId ?? "",
        plusYearlyPriceId:
          typeof patch.plusYearlyPriceId === "string"
            ? patch.plusYearlyPriceId.trim()
            : cur.plusYearlyPriceId ?? "",
        monthlyPriceId:
          typeof patch.monthlyPriceId === "string"
            ? patch.monthlyPriceId.trim()
            : cur.monthlyPriceId ?? "",
        yearlyPriceId:
          typeof patch.yearlyPriceId === "string"
            ? patch.yearlyPriceId.trim()
            : cur.yearlyPriceId ?? "",
        updatedAtMs: now,
      };
    } else if (provider === "manualLocal") {
      const cur = snap.providers.manualLocal;
      const incomingMethods = Array.isArray(patch.transferMethods)
        ? patch.transferMethods
            .filter((m): m is Record<string, unknown> => Boolean(m && typeof m === "object"))
            .slice(0, 20)
            .map((m, idx) => ({
              id:
                typeof m.id === "string" && m.id.trim()
                  ? m.id.trim().slice(0, 48).replace(/[^a-zA-Z0-9_-]/g, "")
                  : `rail_${idx + 1}`,
              nameAr: typeof m.nameAr === "string" ? m.nameAr.trim().slice(0, 80) : "",
              nameEn: typeof m.nameEn === "string" ? m.nameEn.trim().slice(0, 80) : "",
              accountIdentifier:
                typeof m.accountIdentifier === "string"
                  ? m.accountIdentifier.trim().slice(0, 140)
                  : "",
              accountHolderName:
                typeof m.accountHolderName === "string"
                  ? m.accountHolderName.trim().slice(0, 100)
                  : "",
              currency:
                typeof m.currency === "string" && m.currency.trim()
                  ? m.currency.trim().toUpperCase().slice(0, 8)
                  : "USD",
              instructionsAr:
                typeof m.instructionsAr === "string" ? m.instructionsAr.trim().slice(0, 400) : "",
              instructionsEn:
                typeof m.instructionsEn === "string" ? m.instructionsEn.trim().slice(0, 400) : "",
              enabled: Boolean(m.enabled),
            }))
            .filter((m) => m.nameAr || m.nameEn)
        : cur.transferMethods ?? [];

      snap.providers.manualLocal = {
        ...cur,
        enabled: typeof patch.enabled === "boolean" ? patch.enabled : cur.enabled,
        methodsLabel:
          typeof patch.methodsLabel === "string" ? patch.methodsLabel.trim() : cur.methodsLabel,
        instructionsAr:
          typeof patch.instructionsAr === "string" ? patch.instructionsAr.trim() : cur.instructionsAr,
        instructionsEn:
          typeof patch.instructionsEn === "string" ? patch.instructionsEn.trim() : cur.instructionsEn,
        transferMethods: incomingMethods,
        updatedAtMs: now,
      };
    }

    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "PAYMENT_PROVIDER_UPDATED",
      targetType: "payment_provider",
      targetId: provider,
      summary: `تحديث إعدادات بوابة الدفع (${provider}) مع تشفير المفاتيح بـ AES-256-GCM`,
    });
    await writeSnapshot(snap);
  });
  return getMaskedPaymentProviders();
}

// ============================================================================
// Manual / Local Payment Approvals (Bank Transfer, Vodafone Cash, STC Pay, etc.)
// ============================================================================

export async function listManualPayments(): Promise<ManualPaymentRequest[]> {
  const snap = await readSnapshot();
  return snap.manualPayments.sort((a, b) => b.createdAtMs - a.createdAtMs);
}

const ORDER_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function generateOrderCode(): string {
  const bytes = crypto.randomBytes(8);
  let chars = "";
  for (let i = 0; i < 8; i++) {
    chars += ORDER_CODE_ALPHABET[bytes[i] % ORDER_CODE_ALPHABET.length];
  }
  return `VMP-${chars.slice(0, 4)}-${chars.slice(4, 8)}`;
}

function normalizeTransferRef(raw: string): string {
  return raw.trim().toUpperCase().replace(/[^A-Z0-9]/g, "");
}

function parsePriceToCents(priceLabel: string | undefined, fallbackCents: number): number {
  if (!priceLabel) return fallbackCents;
  const cleaned = priceLabel.replace(/[^0-9.]/g, "");
  const num = Number(cleaned);
  if (!Number.isFinite(num) || num <= 0) return fallbackCents;
  return Math.round(num * 100);
}

export function resolveServerAuthoritativePriceCents(
  policy: RemoteControlPolicy,
  productId: ProProductId
): number {
  const fallbacks: Record<ProProductId, number> = {
    vdownloader_plus_monthly: 149,
    vdownloader_plus_yearly: 999,
    vdownloader_pro_monthly: 299,
    vdownloader_pro_yearly: 1999,
  };
  switch (productId) {
    case "vdownloader_plus_monthly":
      return parsePriceToCents(policy.pricingDisplay.plusMonthlyUsd, fallbacks[productId]);
    case "vdownloader_plus_yearly":
      return parsePriceToCents(policy.pricingDisplay.plusYearlyUsd, fallbacks[productId]);
    case "vdownloader_pro_monthly":
      return parsePriceToCents(policy.pricingDisplay.proMonthlyUsd, fallbacks[productId]);
    case "vdownloader_pro_yearly":
      return parsePriceToCents(policy.pricingDisplay.proYearlyUsd, fallbacks[productId]);
  }
}

export async function createLockedTransferOrder(
  input: {
    installIdHash: string;
    productId: ProProductId;
    methodId: string;
  },
  actor: string,
  ipAddress: string
): Promise<ManualPaymentRequest> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const rails = snap.providers.manualLocal.transferMethods ?? [];
    const rail = rails.find((r) => r.enabled && r.id === input.methodId);
    const amountUsdCents = resolveServerAuthoritativePriceCents(snap.policy, input.productId);
    const orderCode = generateOrderCode();
    const now = Date.now();
    const req: ManualPaymentRequest = {
      id: newId("mpr"),
      orderCode,
      payerName: "",
      payerContact: "",
      installIdHash: input.installIdHash.trim(),
      methodId: rail?.id || input.methodId || "manual",
      methodLabel: rail ? rail.nameAr || rail.nameEn : snap.providers.manualLocal.methodsLabel || "تحويل مباشر",
      referenceCode: orderCode,
      productId: input.productId,
      amountUsdCents,
      currency: rail?.currency || "USD",
      status: "AWAITING_TRANSFER",
      notes: "",
      expiresAtMs: now + 24 * 60 * 60 * 1000,
      issuedLicenseKey: "",
      reviewedBy: "",
      createdAtMs: now,
      reviewedAtMs: null,
    };
    snap.manualPayments.unshift(req);
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "TRANSFER_ORDER_CREATED",
      targetType: "manual_payment",
      targetId: orderCode,
      summary: `إنشاء طلب دفع مباشر بلا بطاقة ${orderCode} (${req.productId} · ${(amountUsdCents / 100).toFixed(2)} USD)`,
    });
    await writeSnapshot(snap);
    return req;
  });
}

export async function listClientTransferOrders(installIdHash: string): Promise<
  Array<{
    id: string;
    orderCode: string;
    productId: ProProductId;
    methodLabel: string;
    amountUsdCents: number;
    currency: string;
    status: ManualPaymentRequest["status"];
    referenceCode: string;
    rejectionReason: string;
    createdAtMs: number;
    reviewedAtMs: number | null;
    expiresAtMs: number | null;
  }>
> {
  if (!installIdHash) return [];
  const snap = await readSnapshot();
  const now = Date.now();
  return snap.manualPayments
    .filter((p) => deviceIdentifiersMatch(p.installIdHash, installIdHash))
    .sort((a, b) => b.createdAtMs - a.createdAtMs)
    .slice(0, 15)
    .map((p) => ({
      id: p.id,
      orderCode: p.orderCode || p.id.toUpperCase(),
      productId: p.productId,
      methodLabel: p.methodLabel,
      amountUsdCents: p.amountUsdCents,
      currency: p.currency,
      status:
        p.status === "AWAITING_TRANSFER" && p.expiresAtMs && now > p.expiresAtMs
          ? "EXPIRED"
          : p.status,
      referenceCode: p.referenceCode,
      rejectionReason: p.rejectionReason || "",
      createdAtMs: p.createdAtMs,
      reviewedAtMs: p.reviewedAtMs,
      expiresAtMs: p.expiresAtMs ?? null,
    }));
}

export async function createManualPaymentRequest(
  input: {
    orderCode?: string;
    payerName: string;
    payerContact: string;
    installIdHash?: string;
    methodId?: string;
    methodLabel: string;
    referenceCode: string;
    productId: ProProductId;
    amountUsdCents?: number;
    currency?: string;
    notes?: string;
    authoritativePriceFromServer?: boolean;
  },
  actor: string,
  ipAddress: string
): Promise<ManualPaymentRequest> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const normMethod = (input.methodId || input.methodLabel || "manual").trim().toLowerCase();
    const normRef = normalizeTransferRef(input.referenceCode);
    const refHash = normRef ? sha256Hex(`${normMethod}:${normRef}`) : "";

    // Anti-double-spend check: never allow reusing an active or approved transfer reference
    if (refHash) {
      const duplicate = snap.manualPayments.find(
        (p) =>
          p.referenceHash === refHash &&
          (p.status === "PENDING" || p.status === "APPROVED") &&
          (!input.orderCode || p.orderCode !== input.orderCode)
      );
      if (duplicate) {
        throw new ManualPaymentConflictError("رقم المرجع مسجل مسبقاً ولا يمكن إعادة استخدامه.");
      }
    }

    // Attach proof to an existing locked AWAITING_TRANSFER order when orderCode matches this device
    if (input.orderCode?.trim()) {
      const existingIdx = snap.manualPayments.findIndex(
        (p) =>
          p.orderCode === input.orderCode!.trim().toUpperCase() &&
          p.status === "AWAITING_TRANSFER" &&
          (!input.installIdHash || deviceIdentifiersMatch(p.installIdHash, input.installIdHash))
      );
      if (existingIdx >= 0) {
        const cur = snap.manualPayments[existingIdx];
        if (cur.expiresAtMs && Date.now() > cur.expiresAtMs) {
          snap.manualPayments[existingIdx] = { ...cur, status: "EXPIRED" };
          await writeSnapshot(snap);
          throw new ManualPaymentConflictError("انتهت صلاحية طلب الدفع، يرجى إنشاء طلب جديد.");
        }
        const updated: ManualPaymentRequest = {
          ...cur,
          payerName: input.payerName.trim(),
          payerContact: input.payerContact.trim(),
          methodId: input.methodId?.trim() || cur.methodId,
          methodLabel: input.methodLabel.trim() || cur.methodLabel,
          referenceCode: input.referenceCode.trim(),
          referenceHash: refHash,
          notes: (input.notes ?? "").trim(),
          status: "PENDING",
        };
        snap.manualPayments[existingIdx] = updated;
        appendAuditInPlace(snap, {
          actor,
          ipAddress,
          action: "TRANSFER_PROOF_SUBMITTED",
          targetType: "manual_payment",
          targetId: updated.orderCode || updated.id,
          summary: `إرسال إثبات تحويل للطلب ${updated.orderCode} (${updated.methodLabel} · المرجع ${updated.referenceCode})`,
        });
        await writeSnapshot(snap);
        return updated;
      }
    }

    const amountUsdCents =
      input.authoritativePriceFromServer || input.amountUsdCents == null
        ? resolveServerAuthoritativePriceCents(snap.policy, input.productId)
        : Math.max(0, Math.round(input.amountUsdCents));

    const req: ManualPaymentRequest = {
      id: newId("mpr"),
      orderCode: input.orderCode?.trim().toUpperCase() || generateOrderCode(),
      payerName: input.payerName.trim(),
      payerContact: input.payerContact.trim(),
      installIdHash: (input.installIdHash ?? "").trim(),
      methodId: input.methodId?.trim() || "",
      methodLabel: input.methodLabel.trim(),
      referenceCode: input.referenceCode.trim(),
      referenceHash: refHash,
      productId: input.productId,
      amountUsdCents,
      currency: (input.currency || "USD").toUpperCase(),
      status: "PENDING",
      notes: (input.notes ?? "").trim(),
      issuedLicenseKey: "",
      reviewedBy: "",
      createdAtMs: Date.now(),
      reviewedAtMs: null,
    };
    snap.manualPayments.unshift(req);
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "MANUAL_PAYMENT_RECORDED",
      targetType: "manual_payment",
      targetId: req.id,
      summary: `تسجيل طلب دفع مباشر (${req.methodLabel}) بقيمة ${(req.amountUsdCents / 100).toFixed(2)} ${req.currency} من ${req.payerName}`,
    });
    await writeSnapshot(snap);
    return req;
  });
}

export async function reviewManualPaymentRequest(
  id: string,
  decision: "APPROVE" | "REJECT",
  actor: string,
  ipAddress: string,
  rejectionReason = ""
): Promise<ManualPaymentRequest | null> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const idx = snap.manualPayments.findIndex((p) => p.id === id);
    if (idx < 0) return null;
    const req = snap.manualPayments[idx];
    if (
      (decision === "APPROVE" && req.status !== "PENDING") ||
      (decision === "REJECT" && req.status !== "PENDING" && req.status !== "AWAITING_TRANSFER")
    ) {
      throw new ManualPaymentConflictError("تمت مراجعة طلب الدفع هذا مسبقاً ولا يمكن تكرار الإجراء.");
    }
    const now = Date.now();

    if (decision === "REJECT") {
      const rejected: ManualPaymentRequest = {
        ...req,
        status: "REJECTED",
        rejectionReason: rejectionReason.trim().slice(0, 140) || "Transfer could not be verified",
        reviewedBy: actor,
        reviewedAtMs: now,
      };
      snap.manualPayments[idx] = rejected;
      appendAuditInPlace(snap, {
        actor,
        ipAddress,
        action: "MANUAL_PAYMENT_REJECTED",
        targetType: "manual_payment",
        targetId: req.id,
        summary: `رفض وإلغاء طلب الدفع المباشر ${req.orderCode || req.referenceCode} من ${req.payerName || "user"}`,
      });
      await writeSnapshot(snap);
      return rejected;
    }

    const durationMs =
      req.productId === "vdownloader_pro_yearly" || req.productId === "vdownloader_plus_yearly"
        ? 365 * 24 * 60 * 60 * 1000
        : 30 * 24 * 60 * 60 * 1000;
    const expiresAtMs = now + durationMs;
    const packageName = snap.providers.googlePlay.packageName || "com.vdownloader.app";

    const licenseKey = signVdl1License({
      licenseId: req.id.toUpperCase(),
      productId: req.productId,
      packageName,
      issuedAtMs: now,
      expiresAtMs,
      isLifetime: false,
    });

    const approved: ManualPaymentRequest = {
      ...req,
      status: "APPROVED",
      issuedLicenseKey: licenseKey,
      reviewedBy: actor,
      reviewedAtMs: now,
    };
    snap.manualPayments[idx] = approved;

    snap.subscriptions.unshift({
      id: newId("sub"),
      userIdentifier: `${req.payerName} (${req.payerContact})`,
      installIdHash: req.installIdHash,
      channel: "DIRECT",
      provider: "MANUAL",
      productId: req.productId,
      status: "ACTIVE",
      amountUsdCents: req.amountUsdCents,
      currency: req.currency,
      orderId: req.referenceCode,
      purchaseTokenHash: "",
      autoRenew: false,
      startedAtMs: now,
      expiresAtMs,
      canceledAtMs: null,
      cancelReason: "",
      notes: `موافقة دفع محلي (${req.methodLabel})`,
      updatedAtMs: now,
    });

    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "MANUAL_PAYMENT_APPROVED",
      targetType: "manual_payment",
      targetId: req.id,
      summary: `اعتماد الدفع المحلي ${req.referenceCode} وإصدار مفتاح VDL1 موقّع لـ ${req.payerName}`,
    });
    await writeSnapshot(snap);
    return approved;
  });
}

// ============================================================================
// Platform Hosting & Vercel Control Config (Encrypted Vault)
// ============================================================================

const PLATFORM_AAD = "vdl-platform-hosting-v1";

export interface MaskedPlatformHostingConfig {
  activeProvider: PlatformHostingConfig["activeProvider"];
  standbyProvider: PlatformHostingConfig["standbyProvider"];
  vercelProjectId: string;
  vercelTeamId: string;
  hasVercelToken: boolean;
  vercelTokenMasked: string;
  hasDeployHook: boolean;
  deployHookMasked: string;
  productionBaseUrl: string;
  standbyApiBaseUrl: string;
  autoSyncOnDeploy: boolean;
  updatedAtMs: number;
}

function safeDecryptPlatformSecret(enc: string): string {
  if (!enc) return "";
  try {
    return decryptSecret(enc, PLATFORM_AAD);
  } catch {
    return "";
  }
}

export async function getPlatformHostingBundle() {
  const snap = await readSnapshot();
  const cfg = snap.platformHosting;
  const envToken = process.env.VERCEL_TOKEN?.trim() || "";
  const envHook = process.env.VERCEL_DEPLOY_HOOK_URL?.trim() || "";
  const vaultToken = safeDecryptPlatformSecret(cfg.vercelTokenEnc);
  const vaultHook = safeDecryptPlatformSecret(cfg.vercelDeployHookUrlEnc);
  const effectiveToken = vaultToken || envToken;
  const effectiveHook = vaultHook || envHook;
  const productionBaseUrl =
    cfg.productionBaseUrl ||
    (process.env.VERCEL_PROJECT_PRODUCTION_URL
      ? `https://${process.env.VERCEL_PROJECT_PRODUCTION_URL}`
      : process.env.VERCEL_URL
        ? `https://${process.env.VERCEL_URL}`
        : "");
  const projectId = cfg.vercelProjectId || process.env.VERCEL_PROJECT_ID?.trim() || "";
  const teamId = cfg.vercelTeamId || process.env.VERCEL_ORG_ID?.trim() || "";

  const config: MaskedPlatformHostingConfig = {
    activeProvider: cfg.activeProvider,
    standbyProvider: cfg.standbyProvider,
    vercelProjectId: projectId,
    vercelTeamId: teamId,
    hasVercelToken: Boolean(effectiveToken),
    vercelTokenMasked: effectiveToken ? maskSecret(effectiveToken, false).preview : "",
    hasDeployHook: Boolean(effectiveHook),
    deployHookMasked: effectiveHook ? maskSecret(effectiveHook, false).preview : "",
    productionBaseUrl,
    standbyApiBaseUrl: cfg.standbyApiBaseUrl,
    autoSyncOnDeploy: cfg.autoSyncOnDeploy,
    updatedAtMs: cfg.updatedAtMs,
  };

  return {
    config,
    credentials: {
      projectId,
      teamId,
      token: effectiveToken,
      deployHookUrl: effectiveHook,
      productionBaseUrl,
    },
    hasPasswordOverride: Boolean(snap.security.passwordHashOverride),
  };
}

export async function getMaskedPlatformHostingConfig(): Promise<MaskedPlatformHostingConfig> {
  const { config } = await getPlatformHostingBundle();
  return config;
}

export async function getServerVercelCredentials(): Promise<{
  projectId: string;
  teamId: string;
  token: string;
  deployHookUrl: string;
  productionBaseUrl: string;
}> {
  const { credentials } = await getPlatformHostingBundle();
  return credentials;
}

export async function updatePlatformHostingConfig(
  patch: {
    activeProvider?: PlatformHostingConfig["activeProvider"];
    standbyProvider?: PlatformHostingConfig["standbyProvider"];
    vercelProjectId?: string;
    vercelTeamId?: string;
    vercelToken?: string;
    clearVercelToken?: boolean;
    vercelDeployHookUrl?: string;
    clearDeployHook?: boolean;
    productionBaseUrl?: string;
    standbyApiBaseUrl?: string;
    autoSyncOnDeploy?: boolean;
  },
  actor: string,
  ipAddress: string
): Promise<MaskedPlatformHostingConfig> {
  await enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const cur = snap.platformHosting;
    const next: PlatformHostingConfig = {
      ...cur,
      activeProvider: patch.activeProvider ?? cur.activeProvider,
      standbyProvider: patch.standbyProvider ?? cur.standbyProvider,
      vercelProjectId:
        patch.vercelProjectId !== undefined ? patch.vercelProjectId.trim() : cur.vercelProjectId,
      vercelTeamId:
        patch.vercelTeamId !== undefined ? patch.vercelTeamId.trim() : cur.vercelTeamId,
      vercelTokenEnc: patch.clearVercelToken
        ? ""
        : patch.vercelToken?.trim()
          ? encryptSecret(patch.vercelToken.trim(), PLATFORM_AAD)
          : cur.vercelTokenEnc,
      vercelDeployHookUrlEnc: patch.clearDeployHook
        ? ""
        : patch.vercelDeployHookUrl?.trim()
          ? encryptSecret(patch.vercelDeployHookUrl.trim(), PLATFORM_AAD)
          : cur.vercelDeployHookUrlEnc,
      productionBaseUrl:
        patch.productionBaseUrl !== undefined
          ? patch.productionBaseUrl.trim()
          : cur.productionBaseUrl,
      standbyApiBaseUrl:
        patch.standbyApiBaseUrl !== undefined
          ? patch.standbyApiBaseUrl.trim()
          : cur.standbyApiBaseUrl,
      autoSyncOnDeploy: patch.autoSyncOnDeploy ?? cur.autoSyncOnDeploy,
      updatedAtMs: Date.now(),
    };
    snap.platformHosting = next;
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "PLATFORM_HOSTING_UPDATED",
      targetType: "platform_hosting",
      targetId: next.activeProvider,
      summary: `تحديث إعدادات الاستضافة والربط السحابي (المنصة الأساسية: ${next.activeProvider}، الاحتياطية: ${next.standbyProvider})`,
    });
    await writeSnapshot(snap);
  });
  return getMaskedPlatformHostingConfig();
}

export async function recordPlatformDeploymentAudit(
  summary: string,
  metadata: Record<string, unknown>,
  actor: string,
  ipAddress: string
): Promise<void> {
  await enqueueExclusive(async () => {
    const snap = await readSnapshot();
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "VERCEL_DEPLOY_TRIGGERED",
      targetType: "platform_hosting",
      targetId: "vercel",
      summary,
      metadata,
    });
    await writeSnapshot(snap);
  });
}

// ============================================================================
// Encrypted Portable Backup Export & Restore (Host Migration + Failover Sync)
// ============================================================================

export async function exportVaultBackupBundle(
  passphrase: string | undefined,
  sourceHost: string,
  actor: string,
  ipAddress: string
): Promise<{
  bundle: string;
  exportedAtMs: number;
  storageDriver: string;
  counts: {
    subscriptions: number;
    comps: number;
    manualPayments: number;
    auditLogs: number;
    policyVersion: number;
  };
}> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const storageDriver = getStorageMode();
    const bundle = exportEncryptedVaultBackup(snap, {
      passphrase,
      sourceDriver: storageDriver,
      sourceHost,
    });
    appendAuditInPlace(snap, {
      actor,
      ipAddress,
      action: "VAULT_BACKUP_EXPORTED",
      targetType: "platform_hosting",
      targetId: storageDriver,
      summary: `تصدير نسخة احتياطية مشفرة AES-256-GCM (${snap.subscriptions.length} اشتراك · السياسة v${snap.policy.policyVersion})`,
    });
    await writeSnapshot(snap);
    return {
      bundle,
      exportedAtMs: Date.now(),
      storageDriver,
      counts: {
        subscriptions: snap.subscriptions.length,
        comps: snap.comps.length,
        manualPayments: snap.manualPayments.length,
        auditLogs: snap.auditLogs.length,
        policyVersion: snap.policy.policyVersion,
      },
    };
  });
}

function mergeById<T extends { id: string }>(incoming: T[], existing: T[]): T[] {
  const map = new Map<string, T>();
  for (const item of existing) map.set(item.id, item);
  for (const item of incoming) map.set(item.id, item);
  return Array.from(map.values());
}

export async function restoreVaultBackupBundle(
  bundle: string,
  passphrase: string | undefined,
  mode: "replace" | "merge",
  actor: string,
  ipAddress: string
): Promise<{
  restoredAtMs: number;
  sourceDriver: string;
  sourceHost: string;
  mode: "replace" | "merge";
  counts: {
    subscriptions: number;
    comps: number;
    manualPayments: number;
    policyVersion: number;
  };
}> {
  const decoded = decryptAndValidateVaultBackup(bundle, passphrase);
  const incoming = mergeDefaults(decoded.snapshot);

  return enqueueExclusive(async () => {
    const current = await readSnapshot();
    const now = Date.now();
    const nextSnapshot: VaultSnapshot =
      mode === "replace"
        ? {
            ...incoming,
            policy: {
              ...incoming.policy,
              policyVersion: Math.max(current.policy.policyVersion, incoming.policy.policyVersion) + 1,
              updatedAtMs: now,
            },
          }
        : {
            policy:
              incoming.policy.updatedAtMs > current.policy.updatedAtMs
                ? {
                    ...incoming.policy,
                    policyVersion:
                      Math.max(current.policy.policyVersion, incoming.policy.policyVersion) + 1,
                    updatedAtMs: now,
                  }
                : {
                    ...current.policy,
                    policyVersion: current.policy.policyVersion + 1,
                    updatedAtMs: now,
                  },
            providers: incoming.providers,
            platformHosting: {
              ...current.platformHosting,
              ...incoming.platformHosting,
              updatedAtMs: now,
            },
            security: current.security,
            subscriptions: mergeById(incoming.subscriptions, current.subscriptions).sort(
              (a, b) => b.updatedAtMs - a.updatedAtMs
            ),
            comps: mergeById(incoming.comps, current.comps).sort(
              (a, b) => b.createdAtMs - a.createdAtMs
            ),
            manualPayments: mergeById(incoming.manualPayments, current.manualPayments).sort(
              (a, b) => b.createdAtMs - a.createdAtMs
            ),
            auditLogs: mergeById(incoming.auditLogs, current.auditLogs)
              .sort((a, b) => b.timestampMs - a.timestampMs)
              .slice(0, 500),
          };

    appendAuditInPlace(nextSnapshot, {
      actor,
      ipAddress,
      action: "VAULT_BACKUP_RESTORED",
      targetType: "platform_hosting",
      targetId: mode,
      summary: `استعادة نسخة احتياطية مشفرة (${mode}) من ${decoded.sourceHost || decoded.sourceDriver} (${nextSnapshot.subscriptions.length} اشتراك)`,
    });
    await writeSnapshot(nextSnapshot);

    return {
      restoredAtMs: now,
      sourceDriver: decoded.sourceDriver,
      sourceHost: decoded.sourceHost,
      mode,
      counts: {
        subscriptions: nextSnapshot.subscriptions.length,
        comps: nextSnapshot.comps.length,
        manualPayments: nextSnapshot.manualPayments.length,
        policyVersion: nextSnapshot.policy.policyVersion,
      },
    };
  });
}
