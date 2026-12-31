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
  // V030: NULL while `/larp visibility teamtotals hide` is on (same as the in-game sidebar).
  wealth: money.nullable(),
  rank: rank.nullable(),
  gap_to_leader: money.nullable(),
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

// V026 competitor directory: every competitor, no balances. balance_visible says whether the
// in-game visibility rules allow public_player_standings to carry this player's balance.
export const competitorSchema = z.object({
  account_id: uuid,
  username: z.string(),
  team_id: uuid.nullable(),
  team_slug: z.string().nullable(),
  team_name: z.string().nullable(),
  team_color: z.string().nullable(),
  tier: z.number().int().nullable(),
  balance_visible: z.boolean(),
});

/** A competitor with their public balance and rank, both null when the balance is hidden. */
export const competitorProfileSchema = competitorSchema.extend({
  balance: money.nullable(),
  rank: rank.nullable(),
});
export type CompetitorProfile = z.infer<typeof competitorProfileSchema>;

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
  // NULL when the amount would reveal a hidden balance (V026 masking).
  amount: money.nullable(),
  source_username: z.string().nullable(),
  destination_username: z.string().nullable(),
  ref_kind: z.string().nullable(),
  created_at: z.coerce.date(),
  victim_username: z.string().nullable(),
  amount_masked: z.boolean(),
});
export type RecentActivity = z.infer<typeof recentActivitySchema>;

const timestamp = z.coerce.date();
const timestampNullable = z.coerce.date().nullable();

export const captureHistorySchema = z.object({
  day_key: z.string(),
  point_id: z.string(),
  capture_id: uuid,
  winning_team_id: uuid.nullable(),
  winning_team_slug: z.string().nullable(),
  winning_team_name: z.string().nullable(),
  winning_team_color: z.string().nullable(),
  completed_at: timestamp,
});
export type CaptureHistory = z.infer<typeof captureHistorySchema>;

export const aceHuntResultSchema = z.object({
  session_id: uuid,
  session_phase: z.string(),
  hunt_started_at: timestampNullable,
  session_ended_at: timestampNullable,
  ace_account_id: uuid.nullable(),
  ace_username: z.string().nullable(),
  ace_team_name: z.string().nullable(),
  ace_team_color: z.string().nullable(),
  killer_account_id: uuid.nullable(),
  killer_username: z.string().nullable(),
  killer_team_name: z.string().nullable(),
  killer_team_color: z.string().nullable(),
  hunt_scored: z.boolean(),
  death_order: z.number().int().nullable(),
  died_at: timestamp,
});
export type AceHuntResult = z.infer<typeof aceHuntResultSchema>;

export const gladiatorResultSchema = z.object({
  session_id: uuid,
  fight_id: uuid,
  fight_kind: z.string(),
  bout_index: z.number().int(),
  team_a_id: uuid.nullable(),
  team_a_name: z.string().nullable(),
  team_a_color: z.string().nullable(),
  team_b_id: uuid.nullable(),
  team_b_name: z.string().nullable(),
  team_b_color: z.string().nullable(),
  winning_team_id: uuid.nullable(),
  winning_team_name: z.string().nullable(),
  winning_team_color: z.string().nullable(),
  status: z.string(),
  started_at: timestampNullable,
  ended_at: timestampNullable,
});
export type GladiatorResult = z.infer<typeof gladiatorResultSchema>;

export const auctionLotSchema = z.object({
  lot_id: uuid,
  session_id: uuid,
  lot_number: z.number().int(),
  theme: z.string().nullable(),
  status: z.string(),
  high_bid: money.nullable(),
  owed_amount: money.nullable(),
  winner_account_id: uuid.nullable(),
  winner_username: z.string().nullable(),
  winner_team_slug: z.string().nullable(),
  winner_team_name: z.string().nullable(),
  winner_team_color: z.string().nullable(),
  opened_at: timestampNullable,
  closed_at: timestampNullable,
  paid_at: timestampNullable,
  delivered_at: timestampNullable,
});
export type AuctionLot = z.infer<typeof auctionLotSchema>;

// WEB-H public finale live view. Enums are kept as plain strings so an unknown phase/egg-state
// from a newer plugin tolerates rather than crashes the page (WEB-H §D).
export const finaleLiveSchema = z.object({
  session_id: uuid,
  phase: z.string(),
  stage: z.coerce.number().int(),
  paused: z.boolean(),
  started_at: timestampNullable,
  intermission_deadline: timestampNullable,
  capture_point: z.coerce.number().int().nullable(),
  capture_team_slug: z.string().nullable(),
  capture_team_name: z.string().nullable(),
  capture_team_color: z.string().nullable(),
  capture_percent: z.coerce.number().int().nullable(),
  egg_index: z.coerce.number().int().nullable(),
  egg_state: z.string().nullable(),
  egg_delivered_count: z.coerce.number().int(),
  egg_carrier_username: z.string().nullable(),
  egg_carry_deadline: timestampNullable,
  spectator_usernames: z.array(z.string()),
});
export type FinaleLive = z.infer<typeof finaleLiveSchema>;

// V030 live strip: plugin heartbeat runtime.public + competition state (one row).
export const liveSchema = z.object({
  beat_at: timestampNullable,
  processor_state: z.string().nullable(),
  runtime: z.record(z.string(), z.unknown()),
  timezone: z.string(),
  final_cutoff_at: timestampNullable,
  frozen_at: timestampNullable,
  results_published_at: timestampNullable,
});
export type Live = z.infer<typeof liveSchema>;

export const scheduleSchema = z.object({
  id: uuid,
  kind: z.string(),
  label: z.string(),
  starts_at: timestampNullable,
  ends_at: timestampNullable,
  notes: z.string().nullable(),
});
export type ScheduleItem = z.infer<typeof scheduleSchema>;

export const wealthPointSchema = z.object({
  taken_at: timestamp,
  team_id: uuid,
  team_slug: z.string(),
  team_name: z.string(),
  team_color: z.string(),
  wealth: money,
});
export type WealthPoint = z.infer<typeof wealthPointSchema>;

export const resultSchema = z.object({
  version: z.number().int(),
  team_id: uuid,
  team_slug: z.string(),
  team_name: z.string(),
  team_color: z.string(),
  rank,
  wealth: money,
  tied: z.boolean(),
  tiebreak_note: z.string().nullable(),
  results_published_at: timestamp,
});
export type FinalResult = z.infer<typeof resultSchema>;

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
