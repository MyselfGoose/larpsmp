import { describeBrowser } from "./ua";
import "server-only";
import { cookies } from "next/headers";
import { cache } from "react";
import { authQuery } from "./db-auth";
import { generateSessionToken, hashToken, computeCommandVerifier, computeSessionProof, hashIp } from "./auth";

const IS_PRODUCTION = process.env.NODE_ENV === "production";
const COOKIE_NAME = IS_PRODUCTION ? "__Host-larp_session" : "larp_session";
const PLAYER_IDLE_DAYS = 7;
const PLAYER_ABSOLUTE_DAYS = 30;
const ADMIN_IDLE_HOURS = 12;
const ADMIN_ABSOLUTE_HOURS = 24;
const TOUCH_INTERVAL_MS = 60_000; // Touch last_seen_at at most once per minute.

export interface WebSession {
  id: string;
  accountId: string;
  username: string;
  createdAt: Date;
  mfaVerifiedAt: Date | null;
  stepUpAt: Date | null;
  isAdmin: boolean;
  isOperator: boolean;
}

/**
 * Create a new web session for a successfully authenticated user.
 * Sets the __Host- cookie and returns the session id.
 */
export async function createSession(
  accountId: string,
  isAdmin: boolean,
  ua: string,
  ip: string,
): Promise<string> {
  const token = generateSessionToken();
  const tokenHash = hashToken(token);
  const verifier = computeCommandVerifier(token);

  const now = new Date();
  const idleExpires = isAdmin
    ? new Date(now.getTime() + ADMIN_IDLE_HOURS * 3600_000)
    : new Date(now.getTime() + PLAYER_IDLE_DAYS * 86400_000);
  const absoluteExpires = isAdmin
    ? new Date(now.getTime() + ADMIN_ABSOLUTE_HOURS * 3600_000)
    : new Date(now.getTime() + PLAYER_ABSOLUTE_DAYS * 86400_000);

  const uaSummary = ua.slice(0, 200);
  const ipHashed = hashIp(ip);

  const rows = await authQuery<{ id: string }>(
    `INSERT INTO web_sessions
       (account_id, token_hash, command_verifier, idle_expires_at, absolute_expires_at, ua_summary, ip_hash)
     VALUES ($1, $2, $3, $4, $5, $6, $7)
     RETURNING id`,
    [accountId, tokenHash, verifier, idleExpires.toISOString(), absoluteExpires.toISOString(), uaSummary, ipHashed],
  );

  const sessionId = rows[0]!.id;

  const cookieStore = await cookies();
  cookieStore.set(COOKIE_NAME, token, {
    httpOnly: true,
    secure: IS_PRODUCTION,
    sameSite: "lax",
    path: "/",
    maxAge: isAdmin ? ADMIN_ABSOLUTE_HOURS * 3600 : PLAYER_ABSOLUTE_DAYS * 86400,
  });

  return sessionId;
}

/**
 * Resolve the current request's session from the cookie.
 * Cached per request via React cache().
 */
export const getSession = cache(async (): Promise<WebSession | null> => {
  const cookieStore = await cookies();
  const token = cookieStore.get(COOKIE_NAME)?.value;
  if (!token) return null;

  try {
    const tokenHash = hashToken(token);

    const rows = await authQuery<{
      id: string;
      account_id: string;
      created_at: string;
      last_seen_at: string;
      idle_expires_at: string;
      absolute_expires_at: string;
      mfa_verified_at: string | null;
      step_up_at: string | null;
      revoked_at: string | null;
    }>(
      `SELECT id, account_id, created_at, last_seen_at, idle_expires_at,
              absolute_expires_at, mfa_verified_at, step_up_at, revoked_at
       FROM web_sessions WHERE token_hash = $1`,
      [tokenHash],
    );

    const row = rows[0];
    if (!row) return null;

    // Check revocation
    if (row.revoked_at) return null;

    const now = new Date();
    const idleExpires = new Date(row.idle_expires_at);
    const absoluteExpires = new Date(row.absolute_expires_at);

    // Check expiry
    if (now > idleExpires || now > absoluteExpires) return null;

    // Touch last_seen_at at most once per minute
    const lastSeen = new Date(row.last_seen_at);
    if (now.getTime() - lastSeen.getTime() > TOUCH_INTERVAL_MS) {
      const isAdminUser = await checkIsAdmin(row.account_id);
      const newIdleExpires = isAdminUser
        ? new Date(now.getTime() + ADMIN_IDLE_HOURS * 3600_000)
        : new Date(now.getTime() + PLAYER_IDLE_DAYS * 86400_000);

      authQuery(
        `UPDATE web_sessions SET last_seen_at = NOW(), idle_expires_at = $1
         WHERE id = $2 AND revoked_at IS NULL`,
        [newIdleExpires.toISOString(), row.id],
      ).catch((error) => {
        // Most likely a missing grant after a database rebuild (see scripts/verify-web-roles.sh): make it visible.
        console.error("web session touch failed:", error instanceof Error ? error.message : error);
      });
    }

    // Look up account username and admin status
    const accountRows = await authQuery<{ username: string }>(
      `SELECT username FROM accounts WHERE id = $1`,
      [row.account_id],
    );
    const accountRow = accountRows[0];
    if (!accountRow) return null;

    const isAdmin = await checkIsAdmin(row.account_id);
    const isOperator = await checkIsOperator(row.account_id);

    return {
      id: row.id,
      accountId: row.account_id,
      username: accountRow.username,
      createdAt: new Date(row.created_at),
      mfaVerifiedAt: row.mfa_verified_at ? new Date(row.mfa_verified_at) : null,
      stepUpAt: row.step_up_at ? new Date(row.step_up_at) : null,
      isAdmin,
      isOperator,
    };
  } catch {
    // Auth DB unavailable (missing env, role or table). Treat as no session.
    return null;
  }
});

