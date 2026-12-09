import { NextResponse } from "next/server";
import { requireAdmin } from "@/lib/adminGuard";
import { listAuditLogs } from "@/lib/store";

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;
  const logs = await listAuditLogs(150);
  return NextResponse.json({ logs });
}
