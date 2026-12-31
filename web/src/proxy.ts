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

  // No cookie-based redirect away from /login: a stale or revoked cookie would loop
  // /login -> /me -> /login. The login page checks the real session itself.

  return NextResponse.next();
}

export const config = {
  matcher: ["/me/:path*", "/ops/:path*"],
};
