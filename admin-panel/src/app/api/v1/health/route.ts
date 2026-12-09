import { NextResponse } from "next/server";
import { detectRuntimePlatform, detectStorageDriver } from "@/lib/platform";

export const dynamic = "force-dynamic";

export async function GET() {
  return NextResponse.json(
    {
      status: "ok",
      service: "v-media-pro-control-plane",
      platform: detectRuntimePlatform(),
      storageDriver: detectStorageDriver(),
      vercelEnv: process.env.VERCEL_ENV ?? null,
      timestampMs: Date.now(),
    },
    { status: 200 }
  );
}
