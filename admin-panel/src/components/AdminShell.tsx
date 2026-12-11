"use client";

import { useCallback, useEffect, useState } from "react";
import {
  BarChart3,
  SlidersHorizontal,
  Users,
  Gift,
  CreditCard,
  Shield,
  Cloud,
  LogOut,
  Lock,
  Unlock,
  RefreshCw,
  Menu,
  X,
  AlertTriangle,
} from "lucide-react";
import type { ReportsOverview } from "@/lib/reports";
import type {
  AuditLogEntry,
  FreeCompGrant,
  ManualPaymentRequest,
  RemoteControlPolicy,
  SubscriptionRecord,
} from "@/lib/types";
import { ControlSwitchTab } from "./ControlSwitchTab";
import { FreeCompsTab } from "./FreeCompsTab";
import { PaymentProvidersTab, type MaskedProvidersPayload } from "./PaymentProvidersTab";
import { ReportsTab } from "./ReportsTab";
import { SecurityAuditTab } from "./SecurityAuditTab";
import { SubscriptionsTab } from "./SubscriptionsTab";
import { PlatformHostingTab, type PlatformStatusPayload } from "./PlatformHostingTab";

export type TabId =
  | "reports"
  | "control"
  | "subscriptions"
  | "comps"
  | "payments"
  | "platform"
  | "security";

interface AdminShellProps {
  username: string;
  totpEnabled: boolean;
  storageMode: string;
  onLogout: () => void;
}

