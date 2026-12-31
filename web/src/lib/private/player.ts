import { walletDelta } from "@/lib/wallet-labels";
import "server-only";
import { appQuery } from "../db-app";

export interface PlayerProfile {
  accountId: string;
  username: string;
  teamId: string | null;
  teamName: string | null;
  teamColorHex: string | null;
  tier: string | null;
  isCaptain: boolean;
  participation: string | null;
  balance: number;
  balanceHidden: boolean;
  rank: number | null;
  teamWealth: number | null;
  contributionPercent: number | null;
}

export async function getPlayerProfile(accountId: string): Promise<PlayerProfile | null> {
  const rows = await appQuery<{
    account_id: string;
    username: string;
    team_id: string | null;
    team_name: string | null;
    team_color_hex: string | null;
    tier: string | null;
    is_captain: boolean;
    participation: string | null;
    balance: number | string;
    balance_hidden: boolean;
  }>(
    `SELECT
       a.id AS account_id,
       a.username,
       tm.team_id,
       t.display_name AS team_name,
       t.color AS team_color_hex,
       ct.tier::text AS tier,
       COALESCE(t.captain_account_id = a.id, false) AS is_captain,
       CASE WHEN ap.competitor THEN 'COMPETITOR' WHEN ap.spectator THEN 'SPECTATOR' ELSE NULL END AS participation,
       COALESCE(w.balance, 0) AS balance,
       COALESCE(hba.account_id IS NOT NULL, false) AS balance_hidden
     FROM accounts a
     LEFT JOIN account_participation ap ON ap.account_id = a.id
     LEFT JOIN team_memberships tm ON tm.account_id = a.id AND EXISTS (SELECT 1 FROM teams x WHERE x.id = tm.team_id AND x.archived_at IS NULL)
     LEFT JOIN teams t ON t.id = tm.team_id AND t.archived_at IS NULL
     LEFT JOIN competitor_tiers ct ON ct.account_id = a.id
     LEFT JOIN wallets w ON w.account_id = a.id
     LEFT JOIN hidden_balance_accounts hba ON hba.account_id = a.id
     WHERE a.id = $1`,
    [accountId],
  );

  if (rows.length === 0) return null;
  const r = rows[0]!;

  let rank: number | null = null;
  let teamWealth: number | null = null;
  let contributionPercent: number | null = null;

  if (r.team_id) {
    // Rank and team wealth follow the same visibility rules as the in-game sidebar and the
    // public site: hidden balances have no public rank, hidden team totals stay hidden here too.
    const rankRows = await appQuery<{ rank: number }>(
      `SELECT rank FROM public_player_standings WHERE account_id = $1`,
      [accountId],
    );
    rank = rankRows[0]?.rank != null ? Number(rankRows[0].rank) : null;

    const twRows = await appQuery<{ wealth: number | null }>(
      `SELECT wealth FROM public_team_standings WHERE team_id = $1`,
      [r.team_id],
    );
    teamWealth = twRows[0]?.wealth != null ? Number(twRows[0].wealth) : null;

    if (teamWealth != null && teamWealth > 0 && r.participation === "COMPETITOR") {
      contributionPercent = Math.round((Number(r.balance) / teamWealth) * 100);
    }
  }

  return {
    accountId: r.account_id,
    username: r.username,
    teamId: r.team_id,
    teamName: r.team_name,
    teamColorHex: r.team_color_hex,
    tier: r.tier,
    isCaptain: r.is_captain,
    participation: r.participation,
    balance: Number(r.balance),
    balanceHidden: r.balance_hidden,
    rank,
    teamWealth,
    contributionPercent,
  };
}

export interface WalletEntry {
  id: string;
  type: string;
  /** Signed from this player's point of view: positive = money in. */
  delta: number;
  balanceAfter: number | null;
  reason: string | null;
  counterparty: string | null;
  createdAt: string;
}

