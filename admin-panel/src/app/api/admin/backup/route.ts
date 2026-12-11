import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import { buildMigrationEnvChecklist } from "@/lib/backup";
import { getSigningKeyMaterial } from "@/lib/crypto";
import { validatePublicMigrationUrl } from "@/lib/platform";
import { exportVaultBackupBundle, restoreVaultBackupBundle } from "@/lib/store";

const BackupActionSchema = z.discriminatedUnion("action", [
  z.object({
    action: z.literal("export"),
    passphrase: z.string().max(200).optional(),
  }),
  z.object({
    action: z.literal("import"),
    bundle: z.string().min(20).max(5_000_000),
    passphrase: z.string().max(200).optional(),
    mode: z.enum(["replace", "merge"]).default("merge"),
  }),
  z.object({
    action: z.literal("probe_failover"),
    urls: z.array(z.string().max(300)).min(1).max(6),
  }),
]);

export async function POST(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = BackupActionSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json(
      { error: "طلب النسخ الاحتياطي غير صالح", issues: parsed.error.issues },
      { status: 400 }
    );
  }

  const data = parsed.data;

  if (data.action === "export") {
    try {
      const origin =
        request.headers.get("x-forwarded-host") ||
        new URL(request.url).host ||
        "vdl-admin";
      const result = await exportVaultBackupBundle(
        data.passphrase,
        origin,
        guard.session.username,
        guard.ip
      );
      const km = getSigningKeyMaterial();
      return NextResponse.json({
        ...result,
        migrationEnvChecklist: buildMigrationEnvChecklist(km.publicKeySpkiBase64),
      });
    } catch (err) {
      return NextResponse.json(
        { error: err instanceof Error ? err.message : "تعذر إنشاء النسخة الاحتياطية المشفرة" },
        { status: 400 }
      );
    }
  }

  if (data.action === "import") {
    try {
      const result = await restoreVaultBackupBundle(
        data.bundle,
        data.passphrase,
        data.mode,
        guard.session.username,
        guard.ip
      );
      return NextResponse.json({ ok: true, ...result });
    } catch (err) {
      return NextResponse.json(
        { error: err instanceof Error ? err.message : "تعذرت استعادة النسخة الاحتياطية" },
        { status: 400 }
      );
    }
  }

  // probe_failover: SSRF-safe concurrent check across Primary + Standby mirror sites
  const results = await Promise.all(
    data.urls.map(async (rawUrl) => {
      const cleaned = rawUrl.trim().replace(/\/+$/, "");
      const check = validatePublicMigrationUrl(cleaned);
      if (!check.valid) {
        return {
          url: cleaned,
          ok: false,
          latencyMs: 0,
          policyVersion: null,
          statusText: check.reason || "رابط غير مسموح أمنياً",
        };
      }
      const t0 = Date.now();
      try {
        const res = await fetch(`${cleaned}/api/v1/client/policy`, {
          cache: "no-store",
          signal: AbortSignal.timeout(5000),
        });
        const latencyMs = Date.now() - t0;
        if (!res.ok) {
          return {
            url: cleaned,
            ok: false,
            latencyMs,
            policyVersion: null,
            statusText: `HTTP ${res.status}`,
          };
        }
        const json = (await res.json()) as {
          policy?: { policyVersion?: number };
          signedEnvelope?: string;
        };
        return {
          url: cleaned,
          ok: Boolean(json.signedEnvelope && json.policy),
          latencyMs,
          policyVersion: json.policy?.policyVersion ?? null,
          statusText: json.signedEnvelope ? "READY · VDLP1 Signed" : "Missing envelope",
        };
      } catch {
        return {
          url: cleaned,
          ok: false,
          latencyMs: Date.now() - t0,
          policyVersion: null,
          statusText: "Unreachable / Timeout",
        };
      }
    })
  );

  return NextResponse.json({ results });
}
