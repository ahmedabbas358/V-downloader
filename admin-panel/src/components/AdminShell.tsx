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

type TabId =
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

export function AdminShell({ username, totpEnabled, storageMode, onLogout }: AdminShellProps) {
  const [tab, setTab] = useState<TabId>("control");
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
      googlePlayRtdn: string;
      stripeWebhook: string;
    };
    gradleSnippet: string;
  }>(null);

  const loadAll = useCallback(async () => {
    const [ctrlRes, repRes, subRes, compRes, payRes, audRes, cryRes, platRes] = await Promise.all([
      fetch("/api/admin/control"),
      fetch("/api/admin/reports"),
      fetch("/api/admin/subscriptions"),
      fetch("/api/admin/comps"),
      fetch("/api/admin/payments"),
      fetch("/api/admin/audit"),
      fetch("/api/admin/crypto"),
      fetch("/api/admin/platform"),
    ]);
    if (ctrlRes.status === 401) {
      onLogout();
      return;
    }
    if (ctrlRes.ok) setPolicy(((await ctrlRes.json()) as { policy: RemoteControlPolicy }).policy);
    if (repRes.ok) setOverview(((await repRes.json()) as { overview: ReportsOverview }).overview);
    if (subRes.ok)
      setSubscriptions(
        ((await subRes.json()) as { subscriptions: SubscriptionRecord[] }).subscriptions
      );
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
  }, [onLogout]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  async function handleSignOut(allSessions = false) {
    await fetch("/api/admin/auth/logout", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ allSessions }),
    });
    onLogout();
  }

  const navItems: Array<{ id: TabId; label: string; icon: React.ComponentType<{ className?: string }> }> = [
    { id: "control", label: "التحكم المركزي والإغلاق", icon: SlidersHorizontal },
    { id: "reports", label: "التقارير والتحليلات", icon: BarChart3 },
    { id: "subscriptions", label: "الاشتراكات والإلغاء", icon: Users },
    { id: "comps", label: "المجانية المخصّصة VIP", icon: Gift },
    { id: "payments", label: "بوابات الدفع وجوجل", icon: CreditCard },
    { id: "platform", label: "الربط مع Vercel والمنصات", icon: Cloud },
    { id: "security", label: "الأمان وسجل التدقيق", icon: Shield },
  ];

  const isLocked =
    !policy ||
    (!policy.monetizationEnabled && !policy.googlePlayBillingEnabled && !policy.showProUpgradeUi);

  return (
    <div className="min-h-screen flex flex-col lg:flex-row">
      {/* Sidebar */}
      <aside className="lg:w-72 glass-panel border-b lg:border-b-0 lg:border-l border-slate-800/80 p-5 flex flex-col justify-between gap-6">
        <div className="space-y-6">
          <div className="flex items-center justify-between">
            <div>
              <h1 className="text-lg font-extrabold text-white">V-Downloader Pro</h1>
              <p className="text-[11px] text-slate-400">مركز التحكم المالي والأمني</p>
            </div>
            <span
              className={`px-2.5 py-1 rounded-full text-[10px] font-bold border flex items-center gap-1 ${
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
                  onClick={() => setTab(item.id)}
                  className={`w-full flex items-center gap-3 px-3.5 py-3 rounded-xl text-xs font-semibold transition cursor-pointer ${
                    active
                      ? "bg-indigo-600/25 text-white border border-indigo-400/35"
                      : "text-slate-400 hover:text-white hover:bg-slate-800/50"
                  }`}
                >
                  <Icon className={`w-4 h-4 ${active ? "text-indigo-400" : "text-slate-500"}`} />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>
        </div>

        <div className="pt-4 border-t border-slate-800 space-y-2.5">
          <div className="text-[11px] text-slate-400 flex items-center justify-between">
            <span>المشرف: <strong className="text-slate-200">{username}</strong></span>
            <span className="font-mono text-[10px] text-slate-500">v{policy?.policyVersion ?? 1}</span>
          </div>
          <div className="flex gap-2">
            <button
              onClick={() => void handleSignOut(false)}
              className="flex-1 inline-flex items-center justify-center gap-1.5 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-200 py-2 text-xs font-semibold cursor-pointer"
            >
              <LogOut className="w-3.5 h-3.5" />
              خروج
            </button>
            <button
              onClick={() => void handleSignOut(true)}
              title="إنهاء جميع الجلسات المفتوحة على كل الأجهزة"
              className="rounded-xl bg-rose-600/20 hover:bg-rose-600/35 border border-rose-400/30 text-rose-200 px-3 py-2 text-[11px] font-semibold cursor-pointer"
            >
              إبطال الكل
            </button>
          </div>
        </div>
      </aside>

      {/* Main Content */}
      <main className="flex-1 p-5 lg:p-8 max-w-7xl mx-auto w-full">
        {tab === "control" && (
          <ControlSwitchTab
            policy={policy}
            onUpdated={(next) => {
              setPolicy(next);
              void loadAll();
            }}
          />
        )}
        {tab === "reports" && <ReportsTab overview={overview} onRefresh={() => void loadAll()} />}
        {tab === "subscriptions" && (
          <SubscriptionsTab subscriptions={subscriptions} onChanged={() => void loadAll()} />
        )}
        {tab === "comps" && <FreeCompsTab comps={comps} onChanged={() => void loadAll()} />}
        {tab === "payments" && (
          <PaymentProvidersTab
            providers={providers}
            manualPayments={manualPayments}
            onChanged={() => void loadAll()}
          />
        )}
        {tab === "platform" && (
          <PlatformHostingTab
            key={platformData?.config.updatedAtMs ?? 0}
            platformData={platformData}
            onRefresh={() => void loadAll()}
          />
        )}
        {tab === "security" && (
          <SecurityAuditTab
            totpEnabled={totpEnabled}
            storageMode={storageMode}
            cryptoInfo={cryptoInfo}
            auditLogs={auditLogs}
            onRefresh={() => void loadAll()}
          />
        )}
      </main>
    </div>
  );
}
