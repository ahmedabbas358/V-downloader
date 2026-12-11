import { NextResponse } from "next/server";
import { z } from "zod";
import { getSigningKeyMaterial, verifyVdl1License } from "@/lib/crypto";
import { requireAdmin } from "@/lib/adminGuard";

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;

  const km = getSigningKeyMaterial();
  const fwdProto = request.headers.get("x-forwarded-proto")?.split(",")[0]?.trim();
  const fwdHost = request.headers.get("x-forwarded-host")?.split(",")[0]?.trim();
  const prodUrl = process.env.VERCEL_PROJECT_PRODUCTION_URL
    ? `https://${process.env.VERCEL_PROJECT_PRODUCTION_URL}`
    : "";
  const origin =
    prodUrl ||
    (fwdProto && fwdHost ? `${fwdProto}://${fwdHost}` : new URL(request.url).origin);
  return NextResponse.json({
    publicKeySpkiBase64: km.publicKeySpkiBase64,
    keyFingerprintSha256: km.keyFingerprintSha256,
    source: km.source,
    endpoints: {
      verifyReceipt: `${origin}/api/v1/client/verify`,
      remotePolicy: `${origin}/api/v1/client/policy`,
      deviceSync: `${origin}/api/v1/client/sync`,
      directCheckout: `${origin}/api/v1/client/checkout`,
      googlePlayRtdn: `${origin}/api/v1/webhooks/google-play-rtdn`,
      stripeWebhook: `${origin}/api/v1/webhooks/stripe`,
      lemonSqueezyWebhook: `${origin}/api/v1/webhooks/lemonsqueezy`,
      paddleWebhook: `${origin}/api/v1/webhooks/paddle`,
    },
    gradleSnippet: [
      `buildConfigField("String", "ENTITLEMENT_VERIFY_ENDPOINT", "\\"${origin}/api/v1/client/verify\\"")`,
      `buildConfigField("String", "LICENSE_PUBLIC_KEY_SPKI_B64", "\\"${km.publicKeySpkiBase64}\\"")`,
    ].join("\n"),
  });
}

const VerifyTokenSchema = z.object({
  token: z.string().min(10).max(2048),
});

export async function POST(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = VerifyTokenSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json({ error: "صيغة المفتاح غير صالحة" }, { status: 400 });
  }
  const result = verifyVdl1License(parsed.data.token);
  return NextResponse.json(result);
}
