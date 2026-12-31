import { createHash } from "node:crypto";

/** JSON with object keys sorted at every level, so equal values always serialise identically. */
export function canonicalJson(value: unknown): string {
  if (value === null || typeof value !== "object") return JSON.stringify(value ?? null);
  if (Array.isArray(value)) return `[${value.map(canonicalJson).join(",")}]`;
  const entries = Object.entries(value as Record<string, unknown>)
    .filter(([, v]) => v !== undefined)
    .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0));
  return `{${entries.map(([k, v]) => `${JSON.stringify(k)}:${canonicalJson(v)}`).join(",")}}`;
}

/**
 * Fingerprint of what a command asks for. Same idempotency key + same fingerprint = the same
 * request (a retry or double-click); same key + different fingerprint is refused as a conflict.
 */
export function payloadHash(
  type: string,
  version: number,
  payload: Record<string, unknown>,
  preconditions: Record<string, unknown> | null,
  reason: string | null,
): string {
  return createHash("sha256").update(canonicalJson({ type, version, payload, preconditions, reason })).digest("hex");
}
