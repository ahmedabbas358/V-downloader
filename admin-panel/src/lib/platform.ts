import type { HostingProviderId } from "./types";

export type StorageDriverId = "neon-postgres" | "vercel-blob" | "encrypted-file-vault";

export interface RuntimePlatformDiagnostics {
  detectedProvider: HostingProviderId;
  storageDriver: StorageDriverId;
  vercelEnv: string | null;
  region: string | null;
  gitCommitSha: string | null;
  deploymentUrl: string | null;
  nodeVersion: string;
  ephemeralWarning: boolean;
  envReadiness: Array<{
    key: string;
    labelAr: string;
    configured: boolean;
    requiredForProd: boolean;
  }>;
}

export interface VercelDeploymentSummary {
  id: string;
  url: string;
  state: string;
  target: string;
  createdAtMs: number;
  commitMessage: string;
}

export interface VercelProjectOverview {
  connected: boolean;
  projectName: string;
  framework: string;
  productionDomain: string;
  deployments: VercelDeploymentSummary[];
  errorMessage?: string;
}

export function detectRuntimePlatform(): HostingProviderId {
  const explicit = process.env.HOST_PLATFORM?.trim().toLowerCase();
  if (
    explicit === "vercel" ||
    explicit === "railway" ||
    explicit === "render" ||
    explicit === "fly" ||
    explicit === "cloudflare" ||
    explicit === "docker" ||
    explicit === "local"
  ) {
    return explicit;
  }
  if (process.env.VERCEL === "1" || Boolean(process.env.VERCEL_ENV)) {
    return "vercel";
  }
  if (Boolean(process.env.RAILWAY_ENVIRONMENT)) return "railway";
  if (Boolean(process.env.RENDER)) return "render";
  if (Boolean(process.env.FLY_APP_NAME)) return "fly";
  if (Boolean(process.env.CF_PAGES)) return "cloudflare";
  if (process.env.NEXT_OUTPUT_MODE === "standalone") return "docker";
  return "local";
}

export function detectStorageDriver(): StorageDriverId {
  if (process.env.DATABASE_URL?.trim()) return "neon-postgres";
  if (process.env.BLOB_READ_WRITE_TOKEN?.trim() || process.env.BLOB_STORE_ID?.trim()) {
    return "vercel-blob";
  }
  return "encrypted-file-vault";
}

