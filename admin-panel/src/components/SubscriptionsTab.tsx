"use client";

import { useState } from "react";
import { Search, Plus, Ban, RefreshCw, Gift, CalendarPlus, CheckCircle } from "lucide-react";
import type { BillingChannel, PaymentProviderId, ProProductId, SubscriptionRecord } from "@/lib/types";

interface SubscriptionsTabProps {
  subscriptions: SubscriptionRecord[];
  onChanged: () => void;
}

const STATUS_BADGES: Record<string, string> = {
  ACTIVE: "bg-emerald-500/15 text-emerald-300 border-emerald-400/30",
  TRIALING: "bg-cyan-500/15 text-cyan-300 border-cyan-400/30",
  CANCELED: "bg-amber-500/15 text-amber-300 border-amber-400/30",
  REVOKED: "bg-rose-500/15 text-rose-300 border-rose-400/30",
  REFUNDED: "bg-rose-500/20 text-rose-200 border-rose-400/40",
  EXPIRED: "bg-slate-700/40 text-slate-400 border-slate-600/40",
  PENDING: "bg-amber-500/15 text-amber-200 border-amber-400/30",
};

export function SubscriptionsTab({ subscriptions, onChanged }: SubscriptionsTabProps) {
  const [query, setQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [busyId, setBusyId] = useState<string | null>(null);
  const [toast, setToast] = useState("");
  const [showCreate, setShowCreate] = useState(false);

  const [newUser, setNewUser] = useState("");
  const [newDevice, setNewDevice] = useState("");
  const [newChannel, setNewChannel] = useState<BillingChannel>("DIRECT");
  const [newProvider, setNewProvider] = useState<PaymentProviderId>("MANUAL");
  const [newProduct, setNewProduct] = useState<ProProductId>("vdownloader_pro_yearly");
  const [newAmountUsd, setNewAmountUsd] = useState("19.99");

  const filtered = subscriptions.filter((s) => {
    if (statusFilter !== "ALL" && s.status !== statusFilter) return false;
    if (!query.trim()) return true;
    const q = query.toLowerCase();
    return (
      s.userIdentifier.toLowerCase().includes(q) ||
      s.orderId.toLowerCase().includes(q) ||
      s.installIdHash.toLowerCase().includes(q)
    );
  });

  async function mutate(
    id: string,
    action:
      | "CANCEL_AUTO_RENEW"
      | "REVOKE_IMMEDIATE"
      | "REFUND_AND_REVOKE"
      | "REACTIVATE"
      | "EXTEND_DAYS"
      | "CONVERT_VIP_FREE",
    extra: Record<string, unknown> = {}
  ) {
    setBusyId(id);
    setToast("");
    try {
      const res = await fetch(`/api/admin/subscriptions/${id}`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action, ...extra }),
      });
      const data = (await res.json()) as { upstreamNotice?: string; error?: string };
      if (!res.ok) {
        setToast(data.error || "فشلت العملية");
      } else {
        setToast(data.upstreamNotice || "تم تحديث حالة الاشتراك وتسجيله في سجل التدقيق");
        onChanged();
      }
    } finally {
      setBusyId(null);
    }
  }

  async function createManualSub(e: React.FormEvent) {
    e.preventDefault();
    setBusyId("create");
    try {
      const res = await fetch("/api/admin/subscriptions", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          userIdentifier: newUser,
          installIdHash: newDevice,
          channel: newChannel,
          provider: newProvider,
          productId: newProduct,
          amountUsdCents: Math.round(Number(newAmountUsd || "0") * 100),
        }),
      });
      if (res.ok) {
        setShowCreate(false);
        setNewUser("");
        setNewDevice("");
        setToast("تم إنشاء الاشتراك بنجاح");
        onChanged();
      }
    } finally {
      setBusyId(null);
    }
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold text-white">إدارة الاشتراكات وإلغاء المدفوعات</h2>
          <p className="text-xs text-slate-400 mt-1">
            تحكم فوري بالإلغاء، الاسترداد، تمديد الصلاحية، أو التحويل إلى مجانية VIP دائمة
          </p>
        </div>
        <button
          onClick={() => setShowCreate((v) => !v)}
          className="inline-flex items-center gap-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white px-4 py-2.5 text-xs font-bold transition cursor-pointer"
        >
          <Plus className="w-4 h-4" />
          إضافة اشتراك يدوي
        </button>
      </div>

      {toast && (
        <div className="rounded-xl bg-indigo-500/15 border border-indigo-400/30 px-4 py-2.5 text-xs text-indigo-200 flex items-center gap-2">
          <CheckCircle className="w-4 h-4 text-indigo-400" />
          <span>{toast}</span>
        </div>
      )}

      {showCreate && (
        <form onSubmit={createManualSub} className="glass-card rounded-2xl p-5 grid grid-cols-1 md:grid-cols-3 gap-3.5">
          <input
            required
            placeholder="البريد الإلكتروني أو اسم المستخدم"
            value={newUser}
            onChange={(e) => setNewUser(e.target.value)}
            className="glass-input rounded-xl px-3.5 py-2.5 text-xs"
          />
          <input
            placeholder="معرّف الدعم/الجهاز (VDL-XXXX-XXXX-XXXX)"
            value={newDevice}
            onChange={(e) => setNewDevice(e.target.value)}
            className="glass-input rounded-xl px-3.5 py-2.5 text-xs font-mono"
          />
          <select
            value={newProduct}
            onChange={(e) => setNewProduct(e.target.value as ProProductId)}
            className="glass-input rounded-xl px-3.5 py-2.5 text-xs"
          >
            <option value="vdownloader_pro_yearly">Pro السنوي (4K · $19.99)</option>
            <option value="vdownloader_pro_monthly">Pro الشهري (4K · $2.99)</option>
            <option value="vdownloader_plus_yearly">Plus السنوي (1080p · $9.99)</option>
            <option value="vdownloader_plus_monthly">Plus الشهري (1080p · $1.49)</option>
          </select>
          <select
            value={newChannel}
            onChange={(e) => setNewChannel(e.target.value as BillingChannel)}
            className="glass-input rounded-xl px-3.5 py-2.5 text-xs"
          >
            <option value="DIRECT">مباشر (DIRECT)</option>
            <option value="PLAY">Google Play</option>
            <option value="FOSS">F-Droid</option>
          </select>
          <select
            value={newProvider}
            onChange={(e) => setNewProvider(e.target.value as PaymentProviderId)}
            className="glass-input rounded-xl px-3.5 py-2.5 text-xs"
          >
            <option value="MANUAL">تحويل محلي / يدوي</option>
            <option value="GOOGLE_PLAY">Google Play Billing</option>
            <option value="STRIPE">Stripe</option>
            <option value="LEMON_SQUEEZY">Lemon Squeezy</option>
            <option value="VIP_COMP">VIP مجاني</option>
          </select>
          <div className="flex gap-2">
            <input
              type="number"
              step="0.01"
              min="0"
              value={newAmountUsd}
              onChange={(e) => setNewAmountUsd(e.target.value)}
              placeholder="المبلغ بالدولار"
              className="glass-input rounded-xl px-3.5 py-2.5 text-xs w-full font-mono"
            />
            <button
              type="submit"
              disabled={busyId === "create"}
              className="shrink-0 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white px-4 text-xs font-bold cursor-pointer"
            >
              حفظ
            </button>
          </div>
        </form>
      )}

      {/* Search & Filter Bar */}
      <div className="flex flex-wrap gap-3">
        <div className="relative flex-1 min-w-[220px]">
          <Search className="w-4 h-4 text-slate-400 absolute right-3.5 top-3" />
          <input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="ابحث بالبريد، رقم الطلب، أو معرّف الجهاز..."
            className="w-full glass-input rounded-xl pr-10 pl-4 py-2.5 text-xs"
          />
        </div>
        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          className="glass-input rounded-xl px-4 py-2.5 text-xs"
        >
          <option value="ALL">كل الحالات</option>
          <option value="ACTIVE">نشط (ACTIVE)</option>
          <option value="CANCELED">ملغي التجديد (CANCELED)</option>
          <option value="REVOKED">موقوف فوراً (REVOKED)</option>
          <option value="REFUNDED">مسترد (REFUNDED)</option>
        </select>
      </div>

      {/* Subscriptions Table */}
      <div className="glass-card rounded-2xl overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-right text-xs">
            <thead className="bg-slate-900/80 text-slate-400 border-b border-slate-800">
              <tr>
                <th className="py-3.5 px-4">المستخدم / الجهاز</th>
                <th className="py-3.5 px-4">الباقة والبوابة</th>
                <th className="py-3.5 px-4">الحالة</th>
                <th className="py-3.5 px-4">المبلغ / الانتهاء</th>
                <th className="py-3.5 px-4">إجراءات التحكم السريع</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/70">
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-10 text-center text-slate-400">
                    لا توجد اشتراكات مسجلة بعد. ستظهر هنا تلقائياً عند مزامنة المشتريات أو إضافتها يدوياً.
                  </td>
                </tr>
              ) : (
                filtered.map((s) => (
                  <tr key={s.id} className="hover:bg-slate-800/30 transition">
                    <td className="py-3.5 px-4">
                      <div className="font-bold text-white">{s.userIdentifier}</div>
                      <div className="text-[11px] text-slate-400 font-mono mt-0.5">
                        {s.orderId} {s.installIdHash ? `· ${s.installIdHash.slice(0, 14)}` : ""}
                      </div>
                    </td>
                    <td className="py-3.5 px-4">
                      <div className="text-slate-200 font-medium">{s.productId}</div>
                      <div className="text-[11px] text-slate-400 mt-0.5">
                        {s.provider} · {s.channel}
                      </div>
                    </td>
                    <td className="py-3.5 px-4">
                      <span
                        className={`inline-flex px-2.5 py-1 rounded-full text-[11px] font-bold border ${
                          STATUS_BADGES[s.status] || STATUS_BADGES.EXPIRED
                        }`}
                      >
                        {s.status}
                      </span>
                    </td>
                    <td className="py-3.5 px-4 font-mono">
                      <div className="text-white font-semibold">
                        ${(s.amountUsdCents / 100).toFixed(2)} {s.currency}
                      </div>
                      <div className="text-[11px] text-slate-400 mt-0.5">
                        {s.expiresAtMs ? new Date(s.expiresAtMs).toLocaleDateString("ar-EG") : "مفتوح من الإدارة"}
                      </div>
                    </td>
                    <td className="py-3.5 px-4">
                      <div className="flex flex-wrap gap-1.5">
                        {s.status === "ACTIVE" || s.status === "TRIALING" ? (
                          <>
                            <button
                              disabled={busyId === s.id}
                              onClick={() => void mutate(s.id, "REVOKE_IMMEDIATE")}
                              title="إلغاء فوري وإيقاف الصلاحية"
                              className="inline-flex items-center gap-1 rounded-lg bg-rose-600/20 hover:bg-rose-600/35 border border-rose-400/30 text-rose-200 px-2.5 py-1 text-[11px] font-semibold cursor-pointer"
                            >
                              <Ban className="w-3.5 h-3.5" />
                              إلغاء فوري
                            </button>
                            <button
                              disabled={busyId === s.id}
                              onClick={() => void mutate(s.id, "REFUND_AND_REVOKE")}
                              className="inline-flex items-center gap-1 rounded-lg bg-rose-500/10 hover:bg-rose-500/25 border border-rose-400/25 text-rose-300 px-2.5 py-1 text-[11px] cursor-pointer"
                            >
                              استرداد الدفعة
                            </button>
                            <button
                              disabled={busyId === s.id}
                              onClick={() => void mutate(s.id, "EXTEND_DAYS", { extendDays: 30 })}
                              className="inline-flex items-center gap-1 rounded-lg bg-indigo-500/15 hover:bg-indigo-500/30 border border-indigo-400/30 text-indigo-200 px-2.5 py-1 text-[11px] cursor-pointer"
                            >
                              <CalendarPlus className="w-3.5 h-3.5" />
                              +30 يوم
                            </button>
                          </>
                        ) : (
                          <button
                            disabled={busyId === s.id}
                            onClick={() => void mutate(s.id, "REACTIVATE")}
                            className="inline-flex items-center gap-1 rounded-lg bg-emerald-500/15 hover:bg-emerald-500/30 border border-emerald-400/30 text-emerald-200 px-2.5 py-1 text-[11px] cursor-pointer"
                          >
                            <RefreshCw className="w-3.5 h-3.5" />
                            إعادة تفعيل
                          </button>
                        )}
                        {s.provider !== "VIP_COMP" && (
                          <button
                            disabled={busyId === s.id}
                            onClick={() => void mutate(s.id, "CONVERT_VIP_FREE")}
                            className="inline-flex items-center gap-1 rounded-lg bg-amber-500/15 hover:bg-amber-500/30 border border-amber-400/30 text-amber-200 px-2.5 py-1 text-[11px] cursor-pointer"
                          >
                            <Gift className="w-3.5 h-3.5" />
                            اجعله مجانياً VIP
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
