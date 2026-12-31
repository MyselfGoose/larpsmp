import "server-only";
import { Pool, type PoolConfig } from "pg";

/**
 * Auth connection pool: connects as larpsmp_web_auth.
 * Used only by login and session resolution. Never sees game tables.
 */

declare global {
  var __larpsmpAuthPool: Pool | undefined;
}

function createAuthPool(): Pool | null {
  const connectionString = process.env.AUTH_DATABASE_URL;
  if (!connectionString) {
    return null;
  }
  const config: PoolConfig = {
    connectionString,
    max: Number.parseInt(process.env.AUTH_DATABASE_POOL_MAX ?? "4", 10),
    connectionTimeoutMillis: 5_000,
    idleTimeoutMillis: 30_000,
  };
  return new Pool(config);
}

function getAuthPool(): Pool {
  const existing = globalThis.__larpsmpAuthPool;
  if (existing) return existing;
  const created = createAuthPool();
  if (!created) {
    throw new Error("AUTH_DATABASE_URL is not set (web_auth connection string required).");
  }
  globalThis.__larpsmpAuthPool = created;
  return created;
}

export async function authQuery<T extends Record<string, unknown> = Record<string, unknown>>(
  text: string,
  params: ReadonlyArray<unknown> = [],
): Promise<T[]> {
  const result = await getAuthPool().query<T>(text, params as unknown[]);
  return result.rows;
}

export function isAuthAvailable(): boolean {
  return !!process.env.AUTH_DATABASE_URL;
}