/** The player's own ledger (successful rows only), newest first. */
export async function getWalletHistory(
  accountId: string,
  limit: number = 50,
  offset: number = 0,
): Promise<{ entries: WalletEntry[]; total: number }> {
  const countRows = await appQuery<{ cnt: number }>(
    `SELECT COUNT(*)::int AS cnt FROM wallet_transactions
     WHERE status = 'SUCCESS' AND (source_account_id = $1 OR destination_account_id = $1)`,
    [accountId],
  );
  const total = countRows[0]?.cnt ?? 0;

  const rows = await appQuery<{
    id: string;
    type: string;
    amount: number;
    is_out: boolean;
    single: boolean;
    balance_before: number | null;
    balance_after: number | null;
    reason: string;
    counterparty: string | null;
    created_at: string;
  }>(
    `SELECT wt.id, wt.type, wt.amount,
            (wt.source_account_id = $1) AS is_out,
            (wt.destination_account_id IS NULL) AS single,
            CASE WHEN wt.source_account_id = $1 THEN wt.source_balance_before ELSE wt.destination_balance_before END AS balance_before,
            CASE WHEN wt.source_account_id = $1 THEN wt.source_balance_after ELSE wt.destination_balance_after END AS balance_after,
            wt.reason,
            CASE WHEN wt.source_account_id = $1 THEN da.username ELSE sa.username END AS counterparty,
            wt.created_at
     FROM wallet_transactions wt
     LEFT JOIN accounts sa ON sa.id = wt.source_account_id
     LEFT JOIN accounts da ON da.id = wt.destination_account_id
     WHERE wt.status = 'SUCCESS' AND (wt.source_account_id = $1 OR wt.destination_account_id = $1)
     ORDER BY wt.created_at DESC, wt.id
     LIMIT $2 OFFSET $3`,
    [accountId, limit, offset],
  );

  return {
    entries: rows.map((r) => ({
      id: r.id,
      type: r.type,
      // Single-wallet rows (ADD/REMOVE/SET/STARTING_BALANCE) store the wallet as the source, so the
      // direction comes from the wallet's own before/after balances, not from which side it is on.
      delta: walletDelta(r),
      balanceAfter: r.balance_after,
      reason: r.reason || null,
      counterparty: r.counterparty,
      createdAt: r.created_at,
    })),
    total,
  };
}

export interface KillRecord {
  id: string;
  killerUsername: string;
  victimUsername: string;
  otherTeamName: string | null;
  cause: string;
  eventKill: boolean;
  friendlyFire: boolean;
  createdAt: string;
}

export async function getPlayerKills(accountId: string): Promise<{
  kills: KillRecord[];
  deaths: KillRecord[];
}> {
  const rows = await appQuery<{
    death_id: string;
    killer_account_id: string;
    killer_username: string;
    victim_username: string;
    other_team_name: string | null;
    cause: string;
    event_kill: boolean;
    friendly_fire: boolean;
    created_at: string;
  }>(
    `SELECT ck.death_id, ck.killer_account_id,
            ka.username AS killer_username, va.username AS victim_username,
            ot.display_name AS other_team_name,
            ck.cause, ck.event_kill, ck.friendly_fire, ck.created_at
     FROM combat_kills ck
     JOIN accounts ka ON ka.id = ck.killer_account_id
     JOIN accounts va ON va.id = ck.victim_account_id
     LEFT JOIN team_memberships otm
       ON otm.account_id = CASE WHEN ck.killer_account_id = $1 THEN ck.victim_account_id ELSE ck.killer_account_id END
     LEFT JOIN teams ot ON ot.id = otm.team_id AND ot.archived_at IS NULL
     WHERE ck.killer_account_id = $1 OR ck.victim_account_id = $1
     ORDER BY ck.created_at DESC
     LIMIT 200`,
    [accountId],
  );

  const kills: KillRecord[] = [];
  const deaths: KillRecord[] = [];
  for (const r of rows) {
    const record: KillRecord = {
      id: r.death_id,
      killerUsername: r.killer_username,
      victimUsername: r.victim_username,
      otherTeamName: r.other_team_name,
      cause: r.cause,
      eventKill: r.event_kill,
      friendlyFire: r.friendly_fire,
      createdAt: r.created_at,
    };
    (r.killer_account_id === accountId ? kills : deaths).push(record);
  }
  return { kills, deaths };
}

