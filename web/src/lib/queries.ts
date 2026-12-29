import "server-only";
import { query } from "./db";
import {
  killStandingSchema,
  parseRows,
  playerStandingSchema,
  recentActivitySchema,
  teamRosterRowSchema,
  teamStandingSchema,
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
    `SELECT team_id, team_slug, team_name, team_color, wealth, rank
       FROM public_team_standings
      ORDER BY rank, team_name`,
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
    `SELECT team_id, team_slug, team_name, team_color, wealth, rank
       FROM public_team_standings
      WHERE team_slug = $1 OR team_id::text = $1`,
    [keyOrId],
  );
  const team = parseRows(teamStandingSchema, standingRows)[0];
  if (!team) return null;
  return { team, roster: parseRows(teamRosterRowSchema, rosterRows) };
}

export interface PlayerDetail {
  player: PlayerStanding;
  kills: number;
  killRank: number | null;
  activity: RecentActivity[];
}

export async function getPlayerDetail(username: string): Promise<PlayerDetail | null> {
  const playerRows = await query(
    `SELECT account_id, username, team_id, team_slug, team_name, team_color, tier, balance, rank
       FROM public_player_standings
      WHERE username = $1`,
    [username],
  );
  const player = parseRows(playerStandingSchema, playerRows)[0];
  if (!player) return null;

  const killRows = await query(
    `SELECT account_id, username, team_id, team_slug, team_name, team_color, kills, rank
       FROM public_kill_standings
      WHERE username = $1`,
    [username],
  );
  const kill = parseRows(killStandingSchema, killRows)[0];

  const activityRows = await query(
    `SELECT transaction_id, type, amount, source_username, destination_username, ref_kind, created_at
       FROM public_recent_activity
      WHERE source_username = $1 OR destination_username = $1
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

export async function getPlayerIndex(): Promise<PlayerStanding[]> {
  // Reuse the standings ordering; the index lists every competitor.
  return getPlayerStandings();
}
