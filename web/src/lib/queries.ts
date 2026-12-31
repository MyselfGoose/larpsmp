import "server-only";
import { query } from "./db";
import { assertNoForbiddenFields } from "./activity";
import {
  aceHuntResultSchema,
  auctionLotSchema,
  captureHistorySchema,
  competitorProfileSchema,
  type CompetitorProfile,
  finaleLiveSchema,
  liveSchema,
  resultSchema,
  scheduleSchema,
  wealthPointSchema,
  type FinalResult,
  type Live,
  type ScheduleItem,
  type WealthPoint,
  type FinaleLive,
  gladiatorResultSchema,
  killStandingSchema,
  parseRows,
  playerStandingSchema,
  recentActivitySchema,
  teamRosterRowSchema,
  teamStandingSchema,
  type AceHuntResult,
  type AuctionLot,
  type CaptureHistory,
  type GladiatorResult,
  type KillStanding,
  type PlayerStanding,
  type RecentActivity,
  type TeamRosterRow,
  type TeamStanding,
} from "./schema";

/**
 * One query per page type, selecting tight column lists from the WEB-E views only.
 * All inputs are passed as bound parameters; no string interpolation into SQL.
 */

export async function getTeamStandings(): Promise<TeamStanding[]> {
  const rows = await query(
    `SELECT team_id, team_slug, team_name, team_color, wealth, rank, gap_to_leader
       FROM public_team_standings
      ORDER BY rank NULLS LAST, team_name`,
  );
  return parseRows(teamStandingSchema, rows);
}

export async function getPlayerStandings(limit?: number): Promise<PlayerStanding[]> {
  const rows = await query(
    `SELECT account_id, username, team_id, team_slug, team_name, team_color, tier, balance, rank
       FROM public_player_standings
      ORDER BY rank, username
      ${limit ? "LIMIT $1" : ""}`,
    limit ? [limit] : [],
  );
  return parseRows(playerStandingSchema, rows);
}

export async function getKillStandings(limit?: number): Promise<KillStanding[]> {
  const rows = await query(
    `SELECT account_id, username, team_id, team_slug, team_name, team_color, kills, rank
       FROM public_kill_standings
      ORDER BY rank, username
      ${limit ? "LIMIT $1" : ""}`,
    limit ? [limit] : [],
  );
  return parseRows(killStandingSchema, rows);
}

export interface TeamCard extends TeamStanding {
  member_count: number;
  competitor_count: number;
}

export async function getTeamCards(): Promise<TeamCard[]> {
  const standings = await getTeamStandings();
  const counts = await query<{ team_id: string; members: number; competitors: number }>(
    `SELECT team_id,
            COUNT(*)::int                                    AS members,
            COUNT(*) FILTER (WHERE competitor)::int          AS competitors
       FROM public_team_roster
      GROUP BY team_id`,
  );
  const byId = new Map(counts.map((c) => [c.team_id, c]));
  return standings.map((t) => {
    const c = byId.get(t.team_id);
    return {
      ...t,
      member_count: c?.members ?? 0,
      competitor_count: c?.competitors ?? 0,
    };
  });
}

export interface TeamDetail {
  team: TeamStanding;
  roster: TeamRosterRow[];
}

export async function getTeamDetail(keyOrId: string): Promise<TeamDetail | null> {
  const rosterRows = await query(
    `SELECT team_id, team_slug, team_name, team_color, username, tier, captain,
            competitor, spectator, member_order
       FROM public_team_roster
      WHERE team_slug = $1 OR team_id::text = $1
      ORDER BY member_order, username`,
    [keyOrId],
  );
  const standingRows = await query(
    `SELECT team_id, team_slug, team_name, team_color, wealth, rank, gap_to_leader
       FROM public_team_standings
      WHERE team_slug = $1 OR team_id::text = $1`,
    [keyOrId],
  );
  const team = parseRows(teamStandingSchema, standingRows)[0];
  if (!team) return null;
  return { team, roster: parseRows(teamRosterRowSchema, rosterRows) };
}

/**
 * Every competitor (hidden ones included) with their public balance and rank when visible.
 * Visible players come first by rank, then hidden players by name.
 */
const COMPETITOR_PROFILE_SQL = `SELECT c.account_id, c.username, c.team_id, c.team_slug, c.team_name, c.team_color,
          c.tier, c.balance_visible, s.balance, s.rank
     FROM public_competitors c
     LEFT JOIN public_player_standings s ON s.account_id = c.account_id`;

export interface PlayerDetail {
  player: CompetitorProfile;
  kills: number;
  killRank: number | null;
  activity: RecentActivity[];
}

export async function getPlayerDetail(username: string): Promise<PlayerDetail | null> {
  const playerRows = await query(`${COMPETITOR_PROFILE_SQL} WHERE c.username = $1`, [username]);
  const player = parseRows(competitorProfileSchema, playerRows)[0];
  if (!player) return null;

  const killRows = await query(
    `SELECT account_id, username, team_id, team_slug, team_name, team_color, kills, rank
       FROM public_kill_standings
      WHERE username = $1`,
    [username],
  );
  const kill = parseRows(killStandingSchema, killRows)[0];

  const activityRows = await query(
    `SELECT transaction_id, type, amount, source_username, destination_username, ref_kind, created_at,
            victim_username, amount_masked
       FROM public_recent_activity
      WHERE source_username = $1 OR destination_username = $1 OR victim_username = $1
      ORDER BY created_at DESC
      LIMIT 8`,
    [username],
  );

  return {
    player,
    kills: kill?.kills ?? 0,
    killRank: kill?.rank ?? null,
    activity: parseRows(recentActivitySchema, activityRows),
  };
}

