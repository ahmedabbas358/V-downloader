import { NextResponse } from "next/server";
import { requireAdmin } from "@/lib/adminGuard";
import { getAdminSecurityState, getStorageMode } from "@/lib/store";

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;
  const security = await getAdminSecurityState();
  return NextResponse.json({
    authenticated: true,
    username: guard.session.username,
    expiresAtMs: guard.session.expiresAtMs,
    totpEnabled: security.totpEnabled,
    storageMode: getStorageMode(),
    nodeEnv: process.env.NODE_ENV || "development",
  });
}
