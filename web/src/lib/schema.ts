import { z } from "zod";

/**
 * Zod schemas for the WEB-E `public_*` view rows. Every DB row is validated here before it
 * reaches the UI, so a schema drift surfaces as a clear boundary error instead of a render crash
 * or a silently wrong number. Column names mirror the integration contract (§6).
 */

const uuid = z.string().min(1);
// Whole dollars. Postgres serializes NUMERIC (e.g. SUM of bigints) as a string, so coerce at
// the boundary; coercion still rejects non-numeric text (-> NaN -> fails .int()), catching drift.
const money = z.coerce.number().int();
const rank = z.number().int().positive();

export const teamStandingSchema = z.object({
  team_id: uuid,
  team_slug: z.string(),
  team_name: z.string(),
  team_color: z.string(),
  wealth: money,
  rank,
});
export type TeamStanding = z.infer<typeof teamStandingSchema>;

export const playerStandingSchema = z.object({
  account_id: uuid,
  username: z.string(),
  team_id: uuid.nullable(),
  team_slug: z.string().nullable(),
  team_name: z.string().nullable(),
  team_color: z.string().nullable(),
  tier: z.number().int().nullable(),
  balance: money,
  rank,
});
export type PlayerStanding = z.infer<typeof playerStandingSchema>;

export const killStandingSchema = z.object({
  account_id: uuid,
  username: z.string(),
  team_id: uuid.nullable(),
  team_slug: z.string().nullable(),
  team_name: z.string().nullable(),
  team_color: z.string().nullable(),
  kills: z.number().int().nonnegative(),
  rank,
});
export type KillStanding = z.infer<typeof killStandingSchema>;

export const teamRosterRowSchema = z.object({
  team_id: uuid,
  team_slug: z.string(),
  team_name: z.string(),
  team_color: z.string(),
  username: z.string(),
  tier: z.number().int().nullable(),
  captain: z.boolean().nullable(),
  competitor: z.boolean(),
  spectator: z.boolean(),
  member_order: z.number().int(),
});
export type TeamRosterRow = z.infer<typeof teamRosterRowSchema>;

export const recentActivitySchema = z.object({
  transaction_id: uuid,
  type: z.string(),
  amount: money,
  source_username: z.string().nullable(),
  destination_username: z.string().nullable(),
  ref_kind: z.string().nullable(),
  created_at: z.coerce.date(),
});
export type RecentActivity = z.infer<typeof recentActivitySchema>;

/** Parse a batch of rows; throws a boundary error (logged server-side, never shown raw). */
export function parseRows<T>(schema: z.ZodType<T>, rows: unknown[]): T[] {
  return rows.map((row, index) => {
    const result = schema.safeParse(row);
    if (!result.success) {
      throw new Error(`public view row ${index} failed validation: ${result.error.message}`);
    }
    return result.data;
  });
}
