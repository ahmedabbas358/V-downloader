import { NextResponse, type NextRequest } from "next/server";

const ADMIN_GATE_COOKIE = "vdl_admin_gate";

function applySecurityHeaders(response: NextResponse, isAdminSurface: boolean): NextResponse {
  response.headers.set("Strict-Transport-Security", "max-age=63072000; includeSubDomains; preload");
  response.headers.set("X-Content-Type-Options", "nosniff");
  response.headers.set("X-Frame-Options", "DENY");
  response.headers.set("Referrer-Policy", "no-referrer");
  response.headers.set("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()");
  response.headers.set("Cross-Origin-Opener-Policy", "same-origin");
  response.headers.set("X-Robots-Tag", "noindex, nofollow, noarchive");
  if (isAdminSurface) {
    response.headers.set(
      "Content-Security-Policy",
      "default-src 'self'; img-src 'self' data: https:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline' 'unsafe-eval'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self';"
    );
  }
  return response;
}

function stealthNotFound(isApi: boolean): NextResponse {
  const res = isApi
    ? NextResponse.json({ error: "Not found" }, { status: 404 })
    : new NextResponse("Not Found", { status: 404 });
  return applySecurityHeaders(res, false);
}

function timingSafeEquals(a: string, b: string): boolean {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export function middleware(request: NextRequest) {
  const { pathname, searchParams } = request.nextUrl;
  const isAdminApi = pathname.startsWith("/api/admin");
  const isAdminPage = pathname === "/";
  const isAdminSurface = isAdminApi || isAdminPage;

  if (!isAdminSurface) {
    return applySecurityHeaders(NextResponse.next(), false);
  }

  // 1. Block Android app client fingerprints from probing or accessing Admin surface (return opaque 404)
  const ua = (request.headers.get("user-agent") || "").toLowerCase();
  const hasAppClientHeader = request.headers.has("x-vdl-client");
  if (
    hasAppClientHeader ||
    ua.includes("okhttp/") ||
    ua.includes("dalvik/") ||
    ua.startsWith("java/") ||
    ua.includes("v-media-pro-app")
  ) {
    return stealthNotFound(isAdminApi);
  }

  // 2. Optional Admin Host Isolation (separates public API domain from private Admin domain)
  const requiredAdminHost = (process.env.VDL_ADMIN_HOST || "").trim().toLowerCase();
  if (requiredAdminHost) {
    const reqHost = (
      request.headers.get("x-forwarded-host") ||
      request.headers.get("host") ||
      ""
    )
      .split(",")[0]
      .trim()
      .toLowerCase();
    if (reqHost !== requiredAdminHost) {
      return stealthNotFound(isAdminApi);
    }
  }

  // 3. Optional IP Allowlist for Admin Access
  const allowedIpsRaw = (process.env.VDL_ADMIN_IP_ALLOWLIST || "").trim();
  if (allowedIpsRaw) {
    const allowedIps = allowedIpsRaw
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);
    const clientIp = (
      request.headers.get("x-vercel-forwarded-for") ||
      request.headers.get("cf-connecting-ip") ||
      request.headers.get("x-real-ip") ||
      request.headers.get("x-forwarded-for") ||
      ""
    )
      .split(",")[0]
      .trim();
    if (allowedIps.length > 0 && !allowedIps.includes(clientIp)) {
      return stealthNotFound(isAdminApi);
    }
  }

  // 4. Optional Stealth Admin Access Key (`/?gate=<KEY>` sets strict HttpOnly cookie and strips query)
  const requiredAccessKey = (process.env.VDL_ADMIN_ACCESS_KEY || "").trim();
  if (requiredAccessKey) {
    const headerKey = request.headers.get("x-vdl-admin-key") || "";
    const cookieKey = request.cookies.get(ADMIN_GATE_COOKIE)?.value || "";
    const queryKey = isAdminPage ? searchParams.get("gate") || "" : "";

    if (queryKey && timingSafeEquals(queryKey, requiredAccessKey)) {
      const cleanUrl = request.nextUrl.clone();
      cleanUrl.searchParams.delete("gate");
      const redirect = NextResponse.redirect(cleanUrl);
      redirect.cookies.set(ADMIN_GATE_COOKIE, requiredAccessKey, {
        httpOnly: true,
        secure: process.env.NODE_ENV === "production",
        sameSite: "strict",
        path: "/",
        maxAge: 60 * 60 * 24 * 7,
      });
      return applySecurityHeaders(redirect, true);
    }

    const okHeader = timingSafeEquals(headerKey, requiredAccessKey);
    const okCookie = timingSafeEquals(cookieKey, requiredAccessKey);
    if (!okHeader && !okCookie) {
      return stealthNotFound(isAdminApi);
    }
  }

  return applySecurityHeaders(NextResponse.next(), true);
}

export const config = {
  matcher: ["/", "/api/:path*", "/checkout-complete"],
};
