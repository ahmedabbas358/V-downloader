"use client";

import { useEffect, useState } from "react";
import {
  CreditCard,
  ShieldCheck,
  Lock,
  CheckCircle2,
  XCircle,
  Plus,
  Smartphone,
  AlertTriangle,
  Copy,
  Check,
  Trash2,
  ChevronDown,
  Wallet,
} from "lucide-react";
import type {
  DirectTransferMethodConfig,
  ManualPaymentRequest,
  ProProductId,
} from "@/lib/types";

interface MaskedSecret {
  configured: boolean;
  preview: string;
}

export interface MaskedProvidersPayload {
  googlePlay: {
    enabled: boolean;
    packageName: string;
    plusMonthlySku: string;
    plusYearlySku: string;
    monthlySku: string;
    yearlySku: string;
    autoRevokeOnCancel: boolean;
    testMode: boolean;
    serviceAccount: MaskedSecret;
    rtdnBearerToken: MaskedSecret;
  };
  appleStore?: {
    enabled: boolean;
    bundleId: string;
    plusMonthlySku: string;
    plusYearlySku: string;
    monthlySku: string;
    yearlySku: string;
    issuerId: string;
    keyId: string;
    privateKeyP8: MaskedSecret;
    testMode: boolean;
  };
  stripe: {
    enabled: boolean;
    publishableKey: string;
    secretKey: MaskedSecret;
    webhookSecret: MaskedSecret;
    plusMonthlyPriceId?: string;
    plusYearlyPriceId?: string;
    monthlyPriceId: string;
    yearlyPriceId: string;
    lifetimePriceId: string;
  };
  lemonSqueezy: {
    enabled: boolean;
    storeId: string;
    apiKey: MaskedSecret;
    webhookSecret: MaskedSecret;
    plusMonthlyVariantId?: string;
    plusYearlyVariantId?: string;
    monthlyVariantId: string;
    yearlyVariantId: string;
    lifetimeVariantId: string;
  };
  paddle: {
    enabled: boolean;
    vendorId: string;
    apiKey: MaskedSecret;
    webhookSecret: MaskedSecret;
    checkoutBaseUrl?: string;
    plusMonthlyPriceId?: string;
    plusYearlyPriceId?: string;
    monthlyPriceId?: string;
    yearlyPriceId?: string;
  };
  manualLocal: {
    enabled: boolean;
    methodsLabel: string;
    instructionsAr: string;
    instructionsEn: string;
    transferMethods?: DirectTransferMethodConfig[];
  };
}

interface PaymentProvidersTabProps {
  providers: MaskedProvidersPayload | null;
  manualPayments: ManualPaymentRequest[];
  endpoints?: {
    googlePlayRtdn: string;
    stripeWebhook: string;
    lemonSqueezyWebhook?: string;
    paddleWebhook?: string;
    directCheckout?: string;
  };
  onChanged: () => void;
}

