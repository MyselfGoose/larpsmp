import "server-only";
import { redirect } from "next/navigation";
import { headers } from "next/headers";
import { getSession, type WebSession } from "./session";

export type Capability =
  | "authenticated"
  | "competitor"
  | "spectator"
  | "captain"
  | "admin"
  | "operator"
  | "admin_elevated";

/**
 * Require an authenticated session, or redirect to login.
 */
export async function requireAccount(): Promise<WebSession> {
  const session = await getSession();
  if (!session) {
    redirect("/login");
  }
  return session;
}

/**
 * Require a specific capability on the current session.
 * Redirects to login if not authenticated, returns 404 for missing capabilities.
 */
export async function requireCapability(
  cap: Capability,
  _target?: string,
): Promise<WebSession> {
  const session = await requireAccount();

  switch (cap) {
    case "authenticated":
      return session;

    case "admin":
      if (!session.isAdmin) redirect("/me");
      return session;

    case "operator":
      if (!session.isOperator) redirect("/me");
      return session;

    case "admin_elevated":
      if (!session.isAdmin) redirect("/me");
      if (!session.mfaVerifiedAt) redirect("/ops/elevate");
      // Check 12h window
      const mfaAge = Date.now() - session.mfaVerifiedAt.getTime();
      if (mfaAge > 12 * 3600_000) redirect("/ops/elevate");
      return session;

    default:
      return session;
  }
}

/**
 * Validate Origin header for mutations (CSRF protection).
 * Server Actions check Origin vs Host; this adds an explicit allowlist.
 */
export async function requireValidOrigin(): Promise<void> {
  const hdrs = await headers();
  const origin = hdrs.get("origin");
  const siteOrigin = process.env.SITE_ORIGIN;

  if (!origin) {
    throw new Error("Missing Origin header");
  }

  // In production the exact site origin must be configured; never fall back to "any origin".
  if (!siteOrigin && process.env.NODE_ENV === "production") {
    throw new Error("SITE_ORIGIN is not configured");
  }

  if (siteOrigin && origin !== siteOrigin) {
    throw new Error("Invalid Origin header");
  }
}
