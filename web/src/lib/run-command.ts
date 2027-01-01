import "server-only";
import { randomUUID } from "node:crypto";
import { getCommand, submitCommand, type WebCommand } from "./commands";
import { findCommand, requiresStepUp, validatePayload, validateReason, TERMINAL_STATUSES } from "./command-manifest";
import { getSession, getSessionProof, type WebSession } from "./session";
import { getOpsStatus } from "./private/ops";

/** What a Server Action returns to the browser after submitting a command. */
export interface CommandView {
  ok: boolean;
  commandId?: string;
  status?: string;
  errorCode?: string | null;
  message?: string;
  result?: Record<string, unknown> | null;
}

const MFA_WINDOW_MS = 12 * 3600_000;
const STEP_UP_WINDOW_MS = 30 * 60_000;
const WAIT_MS = 6_000;

export function isElevated(session: WebSession): boolean {
  return !!session.mfaVerifiedAt && Date.now() - session.mfaVerifiedAt.getTime() < MFA_WINDOW_MS;
}

export function isSteppedUp(session: WebSession): boolean {
  return isElevated(session) && !!session.stepUpAt && Date.now() - session.stepUpAt.getTime() < STEP_UP_WINDOW_MS;
}

export interface RunOptions {
  type: string;
  payload?: Record<string, unknown>;
  reason?: string | null;
  secret?: Record<string, string>;
  /** Client-generated per form render, so a double submit or retry is the same command. */
  idempotencyKey?: string | null;
  /** Wait briefly for the plugin so most results show inline. */
  wait?: boolean;
}

/**
 * Validate against the shared manifest, check the capability early (the plugin re-checks
 * everything against live tables), submit with the session proof and wait briefly.
 */
export async function runCommand(opts: RunOptions): Promise<CommandView> {
  const session = await getSession();
  if (!session) return { ok: false, errorCode: "not_signed_in", message: "Sign in again." };
  const spec = findCommand(opts.type);
  if (!spec) return { ok: false, errorCode: "unsupported_command", message: "Unknown action." };

  const payload = validatePayload(spec, opts.payload ?? {});
  if (!payload.ok) return { ok: false, errorCode: "invalid_payload", message: payload.error };
  const reason = validateReason(spec, opts.reason);
  if (!reason.ok) return { ok: false, errorCode: "invalid_payload", message: reason.error };
  for (const key of Object.keys(opts.secret ?? {})) {
    if (!spec.secret?.includes(key)) return { ok: false, errorCode: "invalid_payload", message: "Unexpected field." };
  }

  switch (spec.cap) {
    case "self":
    case "captain":
      break;
    case "admin_unelevated":
      if (!session.isAdmin) return { ok: false, errorCode: "actor_not_authorized", message: "Admins only." };
      break;
    case "admin":
    case "operator":
      if (!session.isAdmin || (spec.cap === "operator" && !session.isOperator)) {
        return { ok: false, errorCode: "actor_not_authorized", message: "You do not have permission for this." };
      }
      if (!isElevated(session)) return { ok: false, errorCode: "mfa_required", message: "Verify your admin email code first." };
      if (requiresStepUp(spec, payload.payload) && !isSteppedUp(session)) {
        return { ok: false, errorCode: "step_up_required", message: "This action needs a fresh email code." };
      }
      break;
  }

  // Commands are only ever run by the plugin. With no recent heartbeat one would sit in the queue
  // and could run minutes later, unattended, after the admin has given up: refuse it up front.
  const plugin = await getOpsStatus().catch(() => null);
  if (plugin && !plugin.online) {
    return { ok: false, errorCode: "server_offline", message: session.isAdmin ? "The game server isn’t responding, so nothing was sent. Start the server (or wait for it to finish starting) and try again." : "The game server isn’t responding right now, so nothing was sent. Try again in a minute." };
  }

  const proof = await getSessionProof();
  if (!proof) return { ok: false, errorCode: "not_signed_in", message: "Sign in again." };
  const key = opts.idempotencyKey && /^[A-Za-z0-9-]{8,64}$/.test(opts.idempotencyKey)
    ? opts.idempotencyKey : randomUUID();

  let cmd: WebCommand;
  try {
    cmd = await submitCommand({
      type: opts.type,
      payload: payload.payload,
      reason: reason.reason ?? undefined,
      secretPayload: opts.secret,
      sessionProof: proof,
      idempotencyKey: key,
      actorAccountId: session.accountId,
      actorSessionId: session.id,
      requestedTtlSeconds: spec.ttl,
    });
  } catch (e) {
    const reused = e instanceof Error && e.message.includes("Idempotency key reused");
    return {
      ok: false,
      errorCode: reused ? "idempotency_conflict" : "submit_failed",
      message: reused ? "This form was already submitted with different values. Reload and try again."
        : "Could not reach the command queue. Nothing was changed.",
    };
  }

  if (opts.wait !== false) {
    const deadline = Date.now() + WAIT_MS;
    while (!TERMINAL_STATUSES.has(cmd.status) && Date.now() < deadline) {
      await new Promise((r) => setTimeout(r, 200));
      cmd = (await getCommand(cmd.id, session.accountId)) ?? cmd;
    }
  }
  return toView(cmd);
}

export function toView(cmd: WebCommand): CommandView {
  return {
    ok: cmd.status === "APPLIED",
    commandId: cmd.id,
    status: cmd.status,
    errorCode: cmd.errorCode,
    message: cmd.errorDetail ?? statusMessage(cmd.status),
    result: cmd.result,
  };
}

export function statusMessage(status: string): string {
  switch (status) {
    case "PENDING": return "Queued. Waiting for the server to pick it up.";
    case "PROCESSING": return "The server is running it.";
    case "APPLIED": return "Done.";
    case "EXPIRED": return "Not processed in time. Nothing was changed.";
    case "CANCELLED": return "Cancelled before it ran.";
    case "OUTCOME_UNKNOWN": return "The server stopped mid-way. Check the live state before retrying.";
    default: return status;
  }
}