export function inspectEnvironmentReadiness(overrides?: {
  hasVaultDeployHook?: boolean;
  hasPasswordOverride?: boolean;
}): RuntimePlatformDiagnostics {
  const detectedProvider = detectRuntimePlatform();
  const storageDriver = detectStorageDriver();
  const ephemeralWarning =
    (detectedProvider === "vercel" || detectedProvider === "render") &&
    storageDriver === "encrypted-file-vault";

  const envReadiness = [
    {
      key: "STORAGE_PERSISTENCE",
      labelAr: "التخزين السحابي الدائم (Vercel Blob أو Neon / Postgres)",
      configured: Boolean(
        process.env.DATABASE_URL?.trim() ||
          process.env.BLOB_READ_WRITE_TOKEN?.trim() ||
          process.env.BLOB_STORE_ID?.trim()
      ),
      requiredForProd: true,
    },
    {
      key: "ADMIN_PASSWORD_HASH",
      labelAr: "بصمة كلمة مرور المشرف (scrypt)",
      configured: Boolean(
        process.env.ADMIN_PASSWORD_HASH?.trim() || overrides?.hasPasswordOverride
      ),
      requiredForProd: true,
    },
    {
      key: "ADMIN_SESSION_SECRET",
      labelAr: "مفتاح توقيع جلسات الإدارة (HMAC-SHA256)",
      configured: Boolean(process.env.ADMIN_SESSION_SECRET?.trim()),
      requiredForProd: true,
    },
    {
      key: "ADMIN_MASTER_ENCRYPTION_KEY",
      labelAr: "مفتاح التشفير الرئيسي للخزينة (AES-256-GCM)",
      configured: Boolean(process.env.ADMIN_MASTER_ENCRYPTION_KEY?.trim()),
      requiredForProd: true,
    },
    {
      key: "VDL_SIGNING_PRIVATE_KEY_PEM",
      labelAr: "مفتاح التوقيع الرقمي ECDSA P-256 للعملاء والسياسات",
      configured: Boolean(process.env.VDL_SIGNING_PRIVATE_KEY_PEM?.trim()),
      requiredForProd: true,
    },
    {
      key: "VERCEL_DEPLOY_HOOK_URL",
      labelAr: "رابط إعادة النشر السريع (Vercel Deploy Hook)",
      configured: Boolean(
        process.env.VERCEL_DEPLOY_HOOK_URL?.trim() || overrides?.hasVaultDeployHook
      ),
      requiredForProd: false,
    },
  ];

  const vercelUrl = process.env.VERCEL_PROJECT_PRODUCTION_URL || process.env.VERCEL_URL || null;

  return {
    detectedProvider,
    storageDriver,
    vercelEnv: process.env.VERCEL_ENV?.trim() || null,
    region:
      process.env.VERCEL_REGION?.trim() ||
      process.env.FLY_REGION?.trim() ||
      process.env.RAILWAY_REPLICA_REGION?.trim() ||
      null,
    gitCommitSha:
      process.env.VERCEL_GIT_COMMIT_SHA?.trim() ||
      process.env.RAILWAY_GIT_COMMIT_SHA?.trim() ||
      process.env.RENDER_GIT_COMMIT?.trim() ||
      null,
    deploymentUrl: vercelUrl ? `https://${vercelUrl}` : null,
    nodeVersion: process.version,
    ephemeralWarning,
    envReadiness,
  };
}

export function validateVercelDeployHookUrl(rawUrl: string): { valid: boolean; reason?: string } {
  const trimmed = rawUrl.trim();
  if (!trimmed) return { valid: false, reason: "الرابط فارغ" };
  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return { valid: false, reason: "صيغة URL غير صالحة" };
  }
  if (parsed.protocol !== "https:") {
    return { valid: false, reason: "يجب أن يستخدم رابط Vercel Deploy Hook بروتوكول HTTPS" };
  }
  if (
    parsed.hostname !== "api.vercel.com" ||
    !parsed.pathname.startsWith("/v1/integrations/deploy/")
  ) {
    return {
      valid: false,
      reason: "يجب أن يكون الرابط تابعاً لنطاق https://api.vercel.com/v1/integrations/deploy/ فقط",
    };
  }
  return { valid: true };
}

export function validatePublicMigrationUrl(rawUrl: string): { valid: boolean; reason?: string } {
  const trimmed = rawUrl.trim();
  if (!trimmed) return { valid: true };
  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return { valid: false, reason: "صيغة URL غير صالحة" };
  }
  if (parsed.protocol !== "https:") {
    return { valid: false, reason: "يجب استخدام HTTPS فقط لنطاق الإنتاج والمنصة البديلة" };
  }
  const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, "");
  if (
    host === "localhost" ||
    host === "0.0.0.0" ||
    host.endsWith(".local") ||
    host.endsWith(".internal") ||
    host.startsWith("127.") ||
    host === "::1" ||
    host === "::" ||
    host.startsWith("fc") ||
    host.startsWith("fd") ||
    host.startsWith("fe80:") ||
    host.startsWith("10.") ||
    host.startsWith("192.168.") ||
    host.startsWith("169.254.") ||
    /^172\.(1[6-9]|2\d|3[01])\./.test(host)
  ) {
    return { valid: false, reason: "لا يُسمح بعناوين الشبكات الداخلية أو المحلية" };
  }
  return { valid: true };
}

