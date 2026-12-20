"use client";

import {
  DollarSign,
  Users,
  Gift,
  Ban,
  TrendingUp,
  Download,
  FileJson,
  Clock,
} from "lucide-react";
import type { ReportsOverview } from "@/lib/reports";

interface ReportsTabProps {
  overview: ReportsOverview | null;
  onRefresh: () => void;
  onOpenPayments?: () => void;
}

export function ReportsTab({ overview, onRefresh, onOpenPayments }: ReportsTabProps) {
  if (!overview) {
    return (
      <div className="glass-card rounded-2xl p-8 text-center text-slate-400">
        جارٍ تحميل التقارير والتحليلات المالية...
      </div>
    );
  }

  const { kpis, byChannel, byProvider, byProduct, monthlySeries } = overview;
  const maxRev = Math.max(10, ...monthlySeries.map((m) => m.revenueUsd));

  const cards = [
    {
      label: "الإيراد الشهري المتكرر (MRR)",
      value: `$${kpis.mrrUsd.toFixed(2)}`,
      sub: `ARR المتوقع: $${kpis.arrUsd.toFixed(2)}`,
      icon: TrendingUp,
      accent: "text-emerald-400 bg-emerald-500/15 border-emerald-400/25",
    },
    {
      label: "إجمالي الإيرادات الصافية",
      value: `$${kpis.totalGrossRevenueUsd.toFixed(2)}`,
      sub: `الاشتراكات المدفوعة النشطة: ${kpis.activePaidSubscriptions}`,
      icon: DollarSign,
      accent: "text-indigo-400 bg-indigo-500/15 border-indigo-400/25",
    },
    {
      label: "المستفيدون بالمجانية المخصّصة (VIP)",
      value: String(kpis.activeVipFreeGrants),
      sub: `فترات تجريبية نشطة: ${kpis.activeTrialSubscriptions}`,
      icon: Gift,
      accent: "text-amber-400 bg-amber-500/15 border-amber-400/25",
    },
    {
      label: "الملغاة والمستردة",
      value: String(kpis.canceledOrRevokedCount),
      sub: `معدل الإلغاء (Churn): ${kpis.churnRatePercent}%`,
      icon: Ban,
      accent: "text-rose-400 bg-rose-500/15 border-rose-400/25",
    },
  ];

  const providerLabels: Record<string, string> = {
    GOOGLE_PLAY: "Google Play Billing",
    APPLE_STORE: "Apple App Store (StoreKit 2)",
    STRIPE: "Stripe (مباشر)",
    LEMON_SQUEEZY: "Lemon Squeezy",
    PADDLE: "Paddle",
    MANUAL: "دفع محلي / تحويل يدوي",
    VIP_COMP: "مجاني VIP من الإدارة",
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold text-white">التقارير التنفيذية والتحليلات المالية</h2>
          <p className="text-xs text-slate-400 mt-1">
            ملخص فوري للإيرادات، الاشتراكات، الإلغاءات، والمنح المجانية مع تصدير آمن للتقارير
          </p>
        </div>
        <div className="flex items-center gap-2">
          <a
            href="/api/admin/reports?format=csv"
            className="inline-flex items-center gap-2 rounded-xl bg-emerald-600/20 hover:bg-emerald-600/30 border border-emerald-400/30 text-emerald-200 px-3.5 py-2 text-xs font-semibold transition"
          >
            <Download className="w-4 h-4" />
            تصدير CSV (Excel)
          </a>
          <a
            href="/api/admin/reports?format=json"
            className="inline-flex items-center gap-2 rounded-xl bg-slate-800/80 hover:bg-slate-700/80 border border-slate-700 text-slate-200 px-3.5 py-2 text-xs font-semibold transition"
          >
            <FileJson className="w-4 h-4" />
            تصدير JSON
          </a>
          <button
            onClick={onRefresh}
            className="rounded-xl bg-indigo-600/20 hover:bg-indigo-600/30 border border-indigo-400/30 text-indigo-200 px-3.5 py-2 text-xs font-semibold transition cursor-pointer"
          >
            تحديث
          </button>
        </div>
      </div>

      {/* KPI Grid */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4">
        {cards.map((c) => {
          const Icon = c.icon;
          return (
            <div key={c.label} className="glass-card rounded-2xl p-5">
              <div className="flex items-center justify-between mb-3">
                <span className="text-xs text-slate-400">{c.label}</span>
                <span className={`p-2 rounded-xl border ${c.accent}`}>
                  <Icon className="w-4 h-4" />
                </span>
              </div>
              <div className="text-2xl font-extrabold text-white tracking-tight">{c.value}</div>
              <div className="text-xs text-slate-400 mt-1.5">{c.sub}</div>
            </div>
          );
        })}
      </div>

      {kpis.pendingManualPayments > 0 && (
        <div className="rounded-2xl bg-amber-500/10 border border-amber-400/30 p-4 flex flex-wrap items-center justify-between gap-3 text-amber-200 text-sm">
          <div className="flex items-center gap-3">
            <Clock className="w-5 h-5 text-amber-400 shrink-0" />
            <span>
              يوجد <strong>{kpis.pendingManualPayments}</strong> طلب دفع محلي بانتظار المراجعة والاعتماد.
            </span>
          </div>
          {onOpenPayments && (
            <button
              onClick={onOpenPayments}
              className="rounded-xl bg-amber-500/20 hover:bg-amber-500/35 border border-amber-400/40 px-3.5 py-1.5 text-xs font-bold text-amber-100 cursor-pointer"
            >
              مراجعة الطلبات الآن
            </button>
          )}
        </div>
      )}

      {/* Monthly Revenue Chart + Channel Split */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        <div className="lg:col-span-2 glass-card rounded-2xl p-6">
          <h3 className="text-sm font-bold text-white mb-4">الأداء الشهري للإيرادات (آخر 6 أشهر)</h3>
          <div className="grid grid-cols-6 gap-3 items-end h-44 pt-4">
            {monthlySeries.map((pt) => {
              const heightPct = Math.max(8, Math.round((pt.revenueUsd / maxRev) * 100));
              return (
                <div key={pt.month} className="flex flex-col items-center gap-2 h-full justify-end">
                  <span className="text-[11px] font-mono text-indigo-300">
                    ${pt.revenueUsd.toFixed(0)}
                  </span>
                  <div
                    className="w-full max-w-[46px] rounded-t-xl bg-gradient-to-t from-indigo-600/80 to-cyan-400/80 border border-indigo-300/30 transition-all"
                    style={{ height: `${heightPct}%` }}
                    title={`${pt.month}: $${pt.revenueUsd} | اشتراكات جديدة: ${pt.newSubscriptions} | إلغاءات: ${pt.revocations}`}
                  />
                  <span className="text-[10px] text-slate-400 font-mono">{pt.month}</span>
                </div>
              );
            })}
          </div>
        </div>

        <div className="glass-card rounded-2xl p-6 space-y-4">
          <h3 className="text-sm font-bold text-white flex items-center gap-2">
            <Users className="w-4 h-4 text-indigo-400" />
            توزيع القنوات وبوابات الدفع
          </h3>
          <div className="space-y-3">
            {(["PLAY", "APPLE_STORE", "DIRECT", "FOSS"] as const).map((ch) => (
              <div
                key={ch}
                className="flex items-center justify-between text-xs bg-slate-900/60 rounded-xl px-3.5 py-2.5 border border-slate-800"
              >
                <span className="font-semibold text-slate-200">
                  {ch === "PLAY"
                    ? "Google Play"
                    : ch === "APPLE_STORE"
                      ? "Apple App Store (iOS)"
                      : ch === "DIRECT"
                        ? "مباشر (GitHub/الموقع)"
                        : "F-Droid (FOSS)"}
                </span>
                <span className="text-slate-400 font-mono">
                  {byChannel[ch].count} · ${byChannel[ch].revenueUsd.toFixed(2)}
                </span>
              </div>
            ))}
          </div>

          <div className="pt-2 border-t border-slate-800 space-y-2">
            {Object.entries(byProvider).map(([prov, stats]) => (
              <div key={prov} className="flex items-center justify-between text-xs text-slate-300">
                <span>{providerLabels[prov] ?? prov}</span>
                <span className="font-mono text-slate-400 tabular-nums">
                  {stats.count} (${stats.revenueUsd.toFixed(2)})
                </span>
              </div>
            ))}
          </div>

          {Object.keys(byProduct).length > 0 && (
            <div className="pt-2 border-t border-slate-800 space-y-2">
              <div className="text-[11px] font-semibold text-slate-400">حسب الباقة (SKU)</div>
              {Object.entries(byProduct).map(([sku, stats]) => (
                <div key={sku} className="flex items-center justify-between text-xs text-slate-300">
                  <span className="font-mono text-[11px]">{sku}</span>
                  <span className="font-mono text-slate-400 tabular-nums">
                    {stats.count} (${stats.revenueUsd.toFixed(2)})
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
