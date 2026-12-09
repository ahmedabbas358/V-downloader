import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import {
  fetchVercelProjectOverview,
  inspectEnvironmentReadiness,
  triggerVercelDeployHook,
  validatePublicMigrationUrl,
  validateVercelDeployHookUrl,
} from "@/lib/platform";
import {
  getPlatformHostingBundle,
  getServerVercelCredentials,
  recordPlatformDeploymentAudit,
  updatePlatformHostingConfig,
} from "@/lib/store";

const HostingProviderSchema = z.enum([
  "vercel",
  "railway",
  "render",
  "fly",
  "cloudflare",
  "docker",
  "local",
]);

const PatchPlatformSchema = z.object({
  activeProvider: HostingProviderSchema.optional(),
  standbyProvider: HostingProviderSchema.optional(),
  vercelProjectId: z.string().max(120).optional(),
  vercelTeamId: z.string().max(120).optional(),
  vercelToken: z.string().max(500).optional(),
  clearVercelToken: z.boolean().optional(),
  vercelDeployHookUrl: z.string().max(500).optional(),
  clearDeployHook: z.boolean().optional(),
  productionBaseUrl: z.string().max(300).optional(),
  standbyApiBaseUrl: z.string().max(300).optional(),
  autoSyncOnDeploy: z.boolean().optional(),
});

const ActionSchema = z.object({
  action: z.enum(["trigger_vercel_deploy", "refresh_vercel_status"]),
});

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;

  const { config, credentials: creds, hasPasswordOverride } = await getPlatformHostingBundle();
  const diagnostics = inspectEnvironmentReadiness({
    hasVaultDeployHook: config.hasDeployHook,
    hasPasswordOverride,
  });

  const vercelOverview =
    creds.token && creds.projectId
      ? await fetchVercelProjectOverview({
          token: creds.token,
          projectId: creds.projectId,
          teamId: creds.teamId || undefined,
        })
      : {
          connected: false,
          projectName: "",
          framework: "nextjs",
          productionDomain: config.productionBaseUrl,
          deployments: [],
        };

  return NextResponse.json({
    config,
    diagnostics,
    vercelOverview,
  });
}

export async function PATCH(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = PatchPlatformSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json(
      { error: "بيانات إعدادات المنصة غير صالحة", issues: parsed.error.issues },
      { status: 400 }
    );
  }

  const data = parsed.data;
  if (data.vercelDeployHookUrl?.trim()) {
    const hookCheck = validateVercelDeployHookUrl(data.vercelDeployHookUrl);
    if (!hookCheck.valid) {
      return NextResponse.json({ error: hookCheck.reason }, { status: 400 });
    }
  }
  if (data.productionBaseUrl?.trim()) {
    const prodCheck = validatePublicMigrationUrl(data.productionBaseUrl);
    if (!prodCheck.valid) {
      return NextResponse.json({ error: prodCheck.reason }, { status: 400 });
    }
  }
  if (data.standbyApiBaseUrl?.trim()) {
    const standbyCheck = validatePublicMigrationUrl(data.standbyApiBaseUrl);
    if (!standbyCheck.valid) {
      return NextResponse.json({ error: standbyCheck.reason }, { status: 400 });
    }
  }

  const updated = await updatePlatformHostingConfig(data, guard.session.username, guard.ip);
  return NextResponse.json({ config: updated });
}

export async function POST(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = ActionSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json({ error: "إجراء غير مدعوم" }, { status: 400 });
  }

  const creds = await getServerVercelCredentials();

  if (parsed.data.action === "refresh_vercel_status") {
    const overview = await fetchVercelProjectOverview({
      token: creds.token,
      projectId: creds.projectId,
      teamId: creds.teamId || undefined,
    });
    return NextResponse.json({ vercelOverview: overview });
  }

  if (!creds.deployHookUrl) {
    return NextResponse.json(
      { error: "أضف رابط Vercel Deploy Hook أولاً لتنفيذ النشر عن بُعد." },
      { status: 400 }
    );
  }

  const deployResult = await triggerVercelDeployHook(creds.deployHookUrl);
  if (!deployResult.triggered) {
    return NextResponse.json({ error: deployResult.error ?? "تعذر تشغيل النشر" }, { status: 400 });
  }

  await recordPlatformDeploymentAudit(
    `إطلاق إعادة بناء ونشر مشروع Vercel يدوياً من لوحة التحكم (${deployResult.jobId ?? "queued"})`,
    { jobId: deployResult.jobId ?? null, projectId: creds.projectId || null },
    guard.session.username,
    guard.ip
  );

  return NextResponse.json({
    ok: true,
    jobId: deployResult.jobId ?? null,
    createdAt: deployResult.createdAt ?? Date.now(),
  });
}
