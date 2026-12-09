import { NextResponse } from "next/server";
import { requireAdmin } from "@/lib/adminGuard";
import { revokeCompGrant } from "@/lib/store";

export async function DELETE(
  request: Request,
  context: { params: Promise<{ id: string }> }
) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const { id } = await context.params;
  let reason = "إلغاء الوصول المجاني من الإدارة";
  try {
    const body = (await request.json()) as { reason?: string };
    if (body?.reason?.trim()) reason = body.reason.trim().slice(0, 300);
  } catch {
    // optional body
  }

  const revoked = await revokeCompGrant(id, reason, guard.session.username, guard.ip);
  if (!revoked) {
    return NextResponse.json({ error: "المنحة غير موجودة" }, { status: 404 });
  }
  return NextResponse.json({ grant: revoked });
}