async function checkIsAdmin(accountId: string): Promise<boolean> {
  const rows = await authQuery(
    `SELECT 1 FROM account_plugin_admins WHERE account_id = $1
     UNION ALL
     SELECT 1 FROM account_server_operators WHERE account_id = $1
     LIMIT 1`,
    [accountId],
  );
  return rows.length > 0;
}

async function checkIsOperator(accountId: string): Promise<boolean> {
  const rows = await authQuery(
    `SELECT 1 FROM account_server_operators WHERE account_id = $1 LIMIT 1`,
    [accountId],
  );
  return rows.length > 0;
}

/**
 * Proof that a command comes from the browser holding this session's cookie.
 * Never stored: it is put on the command row and the plugin clears it when it claims the row.
 */
export async function getSessionProof(): Promise<string | null> {
  const cookieStore = await cookies();
  const token = cookieStore.get(COOKIE_NAME)?.value;
  return token ? computeSessionProof(token) : null;
}

/** Revoke the current session (logout). */
export async function revokeCurrentSession(): Promise<void> {
  const cookieStore = await cookies();
  const token = cookieStore.get(COOKIE_NAME)?.value;
  if (!token) return;

  const tokenHash = hashToken(token);
  await authQuery(
    `UPDATE web_sessions SET revoked_at = NOW(), revoke_reason = 'logout'
     WHERE token_hash = $1 AND revoked_at IS NULL`,
    [tokenHash],
  );

  cookieStore.delete(COOKIE_NAME);
}

/** Revoke all web sessions for an account (called on password reset). */
export async function revokeAllSessionsForAccount(
  accountId: string,
  reason: string = "admin",
): Promise<number> {
  const rows = await authQuery<{ cnt: string }>(
    `WITH revoked AS (
       UPDATE web_sessions SET revoked_at = NOW(), revoke_reason = $2
       WHERE account_id = $1 AND revoked_at IS NULL
       RETURNING id
     )
     SELECT COUNT(*)::text AS cnt FROM revoked`,
    [accountId, reason],
  );
  return parseInt(rows[0]?.cnt ?? "0", 10);
}

/** List active sessions for an account (for /me/security). */
export async function listAccountSessions(
  accountId: string,
): Promise<Array<{
  id: string;
  createdAt: Date;
  lastSeenAt: Date;
  uaSummary: string | null;
  isCurrent: boolean;
}>> {
  const cookieStore = await cookies();
  const currentToken = cookieStore.get(COOKIE_NAME)?.value;
  const currentHash = currentToken ? hashToken(currentToken) : null;

  const rows = await authQuery<{
    id: string;
    token_hash: string;
    created_at: string;
    last_seen_at: string;
    ua_summary: string | null;
  }>(
    `SELECT id, token_hash, created_at, last_seen_at, ua_summary
     FROM web_sessions
     WHERE account_id = $1 AND revoked_at IS NULL
       AND idle_expires_at > NOW() AND absolute_expires_at > NOW()
     ORDER BY last_seen_at DESC`,
    [accountId],
  );

  return rows.map((r) => ({
    id: r.id,
    createdAt: new Date(r.created_at),
    lastSeenAt: new Date(r.last_seen_at),
    uaSummary: describeBrowser(r.ua_summary),
    isCurrent: r.token_hash === currentHash,
  }));
}

/** Revoke a specific session by id (must belong to the account). */
export async function revokeSessionById(
  sessionId: string,
  accountId: string,
): Promise<boolean> {
  const rows = await authQuery<{ id: string }>(
    `UPDATE web_sessions SET revoked_at = NOW(), revoke_reason = 'logout'
     WHERE id = $1 AND account_id = $2 AND revoked_at IS NULL
     RETURNING id`,
    [sessionId, accountId],
  );
  return rows.length > 0;
}
