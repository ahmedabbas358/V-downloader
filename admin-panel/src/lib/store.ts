import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { get as getBlob, put as putBlob } from "@vercel/blob";
import { neon } from "@neondatabase/serverless";
import {
  decryptSecret,
  deviceIdentifiersMatch,
  encryptSecret,
  maskSecret,
  signVdl1License,
} from "./crypto";
import {
  DEFAULT_ADMIN_SECURITY_STATE,
  DEFAULT_PAYMENT_PROVIDERS_VAULT,
  DEFAULT_PLATFORM_HOSTING_CONFIG,
  DEFAULT_REMOTE_CONTROL_POLICY,
  type AdminSecurityState,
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
  type SubscriptionRecord,
  type SubscriptionStatus,
} from "./types";

interface VaultSnapshot {
  policy: RemoteControlPolicy;
  providers: PaymentProvidersVault;
  platformHosting: PlatformHostingConfig;
  security: AdminSecurityState;
  subscriptions: SubscriptionRecord[];
  comps: FreeCompGrant[];
  manualPayments: ManualPaymentRequest[];
  auditLogs: AuditLogEntry[];
}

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

let fileQueue: Promise<unknown> = Promise.resolve();

function enqueueExclusive<T>(fn: () => Promise<T>): Promise<T> {
  const next = fileQueue.then(fn, fn);
  fileQueue = next.then(
    () => undefined,
    () => undefined
  );
  return next;
}

async function readSnapshot(): Promise<VaultSnapshot> {
  const sql = getSql();
  if (sql) {
    await ensurePostgresSchema();
    const rows = (await sql`
      SELECT payload_json FROM vdl_kv_state WHERE state_key = 'root_snapshot_v1'
    `) as Array<{ payload_json: VaultSnapshot }>;
    if (rows.length === 0) {
      const initial = createEmptySnapshot();
      await sql`
        INSERT INTO vdl_kv_state (state_key, payload_json)
        VALUES ('root_snapshot_v1', ${JSON.stringify(initial)}::jsonb)
        ON CONFLICT (state_key) DO NOTHING
      `;
      return initial;
    }
    return mergeDefaults(rows[0].payload_json);
  }

  if (hasVercelBlob()) {
    try {
      const result = await getBlob(BLOB_VAULT_PATHNAME, {
        access: "private",
        useCache: false,
      });
      if (!result || result.statusCode !== 200 || !result.stream) {
        return createEmptySnapshot();
      }
      const sealed = (await new Response(result.stream).text()).trim();
      if (!sealed) return createEmptySnapshot();
      const jsonText = decryptSecret(sealed, "vdl-admin-vault-v1");
      return mergeDefaults(JSON.parse(jsonText) as Partial<VaultSnapshot>);
    } catch {
      return createEmptySnapshot();
    }
  }

  // Encrypted local file store (AES-256-GCM)
  if (!fs.existsSync(VAULT_FILE)) {
    return createEmptySnapshot();
  }
  try {
    const sealed = fs.readFileSync(VAULT_FILE, "utf8").trim();
    const jsonText = decryptSecret(sealed, "vdl-admin-vault-v1");
    return mergeDefaults(JSON.parse(jsonText) as Partial<VaultSnapshot>);
  } catch {
    return createEmptySnapshot();
  }
}

