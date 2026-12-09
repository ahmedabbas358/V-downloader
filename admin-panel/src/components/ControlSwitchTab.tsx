"use client";

import { useState } from "react";
import {
  ShieldAlert,
  ShieldCheck,
  Power,
  Lock,
  Unlock,
  Sliders,
  AlertTriangle,
  CheckCircle2,
} from "lucide-react";
import {
  ALL_PRO_FEATURES,
  PRO_FEATURE_LABELS_AR,
  type ProFeature,
  type RemoteControlPolicy,
} from "@/lib/types";

interface ControlSwitchTabProps {
  policy: RemoteControlPolicy | null;
  onUpdated: (policy: RemoteControlPolicy) => void;
}

export function ControlSwitchTab({ policy, onUpdated }: ControlSwitchTabProps) {
  const [saving, setSaving] = useState(false);
  const [confirmLiveModal, setConfirmLiveModal] = useState<null | {
    title: string;
    desc: string;
    patch: Partial<RemoteControlPolicy>;
  }>(null);
  const [statusMsg, setStatusMsg] = useState("");

  if (!policy) {
    return (
      <div className="glass-card rounded-2xl p-8 text-center text-slate-400">
        جارٍ تحميل سياسة التحكم المركزي...
      </div>
    );
  }

  async function applyPatch(patch: Partial<RemoteControlPolicy>) {
    setSaving(true);
    setStatusMsg("");
    try {
      const res = await fetch("/api/admin/control", {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(patch),
      });
      const data = (await res.json()) as { policy?: RemoteControlPolicy; error?: string };
      if (res.ok && data.policy) {
        onUpdated(data.policy);
        setStatusMsg(`تم تحديث السياسة الموقّعة بنجاح (الإصدار v${data.policy.policyVersion})`);
      } else {
        setStatusMsg(data.error || "تعذر حفظ السياسة");
      }
    } finally {
      setSaving(false);
      setConfirmLiveModal(null);
    }
  }

  function requestSafeToggle(
    turningOn: boolean,
    title: string,
    desc: string,
    patch: Partial<RemoteControlPolicy>
  ) {
    if (turningOn) {
      setConfirmLiveModal({ title, desc, patch });
    } else {
      void applyPatch(patch);
    }
  }

  const isPlayPublishLocked =
    !policy.monetizationEnabled && !policy.googlePlayBillingEnabled && !policy.showProUpgradeUi;

  return (
    <div className="space-y-6">
      {/* Safe Publishing Lock Card */}
      <div
        className={`rounded-2xl p-5 border flex flex-wrap items-center justify-between gap-4 ${
          isPlayPublishLocked
            ? "bg-emerald-500/10 border-emerald-400/35"
            : "bg-amber-500/10 border-amber-400/35"
        }`}
      >
        <div className="flex items-start gap-3.5">
          <div
            className={`p-3 rounded-xl ${
              isPlayPublishLocked ? "bg-emerald-500/20 text-emerald-300" : "bg-amber-500/20 text-amber-300"
            }`}
          >
            {isPlayPublishLocked ? <Lock className="w-6 h-6" /> : <Unlock className="w-6 h-6" />}
          </div>
          <div>
            <h2 className="text-base font-bold text-white">
              {isPlayPublishLocked
                ? "وضع الأمان لنشر Google Play مُفعّل (جميع المدفوعات مغلقة)"
                : "تنبيه: أحد مفاتيح الدفع أو الترقية مفتوح حالياً"}
            </h2>
            <p className="text-xs text-slate-300 mt-1 max-w-2xl leading-relaxed">
              عند إبقاء هذا القفل مغلقاً، يعمل تطبيق V-Downloader مجاناً بالكامل وتختفي شاشات الدفع ويُغلق دفع Google Play تلقائياً حتى تنتهي من مراجعة ونشر التطبيق على المتجر بأمان تام، ثم تفتحه من هنا دون تحديث للتطبيق.
            </p>
          </div>
        </div>
        <button
          disabled={saving || isPlayPublishLocked}
          onClick={() =>
            void applyPatch({
              monetizationEnabled: false,
              googlePlayBillingEnabled: false,
              showProUpgradeUi: false,
              directPaymentsEnabled: false,
              globalFreeMode: true,
            })
          }
          className="inline-flex items-center gap-2 rounded-xl bg-rose-600/85 hover:bg-rose-500 disabled:opacity-40 text-white px-4 py-2.5 text-xs font-bold transition cursor-pointer"
        >
          <Power className="w-4 h-4" />
          إغلاق جميع المدفوعات فوراً (وضع النشر الآمن)
        </button>
      </div>

      {statusMsg && (
        <div className="rounded-xl bg-indigo-500/15 border border-indigo-400/30 px-4 py-3 text-xs text-indigo-200 flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 text-indigo-400" />
          <span>{statusMsg}</span>
        </div>
      )}

      {/* Master Kill Switches */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        <ToggleRow
          title="1. المفتاح الرئيسي للاشتراكات (Monetization)"
          desc="يغلق أو يفتح فرض قيود الباقة المدفوعة على جميع المستخدمين. مغلق افتراضياً."
          checked={policy.monetizationEnabled}
          disabled={saving}
          dangerWhenOn
          onToggle={(next) =>
            requestSafeToggle(
              next,
              "تأكيد فتح نظام الاشتراكات",
              "هل تأكدت من نشر التطبيق وإعداد منتجات Google Play؟ سيبدأ فرض القيود على الميزات المحددة أدناه.",
              { monetizationEnabled: next, globalFreeMode: next ? false : policy.globalFreeMode }
            )
          }
        />

        <ToggleRow
          title="2. مفتاح دفع Google Play Billing"
          desc="يتحكم في إتاحة الدفع داخل التطبيق لنسخة Google Play. أبقِه مغلقاً حتى نشر التطبيق واعتماد الـ SKUs."
          checked={policy.googlePlayBillingEnabled}
          disabled={saving}
          dangerWhenOn
          onToggle={(next) =>
            requestSafeToggle(
              next,
              "تأكيد تفعيل دفع Google Play",
              "سيتم السماح لنسخة Google Play ببدء عمليات الشراء عبر Play Billing v7 والتحقق من الإيصالات.",
              { googlePlayBillingEnabled: next }
            )
          }
        />

        <ToggleRow
          title="3. إظهار شاشة الترقية (Pro UI) داخل التطبيق"
          desc="يُخفي أو يُظهر بطاقة الترقية في الإعدادات والقائمة الجانبية عن بُعد لضمان مراجعة نظيفة في Google Play."
          checked={policy.showProUpgradeUi}
          disabled={saving}
          onToggle={(next) =>
            requestSafeToggle(
              next,
              "إظهار شاشة الترقية للمستخدمين",
              "ستظهر بطاقة V-Downloader Pro في الإعدادات والقائمة الجانبية عند المزامنة القادمة.",
              { showProUpgradeUi: next }
            )
          }
        />

        <ToggleRow
          title="4. الوضع المجاني الشامل للجميع (Global Free Mode)"
          desc="عند تفعيله، تصبح جميع ميزات Pro مجانية 100% لجميع المستخدمين مؤقتاً (مثالي للإطلاق أو المناسبات)."
          checked={policy.globalFreeMode}
          disabled={saving}
          onToggle={(next) => void applyPatch({ globalFreeMode: next })}
        />

        <ToggleRow
          title="5. الدفع المباشر لنسخ GitHub/الموقع فقط"
          desc="معزول برمجياً بالكامل عن نسخة Google Play (لا يظهر أبداً في نسخة المتجر التزاماً بسياسة Google Payments)."
          checked={policy.directPaymentsEnabled}
          disabled={saving}
          onToggle={(next) => void applyPatch({ directPaymentsEnabled: next })}
        />

        <div className="glass-card rounded-2xl p-5 flex flex-col justify-between">
          <div>
            <h3 className="text-sm font-bold text-white">مهلة العمل دون إنترنت (Offline Grace)</h3>
            <p className="text-xs text-slate-400 mt-1">
              عدد الساعات التي يعمل بها الاشتراك النشط دون اتصال قبل طلب مزامنة جديدة (مع حماية تلاعب الساعة).
            </p>
          </div>
          <div className="mt-3 flex items-center gap-3">
            <input
              type="number"
              min={1}
              max={720}
              defaultValue={policy.offlineGraceHours}
              onBlur={(e) => {
                const v = Number(e.target.value);
                if (v >= 1 && v <= 720 && v !== policy.offlineGraceHours) {
                  void applyPatch({ offlineGraceHours: v });
                }
              }}
              className="w-28 glass-input rounded-xl px-3 py-2 text-sm font-mono text-center"
            />
            <span className="text-xs text-slate-400">ساعة (الافتراضي: 72 ساعة)</span>
          </div>
        </div>
      </div>

      {/* Per-Feature Granular Gates */}
      <div className="glass-card rounded-2xl p-6">
        <div className="flex items-center justify-between mb-4">
          <div className="flex items-center gap-2.5">
            <Sliders className="w-5 h-5 text-indigo-400" />
            <div>
              <h3 className="text-sm font-bold text-white">التحكم الدقيق بالميزات المدفوعة (Feature Gates)</h3>
              <p className="text-xs text-slate-400">
                اختر بدقة أي ميزة تتطلب اشتراك Pro (تُطبق فقط عند فتح المفتاح الرئيسي وتعطيل المجانية الشاملة)
              </p>
            </div>
          </div>
          <span className="text-[11px] font-mono text-slate-400">
            Policy v{policy.policyVersion}
          </span>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {ALL_PRO_FEATURES.map((feat: ProFeature) => {
            const gated = Boolean(policy.featureGates[feat]);
            const info = PRO_FEATURE_LABELS_AR[feat];
            return (
              <div
                key={feat}
                className="flex items-center justify-between gap-3 rounded-xl bg-slate-900/60 border border-slate-800 px-4 py-3"
              >
                <div>
                  <div className="text-xs font-bold text-white">{info.title}</div>
                  <div className="text-[11px] text-slate-400 mt-0.5">{info.desc}</div>
                </div>
                <button
                  disabled={saving}
                  onClick={() =>
                    void applyPatch({
                      featureGates: {
                        ...policy.featureGates,
                        [feat]: !gated,
                      },
                    })
                  }
                  className={`shrink-0 px-3 py-1.5 rounded-lg text-[11px] font-bold transition cursor-pointer ${
                    gated
                      ? "bg-indigo-600/30 text-indigo-200 border border-indigo-400/40"
                      : "bg-emerald-600/20 text-emerald-300 border border-emerald-400/30"
                  }`}
                >
                  {gated ? "مدفوعة (Pro)" : "مجانية حالياً"}
                </button>
              </div>
            );
          })}
        </div>
      </div>

      {/* Double Confirmation Modal before enabling live billing */}
      {confirmLiveModal && (
        <div className="fixed inset-0 z-50 bg-black/75 backdrop-blur-sm flex items-center justify-center p-4">
          <div className="max-w-md w-full glass-panel rounded-2xl p-6 space-y-4">
            <div className="flex items-center gap-3 text-amber-300">
              <AlertTriangle className="w-6 h-6 shrink-0" />
              <h3 className="text-base font-bold text-white">{confirmLiveModal.title}</h3>
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">{confirmLiveModal.desc}</p>
            <div className="flex items-center justify-end gap-2.5 pt-2">
              <button
                onClick={() => setConfirmLiveModal(null)}
                className="rounded-xl px-4 py-2 text-xs font-semibold bg-slate-800 text-slate-300 hover:bg-slate-700 cursor-pointer"
              >
                تراجع (إبقاء مغلقاً)
              </button>
              <button
                disabled={saving}
                onClick={() => void applyPatch(confirmLiveModal.patch)}
                className="rounded-xl px-4 py-2 text-xs font-bold bg-amber-600 hover:bg-amber-500 text-white cursor-pointer"
              >
                نعم، تأكيد التفعيل الآن
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function ToggleRow({
  title,
  desc,
  checked,
  disabled,
  dangerWhenOn,
  onToggle,
}: {
  title: string;
  desc: string;
  checked: boolean;
  disabled: boolean;
  dangerWhenOn?: boolean;
  onToggle: (next: boolean) => void;
}) {
  return (
    <div className="glass-card rounded-2xl p-5 flex items-start justify-between gap-4">
      <div>
        <div className="flex items-center gap-2">
          {checked && dangerWhenOn ? (
            <ShieldAlert className="w-4 h-4 text-amber-400" />
          ) : (
            <ShieldCheck className="w-4 h-4 text-emerald-400" />
          )}
          <h3 className="text-sm font-bold text-white">{title}</h3>
        </div>
        <p className="text-xs text-slate-400 mt-1.5 leading-relaxed">{desc}</p>
      </div>
      <button
        type="button"
        disabled={disabled}
        onClick={() => onToggle(!checked)}
        className={`shrink-0 w-14 h-8 rounded-full transition relative cursor-pointer ${
          checked
            ? dangerWhenOn
              ? "bg-amber-500"
              : "bg-indigo-600"
            : "bg-slate-700"
        }`}
      >
        <span
          className={`absolute top-1 w-6 h-6 rounded-full bg-white shadow transition-all ${
            checked ? "left-1" : "right-1"
          }`}
        />
      </button>
    </div>
  );
}
