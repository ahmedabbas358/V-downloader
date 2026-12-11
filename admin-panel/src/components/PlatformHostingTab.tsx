"use client";

import { useEffect, useState } from "react";
import {
  Cloud,
  CheckCircle2,
  AlertTriangle,
  RefreshCw,
  Rocket,
  Save,
  Server,
  ExternalLink,
  Copy,
  Check,
  Database,
  ArrowLeftRight,
  Activity,
  Download,
  Upload,
  Shield,
} from "lucide-react";
import type { HostingProviderId } from "@/lib/types";
import type {
  RuntimePlatformDiagnostics,
  VercelProjectOverview,
} from "@/lib/platform";
import type { MaskedPlatformHostingConfig } from "@/lib/store";

export interface PlatformStatusPayload {
  config: MaskedPlatformHostingConfig;
  diagnostics: RuntimePlatformDiagnostics;
  vercelOverview: VercelProjectOverview;
}

const PROVIDERS: Array<{ id: HostingProviderId; name: string; desc: string }> = [
  { id: "vercel", name: "Vercel (الأساسية الحالية)", desc: "نشر Serverless مع Neon Postgres وإدارة كاملة عبر CLI وDeploy Hooks" },
  { id: "railway", name: "Railway", desc: "حاوية Docker + Postgres متكاملة للترحيل الفوري" },
  { id: "render", name: "Render", desc: "خدمة ويب Node / Docker مستمرة" },
  { id: "fly", name: "Fly.io", desc: "حاويات عالمية قريبة من المستخدمين" },
  { id: "docker", name: "Docker VPS / Coolify", desc: "استضافة ذاتية كاملة عبر ملف Dockerfile الجاهز" },
  { id: "cloudflare", name: "Cloudflare", desc: "نقطة طرفية أو نفق آمن أمام الخادم" },
];