export async function fetchVercelProjectOverview(params: {
  token: string;
  projectId: string;
  teamId?: string;
}): Promise<VercelProjectOverview> {
  const { token, projectId, teamId } = params;
  if (!token || !projectId) {
    return {
      connected: false,
      projectName: "",
      framework: "nextjs",
      productionDomain: "",
      deployments: [],
      errorMessage: "أدخل Vercel Token و Project ID لتفعيل قراءة الحالة المباشرة.",
    };
  }

  const teamQuery = teamId ? `?teamId=${encodeURIComponent(teamId)}` : "";
  const headers = {
    Authorization: `Bearer ${token}`,
    Accept: "application/json",
  };

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const [projRes, depsRes] = await Promise.all([
      fetch(`https://api.vercel.com/v9/projects/${encodeURIComponent(projectId)}${teamQuery}`, {
        headers,
        signal: controller.signal,
        cache: "no-store",
      }),
      fetch(
        `https://api.vercel.com/v6/deployments?projectId=${encodeURIComponent(projectId)}&limit=6${
          teamId ? `&teamId=${encodeURIComponent(teamId)}` : ""
        }`,
        { headers, signal: controller.signal, cache: "no-store" }
      ),
    ]);

    if (!projRes.ok) {
      return {
        connected: false,
        projectName: "",
        framework: "nextjs",
        productionDomain: "",
        deployments: [],
        errorMessage: `تعذر جلب بيانات مشروع Vercel (HTTP ${projRes.status})`,
      };
    }

    const projJson = (await projRes.json()) as {
      name?: string;
      framework?: string;
      targets?: { production?: { alias?: string[] } };
    };
    const depsJson = depsRes.ok
      ? ((await depsRes.json()) as {
          deployments?: Array<{
            uid?: string;
            url?: string;
            state?: string;
            target?: string;
            created?: number;
            meta?: { githubCommitMessage?: string };
          }>;
        })
      : { deployments: [] };

    return {
      connected: true,
      projectName: projJson.name ?? projectId,
      framework: projJson.framework ?? "nextjs",
      productionDomain: projJson.targets?.production?.alias?.[0]
        ? `https://${projJson.targets.production.alias[0]}`
        : "",
      deployments: (depsJson.deployments ?? []).map((d) => ({
        id: d.uid ?? "",
        url: d.url ? `https://${d.url}` : "",
        state: d.state ?? "UNKNOWN",
        target: d.target ?? "preview",
        createdAtMs: d.created ?? Date.now(),
        commitMessage: d.meta?.githubCommitMessage ?? "",
      })),
    };
  } catch (err) {
    return {
      connected: false,
      projectName: "",
      framework: "nextjs",
      productionDomain: "",
      deployments: [],
      errorMessage: err instanceof Error ? err.message : "فشل الاتصال بواجهة Vercel API",
    };
  } finally {
    clearTimeout(timer);
  }
}

export async function triggerVercelDeployHook(
  deployHookUrl: string
): Promise<{ triggered: boolean; jobId?: string; createdAt?: number; error?: string }> {
  const check = validateVercelDeployHookUrl(deployHookUrl);
  if (!check.valid) {
    return { triggered: false, error: check.reason };
  }
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const res = await fetch(deployHookUrl, {
      method: "POST",
      signal: controller.signal,
      cache: "no-store",
    });
    if (!res.ok) {
      return { triggered: false, error: `رفض Vercel تنفيذ النشر (HTTP ${res.status})` };
    }
    const body = (await res.json().catch(() => ({}))) as {
      job?: { id?: string; createdAt?: number };
    };
    return {
      triggered: true,
      jobId: body.job?.id,
      createdAt: body.job?.createdAt,
    };
  } catch (err) {
    return {
      triggered: false,
      error: err instanceof Error ? err.message : "فشل استدعاء Vercel Deploy Hook",
    };
  } finally {
    clearTimeout(timer);
  }
}
