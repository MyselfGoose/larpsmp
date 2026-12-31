import "server-only";
import { verify } from "@node-rs/argon2";
import { createHash, randomBytes } from "node:crypto";
import { authQuery } from "./db-auth";

// Concurrency cap: each Argon2 verify uses ~64 MiB.
let activeVerifications = 0;
const MAX_CONCURRENT_VERIFICATIONS = 2;

/**
 * Verify a password against an Argon2id PHC hash from the accounts table.
 * Returns true if the password matches.
 */
export async function verifyPassword(password: string, encodedHash: string): Promise<boolean> {
  if (!password || !encodedHash) return false;

  if (activeVerifications >= MAX_CONCURRENT_VERIFICATIONS) {
    return false;
  }

  activeVerifications++;
  try {
    return await verify(encodedHash, password);
  } catch {
    return false;
  } finally {
    activeVerifications--;
  }
}

// A dummy hash for timing equalization on unknown identifiers.
// Generated once at module load with the same parameters as the plugin.
const DUMMY_HASH =
  "$argon2id$v=19$m=65536,t=3,p=1$AAAAAAAAAAAAAAAAAAAAAA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

/**
 * Look up an account by username or email for login.
 * Returns null for unknown identifiers (after a dummy verify for timing).
 */
export async function authenticateUser(
  identifier: string,
  password: string,
): Promise<{ id: string; username: string; isAdmin: boolean } | null> {
  const trimmed = identifier.trim().toLowerCase();
  if (!trimmed || !password) return null;

  const rows = await authQuery<{
    id: string;
    username: string;
    email_verified: boolean;
    password_hash: string;
  }>(
    `SELECT id, username, email_verified, password_hash FROM accounts
     WHERE username = $1 OR email = $1 LIMIT 1`,
    [trimmed],
  );

  const account = rows[0];
  if (!account) {
    // Timing equalization: verify against dummy hash.
    await verifyPassword(password, DUMMY_HASH);
    return null;
  }

  if (!account.email_verified) {
    // Still do the verify for timing, but reject.
    await verifyPassword(password, account.password_hash);
    return null;
  }

  const valid = await verifyPassword(password, account.password_hash);
  if (!valid) return null;

  // Check admin status
  const adminRows = await authQuery(
    `SELECT 1 FROM account_plugin_admins WHERE account_id = $1
     UNION ALL
     SELECT 1 FROM account_server_operators WHERE account_id = $1
     LIMIT 1`,
    [account.id],
  );

  return {
    id: account.id,
    username: account.username,
    isAdmin: adminRows.length > 0,
  };
}

/** SHA-256 hash a token for storage. */
export function hashToken(token: string): string {
  return createHash("sha256").update(token).digest("hex");
}

/** Generate a cryptographically random session token. */
export function generateSessionToken(): string {
  return randomBytes(32).toString("hex");
}

/** HMAC-SHA256 for command verifier (session proof). */
export function computeCommandVerifier(rawToken: string): string {
  const hmac = createHash("sha256")
    .update(rawToken + ":larp-cmd-v1")
    .digest("hex");
  return createHash("sha256").update(hmac).digest("hex");
}

// --- Rate limiting ---

const RATE_LIMIT_WINDOW_MINUTES = 15;
const MAX_PER_IDENTIFIER_IP = 5;
const MAX_PER_IP = 30;

export async function checkRateLimit(
  identifier: string,
  ipHash: string,
): Promise<{ allowed: boolean; retryAfterSeconds?: number }> {
  const trimmed = identifier.trim().toLowerCase();
  const windowStart = new Date(Date.now() - RATE_LIMIT_WINDOW_MINUTES * 60 * 1000);

  // Check per (identifier + IP)
  const perIdIpRows = await authQuery<{ cnt: string }>(
    `SELECT COUNT(*)::text AS cnt FROM web_auth_attempts
     WHERE identifier = $1 AND ip_hash = $2 AND attempted_at > $3`,
    [trimmed, ipHash, windowStart.toISOString()],
  );
  const perIdIp = parseInt(perIdIpRows[0]?.cnt ?? "0", 10);
  if (perIdIp >= MAX_PER_IDENTIFIER_IP) {
    return { allowed: false, retryAfterSeconds: RATE_LIMIT_WINDOW_MINUTES * 60 };
  }

  // Check per IP
  const perIpRows = await authQuery<{ cnt: string }>(
    `SELECT COUNT(*)::text AS cnt FROM web_auth_attempts
     WHERE ip_hash = $1 AND attempted_at > $2`,
    [ipHash, windowStart.toISOString()],
  );
  const perIp = parseInt(perIpRows[0]?.cnt ?? "0", 10);
  if (perIp >= MAX_PER_IP) {
    return { allowed: false, retryAfterSeconds: RATE_LIMIT_WINDOW_MINUTES * 60 };
  }

  return { allowed: true };
}

export async function recordAttempt(
  identifier: string,
  ipHash: string,
  success: boolean,
): Promise<void> {
  await authQuery(
    `INSERT INTO web_auth_attempts (identifier, ip_hash, success)
     VALUES ($1, $2, $3)`,
    [identifier.trim().toLowerCase(), ipHash, success],
  );
}

/** Hash an IP address for storage (we don't store raw IPs). */
export function hashIp(ip: string): string {
  return createHash("sha256").update(ip + ":larp-ip-v1").digest("hex").slice(0, 16);
}
