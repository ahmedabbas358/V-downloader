import { NextResponse } from "next/server";
import { clientOpaqueJsonError } from "@/lib/clientErrors";
import { signRemoteEnvelope } from "@/lib/crypto";
import { checkRateLimit, extractClientIp } from "@/lib/rateLimit";
import { getRemoteControlPolicy } from "@/lib/store";

export async function GET(request: Request) {
  const ip = extractClientIp(request.headers);
  const rl = checkRateLimit(`client-policy:${ip}`, 120, 60_000);
  if (!rl.allowed) {
    return clientOpaqueJsonError(429, "RATE_LIMITED");
  }

  const url = new URL(request.url);
  const channel = (url.searchParams.get("channel") || "DIRECT").toUpperCase();
  const policy = await getRemoteControlPolicy();

  // Play Payments Policy hard-invariant: Play channel NEVER receives directPaymentsEnabled=true
  const effectivePolicy =
    channel === "PLAY" ? { ...policy, directPaymentsEnabled: false } : policy;

  const serverTimeMs = Date.now();
  const signed = signRemoteEnvelope({
    policy: effectivePolicy,
    serverTimeMs,
  });

  return NextResponse.json(
    {
      policy: effectivePolicy,
      serverTimeMs,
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