export function PlatformHostingTab({
  platformData,
  onRefresh,
}: {
  platformData: PlatformStatusPayload | null;
  onRefresh: () => void;
}) {
  const cfg = platformData?.config;
  const diag = platformData?.diagnostics;
  const vercel = platformData?.vercelOverview;

  const [activeProvider, setActiveProvider] = useState<HostingProviderId>(
    cfg?.activeProvider ?? "vercel"
  );
  const [standbyProvider, setStandbyProvider] = useState<HostingProviderId>(
    cfg?.standbyProvider ?? "railway"
  );
  const [vercelProjectId, setVercelProjectId] = useState(cfg?.vercelProjectId ?? "");
  const [vercelTeamId, setVercelTeamId] = useState(cfg?.vercelTeamId ?? "");
  const [vercelToken, setVercelToken] = useState("");
  const [vercelDeployHookUrl, setVercelDeployHookUrl] = useState("");
  const [productionBaseUrl, setProductionBaseUrl] = useState(cfg?.productionBaseUrl ?? "");
  const [standbyApiBaseUrl, setStandbyApiBaseUrl] = useState(cfg?.standbyApiBaseUrl ?? "");
  const [autoSyncOnDeploy, setAutoSyncOnDeploy] = useState(cfg?.autoSyncOnDeploy ?? true);

  const [saving, setSaving] = useState(false);
  const [deploying, setDeploying] = useState(false);
  const [probingHealth, setProbingHealth] = useState(false);
  const [healthProbe, setHealthProbe] = useState<{ ok: boolean; text: string } | null>(null);
  const [copiedId, setCopiedId] = useState("");
  const [statusMsg, setStatusMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const [backupPassphrase, setBackupPassphrase] = useState("");
  const [exportingBackup, setExportingBackup] = useState(false);
  const [migrationEnvText, setMigrationEnvText] = useState("");
  const [restoreBundle, setRestoreBundle] = useState("");
  const [restorePassphrase, setRestorePassphrase] = useState("");
  const [restoreMode, setRestoreMode] = useState<"merge" | "replace">("merge");
  const [restoringBackup, setRestoringBackup] = useState(false);
  const [probingFailover, setProbingFailover] = useState(false);
  const [failoverResults, setFailoverResults] = useState<
    Array<{ url: string; ok: boolean; latencyMs: number; policyVersion: number | null; statusText: string }>
  >([]);

  useEffect(() => {
    if (!cfg) return;
    setActiveProvider(cfg.activeProvider);
    setStandbyProvider(cfg.standbyProvider);
    setVercelProjectId(cfg.vercelProjectId);
    setVercelTeamId(cfg.vercelTeamId);
    setProductionBaseUrl(cfg.productionBaseUrl);
    setStandbyApiBaseUrl(cfg.standbyApiBaseUrl);
    setAutoSyncOnDeploy(cfg.autoSyncOnDeploy);
  }, [cfg]);

  async function probeLiveHealth() {
    setProbingHealth(true);
    setHealthProbe(null);
    const t0 = performance.now();
    try {
      const res = await fetch("/api/v1/health", { cache: "no-store" });
      const ms = Math.round(performance.now() - t0);
      const data = (await res.json()) as { status?: string; storageDriver?: string; platform?: string };
      if (res.ok && data.status === "ok") {
        setHealthProbe({
          ok: true,
          text: `سليم 200 OK · ${ms}ms · ${data.platform} (${data.storageDriver})`,
        });
      } else {
        setHealthProbe({ ok: false, text: `استجابة غير متوقعة (HTTP ${res.status})` });
      }
    } catch {
      setHealthProbe({ ok: false, text: "تعذر الوصول إلى نقطة فحص الصحة" });
    } finally {
      setProbingHealth(false);
    }
  }

  async function savePlatformSettings() {
    setSaving(true);
    setStatusMsg(null);
    try {
      const res = await fetch("/api/admin/platform", {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          activeProvider,
          standbyProvider,
          vercelProjectId,
          vercelTeamId,
          vercelToken: vercelToken.trim() || undefined,
          vercelDeployHookUrl: vercelDeployHookUrl.trim() || undefined,
          productionBaseUrl,
          standbyApiBaseUrl,
          autoSyncOnDeploy,
        }),
      });
      const data = (await res.json()) as { error?: string };
      if (!res.ok) {
        setStatusMsg({ ok: false, text: data.error ?? "تعذر حفظ إعدادات الاستضافة" });
        return;
      }
      setVercelToken("");
      setVercelDeployHookUrl("");
      setStatusMsg({ ok: true, text: "تم حفظ إعدادات الربط مع Vercel والمنصة البديلة وتشفيرها بنجاح." });
      onRefresh();
    } catch {
      setStatusMsg({ ok: false, text: "خطأ اتصال بالخادم." });
    } finally {
      setSaving(false);
    }
  }

  async function triggerDeployNow() {
    setDeploying(true);
    setStatusMsg(null);
    try {
      const res = await fetch("/api/admin/platform", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "trigger_vercel_deploy" }),
      });
      const data = (await res.json()) as { jobId?: string; error?: string };
      if (!res.ok) {
        setStatusMsg({ ok: false, text: data.error ?? "فشل تشغيل إعادة النشر على Vercel" });
        return;
      }
      setStatusMsg({
        ok: true,
        text: `تم إطلاق نشر جديد على Vercel (${data.jobId ?? "queued"}) بنجاح.`,
      });
      onRefresh();
    } catch {
      setStatusMsg({ ok: false, text: "تعذر التواصل مع واجهة Vercel." });
    } finally {
      setDeploying(false);
    }
  }

  function copyText(id: string, value: string) {
    void navigator.clipboard.writeText(value);
    setCopiedId(id);
    setTimeout(() => setCopiedId(""), 1800);
  }

  async function handleExportBackup() {
    setExportingBackup(true);
    setStatusMsg(null);
    try {
      const res = await fetch("/api/admin/backup", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          action: "export",
          passphrase: backupPassphrase.trim() || undefined,
        }),
      });
      const data = (await res.json()) as {
        bundle?: string;
        migrationEnvChecklist?: string;
        counts?: { subscriptions: number; policyVersion: number };
        error?: string;
      };
      if (!res.ok || !data.bundle) {
        setStatusMsg({ ok: false, text: data.error || "تعذر تصدير النسخة الاحتياطية" });
        return;
      }
      if (data.migrationEnvChecklist) {
        setMigrationEnvText(data.migrationEnvChecklist);
      }
      const blob = new Blob([data.bundle], { type: "text/plain;charset=utf-8" });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `v-media-pro-vault-${new Date().toISOString().slice(0, 10)}.vdlbackup`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      setStatusMsg({
        ok: true,
        text: `تم تصدير النسخة المشفرة (${data.counts?.subscriptions ?? 0} اشتراك · السياسة v${data.counts?.policyVersion ?? 1}) بنجاح.`,
      });
      onRefresh();
    } catch {
      setStatusMsg({ ok: false, text: "خطأ اتصال بالخادم أثناء إنشاء النسخة الاحتياطية." });
    } finally {
      setExportingBackup(false);
    }
  }

  async function handleRestoreBackup() {
    if (!restoreBundle.trim()) return;
    setRestoringBackup(true);
    setStatusMsg(null);
    try {
      const res = await fetch("/api/admin/backup", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          action: "import",
          bundle: restoreBundle.trim(),
          passphrase: restorePassphrase.trim() || undefined,
          mode: restoreMode,
        }),
      });
      const data = (await res.json()) as {
        ok?: boolean;
        counts?: { subscriptions: number; policyVersion: number };
        error?: string;
      };
      if (!res.ok || !data.ok) {
        setStatusMsg({ ok: false, text: data.error || "تعذرت استعادة النسخة الاحتياطية" });
        return;
      }
      setRestoreBundle("");
      setRestorePassphrase("");
      setStatusMsg({
        ok: true,
        text: `تمت استعادة البيانات المشفرة بنجاح (${data.counts?.subscriptions ?? 0} اشتراك · السياسة v${data.counts?.policyVersion ?? 1}).`,
      });
      onRefresh();
    } catch {
      setStatusMsg({ ok: false, text: "خطأ اتصال بالخادم أثناء استعادة النسخة الاحتياطية." });
    } finally {
      setRestoringBackup(false);
    }
  }

  async function handleProbeFailover() {
    const urls = [productionBaseUrl, standbyApiBaseUrl]
      .map((u) => u.trim())
      .filter(Boolean);
    if (urls.length === 0) {
      setStatusMsg({
        ok: false,
        text: "أدخل رابط الإنتاج الأساسي أو رابط المنصة الاحتياطية أولاً لاختبار التبديل التلقائي.",
      });
      return;
    }
    setProbingFailover(true);
    try {
      const res = await fetch("/api/admin/backup", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "probe_failover", urls }),
      });
      const data = (await res.json()) as {
        results?: Array<{ url: string; ok: boolean; latencyMs: number; policyVersion: number | null; statusText: string }>;
      };
      setFailoverResults(data.results ?? []);
    } catch {
      setStatusMsg({ ok: false, text: "تعذر فحص نقاط التبديل السحابية." });
    } finally {
      setProbingFailover(false);
    }
  }

  const cliBootstrapSnippet = `cd admin-panel
npx vercel link
npx vercel env add ADMIN_USERNAME production
npx vercel env add ADMIN_PASSWORD_HASH production
npx vercel env add ADMIN_SESSION_SECRET production
npx vercel env add ADMIN_MASTER_ENCRYPTION_KEY production
npx vercel env add VDL_SIGNING_PRIVATE_KEY_PEM production
npx vercel --prod`;

  const dockerPortableSnippet = `cd admin-panel
docker build -t v-media-pro-admin .
docker run -d -p 3100:3100 --env-file .env.production v-media-pro-admin`;

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-2xl font-bold text-white flex items-center gap-2.5">
            <Cloud className="w-6 h-6 text-indigo-400" />
            الربط مع Vercel والجاهزية متعددة المنصات
          </h2>
          <p className="text-sm text-slate-400 mt-1">
            إدارة كاملة للاستضافة الحالية على Vercel مع طبقة تجريد جاهزة للانتقال الفوري إلى Railway أو Render أو Docker لاحقاً دون قفل تقني.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            onClick={onRefresh}
            className="inline-flex items-center gap-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-200 px-3.5 py-2 text-xs font-semibold cursor-pointer"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            تحديث الحالة
          </button>
          <button
            onClick={() => void triggerDeployNow()}
            disabled={deploying || !cfg?.hasDeployHook}
            className="inline-flex items-center gap-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white px-4 py-2 text-xs font-semibold cursor-pointer"
          >
            <Rocket className="w-3.5 h-3.5" />
            {deploying ? "جاري الإطلاق..." : "نشر على Vercel الآن"}
          </button>
        </div>
      </div>

      {statusMsg && (
        <div
          className={`rounded-xl px-4 py-3 text-sm border ${
            statusMsg.ok
              ? "bg-emerald-500/10 border-emerald-400/35 text-emerald-200"
              : "bg-rose-500/10 border-rose-400/35 text-rose-200"
          }`}
        >
          {statusMsg.text}
        </div>
      )}

      {diag?.ephemeralWarning && (
        <div className="rounded-xl bg-amber-500/10 border border-amber-400/35 p-4 flex items-start gap-3 text-amber-200 text-xs">
          <AlertTriangle className="w-5 h-5 shrink-0 text-amber-400" />
          <div>
            <strong>تنبيه التخزين السحابي:</strong> يعمل التطبيق حالياً على بيئة Serverless بدون{" "}
            <code className="font-mono">DATABASE_URL</code>. اربط <strong>Neon Postgres</strong> من Vercel
            Marketplace حتى لا تضيع بيانات المشتركين والمفاتيح بين عمليات النشر.
          </div>
        </div>
      )}

      {/* Runtime Diagnostics & Readiness */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <div className="glass-panel rounded-2xl p-5 space-y-4">
          <div className="flex items-center justify-between">
            <h3 className="font-bold text-white flex items-center gap-2 text-sm">
              <Server className="w-4 h-4 text-sky-400" />
              البيئة التشغيلية النشطة
            </h3>
            <span className="px-2.5 py-1 rounded-full text-[11px] font-bold bg-indigo-500/15 text-indigo-300 border border-indigo-400/30 uppercase">
              {diag?.detectedProvider ?? "local"}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-3 text-xs">
            <div className="rounded-xl bg-slate-900/70 border border-slate-800 p-3">
              <div className="text-slate-400">محرك التخزين</div>
              <div className="text-white font-semibold mt-1 flex items-center gap-1.5">
                <Database className="w-3.5 h-3.5 text-emerald-400" />
                {diag?.storageDriver === "neon-postgres"
                  ? "Neon / Postgres"
                  : diag?.storageDriver === "vercel-blob"
                    ? "Vercel Blob المشفّر"
                    : "خزينة مشفرة محلية"}
              </div>
            </div>
            <div className="rounded-xl bg-slate-900/70 border border-slate-800 p-3">
              <div className="text-slate-400">بيئة Vercel / المنطقة</div>
              <div className="text-white font-semibold mt-1 font-mono">
                {diag?.vercelEnv ?? "local"} · {diag?.region ?? "default"}
              </div>
            </div>
            <div className="rounded-xl bg-slate-900/70 border border-slate-800 p-3 col-span-2 space-y-2">
              <div className="flex items-center justify-between gap-2">
                <div className="text-slate-400">فحص الصحة المباشر (Health Endpoint)</div>
                <button
                  type="button"
                  disabled={probingHealth}
                  onClick={() => void probeLiveHealth()}
                  className="inline-flex items-center gap-1 rounded-lg bg-emerald-600/20 hover:bg-emerald-600/35 border border-emerald-400/30 text-emerald-200 px-2.5 py-1 text-[11px] font-bold cursor-pointer"
                >
                  <Activity className="w-3 h-3" />
                  {probingHealth ? "جارٍ الفحص..." : "اختبار مباشر"}
                </button>
              </div>
              <div className="text-emerald-300 font-mono flex items-center justify-between">
                <span>GET /api/v1/health</span>
                <span>Node {diag?.nodeVersion ?? "-"}</span>
              </div>
              {healthProbe && (
                <div
                  className={`text-[11px] font-mono rounded-lg px-2.5 py-1.5 border ${
                    healthProbe.ok
                      ? "bg-emerald-500/10 border-emerald-400/25 text-emerald-200"
                      : "bg-rose-500/10 border-rose-400/30 text-rose-200"
                  }`}
                >
                  {healthProbe.text}
                </div>
              )}
            </div>
          </div>

          <div className="space-y-2 pt-1">
            <div className="text-xs font-semibold text-slate-300">جاهزية متغيرات الإنتاج (Environment Readiness)</div>
            {diag?.envReadiness.map((item) => (
              <div
                key={item.key}
                className="flex items-center justify-between text-xs rounded-lg bg-slate-900/50 px-3 py-2 border border-slate-800/80"
              >
                <div>
                  <span className="font-mono text-slate-200">{item.key}</span>
                  <div className="text-[11px] text-slate-400">{item.labelAr}</div>
                </div>
                {item.configured ? (
                  <span className="inline-flex items-center gap-1 text-emerald-300 font-semibold">
                    <CheckCircle2 className="w-3.5 h-3.5" /> مهيأ
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1 text-amber-300 font-semibold">
                    <AlertTriangle className="w-3.5 h-3.5" /> غير مضبوط
                  </span>
                )}
              </div>
            ))}
          </div>
        </div>

        {/* Vercel Connection & Multi-Platform Portability Config */}
        <div className="glass-panel rounded-2xl p-5 space-y-4">
          <h3 className="font-bold text-white flex items-center gap-2 text-sm">
            <ArrowLeftRight className="w-4 h-4 text-emerald-400" />
            إعدادات Vercel والتبديل المستقبلي بين المنصات
          </h3>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
            <label className="space-y-1">
              <span className="text-slate-300">المنصة الأساسية النشطة</span>
              <select
                value={activeProvider}
                onChange={(e) => setActiveProvider(e.target.value as HostingProviderId)}
                className="w-full rounded-xl bg-slate-900 border border-slate-700 px-3 py-2 text-white"
              >
                {PROVIDERS.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))}
              </select>
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">المنصة البديلة المستقبلية (Standby)</span>
              <select
                value={standbyProvider}
                onChange={(e) => setStandbyProvider(e.target.value as HostingProviderId)}
                className="w-full rounded-xl bg-slate-900 border border-slate-700 px-3 py-2 text-white"
              >
                {PROVIDERS.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))}
              </select>
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Vercel Project ID</span>
              <input
                value={vercelProjectId}
                onChange={(e) => setVercelProjectId(e.target.value)}
                placeholder="prj_xxxxxxxxxxxxxxxx"
                className="w-full rounded-xl bg-slate-900 border border-slate-700 px-3 py-2 text-white font-mono"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Vercel Team / Org ID</span>
              <input
                value={vercelTeamId}
                onChange={(e) => setVercelTeamId(e.target.value)}
                placeholder="team_xxxxxxxx (اختياري)"
                className="w-full rounded-xl bg-slate-900 border border-slate-700 px-3 py-2 text-white font-mono"
              />
            </label>

            <label className="space-y-1 md:col-span-2">
              <span className="text-slate-300">
                Vercel Access Token{" "}
                {cfg?.hasVercelToken && (
                  <span className="text-emerald-400 font-mono">({cfg.vercelTokenMasked})</span>
                )}
              </span>
              <input
                type="password"
                value={vercelToken}
                onChange={(e) => setVercelToken(e.target.value)}
                placeholder="اتركه فارغاً للإبقاء على التوكن المشفر الحالي"
                className="w-full rounded-xl bg-slate-900 border border-slate-700 px-3 py-2 text-white font-mono"
              />
            </label>

            <label className="space-y-1 md:col-span-2">
              <span className="text-slate-300">
                Vercel Deploy Hook URL{" "}
                {cfg?.hasDeployHook && (
                  <span className="text-emerald-400 font-mono">({cfg.deployHookMasked})</span>
                )}
              </span>
              <input
                type="password"
                value={vercelDeployHookUrl}
                onChange={(e) => setVercelDeployHookUrl(e.target.value)}
                placeholder="https://api.vercel.com/v1/integrations/deploy/..."
                className="w-full rounded-xl bg-slate-900 border border-slate-700 px-3 py-2 text-white font-mono"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">نطاق الإنتاج (Production HTTPS URL)</span>
              <input
                value={productionBaseUrl}
                onChange={(e) => setProductionBaseUrl(e.target.value)}
                placeholder="https://v-media-admin.vercel.app"
                className="w-full rounded-xl bg-slate-900 border border-slate-700 px-3 py-2 text-white font-mono"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">رابط المنصة البديلة الاحتياطية (اختياري)</span>
              <input
                value={standbyApiBaseUrl}
                onChange={(e) => setStandbyApiBaseUrl(e.target.value)}
                placeholder="https://api-backup.up.railway.app"
                className="w-full rounded-xl bg-slate-900 border border-slate-700 px-3 py-2 text-white font-mono"
              />
            </label>
          </div>

          <label className="flex items-center gap-2 text-xs text-slate-300 cursor-pointer">
            <input
              type="checkbox"
              checked={autoSyncOnDeploy}
              onChange={(e) => setAutoSyncOnDeploy(e.target.checked)}
              className="rounded border-slate-600"
            />
            توثيق كل عملية نشر في سجل التدقيق الأمني
          </label>

          <div className="flex flex-wrap gap-3">
            <button
              onClick={() => void savePlatformSettings()}
              disabled={saving}
              className="flex-1 inline-flex items-center justify-center gap-2 rounded-xl bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white py-2.5 px-4 text-xs font-bold cursor-pointer"
            >
              <Save className="w-4 h-4" />
              {saving ? "جاري التشفير والحفظ..." : "حفظ إعدادات الربط والتوجيه السحابي"}
            </button>
            <button
              type="button"
              onClick={() => void handleProbeFailover()}
              disabled={probingFailover}
              className="inline-flex items-center justify-center gap-2 rounded-xl bg-sky-600/25 hover:bg-sky-600/40 border border-sky-400/35 text-sky-100 py-2.5 px-4 text-xs font-bold cursor-pointer"
            >
              <Activity className="w-4 h-4" />
              {probingFailover ? "جارٍ فحص المسارات..." : "اختبار التبديل الصامت للمواقع"}
            </button>
          </div>
          {failoverResults.length > 0 && (
            <div className="space-y-1.5 pt-1">
              {failoverResults.map((r) => (
                <div
                  key={r.url}
                  dir="ltr"
                  className={`rounded-xl px-3 py-2 text-[11px] font-mono border flex items-center justify-between gap-2 ${
                    r.ok
                      ? "bg-emerald-500/10 border-emerald-400/30 text-emerald-200"
                      : "bg-rose-500/10 border-rose-400/30 text-rose-200"
                  }`}
                >
                  <span className="truncate">{r.url}</span>
                  <span className="shrink-0">
                    {r.statusText} · {r.latencyMs}ms
                    {r.policyVersion != null ? ` · v${r.policyVersion}` : ""}
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Encrypted Backup Export & Cross-Host Restore */}
      <div className="glass-panel rounded-2xl p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="font-bold text-white text-sm flex items-center gap-2">
              <Shield className="w-4 h-4 text-indigo-400" />
              النسخ الاحتياطي المشفّر والترحيل السلس بين المواقع والخوادم (AES-256-GCM VDLB1)
            </h3>
            <p className="text-xs text-slate-400 mt-0.5">
              صدّر كل الاشتراكات والمفاتيح وإعدادات البوابات في ملف مشفر بالكامل للانتقال إلى خادم أعلى (Railway / Fly / Render / VPS) دون فقدان أي بيانات أو شعور المستخدمين بأي فرق.
            </p>
          </div>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 text-xs">
          <div className="rounded-xl bg-slate-900/60 border border-slate-800 p-4 space-y-3">
            <div className="font-bold text-emerald-300 flex items-center gap-2">
              <Download className="w-4 h-4" />
              تصدير نسخة احتياطية مشفرة محمولة
            </div>
            <input
              type="password"
              value={backupPassphrase}
              onChange={(e) => setBackupPassphrase(e.target.value)}
              placeholder="كلمة مرور فك التشفير عند الترحيل (8 أحرف على الأقل - ينصح بها عند تغيير السيرفر)"
              className="w-full glass-input rounded-xl px-3 py-2 text-xs"
            />
            <button
              type="button"
              disabled={exportingBackup}
              onClick={() => void handleExportBackup()}
              className="w-full inline-flex items-center justify-center gap-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white py-2.5 text-xs font-bold cursor-pointer"
            >
              <Download className="w-4 h-4" />
              {exportingBackup ? "جاري التشفير والتصدير..." : "تصدير وتحميل ملف .vdlbackup"}
            </button>
            {migrationEnvText && (
              <div className="space-y-1.5">
                <div className="flex items-center justify-between text-[11px] text-slate-300">
                  <span>قائمة متغيرات البيئة للسيرفر الجديد:</span>
                  <button
                    type="button"
                    onClick={() => copyText("env-checklist", migrationEnvText)}
                    className="text-indigo-300 hover:text-indigo-200 cursor-pointer"
                  >
                    {copiedId === "env-checklist" ? "تم النسخ ✓" : "نسخ الكل"}
                  </button>
                </div>
                <pre dir="ltr" className="rounded-xl bg-slate-950/90 border border-slate-800 p-2.5 text-[10px] font-mono text-slate-300 overflow-x-auto text-left max-h-36">
                  {migrationEnvText}
                </pre>
              </div>
            )}
          </div>

          <div className="rounded-xl bg-slate-900/60 border border-slate-800 p-4 space-y-3">
            <div className="font-bold text-amber-300 flex items-center gap-2">
              <Upload className="w-4 h-4" />
              استعادة أو دمج نسخة احتياطية مشفرة
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <label className="inline-flex items-center gap-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 border border-slate-700 px-3 py-1.5 text-[11px] text-slate-200 cursor-pointer">
                <Upload className="w-3.5 h-3.5" />
                اختيار ملف .vdlbackup
                <input
                  type="file"
                  accept=".vdlbackup,.txt"
                  className="hidden"
                  onChange={(e) => {
                    const file = e.target.files?.[0];
                    if (!file) return;
                    void file.text().then((txt) => setRestoreBundle(txt.trim()));
                  }}
                />
              </label>
              <select
                value={restoreMode}
                onChange={(e) => setRestoreMode(e.target.value as "merge" | "replace")}
                className="rounded-lg bg-slate-900 border border-slate-700 px-2.5 py-1.5 text-[11px] text-white"
              >
                <option value="merge">دمج آمن مع البيانات الحالية (Merge)</option>
                <option value="replace">استبدال كامل للخزينة (Replace)</option>
              </select>
            </div>
            <textarea
              dir="ltr"
              rows={2}
              value={restoreBundle}
              onChange={(e) => setRestoreBundle(e.target.value)}
              placeholder="VDLB1...."
              className="w-full glass-input rounded-xl px-3 py-2 text-[11px] font-mono"
            />
            <input
              type="password"
              value={restorePassphrase}
              onChange={(e) => setRestorePassphrase(e.target.value)}
              placeholder="كلمة مرور النسخة الاحتياطية (إن وُجدت)"
              className="w-full glass-input rounded-xl px-3 py-2 text-xs"
            />
            <button
              type="button"
              disabled={restoringBackup || !restoreBundle.trim()}
              onClick={() => void handleRestoreBackup()}
              className="w-full inline-flex items-center justify-center gap-2 rounded-xl bg-amber-600 hover:bg-amber-500 disabled:opacity-50 text-white py-2.5 text-xs font-bold cursor-pointer"
            >
              <Upload className="w-4 h-4" />
              {restoringBackup ? "جاري التحقق والاستعادة..." : "استعادة الخزينة المشفرة الآن"}
            </button>
          </div>
        </div>
      </div>

      {/* Live Vercel Deployments or Connection Error */}
      {vercel && !vercel.connected && vercel.errorMessage && (
        <div className="rounded-xl bg-amber-500/10 border border-amber-400/30 px-4 py-3 text-xs text-amber-200 flex items-center gap-2.5">
          <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" />
          <span>{vercel.errorMessage}</span>
        </div>
      )}

      {vercel?.connected && (
        <div className="glass-panel rounded-2xl p-5 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="font-bold text-white text-sm">
              آخر عمليات النشر على Vercel ({vercel.projectName})
            </h3>
            {vercel.productionDomain && (
              <a
                href={vercel.productionDomain}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1 text-xs text-indigo-300 hover:text-indigo-200"
              >
                {vercel.productionDomain}
                <ExternalLink className="w-3.5 h-3.5" />
              </a>
            )}
          </div>
          <div className="space-y-2">
            {vercel.deployments.map((d) => (
              <div
                key={d.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-slate-900/70 border border-slate-800 px-3.5 py-2.5 text-xs"
              >
                <div className="space-y-0.5">
                  {d.url ? (
                    <a
                      href={d.url}
                      target="_blank"
                      rel="noreferrer"
                      dir="ltr"
                      className="font-mono text-indigo-200 hover:text-white inline-flex items-center gap-1"
                    >
                      {d.url}
                      <ExternalLink className="w-3 h-3" />
                    </a>
                  ) : (
                    <div className="font-mono text-white">{d.id}</div>
                  )}
                  {d.commitMessage && (
                    <div className="text-[11px] text-slate-400">{d.commitMessage}</div>
                  )}
                  <div className="text-[10px] text-slate-500 font-mono">
                    {new Date(d.createdAtMs).toLocaleString("ar-EG")}
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <span className="px-2 py-0.5 rounded-md bg-slate-800 text-slate-300 uppercase text-[10px]">
                    {d.target}
                  </span>
                  <span
                    className={`px-2 py-0.5 rounded-md text-[10px] font-bold ${
                      d.state === "READY"
                        ? "bg-emerald-500/20 text-emerald-300"
                        : d.state === "ERROR"
                          ? "bg-rose-500/20 text-rose-300"
                          : "bg-amber-500/20 text-amber-300"
                    }`}
                  >
                    {d.state}
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* CLI & Portable Docker Guides */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <div className="glass-panel rounded-2xl p-5 space-y-2.5">
          <div className="flex items-center justify-between">
            <h3 className="font-bold text-white text-xs">أوامر ربط وتشغيل Vercel CLI</h3>
            <button
              onClick={() => copyText("cli", cliBootstrapSnippet)}
              className="inline-flex items-center gap-1 text-[11px] text-indigo-300 hover:text-indigo-200 cursor-pointer"
            >
              {copiedId === "cli" ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
              نسخ
            </button>
          </div>
          <pre dir="ltr" className="rounded-xl bg-slate-950/80 border border-slate-800 p-3 text-[11px] font-mono text-slate-200 overflow-x-auto text-left">
            {cliBootstrapSnippet}
          </pre>
        </div>

        <div className="glass-panel rounded-2xl p-5 space-y-2.5">
          <div className="flex items-center justify-between">
            <h3 className="font-bold text-white text-xs">الانتقال الفوري لمنصة أخرى (Docker / Railway / Render)</h3>
            <button
              onClick={() => copyText("docker", dockerPortableSnippet)}
              className="inline-flex items-center gap-1 text-[11px] text-emerald-300 hover:text-emerald-200 cursor-pointer"
            >
              {copiedId === "docker" ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
              نسخ
            </button>
          </div>
          <pre dir="ltr" className="rounded-xl bg-slate-950/80 border border-slate-800 p-3 text-[11px] font-mono text-slate-200 overflow-x-auto text-left">
            {dockerPortableSnippet}
          </pre>
        </div>
      </div>
    </div>
  );
}
