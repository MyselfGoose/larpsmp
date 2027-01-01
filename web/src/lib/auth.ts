import "server-only";
import { verify } from "@node-rs/argon2";
import { createHash, randomBytes } from "node:crypto";
import { hashIpWith, LEGACY_IP_HASH_KEY } from "./ip-hash";
import { authQuery } from "./db-auth";

// Concurrency cap: each Argon2 verify uses ~64 MiB.
let activeVerifications = 0;
const MAX_CONCURRENT_VERIFICATIONS = 2;

/**
 * Verify a password against an Argon2id PHC hash from the accounts table.
 * Returns true if the password matches.
 */
/** All verification slots stayed busy: the caller must NOT count this as a failed login. */
export class VerifierBusyError extends Error {
  constructor() { super("password verifier busy"); }
}

const SLOT_WAIT_MS = 3000;

export async function verifyPassword(password: string, encodedHash: string): Promise<boolean> {
  if (!password || !encodedHash) return false;

  // Wait briefly for a slot instead of failing: under a burst, a correct password must not be
  // reported as wrong (that would also count against the victim's rate limit).
  const deadline = Date.now() + SLOT_WAIT_MS;
  while (activeVerifications >= MAX_CONCURRENT_VERIFICATIONS) {
    if (Date.now() >= deadline) throw new VerifierBusyError();
    await new Promise((r) => setTimeout(r, 25));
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

/**
 * Session proof sent with each web command: derived from the raw cookie token, which only the
 * browser holds (the database stores only hashes). The plugin checks sha256(proof) against the
 * session's command_verifier, so a row inserted by anyone without the cookie is rejected.
 */
export function computeSessionProof(rawToken: string): string {
  return createHash("sha256").update(rawToken + ":larp-cmd-v1").digest("hex");
}

/** Stored per session: sha256(proof). */
export function computeCommandVerifier(rawToken: string): string {
  return createHash("sha256").update(computeSessionProof(rawToken)).digest("hex");
}

// --- Rate limiting ---

const RATE_LIMIT_WINDOW_MINUTES = 15;
// Only FAILED attempts count: a player signing in on several devices must never lock themselves out.
const MAX_PER_IDENTIFIER_IP = 5;
const MAX_PER_IDENTIFIER = 20; // any IP: caps spread-out guessing against one account
const MAX_PER_IP = 30;


// Verifications currently in flight per identifier+IP. Failures are only recorded after the (slow)
// password check, so without this a burst of parallel requests would all see "0 failures so far".
const inFlight = new Map<string, number>();

/** Reserve a slot for one password verification. Call the returned release() when it finishes. */
export function beginAttempt(identifier: string, ipHash: string): () => void {
  const key = `${identifier.trim().toLowerCase()}|${ipHash}`;
  inFlight.set(key, (inFlight.get(key) ?? 0) + 1);
  let done = false;
  return () => {
    if (done) return;
    done = true;
    const n = (inFlight.get(key) ?? 1) - 1;
    if (n <= 0) inFlight.delete(key);
    else inFlight.set(key, n);
  };
}

/** Call after `beginAttempt`: this request's own reservation is not counted against it. */
export async function checkRateLimit(
  identifier: string,
  ipHash: string,
): Promise<{ allowed: boolean; retryAfterSeconds?: number }> {
  const trimmed = identifier.trim().toLowerCase();
  const windowStart = new Date(Date.now() - RATE_LIMIT_WINDOW_MINUTES * 60 * 1000);

  // Check per (identifier + IP)
  const perIdIpRows = await authQuery<{ cnt: string }>(
    `SELECT COUNT(*)::text AS cnt FROM web_auth_attempts
     WHERE identifier = $1 AND ip_hash = $2 AND attempted_at > $3 AND NOT success`,
    [trimmed, ipHash, windowStart.toISOString()],
  );
  const pending = Math.max(0, (inFlight.get(`${trimmed}|${ipHash}`) ?? 0) - 1);
  const perIdIp = parseInt(perIdIpRows[0]?.cnt ?? "0", 10) + pending;
  if (perIdIp >= MAX_PER_IDENTIFIER_IP) {
    return { allowed: false, retryAfterSeconds: RATE_LIMIT_WINDOW_MINUTES * 60 };
  }

  // Account-wide cap (any IP). Skipped for an IP that has signed in to this account before,
  // so a stranger spraying wrong passwords cannot lock the real player out of their own account.
  const perIdRows = await authQuery<{ cnt: string; known: boolean }>(
    `SELECT COUNT(*) FILTER (WHERE attempted_at > $2 AND NOT success)::text AS cnt,
            bool_or(success AND ip_hash = $3 AND attempted_at > now() - interval '30 days') AS known
     FROM web_auth_attempts WHERE identifier = $1`,
    [trimmed, windowStart.toISOString(), ipHash],
  );
  if (!perIdRows[0]?.known && parseInt(perIdRows[0]?.cnt ?? "0", 10) >= MAX_PER_IDENTIFIER) {
    return { allowed: false, retryAfterSeconds: RATE_LIMIT_WINDOW_MINUTES * 60 };
  }

  // Check per IP
  const perIpRows = await authQuery<{ cnt: string }>(
    `SELECT COUNT(*)::text AS cnt FROM web_auth_attempts
     WHERE ip_hash = $1 AND attempted_at > $2 AND NOT success`,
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

let warnedIpSecret = false;

/** Hash an IP address for storage (we don't store raw IPs). Keyed with IP_HASH_SECRET when set. */
export function hashIp(ip: string): string {
  const secret = process.env.IP_HASH_SECRET;
  if (!secret && process.env.NODE_ENV === "production" && !warnedIpSecret) {
    warnedIpSecret = true;
    console.warn("IP_HASH_SECRET is not set: client address hashes use a fixed key. Set it in the web environment.");
  }
  return hashIpWith(ip, secret || LEGACY_IP_HASH_KEY);
}

/**
 * The key login attempts are counted under. A typed identifier can name one account three ways (username,
 * email, any capitalisation), and each spelling used to get its own allowance; resolving it to the
 * account's username gives one allowance per account. Unknown identifiers keep their typed form.
 */
export async function canonicalIdentifier(identifier: string): Promise<string> {
  const typed = identifier.trim().toLowerCase();
  if (!typed) return typed;
  const rows = await authQuery<{ username: string }>(
    "SELECT username FROM accounts WHERE username = $1 OR email = $1 LIMIT 1",
    [typed],
  );
  return rows[0]?.username.toLowerCase() ?? typed;
}
