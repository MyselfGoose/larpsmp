import { type NextRequest, NextResponse } from "next/server";

/**
 * Next.js 16 proxy (replaces middleware.ts).
 * Optimistic cookie-presence redirects for /me and /ops.
 * The real guard is in the DAL (server-side capability checks).
 */
export function proxy(request: NextRequest) {
  const { pathname } = request.nextUrl;
  const hasSession =
    request.cookies.has("__Host-larp_session") ||
    request.cookies.has("larp_session");

  // Redirect unauthenticated users away from protected routes
  if ((pathname.startsWith("/me") || pathname.startsWith("/ops")) && !hasSession) {
    return NextResponse.redirect(new URL("/login", request.url));
  }

  // Redirect authenticated users away from login
  if (pathname === "/login" && hasSession) {
    return NextResponse.redirect(new URL("/me", request.url));
  }

  return NextResponse.next();
}

export const config = {
  matcher: ["/me/:path*", "/ops/:path*", "/login"],
};
