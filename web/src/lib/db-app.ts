import "server-only";
import { Pool, type PoolConfig, types } from "pg";

// bigint (int8) as JS number, same as db.ts (balances are far below 2^53).
types.setTypeParser(20, (value) => Number.parseInt(value, 10));

/**
 * App connection pool: connects as larpsmp_web_app.
 * Used for authenticated reads and command insertion.
 * Never sees password hashes or command verifiers.
 */

declare global {
  var __larpsmpAppPool: Pool | undefined;
}

function createAppPool(): Pool {
  const connectionString = process.env.APP_DATABASE_URL;
  if (!connectionString) {
    throw new Error("APP_DATABASE_URL is not set (web_app connection string required).");
  }
  const config: PoolConfig = {
    connectionString,
    max: Number.parseInt(process.env.APP_DATABASE_POOL_MAX ?? "6", 10),
    connectionTimeoutMillis: 5_000,
    idleTimeoutMillis: 30_000,
  };
  return new Pool(config);
}

function getAppPool(): Pool {
  const existing = globalThis.__larpsmpAppPool;
  if (existing) return existing;
  const created = createAppPool();
  globalThis.__larpsmpAppPool = created;
  return created;
}

export async function appQuery<T extends Record<string, unknown> = Record<string, unknown>>(
  text: string,
  params: ReadonlyArray<unknown> = [],
): Promise<T[]> {
  const result = await getAppPool().query<T>(text, params as unknown[]);
  return result.rows;
}