export interface TeamRosterMember {
  accountId: string;
  username: string;
  tier: string | null;
  isCaptain: boolean;
  balance: number | null;
  balanceVisible: boolean;
}

export async function getTeamRoster(
  teamId: string,
  viewerAccountId: string,
): Promise<TeamRosterMember[]> {
  const settingsRows = await appQuery<{ player_balances_visible: boolean }>(
    `SELECT player_balances_visible FROM economy_settings LIMIT 1`,
    [],
  );
  const globalVisible = settingsRows[0]?.player_balances_visible ?? true;

  const rows = await appQuery<{
    account_id: string;
    username: string;
    tier: string | null;
    is_captain: boolean;
    balance: number | string;
    is_hidden: boolean;
  }>(
    `SELECT
       a.id AS account_id,
       a.username,
       ct.tier::text AS tier,
       COALESCE(t.captain_account_id = a.id, false) AS is_captain,
       COALESCE(w.balance, 0) AS balance,
       COALESCE(hba.account_id IS NOT NULL, false) AS is_hidden
     FROM team_memberships tm
     JOIN accounts a ON a.id = tm.account_id
     JOIN teams t ON t.id = tm.team_id
     LEFT JOIN competitor_tiers ct ON ct.account_id = tm.account_id
     LEFT JOIN wallets w ON w.account_id = tm.account_id
     LEFT JOIN hidden_balance_accounts hba ON hba.account_id = tm.account_id
     WHERE tm.team_id = $1
     ORDER BY ct.tier NULLS LAST, a.username`,
    [teamId],
  );

  return rows.map((r) => {
    const isSelf = r.account_id === viewerAccountId;
    const visible = isSelf || (globalVisible && !r.is_hidden);
    return {
      accountId: r.account_id,
      username: r.username,
      tier: r.tier,
      isCaptain: r.is_captain,
      balance: visible ? Number(r.balance) : null,
      balanceVisible: visible,
    };
  });
}

export interface AuctionRepState {
  /** Open (SETUP/ACTIVE) auction session, if any. */
  sessionOpen: boolean;
  /** Bidders lock once the first lot opens. */
  locked: boolean;
  rep: string | null;
  candidates: string[];
}

/** The team's auction bidder for the current session, and who the captain may pick. */
export async function getAuctionRep(teamId: string): Promise<AuctionRepState> {
  const sessions = await appQuery<{ session_id: string; locked: boolean }>(
    `SELECT s.session_id,
            EXISTS (SELECT 1 FROM public_auction_lots l WHERE l.session_id = s.session_id AND l.opened_at IS NOT NULL) AS locked
       FROM auction_sessions s
      WHERE s.status IN ('SETUP', 'ACTIVE')
      ORDER BY s.started_at DESC LIMIT 1`,
    [],
  );
  const candidates = await appQuery<{ username: string }>(
    `SELECT a.username FROM team_memberships tm
       JOIN accounts a ON a.id = tm.account_id
       JOIN account_participation p ON p.account_id = tm.account_id AND p.competitor
      WHERE tm.team_id = $1 ORDER BY a.username`,
    [teamId],
  );
  const session = sessions[0];
  let rep: string | null = null;
  if (session) {
    const reps = await appQuery<{ username: string }>(
      `SELECT a.username FROM auction_representatives r JOIN accounts a ON a.id = r.account_id
        WHERE r.session_id = $1 AND r.team_id = $2 ORDER BY r.registered_at DESC LIMIT 1`,
      [session.session_id, teamId],
    );
    rep = reps[0]?.username ?? null;
  }
  return { sessionOpen: !!session, locked: session?.locked ?? false, rep, candidates: candidates.map((c) => c.username) };
}