export function AdminShell({
  username,
  totpEnabled: initialTotpEnabled,
  storageMode: initialStorageMode,
  onLogout,
}: AdminShellProps) {
  const [tab, setTab] = useState<TabId>("control");
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [lastSyncedAt, setLastSyncedAt] = useState<number | null>(null);
  const [loadError, setLoadError] = useState("");
  const [confirmRevokeAll, setConfirmRevokeAll] = useState(false);

  const [liveTotpEnabled, setLiveTotpEnabled] = useState(initialTotpEnabled);
  const [liveStorageMode, setLiveStorageMode] = useState(initialStorageMode);
  const [policy, setPolicy] = useState<RemoteControlPolicy | null>(null);
  const [overview, setOverview] = useState<ReportsOverview | null>(null);
  const [subscriptions, setSubscriptions] = useState<SubscriptionRecord[]>([]);
  const [comps, setComps] = useState<FreeCompGrant[]>([]);
  const [providers, setProviders] = useState<MaskedProvidersPayload | null>(null);
  const [manualPayments, setManualPayments] = useState<ManualPaymentRequest[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntry[]>([]);
  const [platformData, setPlatformData] = useState<PlatformStatusPayload | null>(null);
  const [cryptoInfo, setCryptoInfo] = useState<null | {
    publicKeySpkiBase64: string;
    keyFingerprintSha256: string;
    source: string;
    endpoints: {
      verifyReceipt: string;
      remotePolicy: string;
      deviceSync: string;
      directCheckout?: string;
      googlePlayRtdn: string;
      stripeWebhook: string;
      lemonSqueezyWebhook?: string;
      paddleWebhook?: string;
    };
    gradleSnippet: string;
  }>(null);

  const loadAll = useCallback(async () => {
    setRefreshing(true);
    setLoadError("");
    try {
      const [meRes, ctrlRes, repRes, subRes, compRes, payRes, audRes, cryRes, platRes] =
        await Promise.all([
          fetch("/api/admin/auth/me", { cache: "no-store" }),
          fetch("/api/admin/control", { cache: "no-store" }),
          fetch("/api/admin/reports", { cache: "no-store" }),
          fetch("/api/admin/subscriptions", { cache: "no-store" }),
          fetch("/api/admin/comps", { cache: "no-store" }),
          fetch("/api/admin/payments", { cache: "no-store" }),
          fetch("/api/admin/audit", { cache: "no-store" }),
          fetch("/api/admin/crypto", { cache: "no-store" }),
          fetch("/api/admin/platform", { cache: "no-store" }),
        ]);

      if (meRes.status === 401 || ctrlRes.status === 401) {
        onLogout();
        return;
      }
      if (meRes.ok) {
        const me = (await meRes.json()) as { totpEnabled?: boolean; storageMode?: string };
        if (typeof me.totpEnabled === "boolean") setLiveTotpEnabled(me.totpEnabled);
        if (me.storageMode) setLiveStorageMode(me.storageMode);
      }
      if (ctrlRes.ok) setPolicy(((await ctrlRes.json()) as { policy: RemoteControlPolicy }).policy);
      if (repRes.ok) setOverview(((await repRes.json()) as { overview: ReportsOverview }).overview);
      if (subRes.ok) {
        setSubscriptions(
          ((await subRes.json()) as { subscriptions: SubscriptionRecord[] }).subscriptions
        );
      }
      if (compRes.ok) setComps(((await compRes.json()) as { comps: FreeCompGrant[] }).comps);
      if (payRes.ok) {
        const p = (await payRes.json()) as {
          providers: MaskedProvidersPayload;
          manualPayments: ManualPaymentRequest[];
        };
        setProviders(p.providers);
        setManualPayments(p.manualPayments);
      }
      if (audRes.ok) setAuditLogs(((await audRes.json()) as { logs: AuditLogEntry[] }).logs);
      if (cryRes.ok) setCryptoInfo(await cryRes.json());
      if (platRes.ok) setPlatformData((await platRes.json()) as PlatformStatusPayload);
      setLastSyncedAt(Date.now());
    } catch {
      setLoadError("تعذر مزامنة بعض بيانات لوحة التحكم. تحقق من الاتصال واضغط تحديث.");
    } finally {
      setRefreshing(false);
    }
  }, [onLogout]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  async function handleSignOut(allSessions = false) {
    setConfirmRevokeAll(false);
    try {
      await fetch("/api/admin/auth/logout", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ allSessions }),
      });
    } finally {
      onLogout();
    }
  }

  const pendingManualCount = manualPayments.filter((m) => m.status === "PENDING").length;
  const activeSubsCount = subscriptions.filter(
    (s) => s.status === "ACTIVE" || s.status === "TRIALING"
  ).length;
  const hasPlatformWarning = Boolean(platformData?.diagnostics.ephemeralWarning);

  const navItems: Array<{
    id: TabId;
    label: string;
    icon: React.ComponentType<{ className?: string }>;
    badge?: string;
    warn?: boolean;
  }> = [
    { id: "control", label: "التحكم المركزي والإغلاق", icon: SlidersHorizontal },
    { id: "reports", label: "التقارير والتحليلات", icon: BarChart3 },
    {
      id: "subscriptions",
      label: "الاشتراكات والإلغاء",
      icon: Users,
      badge: activeSubsCount > 0 ? String(activeSubsCount) : undefined,
    },
    { id: "comps", label: "المجانية المخصّصة VIP", icon: Gift },
    {
      id: "payments",
      label: "بوابات الدفع وجوجل",
      icon: CreditCard,
      badge: pendingManualCount > 0 ? String(pendingManualCount) : undefined,
      warn: pendingManualCount > 0,
    },
    {
      id: "platform",
      label: "الربط مع Vercel والمنصات",
      icon: Cloud,
      warn: hasPlatformWarning,
    },
    {
      id: "security",
      label: "الأمان وسجل التدقيق",
      icon: Shield,
      warn: !liveTotpEnabled || cryptoInfo?.source === "ephemeral",
    },
  ];

  const isLocked =
    !policy ||
    (!policy.monetizationEnabled &&
      !policy.googlePlayBillingEnabled &&
      !policy.showProUpgradeUi &&
      !policy.directPaymentsEnabled);

  const activeNav = navItems.find((i) => i.id === tab);

  function selectTab(next: TabId) {
    setTab(next);
    setMobileMenuOpen(false);
  }

  const sidebarContent = (
    <>
      <div className="space-y-6">
        <div className="flex items-center justify-between gap-2">
          <div>
            <h1 className="text-lg font-extrabold text-white">V-Media Pro</h1>
            <p className="text-[11px] text-slate-400">مركز التحكم المالي والأمني</p>
          </div>
          <span
            className={`px-2.5 py-1 rounded-full text-[10px] font-bold border flex items-center gap-1 shrink-0 ${
              isLocked
                ? "bg-emerald-500/15 text-emerald-300 border-emerald-400/30"
                : "bg-amber-500/15 text-amber-300 border-amber-400/35"
            }`}
          >
            {isLocked ? <Lock className="w-3 h-3" /> : <Unlock className="w-3 h-3" />}
            {isLocked ? "مغلق للنشر" : "مباشر"}
          </span>
        </div>

        <nav className="space-y-1.5">
          {navItems.map((item) => {
            const Icon = item.icon;
            const active = tab === item.id;
            return (
              <button
                key={item.id}
                onClick={() => selectTab(item.id)}
                className={`w-full flex items-center justify-between gap-2 px-3.5 py-3 rounded-xl text-xs font-semibold transition cursor-pointer ${
                  active
                    ? "bg-indigo-600/25 text-white border border-indigo-400/35 shadow-sm"
                    : "text-slate-400 hover:text-white hover:bg-slate-800/50 border border-transparent"
                }`}
              >
                <span className="flex items-center gap-3">
                  <Icon className={`w-4 h-4 ${active ? "text-indigo-400" : "text-slate-500"}`} />
                  <span>{item.label}</span>
                </span>
                <span className="flex items-center gap-1.5">
                  {item.badge && (
                    <span
                      className={`px-2 py-0.5 rounded-full text-[10px] font-mono font-bold ${
                        item.warn
                          ? "bg-amber-500/25 text-amber-200 border border-amber-400/35"
                          : "bg-indigo-500/20 text-indigo-200 border border-indigo-400/30"
                      }`}
                    >
                      {item.badge}
                    </span>
                  )}
                  {!item.badge && item.warn && (
                    <span className="w-2 h-2 rounded-full bg-amber-400" title="يحتاج مراجعة" />
                  )}
                </span>
              </button>
            );
          })}
        </nav>
      </div>

      <div className="pt-4 border-t border-slate-800 space-y-2.5">
        <div className="text-[11px] text-slate-400 flex items-center justify-between">
          <span>
            المشرف: <strong className="text-slate-200">{username}</strong>
          </span>
          <span className="font-mono text-[10px] text-slate-500 tabular-nums">
            Policy v{policy?.policyVersion ?? 1}
          </span>
        </div>
        {lastSyncedAt && (
          <div className="text-[10px] text-slate-500 flex items-center justify-between">
            <span>آخر مزامنة:</span>
            <span className="font-mono tabular-nums">
              {new Date(lastSyncedAt).toLocaleTimeString("ar-EG")}
            </span>
          </div>
        )}
        <div className="flex gap-2">
          <button
            onClick={() => void loadAll()}
            disabled={refreshing}
            title="تحديث جميع البيانات"
            className="rounded-xl bg-slate-800/90 hover:bg-slate-700 text-slate-200 px-3 py-2 text-xs font-semibold cursor-pointer disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${refreshing ? "animate-spin" : ""}`} />
          </button>
          <button
            onClick={() => void handleSignOut(false)}
            className="flex-1 inline-flex items-center justify-center gap-1.5 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-200 py-2 text-xs font-semibold cursor-pointer"
          >
            <LogOut className="w-3.5 h-3.5" />
            خروج
          </button>
          <button
            onClick={() => setConfirmRevokeAll(true)}
            title="إنهاء جميع الجلسات المفتوحة على كل الأجهزة"
            className="rounded-xl bg-rose-600/20 hover:bg-rose-600/35 border border-rose-400/30 text-rose-200 px-3 py-2 text-[11px] font-semibold cursor-pointer"
          >
            إبطال الكل
          </button>
        </div>
      </div>
    </>
  );

  return (
    <div className="min-h-screen flex flex-col lg:flex-row">
      {/* Compact Sticky Mobile Top Bar */}
      <header className="lg:hidden sticky top-0 z-30 glass-panel border-b border-slate-800/80 px-4 py-3 flex items-center justify-between gap-3">
        <button
          onClick={() => setMobileMenuOpen(true)}
          aria-label="فتح القائمة"
          className="p-2 rounded-xl bg-slate-800/80 text-slate-200 hover:bg-slate-700 cursor-pointer"
        >
          <Menu className="w-5 h-5" />
        </button>
        <div className="min-w-0 flex-1">
          <div className="text-sm font-extrabold text-white truncate">
            {activeNav?.label ?? "V-Media Pro"}
          </div>
          <div className="text-[10px] text-slate-400">V-Media Pro · Policy v{policy?.policyVersion ?? 1}</div>
        </div>
        <button
          onClick={() => void loadAll()}
          disabled={refreshing}
          aria-label="تحديث"
          className="p-2 rounded-xl bg-slate-800/80 text-slate-200 hover:bg-slate-700 cursor-pointer"
        >
          <RefreshCw className={`w-4 h-4 ${refreshing ? "animate-spin" : ""}`} />
        </button>
      </header>

      {/* Mobile Drawer Overlay */}
      {mobileMenuOpen && (
        <div className="lg:hidden fixed inset-0 z-40 flex">
          <div
            className="fixed inset-0 bg-black/70 backdrop-blur-sm"
            onClick={() => setMobileMenuOpen(false)}
          />
          <aside className="relative z-50 w-72 max-w-[85vw] glass-panel border-l border-slate-800 p-5 flex flex-col justify-between gap-6 overflow-y-auto">
            <button
              onClick={() => setMobileMenuOpen(false)}
              aria-label="إغلاق القائمة"
              className="absolute top-4 left-4 p-1.5 rounded-lg bg-slate-800 text-slate-300"
            >
              <X className="w-4 h-4" />
            </button>
            {sidebarContent}
          </aside>
        </div>
      )}

      {/* Desktop Sidebar */}
      <aside className="hidden lg:flex lg:w-72 shrink-0 glass-panel border-l border-slate-800/80 p-5 flex-col justify-between gap-6 sticky top-0 h-screen overflow-y-auto">
        {sidebarContent}
      </aside>

      {/* Main Content */}
      <main className="flex-1 p-4 sm:p-6 lg:p-8 max-w-7xl mx-auto w-full space-y-5 min-w-0">
        {/* Desktop Context Top Bar */}
        <div className="hidden lg:flex items-center justify-between gap-4 glass-card rounded-2xl px-5 py-3.5">
          <div className="flex items-center gap-3 min-w-0">
            {activeNav && <activeNav.icon className="w-5 h-5 text-indigo-400 shrink-0" />}
            <div className="min-w-0">
              <div className="text-sm font-bold text-white truncate">{activeNav?.label}</div>
              <div className="text-[11px] text-slate-400">
                سياسة التحكم <span className="font-mono">v{policy?.policyVersion ?? 1}</span> ·{" "}
                {liveStorageMode === "neon-postgres" ? "Neon Postgres" : "Vercel Blob المشفّر"}
              </div>
            </div>
          </div>
          <div className="flex items-center gap-2.5 shrink-0">
            {pendingManualCount > 0 && (
              <button
                type="button"
                onClick={() => selectTab("payments")}
                className="inline-flex items-center gap-1.5 rounded-xl bg-amber-500/15 hover:bg-amber-500/25 border border-amber-400/35 text-amber-200 px-3 py-1.5 text-[11px] font-bold cursor-pointer"
              >
                <CreditCard className="w-3.5 h-3.5" />
                {pendingManualCount} تحويل يدوي بانتظار المراجعة
              </button>
            )}
            <span
              className={`px-3 py-1.5 rounded-xl text-[11px] font-bold border inline-flex items-center gap-1.5 ${
                isLocked
                  ? "bg-emerald-500/15 text-emerald-300 border-emerald-400/30"
                  : "bg-amber-500/15 text-amber-300 border-amber-400/35"
              }`}
            >
              {isLocked ? <Lock className="w-3.5 h-3.5" /> : <Unlock className="w-3.5 h-3.5" />}
              {isLocked ? "وضع Play الآمن مُفعّل" : "الاشتراكات مفتوحة"}
            </span>
            <button
              type="button"
              onClick={() => void loadAll()}
              disabled={refreshing}
              className="inline-flex items-center gap-1.5 rounded-xl bg-slate-800/90 hover:bg-slate-700 border border-slate-700/80 text-slate-200 px-3 py-1.5 text-[11px] font-semibold cursor-pointer disabled:opacity-50"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${refreshing ? "animate-spin" : ""}`} />
              تحديث
            </button>
          </div>
        </div>

        {loadError && (
          <div className="rounded-xl bg-rose-500/15 border border-rose-400/35 px-4 py-3 text-xs text-rose-200 flex items-center justify-between gap-2">
            <span className="flex items-center gap-2">
              <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0" />
              {loadError}
            </span>
            <button
              onClick={() => void loadAll()}
              className="rounded-lg bg-rose-600/30 hover:bg-rose-600/50 px-3 py-1 text-[11px] font-bold cursor-pointer"
            >
              إعادة المحاولة
            </button>
          </div>
        )}

        {tab === "control" && (
          <ControlSwitchTab
            policy={policy}
            readiness={{
              storagePersistent: liveStorageMode !== "encrypted-local-vault",
              signingKeyFromEnv: cryptoInfo?.source === "env",
              totpEnabled: liveTotpEnabled,
              googlePlaySaReady: Boolean(providers?.googlePlay.serviceAccount.configured),
              rtdnTokenReady: Boolean(providers?.googlePlay.rtdnBearerToken.configured),
            }}
            onNavigateTab={selectTab}
            onUpdated={(next) => {
              setPolicy(next);
              void loadAll();
            }}
          />
        )}
        {tab === "reports" && (
          <ReportsTab
            overview={overview}
            onRefresh={() => void loadAll()}
            onOpenPayments={() => selectTab("payments")}
          />
        )}
        {tab === "subscriptions" && (
          <SubscriptionsTab subscriptions={subscriptions} onChanged={() => void loadAll()} />
        )}
        {tab === "comps" && <FreeCompsTab comps={comps} onChanged={() => void loadAll()} />}
        {tab === "payments" && (
          <PaymentProvidersTab
            providers={providers}
            manualPayments={manualPayments}
            endpoints={cryptoInfo?.endpoints}
            onChanged={() => void loadAll()}
          />
        )}
        {tab === "platform" && (
          <PlatformHostingTab platformData={platformData} onRefresh={() => void loadAll()} />
        )}
        {tab === "security" && (
          <SecurityAuditTab
            totpEnabled={liveTotpEnabled}
            storageMode={liveStorageMode}
            cryptoInfo={cryptoInfo}
            auditLogs={auditLogs}
            onRefresh={() => void loadAll()}
          />
        )}

        <footer className="mt-8 pt-5 border-t border-slate-800/80 flex flex-col sm:flex-row items-center justify-between gap-2 text-[11px] text-slate-500">
          <span>V-Media Pro Control Plane · أمان AES-256-GCM &amp; ECDSA P-256</span>
          <span className="font-mono tabular-nums">
            {liveStorageMode} · Policy v{policy?.policyVersion ?? 1}
          </span>
        </footer>
      </main>

      {confirmRevokeAll && (
        <div className="fixed inset-0 z-50 bg-black/75 backdrop-blur-sm flex items-center justify-center p-4">
          <div className="max-w-md w-full glass-panel rounded-2xl p-6 space-y-4">
            <div className="flex items-center gap-3 text-rose-300">
              <AlertTriangle className="w-6 h-6 shrink-0" />
              <h3 className="text-base font-bold text-white">تأكيد إبطال جميع الجلسات</h3>
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              سيتم تدوير رقم الجلسة وإخراج جميع الأجهزة المسجلة (بما في ذلك هذه الجلسة) فوراً. هل تريد المتابعة؟
            </p>
            <div className="flex items-center justify-end gap-2.5 pt-2">
              <button
                onClick={() => setConfirmRevokeAll(false)}
                className="rounded-xl px-4 py-2 text-xs font-semibold bg-slate-800 text-slate-300 hover:bg-slate-700 cursor-pointer"
              >
                إلغاء
              </button>
              <button
                onClick={() => void handleSignOut(true)}
                className="rounded-xl px-4 py-2 text-xs font-bold bg-rose-600 hover:bg-rose-500 text-white cursor-pointer"
              >
                نعم، إبطال جميع الجلسات
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