export async function getPlayerIndex(): Promise<CompetitorProfile[]> {
  const rows = await query(
    `${COMPETITOR_PROFILE_SQL}
     ORDER BY s.rank ASC NULLS LAST, c.username ASC`,
  );
  return parseRows(competitorProfileSchema, rows);
}

// ---------------------------------------------------------------------------
// WEB-G event history
// ---------------------------------------------------------------------------

export async function getCaptureHistory(limit = 200): Promise<CaptureHistory[]> {
  const rows = await query(
    `SELECT day_key, point_id, capture_id, winning_team_id, winning_team_slug,
            winning_team_name, winning_team_color, completed_at
       FROM public_capture_history
      ORDER BY completed_at DESC
      LIMIT $1`,
    [limit],
  );
  return parseRows(captureHistorySchema, rows);
}

export async function getAceHuntResults(limit = 500): Promise<AceHuntResult[]> {
  const rows = await query(
    `SELECT session_id, session_phase, hunt_started_at, session_ended_at,
            ace_account_id, ace_username, ace_team_name, ace_team_color,
            killer_account_id, killer_username, killer_team_name, killer_team_color,
            hunt_scored, death_order, died_at
       FROM public_ace_hunt_results
      ORDER BY died_at DESC
      LIMIT $1`,
    [limit],
  );
  return parseRows(aceHuntResultSchema, rows);
}

export async function getGladiatorResults(limit = 500): Promise<GladiatorResult[]> {
  const rows = await query(
    `SELECT session_id, fight_id, fight_kind, bout_index,
            team_a_id, team_a_name, team_a_color,
            team_b_id, team_b_name, team_b_color,
            winning_team_id, winning_team_name, winning_team_color,
            status, started_at, ended_at
       FROM public_gladiator_results
      ORDER BY session_id, bout_index
      LIMIT $1`,
    [limit],
  );
  return parseRows(gladiatorResultSchema, rows);
}

export async function getAuctionLots(limit = 500): Promise<AuctionLot[]> {
  const rows = await query(
    `SELECT lot_id, session_id, lot_number, theme, status, high_bid, owed_amount,
            winner_account_id, winner_username, winner_team_slug, winner_team_name,
            winner_team_color, opened_at, closed_at, paid_at, delivered_at
       FROM public_auction_lots
      ORDER BY session_id, lot_number
      LIMIT $1`,
    [limit],
  );
  return parseRows(auctionLotSchema, rows);
}

/** The single active finale row, or null when no finale is running. */
export async function getFinaleLive(): Promise<FinaleLive | null> {
  const rows = await query(
    `SELECT session_id, phase, stage, paused, started_at, intermission_deadline,
            capture_point, capture_team_slug, capture_team_name, capture_team_color,
            capture_percent, egg_index, egg_state, egg_delivered_count,
            egg_carrier_username, egg_carry_deadline, spectator_usernames
       FROM public_finale_live`,
  );
  if (rows.length === 0) {
    return null;
  }
  return parseRows(finaleLiveSchema, [rows[0]])[0] ?? null;
}

export interface ActivityPage {
  rows: RecentActivity[];
  offset: number;
  limit: number;
  hasMore: boolean;
}

export async function getActivityFeed(offset = 0, limit = 50): Promise<ActivityPage> {
  // Fetch one extra row to detect whether a next page exists, without a COUNT.
  const raw = await query(
    `SELECT transaction_id, type, amount, source_username, destination_username,
            ref_kind, created_at, victim_username, amount_masked
       FROM public_recent_activity
      ORDER BY created_at DESC
      LIMIT $1 OFFSET $2`,
    [limit + 1, offset],
  );
  // Defense in depth: fail loudly if a forbidden field ever appears in the view output.
  for (const row of raw) {
    assertNoForbiddenFields(row);
  }
  const hasMore = raw.length > limit;
  const page = hasMore ? raw.slice(0, limit) : raw;
  return { rows: parseRows(recentActivitySchema, page), offset, limit, hasMore };
}

/** Live strip + competition state; null when the competition row is missing. */
export async function getLive(): Promise<Live | null> {
  const rows = await query(
    `SELECT beat_at, processor_state, runtime, timezone, final_cutoff_at, frozen_at, results_published_at
       FROM public_live`,
  );
  return parseRows(liveSchema, rows)[0] ?? null;
}

export async function getSchedule(): Promise<ScheduleItem[]> {
  const rows = await query(
    `SELECT id, kind, label, starts_at, ends_at, notes FROM public_schedule ORDER BY starts_at NULLS LAST, label`,
  );
  return parseRows(scheduleSchema, rows);
}

/** Team wealth history (empty while team totals are hidden). Thinned to at most ~400 points per team. */
export async function getWealthHistory(): Promise<WealthPoint[]> {
  const rows = await query(
    `WITH numbered AS (
        SELECT taken_at, team_id, team_slug, team_name, team_color, wealth,
               row_number() OVER (PARTITION BY team_id ORDER BY taken_at) AS n,
               count(*) OVER (PARTITION BY team_id) AS total
          FROM public_wealth_history)
     SELECT taken_at, team_id, team_slug, team_name, team_color, wealth
       FROM numbered
      WHERE total <= 400 OR n % CEIL(total / 400.0)::int = 0 OR n = total
      ORDER BY taken_at`,
  );
  return parseRows(wealthPointSchema, rows);
}

export async function getResults(): Promise<FinalResult[]> {
  const rows = await query(
    `SELECT version, team_id, team_slug, team_name, team_color, rank, wealth, tied, tiebreak_note,
            results_published_at
       FROM public_results ORDER BY rank, team_name`,
  );
  return parseRows(resultSchema, rows);
}