async function writeSnapshot(snapshot: VaultSnapshot): Promise<void> {
  const sql = getSql();
  if (sql) {
    await ensurePostgresSchema();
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
    await putBlob(BLOB_VAULT_PATHNAME, sealed, {
      access: "private",
      addRandomSuffix: false,
      allowOverwrite: true,
      contentType: "text/plain; charset=utf-8",
    });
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
    },
    providers: {
      googlePlay: { ...base.providers.googlePlay, ...(raw.providers?.googlePlay ?? {}) },
      stripe: { ...base.providers.stripe, ...(raw.providers?.stripe ?? {}) },
      lemonSqueezy: { ...base.providers.lemonSqueezy, ...(raw.providers?.lemonSqueezy ?? {}) },
      paddle: { ...base.providers.paddle, ...(raw.providers?.paddle ?? {}) },
      manualLocal: { ...base.providers.manualLocal, ...(raw.providers?.manualLocal ?? {}) },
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

export function getStorageMode(): "neon-postgres" | "encrypted-local-vault" {
  return process.env.DATABASE_URL?.trim() ? "neon-postgres" : "encrypted-local-vault";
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

export async function getRemoteControlPolicy(): Promise<RemoteControlPolicy> {
  const snap = await readSnapshot();
  return snap.policy;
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
      policyVersion: prev.policyVersion + 1,
      updatedAtMs: Date.now(),
    };
    snap.policy = next;

    // Keep Google Play provider toggle synchronized with policy googlePlayBillingEnabled
    if (typeof patch.googlePlayBillingEnabled === "boolean") {
      snap.providers.googlePlay.enabled = patch.googlePlayBillingEnabled;
      snap.providers.googlePlay.updatedAtMs = Date.now();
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
      }`,
      metadata: {
        monetizationEnabled: next.monetizationEnabled,
        googlePlayBillingEnabled: next.googlePlayBillingEnabled,
        showProUpgradeUi: next.showProUpgradeUi,
        globalFreeMode: next.globalFreeMode,
      },
    });
    await writeSnapshot(snap);
    return next;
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
    const existingIndex = input.purchaseTokenHash
      ? snap.subscriptions.findIndex((s) => s.purchaseTokenHash === input.purchaseTokenHash)
      : -1;

    if (existingIndex >= 0) {
      const existing = snap.subscriptions[existingIndex];
      const updated: SubscriptionRecord = {
        ...existing,
        userIdentifier: input.userIdentifier || existing.userIdentifier,
        installIdHash: input.installIdHash || existing.installIdHash,
        status: input.status,
        productId: input.productId,
        amountUsdCents: input.amountUsdCents,
        autoRenew: input.autoRenew ?? existing.autoRenew,
        expiresAtMs: input.expiresAtMs !== undefined ? input.expiresAtMs : existing.expiresAtMs,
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
        next.expiresAtMs = now + 3650 * 24 * 60 * 60 * 1000;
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

export async function resolveClientDeviceEntitlement(installIdHash: string): Promise<{
  vipGrant: FreeCompGrant | null;
  revokedRecord: { reason: string; revokedAtMs: number } | null;
}> {
  if (!installIdHash) return { vipGrant: null, revokedRecord: null };
  const snap = await readSnapshot();
  const now = Date.now();

  // 1. Check active non-expired VIP Free Comp grant bound to this device
  const activeComp = snap.comps.find(
    (c) =>
      c.active &&
      deviceIdentifiersMatch(c.installIdHash, installIdHash) &&
      (c.expiresAtMs == null || c.expiresAtMs > now)
  );
  if (activeComp) {
    return { vipGrant: activeComp, revokedRecord: null };
  }

  // 2. Check active VIP subscription converted in subscriptions table
  const activeVipSub = snap.subscriptions.find(
    (s) =>
      s.provider === "VIP_COMP" &&
      s.status === "ACTIVE" &&
      deviceIdentifiersMatch(s.installIdHash, installIdHash) &&
      (s.expiresAtMs == null || s.expiresAtMs > now)
  );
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
      revokedRecord: null,
    };
  }

  // 3. Check explicit revocation on this device
  const revokedSub = snap.subscriptions.find(
    (s) =>
      (s.status === "REVOKED" || s.status === "REFUNDED") &&
      deviceIdentifiersMatch(s.installIdHash, installIdHash)
  );
  if (revokedSub) {
    return {
      vipGrant: null,
      revokedRecord: {
        reason: revokedSub.cancelReason || "Subscription revoked by administrator",
        revokedAtMs: revokedSub.canceledAtMs || revokedSub.updatedAtMs,
      },
    };
  }

  const revokedComp = snap.comps.find(
    (c) => !c.active && c.revokedAtMs != null && deviceIdentifiersMatch(c.installIdHash, installIdHash)
  );
  if (revokedComp) {
    return {
      vipGrant: null,
      revokedRecord: {
        reason: revokedComp.reason || "Free grant revoked by administrator",
        revokedAtMs: revokedComp.revokedAtMs || Date.now(),
      },
    };
  }

  return { vipGrant: null, revokedRecord: null };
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
    stripe: {
      enabled: v.stripe.enabled,
      directChannelOnly: true,
      publishableKey: v.stripe.publishableKey,
      secretKey: maskSecret(v.stripe.secretKeyEnc),
      webhookSecret: maskSecret(v.stripe.webhookSecretEnc),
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
      updatedAtMs: v.paddle.updatedAtMs,
    },
    manualLocal: {
      enabled: v.manualLocal.enabled,
      directChannelOnly: true,
      methodsLabel: v.manualLocal.methodsLabel,
      instructionsAr: v.manualLocal.instructionsAr,
      instructionsEn: v.manualLocal.instructionsEn,
      updatedAtMs: v.manualLocal.updatedAtMs,
    },
  };
}

export async function updatePaymentProviderConfig(
  provider: "googlePlay" | "stripe" | "lemonSqueezy" | "paddle" | "manualLocal",
  patch: Record<string, unknown>,
  actor: string,
  ipAddress: string
) {
  await enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const now = Date.now();

    if (provider === "googlePlay") {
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
        updatedAtMs: now,
      };
    } else if (provider === "manualLocal") {
      const cur = snap.providers.manualLocal;
      snap.providers.manualLocal = {
        ...cur,
        enabled: typeof patch.enabled === "boolean" ? patch.enabled : cur.enabled,
        methodsLabel:
          typeof patch.methodsLabel === "string" ? patch.methodsLabel.trim() : cur.methodsLabel,
        instructionsAr:
          typeof patch.instructionsAr === "string" ? patch.instructionsAr.trim() : cur.instructionsAr,
        instructionsEn:
          typeof patch.instructionsEn === "string" ? patch.instructionsEn.trim() : cur.instructionsEn,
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

export async function createManualPaymentRequest(
  input: {
    payerName: string;
    payerContact: string;
    installIdHash?: string;
    methodLabel: string;
    referenceCode: string;
    productId: ProProductId;
    amountUsdCents: number;
    currency?: string;
    notes?: string;
  },
  actor: string,
  ipAddress: string
): Promise<ManualPaymentRequest> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const req: ManualPaymentRequest = {
      id: newId("mpr"),
      payerName: input.payerName.trim(),
      payerContact: input.payerContact.trim(),
      installIdHash: (input.installIdHash ?? "").trim(),
      methodLabel: input.methodLabel.trim(),
      referenceCode: input.referenceCode.trim(),
      productId: input.productId,
      amountUsdCents: Math.max(0, Math.round(input.amountUsdCents)),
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
      summary: `تسجيل طلب دفع محلي (${req.methodLabel}) بقيمة ${(req.amountUsdCents / 100).toFixed(2)} ${req.currency} من ${req.payerName}`,
    });
    await writeSnapshot(snap);
    return req;
  });
}

export async function reviewManualPaymentRequest(
  id: string,
  decision: "APPROVE" | "REJECT",
  actor: string,
  ipAddress: string
): Promise<ManualPaymentRequest | null> {
  return enqueueExclusive(async () => {
    const snap = await readSnapshot();
    const idx = snap.manualPayments.findIndex((p) => p.id === id);
    if (idx < 0) return null;
    const req = snap.manualPayments[idx];
    const now = Date.now();

    if (decision === "REJECT") {
      const rejected: ManualPaymentRequest = {
        ...req,
        status: "REJECTED",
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
        summary: `رفض وإلغاء طلب الدفع اليدوي ${req.referenceCode} من ${req.payerName}`,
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

export async function getMaskedPlatformHostingConfig(): Promise<MaskedPlatformHostingConfig> {
  const snap = await readSnapshot();
  const cfg = snap.platformHosting;
  const envToken = process.env.VERCEL_TOKEN?.trim() || "";
  const envHook = process.env.VERCEL_DEPLOY_HOOK_URL?.trim() || "";
  const vaultToken = cfg.vercelTokenEnc ? decryptSecret(cfg.vercelTokenEnc, PLATFORM_AAD) : "";
  const vaultHook = cfg.vercelDeployHookUrlEnc
    ? decryptSecret(cfg.vercelDeployHookUrlEnc, PLATFORM_AAD)
    : "";
  const effectiveToken = vaultToken || envToken;
  const effectiveHook = vaultHook || envHook;

  return {
    activeProvider: cfg.activeProvider,
    standbyProvider: cfg.standbyProvider,
    vercelProjectId: cfg.vercelProjectId || process.env.VERCEL_PROJECT_ID?.trim() || "",
    vercelTeamId: cfg.vercelTeamId || process.env.VERCEL_ORG_ID?.trim() || "",
    hasVercelToken: Boolean(effectiveToken),
    vercelTokenMasked: effectiveToken ? maskSecret(effectiveToken).preview : "",
    hasDeployHook: Boolean(effectiveHook),
    deployHookMasked: effectiveHook ? maskSecret(effectiveHook).preview : "",
    productionBaseUrl:
      cfg.productionBaseUrl ||
      (process.env.VERCEL_PROJECT_PRODUCTION_URL
        ? `https://${process.env.VERCEL_PROJECT_PRODUCTION_URL}`
        : process.env.VERCEL_URL
          ? `https://${process.env.VERCEL_URL}`
          : ""),
    standbyApiBaseUrl: cfg.standbyApiBaseUrl,
    autoSyncOnDeploy: cfg.autoSyncOnDeploy,
    updatedAtMs: cfg.updatedAtMs,
  };
}

export async function getServerVercelCredentials(): Promise<{
  projectId: string;
  teamId: string;
  token: string;
  deployHookUrl: string;
  productionBaseUrl: string;
}> {
  const snap = await readSnapshot();
  const cfg = snap.platformHosting;
  const token =
    (cfg.vercelTokenEnc ? decryptSecret(cfg.vercelTokenEnc, PLATFORM_AAD) : "") ||
    process.env.VERCEL_TOKEN?.trim() ||
    "";
  const deployHookUrl =
    (cfg.vercelDeployHookUrlEnc ? decryptSecret(cfg.vercelDeployHookUrlEnc, PLATFORM_AAD) : "") ||
    process.env.VERCEL_DEPLOY_HOOK_URL?.trim() ||
    "";
  return {
    projectId: cfg.vercelProjectId || process.env.VERCEL_PROJECT_ID?.trim() || "",
    teamId: cfg.vercelTeamId || process.env.VERCEL_ORG_ID?.trim() || "",
    token,
    deployHookUrl,
    productionBaseUrl:
      cfg.productionBaseUrl ||
      (process.env.VERCEL_PROJECT_PRODUCTION_URL
        ? `https://${process.env.VERCEL_PROJECT_PRODUCTION_URL}`
        : ""),
  };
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
