import "server-only";
import { Pool, type PoolConfig, types } from "pg";

/**
 * Single shared read-only connection pool for the public site.
 *
 * Connects as the `larpsmp_public_reader` role (WEB-E), which can SELECT the
 * `public_*` views only. The site never issues writes and never touches base tables.
 */

// Postgres returns BIGINT (OID 20) as a string by default to avoid precision loss.
// Competition balances/counts are small whole numbers, so parse to JS number and let the
// zod boundary reject anything unexpected. (Guards against silent string/NaN propagation.)
types.setTypeParser(20, (value) => Number.parseInt(value, 10));

declare global {
  var __larpsmpPool: Pool | undefined;
}

function createPool(): Pool {
  const connectionString = process.env.DATABASE_URL;
  if (!connectionString) {
    throw new Error("DATABASE_URL is not set (reader connection string required).");
  }
  const config: PoolConfig = {
    connectionString,
    // Public site: small pool, fail fast rather than hang a request.
    max: Number.parseInt(process.env.DATABASE_POOL_MAX ?? "6", 10),
    connectionTimeoutMillis: 5_000,
    idleTimeoutMillis: 30_000,
    // Defence in depth: the reader has no write grants, but keep every session read-only.
    options: "-c default_transaction_read_only=on",
  };
  return new Pool(config);
}

/**
 * Lazily create and cache one pool per process. Must not run at import time: the production
 * build evaluates this module without a DATABASE_URL, so the pool (and its env check) is
 * deferred to the first actual query/healthcheck at runtime.
 */
function getPool(): Pool {
  const existing = globalThis.__larpsmpPool;
  if (existing) return existing;
  const created = createPool();
  globalThis.__larpsmpPool = created;
  return created;
}

/** Run a parameterized read query and return raw rows for zod validation at the call site. */
export async function query<T extends Record<string, unknown> = Record<string, unknown>>(
  text: string,
  params: ReadonlyArray<unknown> = [],
): Promise<T[]> {
  const result = await getPool().query<T>(text, params as unknown[]);
  return result.rows;
}

/** Lightweight liveness probe for /healthz. */
export async function ping(): Promise<boolean> {
  const rows = await query<{ ok: number }>("SELECT 1 AS ok");
  return rows[0]?.ok === 1;
}
