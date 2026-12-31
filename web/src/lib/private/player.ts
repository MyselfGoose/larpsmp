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
    balance: string;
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
     LEFT JOIN team_memberships tm ON tm.account_id = a.id
     LEFT JOIN teams t ON t.id = tm.team_id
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
    const rankRows = await appQuery<{ rank: string }>(
      `SELECT COUNT(*) + 1 AS rank FROM wallets
       WHERE balance > (SELECT COALESCE(balance, 0) FROM wallets WHERE account_id = $1)
         AND account_id IN (SELECT account_id FROM account_participation WHERE competitor = true)`,
      [accountId],
    );
    rank = parseInt(rankRows[0]?.rank ?? "0", 10);

    const twRows = await appQuery<{ wealth: string }>(
      `SELECT COALESCE(SUM(w.balance), 0) AS wealth
       FROM wallets w
       JOIN team_memberships tm ON tm.account_id = w.account_id
       WHERE tm.team_id = $1`,
      [r.team_id],
    );
    teamWealth = parseInt(twRows[0]?.wealth ?? "0", 10);

    if (teamWealth > 0) {
      contributionPercent = Math.round((parseInt(r.balance, 10) / teamWealth) * 100);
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
    balance: parseInt(r.balance, 10),
    balanceHidden: r.balance_hidden,
    rank,
    teamWealth,
    contributionPercent,
  };
}

export interface WalletEntry {
  id: string;
  type: string;
  amount: number;
  balanceBefore: number | null;
  balanceAfter: number | null;
  reason: string | null;
  createdAt: string;
}

export async function getWalletHistory(
  accountId: string,
  limit: number = 50,
  offset: number = 0,
): Promise<{ entries: WalletEntry[]; total: number }> {
  const countRows = await appQuery<{ cnt: string }>(
    `SELECT COUNT(*)::text AS cnt FROM wallet_transactions WHERE account_id = $1`,
    [accountId],
  );
  const total = parseInt(countRows[0]?.cnt ?? "0", 10);

  const rows = await appQuery<{
    id: string;
    type: string;
    amount: string;
    balance_before: string | null;
    balance_after: string | null;
    reason: string | null;
    created_at: string;
  }>(
    `SELECT id, type, amount, balance_before, balance_after, reason, created_at
     FROM wallet_transactions
     WHERE account_id = $1
     ORDER BY created_at DESC
     LIMIT $2 OFFSET $3`,
    [accountId, limit, offset],
  );

  return {
    entries: rows.map((r) => ({
      id: r.id,
      type: r.type,
      amount: parseInt(r.amount, 10),
      balanceBefore: r.balance_before ? parseInt(r.balance_before, 10) : null,
      balanceAfter: r.balance_after ? parseInt(r.balance_after, 10) : null,
      reason: r.reason,
      createdAt: r.created_at,
    })),
    total,
  };
}

export interface KillRecord {
  id: string;
  killerAccountId: string;
  killerUsername: string;
  victimAccountId: string;
  victimUsername: string;
  killerTeamName: string | null;
  victimTeamName: string | null;
  createdAt: string;
}

export async function getPlayerKills(accountId: string): Promise<{
  kills: KillRecord[];
  deaths: KillRecord[];
}> {
  const killRows = await appQuery<{
    id: string;
    killer_account_id: string;
    killer_username: string;
    victim_account_id: string;
    victim_username: string;
    killer_team_name: string | null;
    victim_team_name: string | null;
    created_at: string;
  }>(
    `SELECT ck.id, ck.killer_account_id,
       ka.username AS killer_username, ck.victim_account_id,
       va.username AS victim_username,
       kt.display_name AS killer_team_name, vt.display_name AS victim_team_name,
       ck.created_at
     FROM combat_kills ck
     JOIN accounts ka ON ka.id = ck.killer_account_id
     JOIN accounts va ON va.id = ck.victim_account_id
     LEFT JOIN team_memberships ktm ON ktm.account_id = ck.killer_account_id
     LEFT JOIN teams kt ON kt.id = ktm.team_id
     LEFT JOIN team_memberships vtm ON vtm.account_id = ck.victim_account_id
     LEFT JOIN teams vt ON vt.id = vtm.team_id
     WHERE ck.killer_account_id = $1 OR ck.victim_account_id = $1
     ORDER BY ck.created_at DESC`,
    [accountId],
  );

  const kills: KillRecord[] = [];
  const deaths: KillRecord[] = [];

  for (const r of killRows) {
    const record: KillRecord = {
      id: r.id,
      killerAccountId: r.killer_account_id,
      killerUsername: r.killer_username,
      victimAccountId: r.victim_account_id,
      victimUsername: r.victim_username,
      killerTeamName: r.killer_team_name,
      victimTeamName: r.victim_team_name,
      createdAt: r.created_at,
    };
    if (r.killer_account_id === accountId) {
      kills.push(record);
    } else {
      deaths.push(record);
    }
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
    balance: string;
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
      balance: visible ? parseInt(r.balance, 10) : null,
      balanceVisible: visible,
    };
  });
}
