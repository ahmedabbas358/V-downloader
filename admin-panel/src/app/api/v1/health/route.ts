import { NextResponse } from "next/server";

export const dynamic = "force-dynamic";

export async function GET() {
  // Intentionally minimal response: never expose hosting platform, storage engine, or env details publicly.
  return NextResponse.json(
    { status: "ok" },
    { status: 200, headers: { "Cache-Control": "no-store" } }
  );
}
