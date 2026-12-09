"use client";

import { useState } from "react";
import { Gift, Copy, Check, Ban, Sparkles, KeyRound, AlertTriangle } from "lucide-react";
import {
  ALL_PRO_FEATURES,
  PRO_FEATURE_LABELS_AR,
  type CompGrantType,
  type CompScope,
  type FreeCompGrant,
  type ProFeature,
} from "@/lib/types";

interface FreeCompsTabProps {
  comps: FreeCompGrant[];
  onChanged: () => void;
}

export function FreeCompsTab({ comps, onChanged }: FreeCompsTabProps) {
  const [recipientName, setRecipientName] = useState("");
  const [recipientEmail, setRecipientEmail] = useState("");
  const [installIdHash, setInstallIdHash] = useState("");
  const [grantType, setGrantType] = useState<CompGrantType>("FOREVER_VIP");
  const [durationDays, setDurationDays] = useState("30");
  const [scope, setScope] = useState<CompScope>("ALL_PRO_FEATURES");
  const [selectedFeatures, setSelectedFeatures] = useState<ProFeature[]>(["ULTRA_HD_4K", "CINEMA_THEMES"]);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [latestKey, setLatestKey] = useState("");
  const [feedback, setFeedback] = useState<{ ok: boolean; text: string } | null>(null);

  function toggleFeature(f: ProFeature) {
    setSelectedFeatures((prev) =>
      prev.includes(f) ? prev.filter((item) => item !== f) : [...prev, f]
    );
  }

  async function handleGrant(e: React.FormEvent) {
    e.preventDefault();
    setFeedback(null);
    if (scope === "CUSTOM_FEATURES" && selectedFeatures.length === 0) {
      setFeedback({ ok: false, text: "اختر ميزة واحدة على الأقل عند تحديد نطاق الميزات المخصّصة" });
      return;
    }
    setBusy(true);
    setLatestKey("");
    try {
      const res = await fetch("/api/admin/comps", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          recipientName,
          recipientEmail,
          installIdHash,
          scope,
          allowedFeatures: scope === "CUSTOM_FEATURES" ? selectedFeatures : [],
          grantType,
          durationDays: grantType === "FOREVER_VIP" ? null : Number(durationDays || "30"),
          reason,
        }),
      });
      const data = (await res.json()) as { grant?: FreeCompGrant; error?: string };
      if (res.ok && data.grant) {
        setLatestKey(data.grant.signedLicenseKey);
        setRecipientName("");
        setRecipientEmail("");
        setInstallIdHash("");
        setReason("");
        setFeedback({ ok: true, text: "تم إصدار المنحة المجانية وتوقيع المفتاح بنجاح" });
        onChanged();
      } else {
        setFeedback({ ok: false, text: data.error || "تعذر إصدار المنحة المجانية" });
      }
    } catch {
      setFeedback({ ok: false, text: "خطأ اتصال بالخادم" });
    } finally {
      setBusy(false);
    }
  }

  async function handleRevoke(id: string) {
    setBusy(true);
    setFeedback(null);
    try {
      const res = await fetch(`/api/admin/comps/${id}`, {
        method: "DELETE",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ reason: "تم إلغاء المنحة المجانية من الإدارة" }),
      });
      const data = (await res.json()) as { error?: string };
      if (res.ok) {
        setFeedback({ ok: true, text: "تم إلغاء المنحة المجانية فوراً" });
        onChanged();
      } else {
        setFeedback({ ok: false, text: data.error || "تعذر إلغاء المنحة" });
      }
    } catch {
      setFeedback({ ok: false, text: "خطأ اتصال بالخادم" });
    } finally {
      setBusy(false);
    }
  }

  function copyKey(id: string, key: string) {
    void navigator.clipboard.writeText(key);
    setCopiedId(id);
    setTimeout(() => setCopiedId(null), 2000);
  }

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-bold text-white flex items-center gap-2">
          <Gift className="w-6 h-6 text-amber-400" />
          منح المجانية المخصّصة وVIP (اجعل التطبيق مجانياً لمن تريد)
        </h2>
        <p className="text-xs text-slate-400 mt-1">
          امنح وصولاً مجانياً دائماً أو مؤقتاً لأي شخص عبر معرّف جهازه (تفعيل تلقائي عن بُعد) أو عبر مفتاح VDL1 موقّع تشفيرياً بـ ECDSA P-256 مع تحكم دقيق بالميزات وإلغاء فوري في أي وقت.
        </p>
      </div>

      {/* Create VIP Free Grant Form */}
      <form onSubmit={handleGrant} className="glass-card rounded-2xl p-6 space-y-4">
        <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5">
          <div>
            <label className="block text-xs text-slate-300 mb-1">اسم المستفيد *</label>
            <input
              required
              value={recipientName}
              onChange={(e) => setRecipientName(e.target.value)}
              placeholder="مثال: أحمد / فريق الاختبار / عميل VIP"
              className="w-full glass-input rounded-xl px-3.5 py-2.5 text-xs"
            />
          </div>
          <div>
            <label className="block text-xs text-slate-300 mb-1">البريد الإلكتروني (اختياري)</label>
            <input
              type="email"
              value={recipientEmail}
              onChange={(e) => setRecipientEmail(e.target.value)}
              placeholder="user@example.com"
              className="w-full glass-input rounded-xl px-3.5 py-2.5 text-xs"
            />
          </div>
          <div>
            <label className="block text-xs text-slate-300 mb-1">
              معرّف الدعم/الجهاز من التطبيق (للتفعيل التلقائي فوراً)
            </label>
            <input
              value={installIdHash}
              onChange={(e) => setInstallIdHash(e.target.value)}
              placeholder="VDL-A1B2-C3D4-E5F6 (اختياري)"
              className="w-full glass-input rounded-xl px-3.5 py-2.5 text-xs font-mono"
            />
          </div>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5">
          <div>
            <label className="block text-xs text-slate-300 mb-1">نوع المنحة والمدة</label>
            <select
              value={grantType}
              onChange={(e) => setGrantType(e.target.value as CompGrantType)}
              className="w-full glass-input rounded-xl px-3.5 py-2.5 text-xs"
            >
              <option value="FOREVER_VIP">مجاني مدى الحياة (VIP Forever)</option>
              <option value="TIME_LIMITED">مجاني لمدة محددة بالأيام</option>
              <option value="PROMO_TESTER">مختبر / مراجع (Promo Tester)</option>
            </select>
          </div>
          {grantType !== "FOREVER_VIP" && (
            <div>
              <label className="block text-xs text-slate-300 mb-1">المدة (بالأيام)</label>
              <input
                type="number"
                min={1}
                max={3650}
                value={durationDays}
                onChange={(e) => setDurationDays(e.target.value)}
                className="w-full glass-input rounded-xl px-3.5 py-2.5 text-xs font-mono"
              />
            </div>
          )}
          <div>
            <label className="block text-xs text-slate-300 mb-1">نطاق الصلاحيات</label>
            <select
              value={scope}
              onChange={(e) => setScope(e.target.value as CompScope)}
              className="w-full glass-input rounded-xl px-3.5 py-2.5 text-xs"
            >
              <option value="ALL_PRO_FEATURES">فتح جميع ميزات V-Media Pro</option>
              <option value="CUSTOM_FEATURES">تحديد ميزات مخصّصة فقط</option>
            </select>
          </div>
        </div>

        {scope === "CUSTOM_FEATURES" && (
          <div className="rounded-xl bg-slate-900/70 border border-slate-800 p-4">
            <div className="text-xs font-semibold text-slate-300 mb-2.5">اختر الميزات المجانية المسموح بها:</div>
            <div className="flex flex-wrap gap-2">
              {ALL_PRO_FEATURES.map((f) => {
                const active = selectedFeatures.includes(f);
                return (
                  <button
                    key={f}
                    type="button"
                    onClick={() => toggleFeature(f)}
                    className={`px-3 py-1.5 rounded-lg text-xs border transition cursor-pointer ${
                      active
                        ? "bg-amber-500/20 border-amber-400/50 text-amber-200 font-bold"
                        : "bg-slate-800/70 border-slate-700 text-slate-400"
                    }`}
                  >
                    {PRO_FEATURE_LABELS_AR[f].title}
                  </button>
                );
              })}
            </div>
          </div>
        )}

        <div className="flex flex-wrap items-center gap-3">
          <input
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            placeholder="ملاحظة أو سبب المنحة (مثال: صديق / داعم مبكر / فريق المراجعة)"
            className="flex-1 min-w-[240px] glass-input rounded-xl px-3.5 py-2.5 text-xs"
          />
          <button
            type="submit"
            disabled={busy || (scope === "CUSTOM_FEATURES" && selectedFeatures.length === 0)}
            className="inline-flex items-center gap-2 rounded-xl bg-amber-500 hover:bg-amber-400 disabled:opacity-50 text-slate-950 font-extrabold px-5 py-2.5 text-xs transition cursor-pointer"
          >
            <Sparkles className="w-4 h-4" />
            إصدار المنحة المجانية وتوقيع المفتاح
          </button>
        </div>

        {feedback && (
          <div
            className={`rounded-xl px-4 py-2.5 text-xs flex items-center gap-2 border ${
              feedback.ok
                ? "bg-emerald-500/15 border-emerald-400/30 text-emerald-200"
                : "bg-rose-500/15 border-rose-400/35 text-rose-200"
            }`}
          >
            {!feedback.ok && <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0" />}
            <span>{feedback.text}</span>
          </div>
        )}

        {latestKey && (
          <div className="rounded-xl bg-emerald-500/10 border border-emerald-400/35 p-4 space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold text-emerald-300 flex items-center gap-1.5">
                <KeyRound className="w-4 h-4" />
                تم إصدار مفتاح VDL1 الموقّع تشفيرياً بنجاح:
              </span>
              <button
                type="button"
                onClick={() => copyKey("latest", latestKey)}
                className="inline-flex items-center gap-1 text-xs bg-emerald-600/30 hover:bg-emerald-600/50 text-emerald-100 px-3 py-1 rounded-lg cursor-pointer"
              >
                {copiedId === "latest" ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
                {copiedId === "latest" ? "تم النسخ" : "نسخ المفتاح"}
              </button>
            </div>
            <div className="font-mono text-[11px] text-slate-200 bg-slate-950/70 rounded-lg p-2.5 break-all select-all">
              {latestKey}
            </div>
          </div>
        )}
      </form>

      {/* Active & Historical Grants List */}
      <div className="glass-card rounded-2xl overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-right text-xs">
            <thead className="bg-slate-900/80 text-slate-400 border-b border-slate-800">
              <tr>
                <th className="py-3.5 px-4">المستفيد</th>
                <th className="py-3.5 px-4">ربط الجهاز (Sync)</th>
                <th className="py-3.5 px-4">النطاق والمدة</th>
                <th className="py-3.5 px-4">الحالة</th>
                <th className="py-3.5 px-4">الإجراءات</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/70">
              {comps.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-10 text-center text-slate-400">
                    لا توجد منح مجانية بعد. يمكنك إصدار أول منحة VIP أو مفتاح موقّع من النموذج أعلاه.
                  </td>
                </tr>
              ) : (
                comps.map((c) => (
                  <tr key={c.id} className="hover:bg-slate-800/30">
                    <td className="py-3.5 px-4">
                      <div className="font-bold text-white">{c.recipientName}</div>
                      <div className="text-[11px] text-slate-400">
                        {c.recipientEmail || c.reason}
                      </div>
                    </td>
                    <td className="py-3.5 px-4 font-mono text-[11px] text-cyan-300">
                      {c.installIdHash || "مفتاح VDL1 فقط"}
                    </td>
                    <td className="py-3.5 px-4">
                      <div className="text-slate-200">
                        {c.scope === "ALL_PRO_FEATURES"
                          ? "جميع الميزات"
                          : `${c.allowedFeatures.length} ميزات محددة`}
                      </div>
                      <div className="text-[11px] text-slate-400">
                        {c.expiresAtMs
                          ? `ينتهي في ${new Date(c.expiresAtMs).toLocaleDateString("ar-EG")}`
                          : "مدى الحياة (VIP Forever)"}
                      </div>
                    </td>
                    <td className="py-3.5 px-4">
                      {(() => {
                        const isExpired = c.active && c.expiresAtMs != null && c.expiresAtMs <= Date.now();
                        return (
                          <span
                            className={`inline-flex px-2.5 py-1 rounded-full text-[11px] font-bold border ${
                              !c.active
                                ? "bg-rose-500/15 text-rose-300 border-rose-400/30"
                                : isExpired
                                  ? "bg-slate-700/40 text-slate-300 border-slate-500/40"
                                  : "bg-emerald-500/15 text-emerald-300 border-emerald-400/30"
                            }`}
                          >
                            {!c.active ? "ملغي" : isExpired ? "منتهي الصلاحية" : "نشط مجاناً"}
                          </span>
                        );
                      })()}
                    </td>
                    <td className="py-3.5 px-4">
                      <div className="flex items-center gap-2">
                        <button
                          onClick={() => copyKey(c.id, c.signedLicenseKey)}
                          className="inline-flex items-center gap-1 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 px-2.5 py-1 text-[11px] cursor-pointer"
                        >
                          {copiedId === c.id ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                          مفتاح VDL1
                        </button>
                        {c.active && (
                          <button
                            disabled={busy}
                            onClick={() => void handleRevoke(c.id)}
                            className="inline-flex items-center gap-1 rounded-lg bg-rose-600/20 hover:bg-rose-600/35 border border-rose-400/30 text-rose-200 px-2.5 py-1 text-[11px] cursor-pointer"
                          >
                            <Ban className="w-3.5 h-3.5" />
                            إلغاء فوري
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
