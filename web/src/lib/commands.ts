import "server-only";
import { createHash } from "node:crypto";
import { z } from "zod";
import { appQuery } from "./db-app";

export const commandPayloadSchema = z.record(z.unknown()).default({});

export interface CommandSubmission {
  type: string;
  version?: number;
  payload?: Record<string, unknown>;
  reason?: string;
  preconditions?: Record<string, unknown>;
  idempotencyKey: string;
  actorAccountId: string;
  actorSessionId: string;
  requestedTtlSeconds?: number;
  secretPayload?: Record<string, unknown>;
  sessionProof?: string;
}

export interface WebCommand {
  id: string;
  type: string;
  status: string;
  submittedAt: Date;
  finishedAt: Date | null;
  errorCode: string | null;
  errorDetail: string | null;
  result: Record<string, unknown> | null;
}

function computePayloadHash(
  type: string,
  version: number,
  payload: Record<string, unknown>,
  preconditions: Record<string, unknown> | null,
  reason: string | null,
): string {
  const canonical = JSON.stringify({ type, version, payload, preconditions, reason });
  return createHash("sha256").update(canonical).digest("hex");
}

/**
 * Submit a command to the web_commands queue.
 * Uses INSERT ... ON CONFLICT DO NOTHING for idempotency.
 */
export async function submitCommand(cmd: CommandSubmission): Promise<WebCommand> {
  const version = cmd.version ?? 1;
  const payload = cmd.payload ?? {};
  const preconditions = cmd.preconditions ?? null;
  const payloadHash = computePayloadHash(cmd.type, version, payload, preconditions, cmd.reason ?? null);

  // Insert with conflict guard
  await appQuery(
    `INSERT INTO web_commands
       (idempotency_key, type, version, payload, payload_hash, secret_payload, session_proof,
        actor_account_id, actor_session_id, reason, preconditions, requested_ttl_seconds)
     VALUES ($1, $2, $3, $4::jsonb, $5, $6::jsonb, $7, $8, $9, $10, $11::jsonb, $12)
     ON CONFLICT (actor_account_id, idempotency_key) DO NOTHING`,
    [
      cmd.idempotencyKey,
      cmd.type,
      version,
      JSON.stringify(payload),
      payloadHash,
      cmd.secretPayload ? JSON.stringify(cmd.secretPayload) : null,
      cmd.sessionProof ?? null,
      cmd.actorAccountId,
      cmd.actorSessionId,
      cmd.reason ?? null,
      preconditions ? JSON.stringify(preconditions) : null,
      cmd.requestedTtlSeconds ?? null,
    ],
  );

  // Notify the plugin
  await appQuery("SELECT pg_notify('larp_commands', $1)", [cmd.type]).catch(() => {});

  // Read back the row
  const rows = await appQuery<{
    id: string;
    type: string;
    status: string;
    submitted_at: string;
    finished_at: string | null;
    error_code: string | null;
    error_detail: string | null;
    result: Record<string, unknown> | null;
    payload_hash: string;
  }>(
    `SELECT id, type, status, submitted_at, finished_at, error_code, error_detail, result, payload_hash
     FROM web_commands WHERE actor_account_id = $1 AND idempotency_key = $2`,
    [cmd.actorAccountId, cmd.idempotencyKey],
  );

  const row = rows[0];
  if (!row) throw new Error("Command submission failed: row not found after insert");

  // Check payload hash match (detect key reuse with different payload)
  if (row.payload_hash !== payloadHash) {
    throw new Error("Idempotency key reused for a different request");
  }

  return {
    id: row.id,
    type: row.type,
    status: row.status,
    submittedAt: new Date(row.submitted_at),
    finishedAt: row.finished_at ? new Date(row.finished_at) : null,
    errorCode: row.error_code,
    errorDetail: row.error_detail,
    result: row.result,
  };
}

/** Get a command by ID for the given account. */
export async function getCommand(commandId: string, accountId: string): Promise<WebCommand | null> {
  const rows = await appQuery<{
    id: string;
    type: string;
    status: string;
    submitted_at: string;
    finished_at: string | null;
    error_code: string | null;
    error_detail: string | null;
    result: Record<string, unknown> | null;
  }>(
    `SELECT id, type, status, submitted_at, finished_at, error_code, error_detail, result
     FROM web_commands WHERE id = $1 AND actor_account_id = $2`,
    [commandId, accountId],
  );

  const row = rows[0];
  if (!row) return null;

  return {
    id: row.id,
    type: row.type,
    status: row.status,
    submittedAt: new Date(row.submitted_at),
    finishedAt: row.finished_at ? new Date(row.finished_at) : null,
    errorCode: row.error_code,
    errorDetail: row.error_detail,
    result: row.result,
  };
}

/** Get the heartbeat for the ops status page. */
export async function getHeartbeat(): Promise<{
  instanceId: string;
  beatAt: Date;
  pluginVersion: string | null;
  protocolVersion: number;
  tps: number | null;
  onlineCount: number;
  processorState: string;
  queueDepth: number;
  warnings: unknown[];
  runtime: Record<string, unknown>;
} | null> {
  const rows = await appQuery<{
    instance_id: string;
    beat_at: string;
    plugin_version: string | null;
    protocol_version: number;
    tps: number | null;
    online_count: number;
    processor_state: string;
    queue_depth: number;
    warnings: unknown[];
    runtime: Record<string, unknown>;
  }>("SELECT * FROM plugin_heartbeat WHERE id = 1");

  const row = rows[0];
  if (!row) return null;

  return {
    instanceId: row.instance_id,
    beatAt: new Date(row.beat_at),
    pluginVersion: row.plugin_version,
    protocolVersion: row.protocol_version,
    tps: row.tps,
    onlineCount: row.online_count,
    processorState: row.processor_state,
    queueDepth: row.queue_depth,
    warnings: row.warnings,
    runtime: row.runtime,
  };
}
