"use client";

import { useState } from "react";
import { Shield, KeyRound, Copy, Check, ScrollText, Smartphone, AlertTriangle, Search } from "lucide-react";
import type { AuditLogEntry } from "@/lib/types";

interface CryptoBundle {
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
}

interface SecurityAuditTabProps {
  totpEnabled: boolean;
  storageMode: string;
  cryptoInfo: CryptoBundle | null;
  auditLogs: AuditLogEntry[];
  onRefresh: () => void;
}

export function SecurityAuditTab({
  totpEnabled,
  storageMode,
  cryptoInfo,
  auditLogs,
  onRefresh,
}: SecurityAuditTabProps) {
  const [copied, setCopied] = useState("");
  const [totpSetup, setTotpSetup] = useState<{ secret: string; otpAuthUri: string } | null>(null);
  const [totpCode, setTotpCode] = useState("");
  const [disableTotpPassword, setDisableTotpPassword] = useState("");
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmNewPassword, setConfirmNewPassword] = useState("");
  const [verifyTokenInput, setVerifyTokenInput] = useState("");
  const [verifyResult, setVerifyResult] = useState<string>("");
  const [auditQuery, setAuditQuery] = useState("");
  const [busyAction, setBusyAction] = useState<string | null>(null);
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);

  function copyText(tag: string, text: string) {
    void navigator.clipboard.writeText(text);
    setCopied(tag);
    setTimeout(() => setCopied(""), 2000);
  }

  async function startTotp() {
    setBusyAction("gen-totp");
    setMsg(null);
    try {
      const res = await fetch("/api/admin/auth/security", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "GENERATE_TOTP" }),
      });
      if (res.ok) {
        setTotpSetup((await res.json()) as { secret: string; otpAuthUri: string });
      } else {
        setMsg({ ok: false, text: "تعذر توليد مفتاح 2FA" });
      }
    } finally {
      setBusyAction(null);
    }
  }

  async function enableTotp(e: React.FormEvent) {
    e.preventDefault();
    if (!totpSetup) return;
    setBusyAction("enable-totp");
    setMsg(null);
    try {
      const res = await fetch("/api/admin/auth/security", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "ENABLE_TOTP", secret: totpSetup.secret, code: totpCode }),
      });
      const data = (await res.json()) as { error?: string };
      if (res.ok) {
        setTotpSetup(null);
        setTotpCode("");
        setMsg({ ok: true, text: "تم تفعيل المصادقة الثنائية (2FA TOTP) بنجاح" });
        onRefresh();
      } else {
        setMsg({ ok: false, text: data.error || "رمز التحقق غير صحيح" });
      }
    } finally {
      setBusyAction(null);
    }
  }

  async function disableTotp(e: React.FormEvent) {
    e.preventDefault();
    setBusyAction("disable-totp");
    setMsg(null);
    try {
      const res = await fetch("/api/admin/auth/security", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "DISABLE_TOTP", currentPassword: disableTotpPassword }),
      });
      const data = (await res.json()) as { error?: string };
      if (res.ok) {
        setDisableTotpPassword("");
        setMsg({ ok: true, text: "تم تعطيل المصادقة الثنائية بنجاح" });
        onRefresh();
      } else {
        setMsg({ ok: false, text: data.error || "تعذر تعطيل المصادقة الثنائية" });
      }
    } finally {
      setBusyAction(null);
    }
  }

  async function rotatePassword(e: React.FormEvent) {
    e.preventDefault();
    if (newPassword !== confirmNewPassword) {
      setMsg({ ok: false, text: "تأكيد كلمة المرور الجديدة غير متطابق" });
      return;
    }
    setBusyAction("rotate-pw");
    setMsg(null);
    try {
      const res = await fetch("/api/admin/auth/security", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          action: "CHANGE_PASSWORD",
          currentPassword,
          newPassword,
        }),
      });
      const data = (await res.json()) as { error?: string };
      if (res.ok) {
        setCurrentPassword("");
        setNewPassword("");
        setConfirmNewPassword("");
        setMsg({ ok: true, text: "تم تغيير كلمة المرور وتدوير جميع الجلسات بأمان" });
        onRefresh();
      } else {
        setMsg({ ok: false, text: data.error || "تعذر تغيير كلمة المرور" });
      }
    } finally {
      setBusyAction(null);
    }
  }

  async function checkVdl1Token(e: React.FormEvent) {
    e.preventDefault();
    setBusyAction("verify-vdl1");
    try {
      const res = await fetch("/api/admin/crypto", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ token: verifyTokenInput }),
      });
      const data = await res.json();
      setVerifyResult(JSON.stringify(data, null, 2));
    } finally {
      setBusyAction(null);
    }
  }

  const filteredLogs = auditQuery.trim()
    ? auditLogs.filter((l) => {
        const q = auditQuery.toLowerCase();
        return (
          l.action.toLowerCase().includes(q) ||
          l.summary.toLowerCase().includes(q) ||
          l.actor.toLowerCase().includes(q) ||
          l.ipAddress.toLowerCase().includes(q)
        );
      })
    : auditLogs;

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-bold text-white flex items-center gap-2">
          <Shield className="w-6 h-6 text-emerald-400" />
          الأمان التشفيري، ربط تطبيق الأندرويد، وسجل التدقيق
        </h2>
        <p className="text-xs text-slate-400 mt-1">
          وضع التخزين الحالي:{" "}
          <span className="font-mono text-indigo-300">{storageMode}</span>
        </p>
      </div>

      {msg && (
        <div
          className={`rounded-xl px-4 py-2.5 text-xs border flex items-center gap-2 ${
            msg.ok
              ? "bg-emerald-500/15 border-emerald-400/30 text-emerald-200"
              : "bg-rose-500/15 border-rose-400/35 text-rose-200"
          }`}
        >
          {!msg.ok && <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0" />}
          <span>{msg.text}</span>
        </div>
      )}

      {cryptoInfo && cryptoInfo.source === "ephemeral" && (
        <div className="rounded-xl bg-amber-500/15 border border-amber-400/35 p-4 text-xs text-amber-200 flex items-start gap-2.5">
          <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
          <span>
            <strong>تنبيه أمني هام:</strong> يعمل الخادم حالياً بمفتاح توقيع مؤقت (<code className="font-mono">ephemeral</code>). اضبط متغير <code className="font-mono">VDL_SIGNING_PRIVATE_KEY_PEM</code> في Vercel لضمان ثبات توقيعات VDL1 والسياسات عبر إعادة التشغيل.
          </span>
        </div>
      )}

      {/* Android Integration & ECDSA Public Key */}
      {cryptoInfo && (
        <div className="glass-card rounded-2xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-white flex items-center gap-2">
              <Smartphone className="w-4 h-4 text-indigo-400" />
              مفتاح التوقيع العام (ECDSA P-256) وربط build.gradle.kts
            </h3>
            <span className="text-[11px] font-mono text-slate-400">
              مصدر المفتاح: {cryptoInfo.source}
            </span>
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between text-xs text-slate-300">
              <span>أسطر الربط الجاهزة لـ app/build.gradle.kts:</span>
              <button
                onClick={() => copyText("gradle", cryptoInfo.gradleSnippet)}
                className="inline-flex items-center gap-1 rounded-lg bg-indigo-600/25 hover:bg-indigo-600/40 text-indigo-100 px-2.5 py-1 text-[11px] cursor-pointer"
              >
                {copied === "gradle" ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
                نسخ الكود
              </button>
            </div>
            <pre
              dir="ltr"
              className="rounded-xl bg-slate-950/80 border border-slate-800 p-3.5 text-[11px] font-mono text-emerald-300 overflow-x-auto"
            >
              {cryptoInfo.gradleSnippet}
            </pre>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5 text-[11px] font-mono" dir="ltr">
            {Object.entries(cryptoInfo.endpoints).map(([k, v]) => (
              <div key={k} className="bg-slate-900/70 border border-slate-800 rounded-xl px-3 py-2 flex items-center justify-between gap-2">
                <span className="text-slate-400 truncate">{k}: {v}</span>
                <button
                  onClick={() => copyText(k, v)}
                  className="text-indigo-300 hover:text-white shrink-0 cursor-pointer"
                >
                  {copied === k ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
                </button>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* 2FA + Password + Live VDL1 Verifier */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        <div className="glass-card rounded-2xl p-5 space-y-3">
          <h3 className="text-sm font-bold text-white flex items-center gap-2">
            <KeyRound className="w-4 h-4 text-amber-400" />
            المصادقة الثنائية (2FA TOTP)
          </h3>
          <p className="text-xs text-slate-400">
            الحالة:{" "}
            <strong className={totpEnabled ? "text-emerald-300" : "text-amber-300"}>
              {totpEnabled ? "مفعّلة ومحمية ✓" : "غير مفعّلة"}
            </strong>
          </p>
          {!totpEnabled && !totpSetup && (
            <button
              onClick={() => void startTotp()}
              className="w-full rounded-xl bg-amber-500/20 hover:bg-amber-500/30 border border-amber-400/40 text-amber-200 py-2 text-xs font-bold cursor-pointer"
            >
              إعداد Google Authenticator الآن
            </button>
          )}
          {totpSetup && (
            <form onSubmit={enableTotp} className="space-y-2.5">
              <div className="text-[11px] text-slate-300">المفتاح السري (أضفه لتطبيق Authenticator):</div>
              <div className="font-mono text-xs bg-slate-950/80 p-2 rounded-lg text-amber-300 break-all select-all">
                {totpSetup.secret}
              </div>
              <input
                required
                pattern="\d{6}"
                maxLength={6}
                value={totpCode}
                onChange={(e) => setTotpCode(e.target.value)}
                placeholder="أدخل الرمز المكون من 6 أرقام"
                className="w-full glass-input rounded-xl px-3 py-2 text-xs font-mono text-center"
              />
              <button type="submit" className="w-full rounded-xl bg-emerald-600 text-white py-2 text-xs font-bold cursor-pointer">
                تأكيد وتفعيل 2FA
              </button>
            </form>
          )}
          {totpEnabled && (
            <form onSubmit={disableTotp} className="space-y-2">
              <input
                type="password"
                required
                value={disableTotpPassword}
                onChange={(e) => setDisableTotpPassword(e.target.value)}
                placeholder="أدخل كلمة المرور الحالية لتعطيل 2FA"
                className="w-full glass-input rounded-xl px-3 py-2 text-xs"
              />
              <button
                type="submit"
                disabled={busyAction === "disable-totp"}
                className="w-full rounded-xl bg-rose-600/20 hover:bg-rose-600/30 disabled:opacity-50 border border-rose-400/30 text-rose-200 py-2 text-xs font-bold cursor-pointer"
              >
                {busyAction === "disable-totp" ? "جارٍ التعطيل..." : "تأكيد تعطيل 2FA"}
              </button>
            </form>
          )}
        </div>

        <form onSubmit={rotatePassword} className="glass-card rounded-2xl p-5 space-y-2.5">
          <h3 className="text-sm font-bold text-white">تغيير كلمة مرور المشرف</h3>
          <p className="text-xs text-slate-400">
            يُحفظ بهاش scrypt مُملّح ويُبطل تلقائياً جميع الجلسات الأخرى المفتوحة.
          </p>
          <input
            type="password"
            required
            value={currentPassword}
            onChange={(e) => setCurrentPassword(e.target.value)}
            placeholder="كلمة المرور الحالية"
            className="w-full glass-input rounded-xl px-3 py-2 text-xs"
          />
          <input
            type="password"
            required
            minLength={12}
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            placeholder="كلمة المرور الجديدة (12 حرفاً على الأقل)"
            className="w-full glass-input rounded-xl px-3 py-2 text-xs"
          />
          <input
            type="password"
            required
            minLength={12}
            value={confirmNewPassword}
            onChange={(e) => setConfirmNewPassword(e.target.value)}
            placeholder="تأكيد كلمة المرور الجديدة"
            className="w-full glass-input rounded-xl px-3 py-2 text-xs"
          />
          <button
            type="submit"
            disabled={busyAction === "rotate-pw"}
            className="w-full rounded-xl bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white py-2 text-xs font-bold cursor-pointer"
          >
            {busyAction === "rotate-pw" ? "جارٍ التحديث..." : "تحديث كلمة المرور"}
          </button>
        </form>

        <form onSubmit={checkVdl1Token} className="glass-card rounded-2xl p-5 space-y-3">
          <h3 className="text-sm font-bold text-white">فحص صحة مفتاح VDL1</h3>
          <textarea
            rows={2}
            value={verifyTokenInput}
            onChange={(e) => setVerifyTokenInput(e.target.value)}
            placeholder="الصق مفتاح VDL1.eyJ... للتحقق من توقيعه التشفيري"
            className="w-full glass-input rounded-xl p-2.5 text-[11px] font-mono"
          />
          <button
            type="submit"
            className="w-full rounded-xl bg-slate-800 hover:bg-slate-700 text-white py-2 text-xs font-bold cursor-pointer"
          >
            تحقق تشفيرياً
          </button>
          {verifyResult && (
            <pre dir="ltr" className="text-[10px] font-mono bg-slate-950/80 p-2 rounded-lg text-cyan-300 overflow-x-auto max-h-28">
              {verifyResult}
            </pre>
          )}
        </form>
      </div>

      {/* Immutable Audit Log */}
      <div className="glass-card rounded-2xl p-6 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h3 className="text-sm font-bold text-white flex items-center gap-2">
            <ScrollText className="w-4 h-4 text-indigo-400" />
            سجل التدقيق الأمني والعمليات (Audit Log)
          </h3>
          <div className="relative w-full sm:w-64">
            <input
              value={auditQuery}
              onChange={(e) => setAuditQuery(e.target.value)}
              placeholder="بحث في السجل..."
              className="w-full glass-input rounded-xl pr-3 pl-9 py-1.5 text-xs"
            />
            <Search className="w-3.5 h-3.5 text-slate-500 absolute left-3 top-2" />
          </div>
        </div>
        <div className="max-h-80 overflow-y-auto divide-y divide-slate-800/80">
          {filteredLogs.length === 0 ? (
            <p className="text-xs text-slate-500 py-6 text-center">لا توجد سجلات مطابقة.</p>
          ) : (
            filteredLogs.map((log) => (
              <div key={log.id} className="py-2.5 flex flex-wrap items-center justify-between gap-2 text-xs">
                <div>
                  <span className="font-mono text-[10px] px-2 py-0.5 rounded bg-slate-800 text-indigo-300 ml-2">
                    {log.action}
                  </span>
                  <span className="text-slate-200">{log.summary}</span>
                </div>
                <div className="text-[11px] text-slate-500 font-mono">
                  {log.actor} · {log.ipAddress} · {new Date(log.timestampMs).toLocaleString("ar-EG")}
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
}
