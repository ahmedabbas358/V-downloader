import type {
  BillingChannel,
  FreeCompGrant,
  ManualPaymentRequest,
  PaymentProviderId,
  SubscriptionRecord,
} from "./types";

export interface ReportsOverview {
  generatedAtMs: number;
  kpis: {
    mrrUsd: number;
    arrUsd: number;
    totalGrossRevenueUsd: number;
    activePaidSubscriptions: number;
    activeTrialSubscriptions: number;
    activeVipFreeGrants: number;
    canceledOrRevokedCount: number;
    pendingManualPayments: number;
    churnRatePercent: number;
  };
  byChannel: Record<BillingChannel, { count: number; revenueUsd: number }>;
  byProvider: Record<PaymentProviderId, { count: number; revenueUsd: number }>;
  byProduct: Record<string, { count: number; revenueUsd: number }>;
  monthlySeries: Array<{
    month: string;
    revenueUsd: number;
    newSubscriptions: number;
    revocations: number;
  }>;
}

export function buildReportsOverview(
  subscriptions: SubscriptionRecord[],
  comps: FreeCompGrant[],
  manualPayments: ManualPaymentRequest[]
): ReportsOverview {
  const now = Date.now();
  let mrrCents = 0;
  let totalGrossCents = 0;
  let activePaid = 0;
  let activeTrials = 0;
  let canceledOrRevoked = 0;

  const byChannel: Record<BillingChannel, { count: number; revenueUsd: number }> = {
    PLAY: { count: 0, revenueUsd: 0 },
    APPLE_STORE: { count: 0, revenueUsd: 0 },
    DIRECT: { count: 0, revenueUsd: 0 },
    FOSS: { count: 0, revenueUsd: 0 },
  };

  const byProvider: Record<PaymentProviderId, { count: number; revenueUsd: number }> = {
    GOOGLE_PLAY: { count: 0, revenueUsd: 0 },
    APPLE_STORE: { count: 0, revenueUsd: 0 },
    STRIPE: { count: 0, revenueUsd: 0 },
    LEMON_SQUEEZY: { count: 0, revenueUsd: 0 },
    PADDLE: { count: 0, revenueUsd: 0 },
    MANUAL: { count: 0, revenueUsd: 0 },
    VIP_COMP: { count: 0, revenueUsd: 0 },
  };

  const byProduct: Record<string, { count: number; revenueUsd: number }> = {
    vdownloader_plus_monthly: { count: 0, revenueUsd: 0 },
    vdownloader_plus_yearly: { count: 0, revenueUsd: 0 },
    vdownloader_pro_monthly: { count: 0, revenueUsd: 0 },
    vdownloader_pro_yearly: { count: 0, revenueUsd: 0 },
  };

  for (const sub of subscriptions) {
    const isActive = sub.status === "ACTIVE" && (sub.expiresAtMs == null || sub.expiresAtMs > now);
    const isTrial = sub.status === "TRIALING";
    const isLost =
      sub.status === "CANCELED" || sub.status === "REVOKED" || sub.status === "REFUNDED";

    if (isActive && sub.provider !== "VIP_COMP") {
      activePaid += 1;
      if (sub.productId === "vdownloader_pro_monthly" || sub.productId === "vdownloader_plus_monthly") {
        mrrCents += sub.amountUsdCents;
      }
      if (sub.productId === "vdownloader_pro_yearly" || sub.productId === "vdownloader_plus_yearly") {
        mrrCents += Math.round(sub.amountUsdCents / 12);
      }
    }
    if (isTrial) activeTrials += 1;
    if (isLost) canceledOrRevoked += 1;

    const countsAsRevenue = sub.status !== "REFUNDED" && sub.status !== "PENDING";
    if (countsAsRevenue) {
      totalGrossCents += sub.amountUsdCents;
    }

    const revUsd = countsAsRevenue ? Number((sub.amountUsdCents / 100).toFixed(2)) : 0;
    if (byChannel[sub.channel]) {
      byChannel[sub.channel].count += 1;
      byChannel[sub.channel].revenueUsd = Number((byChannel[sub.channel].revenueUsd + revUsd).toFixed(2));
    }
    if (byProvider[sub.provider]) {
      byProvider[sub.provider].count += 1;
      byProvider[sub.provider].revenueUsd = Number((byProvider[sub.provider].revenueUsd + revUsd).toFixed(2));
    }
    if (!byProduct[sub.productId]) byProduct[sub.productId] = { count: 0, revenueUsd: 0 };
    byProduct[sub.productId].count += 1;
    byProduct[sub.productId].revenueUsd = Number((byProduct[sub.productId].revenueUsd + revUsd).toFixed(2));
  }

  const activeVipComps = comps.filter(
    (c) => c.active && (c.expiresAtMs == null || c.expiresAtMs > now)
  ).length;
  const activeVipSubs = subscriptions.filter(
    (s) => s.provider === "VIP_COMP" && s.status === "ACTIVE" && (s.expiresAtMs == null || s.expiresAtMs > now)
  ).length;

  const pendingManualPayments = manualPayments.filter((m) => m.status === "PENDING").length;

  const denom = activePaid + canceledOrRevoked;
  const churnRatePercent = denom > 0 ? Number(((canceledOrRevoked / denom) * 100).toFixed(1)) : 0;

  // Build 6-month rolling series
  const monthlySeries: ReportsOverview["monthlySeries"] = [];
  const d = new Date(now);
  for (let i = 5; i >= 0; i--) {
    const dt = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() - i, 1));
    const ym = `${dt.getUTCFullYear()}-${String(dt.getUTCMonth() + 1).padStart(2, "0")}`;
    const startMs = dt.getTime();
    const endMs = new Date(Date.UTC(dt.getUTCFullYear(), dt.getUTCMonth() + 1, 1)).getTime();

    let revCents = 0;
    let newSubs = 0;
    let revokes = 0;
    for (const s of subscriptions) {
      if (s.startedAtMs >= startMs && s.startedAtMs < endMs) {
        newSubs += 1;
        if (s.status !== "REFUNDED" && s.status !== "PENDING") revCents += s.amountUsdCents;
      }
      if (s.canceledAtMs && s.canceledAtMs >= startMs && s.canceledAtMs < endMs) {
        revokes += 1;
      }
    }
    monthlySeries.push({
      month: ym,
      revenueUsd: Number((revCents / 100).toFixed(2)),
      newSubscriptions: newSubs,
      revocations: revokes,
    });
  }

  const mrrUsd = Number((mrrCents / 100).toFixed(2));
  return {
    generatedAtMs: now,
    kpis: {
      mrrUsd,
      arrUsd: Number((mrrUsd * 12).toFixed(2)),
      totalGrossRevenueUsd: Number((totalGrossCents / 100).toFixed(2)),
      activePaidSubscriptions: activePaid,
      activeTrialSubscriptions: activeTrials,
      activeVipFreeGrants: activeVipComps + activeVipSubs,
      canceledOrRevokedCount: canceledOrRevoked,
      pendingManualPayments,
      churnRatePercent,
    },
    byChannel,
    byProvider,
    byProduct,
    monthlySeries,
  };
}