export function PaymentProvidersTab({
  providers,
  manualPayments,
  endpoints,
  onChanged,
}: PaymentProvidersTabProps) {
  const [savingKey, setSavingKey] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ ok: boolean; text: string } | null>(null);
  const [copiedId, setCopiedId] = useState("");
  const [confirmOpenPlay, setConfirmOpenPlay] = useState(false);

  // Google Play editable form fields
  const [gpPkg, setGpPkg] = useState(providers?.googlePlay.packageName || "com.vdownloader.app");
  const [gpPlusMonthly, setGpPlusMonthly] = useState(providers?.googlePlay.plusMonthlySku || "vdownloader_plus_monthly");
  const [gpPlusYearly, setGpPlusYearly] = useState(providers?.googlePlay.plusYearlySku || "vdownloader_plus_yearly");
  const [gpMonthly, setGpMonthly] = useState(providers?.googlePlay.monthlySku || "vdownloader_pro_monthly");
  const [gpYearly, setGpYearly] = useState(providers?.googlePlay.yearlySku || "vdownloader_pro_yearly");
  const [gpSaJson, setGpSaJson] = useState("");
  const [gpRtdnToken, setGpRtdnToken] = useState("");

  // Apple App Store StoreKit 2 fields
  const [apBundleId, setApBundleId] = useState(providers?.appleStore?.bundleId || "com.vdownloader.app");
  const [apIssuerId, setApIssuerId] = useState(providers?.appleStore?.issuerId || "");
  const [apKeyId, setApKeyId] = useState(providers?.appleStore?.keyId || "");
  const [apPrivateKeyP8, setApPrivateKeyP8] = useState("");

  // Stripe fields
  const [stripePub, setStripePub] = useState(providers?.stripe.publishableKey || "");
  const [stripeSec, setStripeSec] = useState("");
  const [stripeWh, setStripeWh] = useState("");
  const [stripePlusMonthly, setStripePlusMonthly] = useState(providers?.stripe.plusMonthlyPriceId || "");
  const [stripePlusYearly, setStripePlusYearly] = useState(providers?.stripe.plusYearlyPriceId || "");
  const [stripeMonthly, setStripeMonthly] = useState(providers?.stripe.monthlyPriceId || "");
  const [stripeYearly, setStripeYearly] = useState(providers?.stripe.yearlyPriceId || "");

  // Lemon Squeezy fields
  const [lsStore, setLsStore] = useState(providers?.lemonSqueezy.storeId || "");
  const [lsKey, setLsKey] = useState("");
  const [lsWh, setLsWh] = useState("");
  const [lsPlusMonthly, setLsPlusMonthly] = useState(providers?.lemonSqueezy.plusMonthlyVariantId || "");
  const [lsPlusYearly, setLsPlusYearly] = useState(providers?.lemonSqueezy.plusYearlyVariantId || "");
  const [lsMonthly, setLsMonthly] = useState(providers?.lemonSqueezy.monthlyVariantId || "");
  const [lsYearly, setLsYearly] = useState(providers?.lemonSqueezy.yearlyVariantId || "");

  // Paddle fields
  const [paddleVendor, setPaddleVendor] = useState(providers?.paddle.vendorId || "");
  const [paddleKey, setPaddleKey] = useState("");
  const [paddleWh, setPaddleWh] = useState("");
  const [paddleCheckoutBase, setPaddleCheckoutBase] = useState(providers?.paddle.checkoutBaseUrl || "");
  const [paddleMonthly, setPaddleMonthly] = useState(providers?.paddle.monthlyPriceId || "");
  const [paddleYearly, setPaddleYearly] = useState(providers?.paddle.yearlyPriceId || "");

  // Manual Local Instructions & Cardless Direct Transfer Rails fields
  const [manualMethodsLabel, setManualMethodsLabel] = useState(providers?.manualLocal.methodsLabel || "");
  const [manualInstAr, setManualInstAr] = useState(providers?.manualLocal.instructionsAr || "");
  const [manualInstEn, setManualInstEn] = useState(providers?.manualLocal.instructionsEn || "");
  const [transferMethods, setTransferMethods] = useState<DirectTransferMethodConfig[]>(
    providers?.manualLocal.transferMethods ?? []
  );
  const [rejectionReasons, setRejectionReasons] = useState<Record<string, string>>({});

  useEffect(() => {
    if (!providers) return;
    setGpPkg(providers.googlePlay.packageName || "com.vdownloader.app");
    setGpPlusMonthly(providers.googlePlay.plusMonthlySku || "vdownloader_plus_monthly");
    setGpPlusYearly(providers.googlePlay.plusYearlySku || "vdownloader_plus_yearly");
    setGpMonthly(providers.googlePlay.monthlySku || "vdownloader_pro_monthly");
    setGpYearly(providers.googlePlay.yearlySku || "vdownloader_pro_yearly");
    setApBundleId(providers.appleStore?.bundleId || "com.vdownloader.app");
    setApIssuerId(providers.appleStore?.issuerId || "");
    setApKeyId(providers.appleStore?.keyId || "");
    setStripePub(providers.stripe.publishableKey || "");
    setStripePlusMonthly(providers.stripe.plusMonthlyPriceId || "");
    setStripePlusYearly(providers.stripe.plusYearlyPriceId || "");
    setStripeMonthly(providers.stripe.monthlyPriceId || "");
    setStripeYearly(providers.stripe.yearlyPriceId || "");
    setLsStore(providers.lemonSqueezy.storeId || "");
    setLsPlusMonthly(providers.lemonSqueezy.plusMonthlyVariantId || "");
    setLsPlusYearly(providers.lemonSqueezy.plusYearlyVariantId || "");
    setLsMonthly(providers.lemonSqueezy.monthlyVariantId || "");
    setLsYearly(providers.lemonSqueezy.yearlyVariantId || "");
    setPaddleVendor(providers.paddle.vendorId || "");
    setPaddleCheckoutBase(providers.paddle.checkoutBaseUrl || "");
    setPaddleMonthly(providers.paddle.monthlyPriceId || "");
    setPaddleYearly(providers.paddle.yearlyPriceId || "");
    setManualMethodsLabel(providers.manualLocal.methodsLabel || "");
    setManualInstAr(providers.manualLocal.instructionsAr || "");
    setManualInstEn(providers.manualLocal.instructionsEn || "");
    setTransferMethods(providers.manualLocal.transferMethods ?? []);
  }, [providers]);

  function addTransferRail() {
    const idx = transferMethods.length + 1;
    setTransferMethods((prev) => [
      ...prev,
      {
        id: `rail_${Date.now().toString(36)}_${idx}`,
        nameAr: "",
        nameEn: "",
        accountIdentifier: "",
        accountHolderName: "",
        currency: "EGP",
        instructionsAr: "",
        instructionsEn: "",
        enabled: true,
      },
    ]);
  }

  function updateRail(id: string, patch: Partial<DirectTransferMethodConfig>) {
    setTransferMethods((prev) => prev.map((r) => (r.id === id ? { ...r, ...patch } : r)));
  }

  function removeRail(id: string) {
    setTransferMethods((prev) => prev.filter((r) => r.id !== id));
  }

  function copyValue(id: string, value: string) {
    void navigator.clipboard.writeText(value);
    setCopiedId(id);
    setTimeout(() => setCopiedId(""), 2000);
  }

  // Manual Local Transfer Recording
  const [showManualForm, setShowManualForm] = useState(false);
  const [mName, setMName] = useState("");
  const [mContact, setMContact] = useState("");
  const [mDevice, setMDevice] = useState("");
  const [mMethod, setMMethod] = useState("Vodafone Cash");
  const [mRef, setMRef] = useState("");
  const [mProduct, setMProduct] = useState<ProProductId>("vdownloader_pro_yearly");
  const [mAmount, setMAmount] = useState("14.99");

  if (!providers) {
    return (
      <div className="glass-card rounded-2xl p-8 text-center text-slate-400">
        جارٍ تحميل بوابات الدفع المشفّرة...
      </div>
    );
  }

  async function saveProvider(
    provider: "googlePlay" | "appleStore" | "stripe" | "lemonSqueezy" | "paddle" | "manualLocal",
    config: Record<string, unknown>
  ) {
    setSavingKey(provider);
    setNotice(null);
    setConfirmOpenPlay(false);
    try {
      const res = await fetch("/api/admin/payments", {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ provider, config }),
      });
      const data = (await res.json()) as { error?: string };
      if (!res.ok) {
        setNotice({ ok: false, text: data.error || "تعذر حفظ الإعدادات" });
      } else {
        setNotice({ ok: true, text: `تم حفظ وتشفير إعدادات (${provider}) بـ AES-256-GCM بنجاح` });
        setGpSaJson("");
        setGpRtdnToken("");
        setApPrivateKeyP8("");
        setStripeSec("");
        setStripeWh("");
        setLsKey("");
        setLsWh("");
        setPaddleKey("");
        setPaddleWh("");
        onChanged();
      }
    } catch {
      setNotice({ ok: false, text: "خطأ اتصال بالخادم أثناء حفظ بوابة الدفع" });
    } finally {
      setSavingKey(null);
    }
  }

  async function recordManualTransfer(e: React.FormEvent) {
    e.preventDefault();
    setSavingKey("manual-new");
    setNotice(null);
    try {
      const res = await fetch("/api/admin/payments/manual", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          payerName: mName,
          payerContact: mContact,
          installIdHash: mDevice,
          methodLabel: mMethod,
          referenceCode: mRef,
          productId: mProduct,
          amountUsdCents: Math.round(Number(mAmount || "0") * 100),
        }),
      });
      const data = (await res.json()) as { error?: string };
      if (res.ok) {
        setShowManualForm(false);
        setMName("");
        setMContact("");
        setMDevice("");
        setMRef("");
        setNotice({ ok: true, text: "تم تسجيل طلب التحويل اليدوي بنجاح" });
        onChanged();
      } else {
        setNotice({ ok: false, text: data.error || "تعذر تسجيل التحويل اليدوي" });
      }
    } catch {
      setNotice({ ok: false, text: "خطأ اتصال بالخادم أثناء تسجيل التحويل" });
    } finally {
      setSavingKey(null);
    }
  }

  async function reviewManual(id: string, decision: "APPROVE" | "REJECT") {
    setSavingKey(id);
    setNotice(null);
    try {
      const rejectionReason = decision === "REJECT" ? (rejectionReasons[id] || "").trim() : "";
      const res = await fetch("/api/admin/payments/manual", {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          id,
          decision,
          rejectionReason: rejectionReason || undefined,
        }),
      });
      const data = (await res.json()) as { error?: string };
      if (res.ok) {
        setNotice({
          ok: true,
          text:
            decision === "APPROVE"
              ? "تم اعتماد الدفع المحلي وإصدار مفتاح VDL1 موقّع بنجاح"
              : "تم رفض طلب الدفع اليدوي",
        });
        onChanged();
      } else {
        setNotice({ ok: false, text: data.error || "تعذر مراجعة طلب الدفع" });
      }
    } catch {
      setNotice({ ok: false, text: "خطأ اتصال بالخادم" });
    } finally {
      setSavingKey(null);
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-bold text-white flex items-center gap-2">
          <CreditCard className="w-6 h-6 text-indigo-400" />
          بوابات الدفع وربط Google Play Billing
        </h2>
        <p className="text-xs text-slate-400 mt-1">
          تُشفّر جميع المفاتيح السرية وملفات Service Account بـ AES-256-GCM قبل التخزين ولا تُعاد قراءتها أبداً في المتصفح.
        </p>
      </div>

      {notice && (
        <div
          className={`rounded-xl px-4 py-3 text-xs flex items-center gap-2 border ${
            notice.ok
              ? "bg-emerald-500/15 border-emerald-400/30 text-emerald-200"
              : "bg-rose-500/15 border-rose-400/35 text-rose-200"
          }`}
        >
          {notice.ok ? (
            <ShieldCheck className="w-4 h-4 text-emerald-400 shrink-0" />
          ) : (
            <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0" />
          )}
          <span>{notice.text}</span>
        </div>
      )}

      {/* 1. Google Play Billing Card */}
      <div className="glass-card rounded-2xl p-6 border-indigo-400/25 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="p-2.5 rounded-xl bg-indigo-500/20 text-indigo-300">
              <Smartphone className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-white">
                Google Play Billing v7 + Developer API v3 + RTDN
              </h3>
              <p className="text-xs text-slate-400">
                الوسيلة الرسمية والحصرية لنسخة Google Play · مغلقة افتراضياً لحين نشر التطبيق
              </p>
            </div>
          </div>
          <button
            disabled={savingKey === "googlePlay"}
            onClick={() => {
              if (!providers.googlePlay.enabled) {
                setConfirmOpenPlay(true);
              } else {
                void saveProvider("googlePlay", { enabled: false });
              }
            }}
            className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-bold border transition cursor-pointer ${
              providers.googlePlay.enabled
                ? "bg-emerald-500/20 border-emerald-400/40 text-emerald-200"
                : "bg-amber-500/15 border-amber-400/35 text-amber-200"
            }`}
          >
            <Lock className="w-3.5 h-3.5" />
            {providers.googlePlay.enabled
              ? "مفتوح ومفعّل (اضغط للإغلاق)"
              : "مغلق لحين النشر (اضغط للفتح)"}
          </button>
        </div>

        {endpoints?.googlePlayRtdn && (
          <div className="rounded-xl bg-slate-900/70 border border-slate-800 px-3 py-2 flex items-center justify-between gap-2 text-[11px] font-mono" dir="ltr">
            <span className="text-slate-400 truncate">RTDN Webhook: {endpoints.googlePlayRtdn}</span>
            <button
              type="button"
              onClick={() => copyValue("rtdn-url", endpoints.googlePlayRtdn)}
              className="text-indigo-300 hover:text-white shrink-0 cursor-pointer"
            >
              {copiedId === "rtdn-url" ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
            </button>
          </div>
        )}

        <div className="grid grid-cols-1 md:grid-cols-5 gap-3">
          <div>
            <label className="block text-[11px] text-slate-400 mb-1">Package Name</label>
            <input
              dir="ltr"
              value={gpPkg}
              onChange={(e) => setGpPkg(e.target.value)}
              className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
            />
          </div>
          <div>
            <label className="block text-[11px] text-slate-400 mb-1">Plus الشهري SKU</label>
            <input
              dir="ltr"
              value={gpPlusMonthly}
              onChange={(e) => setGpPlusMonthly(e.target.value)}
              className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
            />
          </div>
          <div>
            <label className="block text-[11px] text-slate-400 mb-1">Plus السنوي SKU</label>
            <input
              dir="ltr"
              value={gpPlusYearly}
              onChange={(e) => setGpPlusYearly(e.target.value)}
              className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
            />
          </div>
          <div>
            <label className="block text-[11px] text-slate-400 mb-1">Pro الشهري SKU</label>
            <input
              dir="ltr"
              value={gpMonthly}
              onChange={(e) => setGpMonthly(e.target.value)}
              className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
            />
          </div>
          <div>
            <label className="block text-[11px] text-slate-400 mb-1">Pro السنوي SKU</label>
            <input
              dir="ltr"
              value={gpYearly}
              onChange={(e) => setGpYearly(e.target.value)}
              className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
            />
          </div>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3.5">
          <div>
            <label className="block text-[11px] text-slate-300 mb-1">
              Google Play Service Account JSON{" "}
              <span className="text-emerald-400">
                ({providers.googlePlay.serviceAccount.configured ? "مُخزّن ومشفّر ✓" : "غير مضبوط بعد"})
              </span>
            </label>
            <textarea
              rows={3}
              value={gpSaJson}
              onChange={(e) => setGpSaJson(e.target.value)}
              placeholder='{"type":"service_account","client_email":"...","private_key":"-----BEGIN PRIVATE KEY-----..."}'
              className="w-full glass-input rounded-xl p-3 text-[11px] font-mono"
            />
          </div>
          <div className="space-y-3">
            <div>
              <label className="block text-[11px] text-slate-300 mb-1">
                RTDN Pub/Sub Bearer Token{" "}
                <span className="text-emerald-400">
                  ({providers.googlePlay.rtdnBearerToken.configured ? providers.googlePlay.rtdnBearerToken.preview : "غير مضبوط"})
                </span>
              </label>
              <input
                type="password"
                value={gpRtdnToken}
                onChange={(e) => setGpRtdnToken(e.target.value)}
                placeholder="رمز سري لحماية نقطة استقبال إشعارات Google Pub/Sub"
                className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
              />
            </div>
            <button
              disabled={savingKey === "googlePlay"}
              onClick={() =>
                void saveProvider("googlePlay", {
                  packageName: gpPkg,
                  plusMonthlySku: gpPlusMonthly,
                  plusYearlySku: gpPlusYearly,
                  monthlySku: gpMonthly,
                  yearlySku: gpYearly,
                  serviceAccountJson: gpSaJson || undefined,
                  rtdnBearerToken: gpRtdnToken || undefined,
                })
              }
              className="w-full rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white font-bold py-2.5 text-xs transition cursor-pointer"
            >
              حفظ وتشفير إعدادات Google Play
            </button>
          </div>
        </div>
      </div>

      {/* 1B. Apple App Store (StoreKit 2) Card */}
      <div className="glass-card rounded-2xl p-6 border-sky-400/25 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="p-2.5 rounded-xl bg-sky-500/20 text-sky-300">
              <Smartphone className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-white">
                Apple App Store (StoreKit 2 + App Store Server API)
              </h3>
              <p className="text-xs text-slate-400">
                الوسيلة الرسمية والحصرية لنسخة iPhone / TestFlight · مغلقة افتراضياً لحين اعتماد Apple Review
              </p>
            </div>
          </div>
          <button
            disabled={savingKey === "appleStore"}
            onClick={() =>
              void saveProvider("appleStore", {
                enabled: !(providers.appleStore?.enabled ?? false),
              })
            }
            className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-bold border transition cursor-pointer ${
              providers.appleStore?.enabled
                ? "bg-emerald-500/20 border-emerald-400/40 text-emerald-200"
                : "bg-amber-500/15 border-amber-400/35 text-amber-200"
            }`}
          >
            <Lock className="w-3.5 h-3.5" />
            {providers.appleStore?.enabled
              ? "مفتوح ومفعّل (اضغط للإغلاق)"
              : "مغلق لحين النشر (اضغط للفتح)"}
          </button>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-4 gap-3">
          <input
            dir="ltr"
            value={apBundleId}
            onChange={(e) => setApBundleId(e.target.value)}
            placeholder="Bundle ID (com.vdownloader.app)"
            className="glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            dir="ltr"
            value={apIssuerId}
            onChange={(e) => setApIssuerId(e.target.value)}
            placeholder="App Store Connect Issuer ID"
            className="glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            dir="ltr"
            value={apKeyId}
            onChange={(e) => setApKeyId(e.target.value)}
            placeholder="In-App Purchase Key ID"
            className="glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            type="password"
            value={apPrivateKeyP8}
            onChange={(e) => setApPrivateKeyP8(e.target.value)}
            placeholder={`API Key .p8 (${providers.appleStore?.privateKeyP8?.configured ? "مشفّر ✓" : "اختياري للإنتاج"})`}
            className="glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
        </div>
        <button
          disabled={savingKey === "appleStore"}
          onClick={() =>
            void saveProvider("appleStore", {
              bundleId: apBundleId,
              issuerId: apIssuerId,
              keyId: apKeyId,
              privateKeyP8: apPrivateKeyP8 || undefined,
            })
          }
          className="w-full rounded-xl bg-sky-600 hover:bg-sky-500 text-white font-bold py-2.5 text-xs transition cursor-pointer"
        >
          حفظ وتشفير إعدادات Apple App Store
        </button>
      </div>

      {/* 2. PRIMARY: Cardless Direct Transfer Rails Manager (Direct/GitHub Channel ONLY) */}
      <div className="glass-card rounded-2xl p-6 border-emerald-400/25 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="p-2.5 rounded-xl bg-emerald-500/20 text-emerald-300">
              <Wallet className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-white">
                نظام الدفع المباشر بلا بطاقات (المحافظ / التحويل البنكي / InstaPay / USDT)
              </h3>
              <p className="text-xs text-slate-400">
                ينشئ طلباً برمز VMP-XXXX-XXXX وسعر مقفل من الخادم مع منع تكرار أرقام المراجع · معزول عن Google Play تماماً
              </p>
            </div>
          </div>
          <button
            onClick={() =>
              void saveProvider("manualLocal", { enabled: !providers.manualLocal.enabled })
            }
            className={`px-4 py-2 rounded-xl text-xs font-bold border cursor-pointer ${
              providers.manualLocal.enabled
                ? "bg-emerald-500/20 border-emerald-400/40 text-emerald-200"
                : "bg-slate-800 border-slate-700 text-slate-300"
            }`}
          >
            {providers.manualLocal.enabled ? "مفعّل (اضغط للإغلاق)" : "مغلق (اضغط للتفعيل)"}
          </button>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
          <input
            value={manualMethodsLabel}
            onChange={(e) => setManualMethodsLabel(e.target.value)}
            placeholder="ملخص الوسائل (Vodafone Cash · InstaPay · STC Pay)"
            className="w-full glass-input rounded-xl px-3 py-2 text-xs"
          />
          <textarea
            rows={2}
            value={manualInstAr}
            onChange={(e) => setManualInstAr(e.target.value)}
            placeholder="تعليمات عامة بالعربية..."
            className="w-full glass-input rounded-xl px-3 py-2 text-xs"
          />
          <textarea
            dir="ltr"
            rows={2}
            value={manualInstEn}
            onChange={(e) => setManualInstEn(e.target.value)}
            placeholder="General transfer instructions in English..."
            className="w-full glass-input rounded-xl px-3 py-2 text-xs"
          />
        </div>

        <div className="space-y-3 pt-1">
          <div className="flex items-center justify-between gap-2">
            <h4 className="text-xs font-bold text-slate-200">
              قنوات الاستلام المباشرة ({transferMethods.length})
            </h4>
            <button
              type="button"
              onClick={addTransferRail}
              className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600/20 hover:bg-emerald-600/35 border border-emerald-400/30 text-emerald-200 px-3 py-1.5 text-[11px] font-bold cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" />
              إضافة قناة تحويل (محفظة / حساب)
            </button>
          </div>

          {transferMethods.length === 0 ? (
            <div className="rounded-xl bg-slate-900/50 border border-dashed border-slate-700 p-4 text-center text-xs text-slate-400">
              أضف قنوات التحويل مثل Vodafone Cash أو InstaPay أو STC Pay أو تحويل بنكي أو USDT TRC20 لتظهر مشفّرة داخل التطبيق.
            </div>
          ) : (
            transferMethods.map((rail) => (
              <div
                key={rail.id}
                className="rounded-xl bg-slate-900/70 border border-slate-800 p-4 space-y-2.5"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <label className="inline-flex items-center gap-2 text-xs font-bold text-slate-200 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={rail.enabled}
                      onChange={(e) => updateRail(rail.id, { enabled: e.target.checked })}
                      className="rounded border-slate-600"
                    />
                    {rail.enabled ? "مفعّلة للعملاء" : "موقفة مؤقتاً"}
                  </label>
                  <button
                    type="button"
                    onClick={() => removeRail(rail.id)}
                    className="inline-flex items-center gap-1 text-[11px] text-rose-300 hover:text-rose-200 cursor-pointer"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    حذف
                  </button>
                </div>
                <div className="grid grid-cols-1 md:grid-cols-5 gap-2 text-xs">
                  <input
                    value={rail.nameAr}
                    onChange={(e) => updateRail(rail.id, { nameAr: e.target.value })}
                    placeholder="الاسم بالعربية (فودافون كاش)"
                    className="glass-input rounded-lg px-2.5 py-1.5"
                  />
                  <input
                    dir="ltr"
                    value={rail.nameEn}
                    onChange={(e) => updateRail(rail.id, { nameEn: e.target.value })}
                    placeholder="Name EN (Vodafone Cash)"
                    className="glass-input rounded-lg px-2.5 py-1.5"
                  />
                  <input
                    dir="ltr"
                    value={rail.accountIdentifier}
                    onChange={(e) => updateRail(rail.id, { accountIdentifier: e.target.value })}
                    placeholder="رقم المحفظة / IBAN / العنوان"
                    className="glass-input rounded-lg px-2.5 py-1.5 font-mono"
                  />
                  <input
                    value={rail.accountHolderName}
                    onChange={(e) => updateRail(rail.id, { accountHolderName: e.target.value })}
                    placeholder="اسم المستلم"
                    className="glass-input rounded-lg px-2.5 py-1.5"
                  />
                  <input
                    dir="ltr"
                    value={rail.currency}
                    onChange={(e) => updateRail(rail.id, { currency: e.target.value.toUpperCase() })}
                    placeholder="EGP / SAR / USD"
                    className="glass-input rounded-lg px-2.5 py-1.5 font-mono"
                  />
                </div>
                <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs">
                  <input
                    value={rail.instructionsAr}
                    onChange={(e) => updateRail(rail.id, { instructionsAr: e.target.value })}
                    placeholder="تعليمات خاصة بهذه القناة (عربي)"
                    className="glass-input rounded-lg px-2.5 py-1.5"
                  />
                  <input
                    dir="ltr"
                    value={rail.instructionsEn}
                    onChange={(e) => updateRail(rail.id, { instructionsEn: e.target.value })}
                    placeholder="Rail-specific instructions (English)"
                    className="glass-input rounded-lg px-2.5 py-1.5"
                  />
                </div>
              </div>
            ))
          )}
        </div>

        <button
          disabled={savingKey === "manualLocal"}
          onClick={() =>
            void saveProvider("manualLocal", {
              methodsLabel: manualMethodsLabel,
              instructionsAr: manualInstAr,
              instructionsEn: manualInstEn,
              transferMethods,
            })
          }
          className="w-full rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white py-2.5 text-xs font-bold cursor-pointer"
        >
          حفظ وتشفير قنوات الدفع المباشر بلا بطاقات
        </button>
      </div>

      {/* Optional Collapsed Card Gateways (Disabled by Default) */}
      <details className="glass-card rounded-2xl p-5 group">
        <summary className="list-none flex items-center justify-between gap-2 cursor-pointer text-sm font-bold text-slate-300 hover:text-white">
          <span>بوابات البطاقات الاختيارية (معطّلة افتراضياً — Stripe / Lemon Squeezy / Paddle)</span>
          <ChevronDown className="w-4 h-4 transition-transform group-open:rotate-180" />
        </summary>
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 mt-4">
        <div className="glass-card rounded-2xl p-5 space-y-3">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="text-sm font-bold text-white">Stripe (القنوات المباشرة فقط)</h3>
              <p className="text-[11px] text-slate-400">معزول عن نسخة Google Play تلقائياً</p>
            </div>
            <button
              onClick={() => void saveProvider("stripe", { enabled: !providers.stripe.enabled })}
              className={`px-3 py-1.5 rounded-lg text-[11px] font-bold border cursor-pointer ${
                providers.stripe.enabled
                  ? "bg-emerald-500/20 border-emerald-400/35 text-emerald-200"
                  : "bg-slate-800 border-slate-700 text-slate-400"
              }`}
            >
              {providers.stripe.enabled ? "مفعّل" : "مغلق"}
            </button>
          </div>
          <input
            value={stripePub}
            onChange={(e) => setStripePub(e.target.value)}
            placeholder="Publishable Key (pk_live_...)"
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            type="password"
            value={stripeSec}
            onChange={(e) => setStripeSec(e.target.value)}
            placeholder={`Secret Key (${providers.stripe.secretKey.configured ? providers.stripe.secretKey.preview : "sk_live_..."})`}
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            type="password"
            value={stripeWh}
            onChange={(e) => setStripeWh(e.target.value)}
            placeholder={`Webhook Secret (${providers.stripe.webhookSecret.configured ? providers.stripe.webhookSecret.preview : "whsec_..."})`}
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <div className="grid grid-cols-2 gap-2">
            <input
              dir="ltr"
              value={stripePlusMonthly}
              onChange={(e) => setStripePlusMonthly(e.target.value)}
              placeholder="Plus Monthly price_..."
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
            <input
              dir="ltr"
              value={stripePlusYearly}
              onChange={(e) => setStripePlusYearly(e.target.value)}
              placeholder="Plus Yearly price_..."
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
            <input
              dir="ltr"
              value={stripeMonthly}
              onChange={(e) => setStripeMonthly(e.target.value)}
              placeholder="Pro Monthly price_..."
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
            <input
              dir="ltr"
              value={stripeYearly}
              onChange={(e) => setStripeYearly(e.target.value)}
              placeholder="Pro Yearly price_..."
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
          </div>
          {endpoints?.stripeWebhook && (
            <div className="rounded-lg bg-slate-900/70 border border-slate-800 px-2.5 py-1.5 flex items-center justify-between gap-2 text-[10px] font-mono" dir="ltr">
              <span className="text-slate-400 truncate">Webhook: {endpoints.stripeWebhook}</span>
              <button type="button" onClick={() => copyValue("stripe-wh", endpoints.stripeWebhook)} className="text-indigo-300 cursor-pointer shrink-0">
                {copiedId === "stripe-wh" ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
              </button>
            </div>
          )}
          <button
            disabled={savingKey === "stripe"}
            onClick={() =>
              void saveProvider("stripe", {
                publishableKey: stripePub,
                secretKey: stripeSec || undefined,
                webhookSecret: stripeWh || undefined,
                plusMonthlyPriceId: stripePlusMonthly,
                plusYearlyPriceId: stripePlusYearly,
                monthlyPriceId: stripeMonthly,
                yearlyPriceId: stripeYearly,
              })
            }
            className="w-full rounded-xl bg-slate-800 hover:bg-slate-700 text-white py-2 text-xs font-bold cursor-pointer"
          >
            حفظ إعدادات Stripe
          </button>
        </div>

        <div className="glass-card rounded-2xl p-5 space-y-3">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="text-sm font-bold text-white">Lemon Squeezy (Merchant of Record)</h3>
              <p className="text-[11px] text-slate-400">يتولى الضرائب العالمية تلقائياً · للقنوات المباشرة فقط</p>
            </div>
            <button
              onClick={() =>
                void saveProvider("lemonSqueezy", { enabled: !providers.lemonSqueezy.enabled })
              }
              className={`px-3 py-1.5 rounded-lg text-[11px] font-bold border cursor-pointer ${
                providers.lemonSqueezy.enabled
                  ? "bg-emerald-500/20 border-emerald-400/35 text-emerald-200"
                  : "bg-slate-800 border-slate-700 text-slate-400"
              }`}
            >
              {providers.lemonSqueezy.enabled ? "مفعّل" : "مغلق"}
            </button>
          </div>
          <input
            value={lsStore}
            onChange={(e) => setLsStore(e.target.value)}
            placeholder="Store ID"
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            type="password"
            value={lsKey}
            onChange={(e) => setLsKey(e.target.value)}
            placeholder={`API Key (${providers.lemonSqueezy.apiKey.configured ? providers.lemonSqueezy.apiKey.preview : "أدخل مفتاح API"})`}
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            type="password"
            value={lsWh}
            onChange={(e) => setLsWh(e.target.value)}
            placeholder={`Webhook Secret (${providers.lemonSqueezy.webhookSecret.configured ? providers.lemonSqueezy.webhookSecret.preview : "أدخل سر Webhook"})`}
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <div className="grid grid-cols-2 gap-2">
            <input
              dir="ltr"
              value={lsPlusMonthly}
              onChange={(e) => setLsPlusMonthly(e.target.value)}
              placeholder="Plus Monthly Variant ID"
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
            <input
              dir="ltr"
              value={lsPlusYearly}
              onChange={(e) => setLsPlusYearly(e.target.value)}
              placeholder="Plus Yearly Variant ID"
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
            <input
              dir="ltr"
              value={lsMonthly}
              onChange={(e) => setLsMonthly(e.target.value)}
              placeholder="Pro Monthly Variant ID"
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
            <input
              dir="ltr"
              value={lsYearly}
              onChange={(e) => setLsYearly(e.target.value)}
              placeholder="Pro Yearly Variant ID"
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
          </div>
          {endpoints?.lemonSqueezyWebhook && (
            <div className="rounded-lg bg-slate-900/70 border border-slate-800 px-2.5 py-1.5 flex items-center justify-between gap-2 text-[10px] font-mono" dir="ltr">
              <span className="text-slate-400 truncate">Webhook: {endpoints.lemonSqueezyWebhook}</span>
              <button type="button" onClick={() => copyValue("ls-wh", endpoints.lemonSqueezyWebhook || "")} className="text-indigo-300 cursor-pointer shrink-0">
                {copiedId === "ls-wh" ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
              </button>
            </div>
          )}
          <button
            disabled={savingKey === "lemonSqueezy"}
            onClick={() =>
              void saveProvider("lemonSqueezy", {
                storeId: lsStore,
                apiKey: lsKey || undefined,
                webhookSecret: lsWh || undefined,
                plusMonthlyVariantId: lsPlusMonthly,
                plusYearlyVariantId: lsPlusYearly,
                monthlyVariantId: lsMonthly,
                yearlyVariantId: lsYearly,
              })
            }
            className="w-full rounded-xl bg-slate-800 hover:bg-slate-700 text-white py-2 text-xs font-bold cursor-pointer"
          >
            حفظ إعدادات Lemon Squeezy
          </button>
        </div>

        {/* Paddle Billing Card */}
        <div className="glass-card rounded-2xl p-5 space-y-3">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="text-sm font-bold text-white">Paddle Billing (الدفع الفوري العالمي)</h3>
              <p className="text-[11px] text-slate-400">معالجة البطاقات وPayPal وApple Pay مع إشعارات Webhook</p>
            </div>
            <button
              onClick={() => void saveProvider("paddle", { enabled: !providers.paddle.enabled })}
              className={`px-3 py-1.5 rounded-lg text-[11px] font-bold border cursor-pointer ${
                providers.paddle.enabled
                  ? "bg-emerald-500/20 border-emerald-400/35 text-emerald-200"
                  : "bg-slate-800 border-slate-700 text-slate-400"
              }`}
            >
              {providers.paddle.enabled ? "مفعّل" : "مغلق"}
            </button>
          </div>
          <input
            value={paddleVendor}
            onChange={(e) => setPaddleVendor(e.target.value)}
            placeholder="Vendor / Seller ID"
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            type="password"
            value={paddleKey}
            onChange={(e) => setPaddleKey(e.target.value)}
            placeholder={`API Key (${providers.paddle.apiKey.configured ? providers.paddle.apiKey.preview : "pdl_..."})`}
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            type="password"
            value={paddleWh}
            onChange={(e) => setPaddleWh(e.target.value)}
            placeholder={`Webhook Secret (${providers.paddle.webhookSecret.configured ? providers.paddle.webhookSecret.preview : "pdl_ntfset_..."})`}
            className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono"
          />
          <input
            dir="ltr"
            value={paddleCheckoutBase}
            onChange={(e) => setPaddleCheckoutBase(e.target.value)}
            placeholder="Checkout Link Base URL (اختياري https://...)"
            className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
          />
          <div className="grid grid-cols-2 gap-2">
            <input
              dir="ltr"
              value={paddleMonthly}
              onChange={(e) => setPaddleMonthly(e.target.value)}
              placeholder="Monthly Price ID (pri_...)"
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
            <input
              dir="ltr"
              value={paddleYearly}
              onChange={(e) => setPaddleYearly(e.target.value)}
              placeholder="Yearly Price ID (pri_...)"
              className="w-full glass-input rounded-xl px-3 py-1.5 text-[11px] font-mono"
            />
          </div>
          {endpoints?.paddleWebhook && (
            <div className="rounded-lg bg-slate-900/70 border border-slate-800 px-2.5 py-1.5 flex items-center justify-between gap-2 text-[10px] font-mono" dir="ltr">
              <span className="text-slate-400 truncate">Webhook: {endpoints.paddleWebhook}</span>
              <button type="button" onClick={() => copyValue("paddle-wh", endpoints.paddleWebhook || "")} className="text-indigo-300 cursor-pointer shrink-0">
                {copiedId === "paddle-wh" ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
              </button>
            </div>
          )}
          <button
            disabled={savingKey === "paddle"}
            onClick={() =>
              void saveProvider("paddle", {
                vendorId: paddleVendor,
                apiKey: paddleKey || undefined,
                webhookSecret: paddleWh || undefined,
                checkoutBaseUrl: paddleCheckoutBase,
                monthlyPriceId: paddleMonthly,
                yearlyPriceId: paddleYearly,
              })
            }
            className="w-full rounded-xl bg-slate-800 hover:bg-slate-700 text-white py-2 text-xs font-bold cursor-pointer"
          >
            حفظ إعدادات Paddle
          </button>
        </div>
        </div>
      </details>

      {/* 3. Manual / Local Payments Approval Queue */}
      <div className="glass-card rounded-2xl p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="text-sm font-bold text-white">
              التحويلات المحلية والدفع اليدوي (Vodafone Cash / STC Pay / تحويل بنكي)
            </h3>
            <p className="text-xs text-slate-400">
              عند اعتماد الطلب يتم توليد مفتاح VDL1 موقّع وتسجيل الاشتراك تلقائياً
            </p>
          </div>
          <button
            onClick={() => setShowManualForm((v) => !v)}
            className="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600/25 hover:bg-indigo-600/40 border border-indigo-400/35 text-indigo-100 px-3.5 py-2 text-xs font-bold cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            تسجيل تحويل يدوي
          </button>
        </div>

        {showManualForm && (
          <form onSubmit={recordManualTransfer} className="grid grid-cols-1 md:grid-cols-3 gap-3 bg-slate-900/60 p-4 rounded-xl border border-slate-800">
            <input required value={mName} onChange={(e) => setMName(e.target.value)} placeholder="اسم المشتري" className="glass-input rounded-xl px-3 py-2 text-xs" />
            <input required value={mContact} onChange={(e) => setMContact(e.target.value)} placeholder="واتساب أو بريد" className="glass-input rounded-xl px-3 py-2 text-xs" />
            <input value={mDevice} onChange={(e) => setMDevice(e.target.value)} placeholder="معرّف الدعم (VDL-...)" className="glass-input rounded-xl px-3 py-2 text-xs font-mono" />
            <input required value={mMethod} onChange={(e) => setMMethod(e.target.value)} placeholder="الوسيلة (Vodafone Cash / STC Pay)" className="glass-input rounded-xl px-3 py-2 text-xs" />
            <input required value={mRef} onChange={(e) => setMRef(e.target.value)} placeholder="رقم المرجع / الإيصال" className="glass-input rounded-xl px-3 py-2 text-xs font-mono" />
            <div className="flex gap-2">
              <select value={mProduct} onChange={(e) => setMProduct(e.target.value as ProProductId)} className="glass-input rounded-xl px-2.5 py-2 text-xs flex-1">
                <option value="vdownloader_pro_yearly">Pro سنوي</option>
                <option value="vdownloader_pro_monthly">Pro شهري</option>
                <option value="vdownloader_plus_yearly">Plus سنوي</option>
                <option value="vdownloader_plus_monthly">Plus شهري</option>
              </select>
              <input value={mAmount} onChange={(e) => setMAmount(e.target.value)} placeholder="$" className="glass-input rounded-xl px-2.5 py-2 text-xs w-20 font-mono" />
              <button type="submit" className="rounded-xl bg-emerald-600 text-white px-3 text-xs font-bold cursor-pointer">
                إضافة
              </button>
            </div>
          </form>
        )}

        <div className="space-y-2.5">
          {manualPayments.length === 0 ? (
            <p className="text-xs text-slate-500 text-center py-4">لا توجد طلبات دفع محلي حالياً.</p>
          ) : (
            manualPayments.map((m) => (
              <div
                key={m.id}
                className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-slate-900/60 border border-slate-800 px-4 py-3 text-xs"
              >
                <div>
                  <div className="flex flex-wrap items-center gap-2 font-bold text-white">
                    {m.orderCode && (
                      <span className="rounded bg-indigo-500/20 border border-indigo-400/30 px-2 py-0.5 text-[10px] font-mono text-indigo-200">
                        {m.orderCode}
                      </span>
                    )}
                    <span>{m.payerName || "بانتظار إثبات التحويل"}</span>
                    <span className="text-indigo-300 font-mono">{m.referenceCode}</span>
                    <span
                      className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                        m.status === "APPROVED"
                          ? "bg-emerald-500/20 text-emerald-300"
                          : m.status === "PENDING"
                          ? "bg-amber-500/20 text-amber-300"
                          : m.status === "AWAITING_TRANSFER"
                          ? "bg-sky-500/20 text-sky-300"
                          : "bg-rose-500/20 text-rose-300"
                      }`}
                    >
                      {m.status === "AWAITING_TRANSFER"
                        ? "بانتظار التحويل"
                        : m.status === "PENDING"
                        ? "قيد المراجعة"
                        : m.status === "APPROVED"
                        ? "معتمد"
                        : m.status === "REJECTED"
                        ? "مرفوض"
                        : "منتهي"}
                    </span>
                  </div>
                  <div className="text-[11px] text-slate-400 tabular-nums mt-0.5">
                    {m.methodLabel} · {(m.amountUsdCents / 100).toFixed(2)} {m.currency} · {m.productId}
                  </div>
                  {m.rejectionReason && (
                    <div className="text-[11px] text-rose-300 mt-1">سبب الرفض: {m.rejectionReason}</div>
                  )}
                  {m.issuedLicenseKey && (
                    <div className="flex items-center gap-2 mt-1">
                      <span className="text-[10px] font-mono text-emerald-300 break-all">
                        VDL1: {m.issuedLicenseKey.slice(0, 48)}...
                      </span>
                      <button
                        type="button"
                        onClick={() => copyValue(`key-${m.id}`, m.issuedLicenseKey)}
                        className="inline-flex items-center gap-1 rounded-md bg-emerald-600/20 hover:bg-emerald-600/35 px-2 py-0.5 text-[10px] text-emerald-200 cursor-pointer shrink-0"
                      >
                        {copiedId === `key-${m.id}` ? <Check className="w-3 h-3" /> : <Copy className="w-3 h-3" />}
                        نسخ المفتاح
                      </button>
                    </div>
                  )}
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  {m.status === "PENDING" || m.status === "AWAITING_TRANSFER" ? (
                    <>
                      <input
                        value={rejectionReasons[m.id] || ""}
                        onChange={(e) =>
                          setRejectionReasons((prev) => ({ ...prev, [m.id]: e.target.value }))
                        }
                        placeholder="سبب الرفض (اختياري)"
                        maxLength={140}
                        className="glass-input rounded-lg px-2 py-1 text-[11px] w-40"
                      />
                      {m.status === "PENDING" && (
                        <button
                          disabled={savingKey === m.id}
                          onClick={() => void reviewManual(m.id, "APPROVE")}
                          className="inline-flex items-center gap-1 rounded-lg bg-emerald-600/25 hover:bg-emerald-600/40 text-emerald-200 border border-emerald-400/35 px-3 py-1.5 text-[11px] font-bold cursor-pointer"
                        >
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          اعتماد وإصدار مفتاح
                        </button>
                      )}
                      <button
                        disabled={savingKey === m.id}
                        onClick={() => void reviewManual(m.id, "REJECT")}
                        className="inline-flex items-center gap-1 rounded-lg bg-rose-600/20 hover:bg-rose-600/35 text-rose-200 border border-rose-400/35 px-3 py-1.5 text-[11px] cursor-pointer"
                      >
                        <XCircle className="w-3.5 h-3.5" />
                        رفض
                      </button>
                    </>
                  ) : (
                    <span className="text-[11px] font-bold text-slate-400">{m.status}</span>
                  )}
                </div>
              </div>
            ))
          )}
        </div>
      </div>

      {confirmOpenPlay && (
        <div className="fixed inset-0 z-50 bg-black/75 backdrop-blur-sm flex items-center justify-center p-4">
          <div className="max-w-md w-full glass-panel rounded-2xl p-6 space-y-4">
            <div className="flex items-center gap-3 text-amber-300">
              <AlertTriangle className="w-6 h-6 shrink-0" />
              <h3 className="text-base font-bold text-white">تأكيد فتح بوابة Google Play Billing</h3>
            </div>
            <p className="text-xs text-slate-300 leading-relaxed">
              تأكد من اعتماد التطبيق في Google Play Console وإضافة حساب الخدمة (Service Account JSON) ورمز RTDN قبل التفعيل الفعلي.
            </p>
            <div className="flex items-center justify-end gap-2.5 pt-2">
              <button
                onClick={() => setConfirmOpenPlay(false)}
                className="rounded-xl px-4 py-2 text-xs font-semibold bg-slate-800 text-slate-300 hover:bg-slate-700 cursor-pointer"
              >
                إبقاء مغلقاً
              </button>
              <button
                onClick={() => void saveProvider("googlePlay", { enabled: true })}
                className="rounded-xl px-4 py-2 text-xs font-bold bg-amber-600 hover:bg-amber-500 text-white cursor-pointer"
              >
                تأكيد الفتح الآن
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
