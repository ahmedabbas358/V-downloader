import { NextResponse } from "next/server";
import { requireAdmin } from "@/lib/adminGuard";
import { buildReportsOverview, exportSubscriptionsToCsv } from "@/lib/reports";
import {
  listCompGrants,
  listManualPayments,
  listSubscriptions,
  recordAuditEvent,
} from "@/lib/store";

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;

  const [subscriptions, comps, manualPayments] = await Promise.all([
    listSubscriptions(),
    listCompGrants(),
    listManualPayments(),
  ]);
  const overview = buildReportsOverview(subscriptions, comps, manualPayments);

  const format = new URL(request.url).searchParams.get("format");
  if (format === "csv") {
    await recordAuditEvent({
      actor: guard.session.username,
      ipAddress: guard.ip,
      action: "REPORT_EXPORTED_CSV",
      targetType: "report",
      targetId: "subscriptions.csv",
      summary: `تصدير تقرير الاشتراكات CSV (${subscriptions.length} سجل)`,
    });
    const csv = exportSubscriptionsToCsv(subscriptions);
    return new NextResponse(csv, {
      status: 200,
      headers: {
        "Content-Type": "text/csv; charset=utf-8",
        "Content-Disposition": `attachment; filename="vdownloader-subscriptions-${new Date()
          .toISOString()
          .slice(0, 10)}.csv"`,
      },
    });
  }

  if (format === "json") {
    await recordAuditEvent({
      actor: guard.session.username,
      ipAddress: guard.ip,
      action: "REPORT_EXPORTED_JSON",
      targetType: "report",
      targetId: "overview.json",
      summary: "تصدير تقرير الأداء المالي بصيغة JSON",
    });
    return new NextResponse(JSON.stringify(overview, null, 2), {
      status: 200,
      headers: {
        "Content-Type": "application/json; charset=utf-8",
        "Content-Disposition": `attachment; filename="vdownloader-report-${new Date()
          .toISOString()
          .slice(0, 10)}.json"`,
      },
    });
  }

  return NextResponse.json({ overview });
}