/**
 * Neutralizes CSV formula injection (`=`, `+`, `-`, `@`) and RFC-4180 escapes cells.
 */
function csvCell(value: unknown): string {
  let str = String(value ?? "");
  if (/^[=+\-@\t\r]/.test(str)) {
    str = `'${str}`;
  }
  if (/[",\n\r]/.test(str)) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

export function exportSubscriptionsToCsv(subscriptions: SubscriptionRecord[]): string {
  const header = [
    "ID",
    "User",
    "DeviceHash",
    "Channel",
    "Provider",
    "Product",
    "Status",
    "Amount",
    "Currency",
    "OrderID",
    "AutoRenew",
    "StartedAtISO",
    "ExpiresAtISO",
    "CancelReason",
  ];
  const rows = subscriptions.map((s) =>
    [
      s.id,
      s.userIdentifier,
      s.installIdHash,
      s.channel,
      s.provider,
      s.productId,
      s.status,
      (s.amountUsdCents / 100).toFixed(2),
      s.currency,
      s.orderId,
      s.autoRenew ? "true" : "false",
      new Date(s.startedAtMs).toISOString(),
      s.expiresAtMs ? new Date(s.expiresAtMs).toISOString() : "LIFETIME",
      s.cancelReason,
    ]
      .map(csvCell)
      .join(",")
  );
  // UTF-8 BOM for clean Arabic rendering in Excel
  return `\uFEFF${header.join(",")}\n${rows.join("\n")}`;
}
