import { NextResponse } from "next/server";
import { clientOpaqueJsonError } from "@/lib/clientErrors";
import { signRemoteEnvelope } from "@/lib/crypto";
import { checkRateLimit, extractClientIp } from "@/lib/rateLimit";
import { getRemoteControlPolicy } from "@/lib/store";
import { decodeIncomingClientRequest } from "@/lib/transportCrypto";

function buildPolicyResponse(policy: Awaited<ReturnType<typeof getRemoteControlPolicy>>, channel: string) {
  const effectivePolicy =
    channel === "PLAY" ? { ...policy, directPaymentsEnabled: false } : policy;
  const serverTimeMs = Date.now();
  const signed = signRemoteEnvelope({
    policy: effectivePolicy,
    serverTimeMs,
  });
  return {
    payload: {
      policy: effectivePolicy,
      serverTimeMs,
      signedEnvelope: signed.envelope,
    },
    signatureB64: signed.signatureB64,
  };
}

export async function GET(request: Request) {
  const ip = extractClientIp(request.headers);
  const rl = checkRateLimit(`client-policy:${ip}`, 120, 60_000);
  if (!rl.allowed) {
    return clientOpaqueJsonError(429, "RATE_LIMITED");
  }

  const policy = await getRemoteControlPolicy();
  if (policy.requireEncryptedTransport) {
    return clientOpaqueJsonError(403, "CLIENT_REJECTED");
  }

  const url = new URL(request.url);
  const channel = (url.searchParams.get("channel") || "DIRECT").toUpperCase();
  const { payload, signatureB64 } = buildPolicyResponse(policy, channel);

  return NextResponse.json(payload, {
    headers: {
      "Cache-Control": "no-store",
      "X-VDL-Signature": signatureB64,
    },
  });
}

export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const rl = checkRateLimit(`client-policy:${ip}`, 120, 60_000);
  if (!rl.allowed) {
    return clientOpaqueJsonError(429, "RATE_LIMITED");
  }

  const policy = await getRemoteControlPolicy();
  const decoded = await decodeIncomingClientRequest<{ channel?: string }>(
    request,
    "/api/v1/client/policy",
    policy.requireEncryptedTransport
  );
  if (!decoded.ok) {
    return clientOpaqueJsonError(403, "CLIENT_REJECTED");
  }

  const channel = String(decoded.data?.channel || "DIRECT").toUpperCase();
  const { payload, signatureB64 } = buildPolicyResponse(policy, channel);
  return decoded.toResponse(payload, 200, { "X-VDL-Signature": signatureB64 });
}
