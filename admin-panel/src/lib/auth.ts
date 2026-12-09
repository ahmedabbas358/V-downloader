import crypto from "node:crypto";
import { cookies } from "next/headers";
import { NextResponse } from "next/server";
import { base64UrlDecode, base64UrlEncode } from "./crypto";
import { verifyPasswordHash } from "./authCore";

export {
  buildTotpOtpAuthUri,
  computeTotpCode,
  generateTotpSecret,
  hashPassword,
  verifyPasswordHash,
  verifyTotpCode,
} from "./authCore";

export const SESSION_COOKIE_NAME = "vdl_admin_session";
const SESSION_TTL_MS = 8 * 60 * 60 * 1000; // 8 hours

export interface AdminSession {
  username: string;
  epoch: number;
  issuedAtMs: number;
  expiresAtMs: number;
}

function getSessionSecret(): Buffer {
  const secret =
    process.env.ADMIN_SESSION_SECRET?.trim() ||
    process.env.ADMIN_MASTER_ENCRYPTION_KEY?.trim() ||
    "";
  if (secret.length >= 16) {
    return crypto.createHash("sha256").update(`vdl-session-v1:${secret}`).digest();
  }
  if (process.env.NODE_ENV === "production") {
    throw new Error("ADMIN_SESSION_SECRET must be set in production.");
  }
  return crypto.createHash("sha256").update("vdl-dev-local-session-secret-only").digest();
}

/**
 * Resolves configured admin credentials safely.
 * Production REQUIRES `ADMIN_PASSWORD_HASH` (or an admin password override stored in the vault).
 */
export function verifyAdminCredentials(
  username: string,
  password: string,
  passwordHashOverride = ""
): { ok: boolean; reason?: string } {
  const expectedUser = (process.env.ADMIN_USERNAME || "admin").trim();
  if (username.trim() !== expectedUser) {
    return { ok: false, reason: "Invalid credentials" };
  }

  if (passwordHashOverride) {
    return verifyPasswordHash(password, passwordHashOverride)
      ? { ok: true }
      : { ok: false, reason: "Invalid credentials" };
  }

  const envHash = process.env.ADMIN_PASSWORD_HASH?.trim();
  if (envHash) {
    return verifyPasswordHash(password, envHash)
      ? { ok: true }
      : { ok: false, reason: "Invalid credentials" };
  }

  const initialPassword = process.env.ADMIN_INITIAL_PASSWORD?.trim();
  if (initialPassword) {
    if (process.env.NODE_ENV === "production" && initialPassword.length < 12) {
      return {
        ok: false,
        reason: "ADMIN_INITIAL_PASSWORD must be at least 12 characters in production",
      };
    }
    const a = crypto.createHash("sha256").update(password).digest();
    const b = crypto.createHash("sha256").update(initialPassword).digest();
    return crypto.timingSafeEqual(a, b)
      ? { ok: true }
      : { ok: false, reason: "Invalid credentials" };
  }

  // Local dev fallback only (strictly blocked in NODE_ENV=production)
  if (process.env.NODE_ENV !== "production") {
    const devFallback = "VDownloaderAdmin#2026!";
    const a = crypto.createHash("sha256").update(password).digest();
    const b = crypto.createHash("sha256").update(devFallback).digest();
    return crypto.timingSafeEqual(a, b)
      ? { ok: true }
      : { ok: false, reason: "Invalid credentials" };
  }

  return {
    ok: false,
    reason: "Admin password not configured (set ADMIN_PASSWORD_HASH in environment)",
  };
}

export function createSessionToken(username: string, epoch: number): string {
  const now = Date.now();
  const payload: AdminSession = {
    username,
    epoch,
    issuedAtMs: now,
    expiresAtMs: now + SESSION_TTL_MS,
  };
  const payloadB64 = base64UrlEncode(Buffer.from(JSON.stringify(payload), "utf8"));
  const mac = crypto
    .createHmac("sha256", getSessionSecret())
    .update(payloadB64)
    .digest();
  return `${payloadB64}.${base64UrlEncode(mac)}`;
}

export function parseAndVerifySessionToken(
  token: string | undefined,
  requiredEpoch: number
): AdminSession | null {
  if (!token) return null;
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const [payloadB64, sigB64] = parts;
  try {
    const expectedMac = crypto
      .createHmac("sha256", getSessionSecret())
      .update(payloadB64)
      .digest();
    const actualMac = base64UrlDecode(sigB64);
    if (expectedMac.length !== actualMac.length) return null;
    if (!crypto.timingSafeEqual(expectedMac, actualMac)) return null;

    const session = JSON.parse(base64UrlDecode(payloadB64).toString("utf8")) as AdminSession;
    if (session.expiresAtMs < Date.now()) return null;
    if (session.epoch !== requiredEpoch) return null;
    return session;
  } catch {
    return null;
  }
}

export async function getActiveAdminSession(requiredEpoch: number): Promise<AdminSession | null> {
  const jar = await cookies();
  const token = jar.get(SESSION_COOKIE_NAME)?.value;
  return parseAndVerifySessionToken(token, requiredEpoch);
}

export function attachSessionCookie(res: NextResponse, token: string): void {
  res.cookies.set(SESSION_COOKIE_NAME, token, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    sameSite: "strict",
    path: "/",
    maxAge: Math.floor(SESSION_TTL_MS / 1000),
  });
}

export function clearSessionCookie(res: NextResponse): void {
  res.cookies.set(SESSION_COOKIE_NAME, "", {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    sameSite: "strict",
    path: "/",
    maxAge: 0,
  });
}

/**
 * CSRF protection: validates Fetch Metadata, Origin, or Referer matches Host for mutating admin requests.
 */
export function assertSameOrigin(request: Request): boolean {
  const secFetchSite = request.headers.get("sec-fetch-site")?.toLowerCase();
  if (secFetchSite === "cross-site") return false;

  const host = (
    request.headers.get("x-forwarded-host") ||
    request.headers.get("host") ||
    ""
  )
    .split(",")[0]
    .trim()
    .toLowerCase();
  if (!host) return false;

  const origin = request.headers.get("origin");
  if (origin) {
    try {
      return new URL(origin).host.toLowerCase() === host;
    } catch {
      return false;
    }
  }

  const referer = request.headers.get("referer");
  if (referer) {
    try {
      return new URL(referer).host.toLowerCase() === host;
    } catch {
      return false;
    }
  }

  return secFetchSite === "same-origin" || secFetchSite === "none" || process.env.NODE_ENV !== "production";
}
