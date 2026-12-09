import { NextResponse } from "next/server";
import { z } from "zod";
import { signRemoteEnvelope } from "@/lib/crypto";
import { checkRateLimit, extractClientIp } from "@/lib/rateLimit";
import { getClientSyncBundle } from "@/lib/store";
import type { ClientSyncResponsePayload } from "@/lib/types";

const ClientSyncSchema = z.object({
  installIdHash: z.string().max(128).default(""),
  channel: z.enum(["PLAY", "DIRECT", "FOSS"]).default("DIRECT"),
  packageName: z.string().min(1).max(128),
  signingCertSha256: z.string().max(128).default(""),
  appVersionCode: z.number().int().min(0).default(0),
});

function isAllowedSigningCert(certHash: string): boolean {
  const allowedEnv = process.env.VDL_ALLOWED_SIGNING_CERTS?.trim();
  if (!allowedEnv) return true;
  const allowed = allowedEnv
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
  if (allowed.length === 0) return true;
  return allowed.includes(certHash.trim().toLowerCase());
}

export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const rl = checkRateLimit(`client-sync:${ip}`, 120, 60_000);
  if (!rl.allowed) {
    return NextResponse.json({ error: "Too many sync requests" }, { status: 429 });
  }

  const parsed = ClientSyncSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json({ error: "Invalid sync payload" }, { status: 400 });
  }

  const expectedPkg = process.env.VDL_PACKAGE_NAME || "com.vdownloader.app";
  if (parsed.data.packageName !== expectedPkg) {
    return NextResponse.json({ error: "Package mismatch" }, { status: 403 });
  }
  if (!isAllowedSigningCert(parsed.data.signingCertSha256)) {
    return NextResponse.json({ error: "APK signing certificate rejected" }, { status: 403 });
  }

  const { policy: rawPolicy, entitlement } = await getClientSyncBundle(
    parsed.data.installIdHash
  );

  // Hard Play Store compliance invariant
  const effectivePolicy =
    parsed.data.channel === "PLAY"
      ? { ...rawPolicy, directPaymentsEnabled: false }
      : rawPolicy;

  const payload: ClientSyncResponsePayload = {
    policy: effectivePolicy,
    serverTimeMs: Date.now(),
    vipGrant: entitlement.vipGrant
      ? {
          active: true,
          grantId: entitlement.vipGrant.id,
          tier: entitlement.vipGrant.reason === "PLUS" ? ("PLUS" as const) : ("PRO" as const),
          isLifetime: entitlement.vipGrant.expiresAtMs == null,
          expiresAtMs: entitlement.vipGrant.expiresAtMs,
          allowedFeatures: entitlement.vipGrant.allowedFeatures,
          label: entitlement.vipGrant.recipientName,
        }
      : null,
    revoked: entitlement.revokedRecord
      ? {
          isRevoked: true,
          reason: entitlement.revokedRecord.reason,
          revokedAtMs: entitlement.revokedRecord.revokedAtMs,
        }
      : null,
  };

  const signed = signRemoteEnvelope(payload);
  return NextResponse.json(
    {
      ...payload,
      signedEnvelope: signed.envelope,
    },
    {
      headers: {
        "Cache-Control": "no-store",
        "X-VDL-Signature": signed.signatureB64,
      },
    }
  );
}
