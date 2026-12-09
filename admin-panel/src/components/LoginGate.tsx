"use client";

import { useState } from "react";
import { Lock, ShieldCheck, KeyRound, AlertTriangle } from "lucide-react";

interface LoginGateProps {
  onSuccess: () => void;
}

export function LoginGate({ onSuccess }: LoginGateProps) {
  const [username, setUsername] = useState("admin");
  const [password, setPassword] = useState("");
  const [totpCode, setTotpCode] = useState("");
  const [needsTotp, setNeedsTotp] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    setLoading(true);
    try {
      const res = await fetch("/api/admin/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          username,
          password,
          totpCode: needsTotp ? totpCode : undefined,
        }),
      });
      const data = (await res.json()) as { error?: string; requiresTotp?: boolean };
      if (!res.ok) {
        if (data.requiresTotp) setNeedsTotp(true);
        setError(data.error || "تعذر تسجيل الدخول");
        return;
      }
      onSuccess();
    } catch {
      setError("خطأ في الاتصال بالخادم");
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="min-h-screen flex items-center justify-center p-4">
      <div className="w-full max-w-md glass-panel rounded-3xl p-8">
        <div className="flex flex-col items-center text-center mb-8">
          <div className="w-16 h-16 rounded-2xl bg-indigo-500/15 border border-indigo-400/30 flex items-center justify-center mb-4">
            <ShieldCheck className="w-8 h-8 text-indigo-400" />
          </div>
          <h1 className="text-2xl font-bold text-white">لوحة تحكم V-Downloader Pro</h1>
          <p className="text-sm text-slate-400 mt-1.5">
            إدارة الاشتراكات، بوابات الدفع، والمجانية الموقّعة تشفيرياً
          </p>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className="block text-xs font-medium text-slate-300 mb-1.5">
              اسم المشرف
            </label>
            <input
              type="text"
              required
              autoComplete="username"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              className="w-full glass-input rounded-xl px-4 py-3 text-sm"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-300 mb-1.5">
              كلمة المرور
            </label>
            <div className="relative">
              <input
                type="password"
                required
                autoComplete="current-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••••••"
                className="w-full glass-input rounded-xl px-4 py-3 text-sm"
              />
              <Lock className="w-4 h-4 text-slate-500 absolute left-3.5 top-3.5" />
            </div>
          </div>

          {needsTotp && (
            <div>
              <label className="block text-xs font-medium text-amber-300 mb-1.5">
                رمز التحقق الثنائي (Google Authenticator)
              </label>
              <div className="relative">
                <input
                  type="text"
                  inputMode="numeric"
                  pattern="\d{6}"
                  maxLength={6}
                  required
                  value={totpCode}
                  onChange={(e) => setTotpCode(e.target.value)}
                  placeholder="123456"
                  className="w-full glass-input rounded-xl px-4 py-3 text-sm tracking-[0.35em] text-center font-mono"
                />
                <KeyRound className="w-4 h-4 text-amber-400 absolute left-3.5 top-3.5" />
              </div>
            </div>
          )}

          {error && (
            <div className="rounded-xl bg-rose-500/15 border border-rose-400/30 p-3 flex items-start gap-2.5 text-rose-200 text-xs">
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-rose-400" />
              <span>{error}</span>
            </div>
          )}

          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-xl bg-indigo-600 hover:bg-indigo-500 disabled:opacity-60 text-white font-semibold py-3 text-sm transition cursor-pointer"
          >
            {loading ? "جارٍ التحقق الآمن..." : "دخول آمن إلى لوحة التحكم"}
          </button>
        </form>

        <div className="mt-6 pt-5 border-t border-slate-800 text-[11px] text-slate-400 space-y-1 text-center">
          <p>محمي بـ scrypt + HMAC-SHA256 HttpOnly + حماية CSRF وتقييد المحاولات</p>
          <p className="text-slate-500">
            في بيئة التطوير المحلية بدون متغير بيئة: كلمة المرور الأولية في <code className="text-slate-300">.env.example</code>
          </p>
        </div>
      </div>
    </div>
  );
}
