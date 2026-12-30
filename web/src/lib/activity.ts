import type { RecentActivity } from "./schema";

/**
 * Public activity feed mapping with a hard privacy guard (WEB-G-R3/R6, §G).
 *
 * The public_recent_activity view already excludes secrets, but this is defense in depth: before
 * mapping, assert the raw row carries no field whose name looks like a secret, so an accidental
 * view change that adds e.g. an email column fails loudly in tests and at runtime rather than
 * leaking. The mapper then whitelists exactly the public fields.
 */

const FORBIDDEN_SUBSTRINGS = [
  "email",
  "password",
  "hash",
  "token",
  "secret",
  "challenge",
  "reason",
  "command",
  "ip_address",
  "payment_transaction",
  "owed_account",
  "excluded_payer",
];

export interface PublicActivityItem {
  id: string;
  type: string;
  /** Null when masked: the amount would reveal a hidden balance. */
  amount: number | null;
  source: string | null;
  destination: string | null;
  /** Kill rows: the victim (the killer is the destination). */
  victim: string | null;
  refKind: string | null;
  at: string; // ISO-8601 UTC
}

/** Throws if the raw row contains any field whose name looks sensitive. */
export function assertNoForbiddenFields(raw: Record<string, unknown>): void {
  for (const key of Object.keys(raw)) {
    const lower = key.toLowerCase();
    if (FORBIDDEN_SUBSTRINGS.some((bad) => lower.includes(bad))) {
      throw new Error(`activity row contains a forbidden field: ${key}`);
    }
  }
}

/** Whitelist the public fields of a validated activity row. */
export function toPublicActivityItem(row: RecentActivity): PublicActivityItem {
  return {
    id: row.transaction_id,
    type: row.type,
    amount: row.amount_masked ? null : row.amount,
    source: row.source_username,
    destination: row.destination_username,
    victim: row.victim_username,
    refKind: row.ref_kind,
    at: row.created_at.toISOString(),
  };
}

/** Clamp a requested page size to the documented bounds (default 50, max 100). */
export function clampLimit(requested: number | undefined, fallback = 50, max = 100): number {
  if (requested == null || Number.isNaN(requested)) return fallback;
  return Math.min(Math.max(Math.trunc(requested), 1), max);
}

/** Clamp an offset to a non-negative integer. */
export function clampOffset(requested: number | undefined): number {
  if (requested == null || Number.isNaN(requested) || requested < 0) return 0;
  return Math.trunc(requested);
}
