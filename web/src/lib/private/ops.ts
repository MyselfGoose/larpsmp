import "server-only";
import { appQuery } from "../db-app";
import { getHeartbeat } from "../commands";

export const STALE_AFTER_MS = 15_000;
export const ELEVATE_MS = 12 * 3600_000;

/** True when `at` is within `ms` of now. */
export function isFresh(at: Date | null, ms: number): boolean {
  return at != null && Date.now() - at.getTime() < ms;
}

/** Milliseconds of admin elevation left for a session (0 when not elevated). */
export function elevationLeftMs(mfaVerifiedAt: Date | null): number {
  return mfaVerifiedAt ? Math.max(0, ELEVATE_MS - (Date.now() - mfaVerifiedAt.getTime())) : 0;
}

export interface OpsStatus {
  online: boolean;
  stale: boolean;
  ageSeconds: number | null;
  processorState: string | null;
  tps: number | null;
  onlineCount: number;
  queueDepth: number;
  pluginVersion: string | null;
  warnings: string[];
  pub: Record<string, Record<string, unknown>>;
  intel: Record<string, Record<string, unknown>>;
  moneyFrozen: boolean;
}

export async function getOpsStatus(): Promise<OpsStatus> {
  const hb = await getHeartbeat();
  if (!hb) {
    return { online: false, stale: true, ageSeconds: null, processorState: null, tps: null, onlineCount: 0, queueDepth: 0, pluginVersion: null, warnings: [], pub: {}, intel: {}, moneyFrozen: false };
  }
  const ageMs = Date.now() - hb.beatAt.getTime();
  const rt = (hb.runtime ?? {}) as Record<string, unknown>;
  const pub = (rt.public ?? {}) as Record<string, unknown>;
  const obj = (v: unknown) => (v && typeof v === "object" && !Array.isArray(v) ? (v as Record<string, unknown>) : {});
  const pick = (o: Record<string, unknown>) => Object.fromEntries(Object.entries(o).filter(([, v]) => v && typeof v === "object" && !Array.isArray(v)).map(([k, v]) => [k, obj(v)]));
  return {
    online: ageMs < STALE_AFTER_MS,
    stale: ageMs >= STALE_AFTER_MS,
    ageSeconds: Math.max(0, Math.round(ageMs / 1000)),
    processorState: hb.processorState,
    tps: hb.tps,
    onlineCount: hb.onlineCount,
    queueDepth: hb.queueDepth,
    pluginVersion: hb.pluginVersion,
    warnings: Array.isArray(hb.warnings) ? hb.warnings.map(String) : [],
    pub: pick(pub),
    intel: pick(obj(rt.intel)),
    moneyFrozen: pub.moneyFrozen === true,
  };
}

export interface OpsAccount {
  id: string; username: string; emailVerified: boolean; participation: "COMPETITOR" | "SPECTATOR" | null;
  teamSlug: string | null; teamName: string | null; teamColor: string | null; tier: number | null; isCaptain: boolean;
  balance: number; isAdmin: boolean; isOperator: boolean; isHidden: boolean;
}

export async function listAccounts(): Promise<OpsAccount[]> {
  const rows = await appQuery<{
    id: string; username: string; email_verified: boolean; participation: "COMPETITOR" | "SPECTATOR" | null;
    team_slug: string | null; team_name: string | null; team_color: string | null; tier: number | null; is_captain: boolean;
    balance: number; is_admin: boolean; is_operator: boolean; is_hidden: boolean;
  }>(
    `SELECT a.id, a.username, a.email_verified,
            CASE WHEN ap.competitor THEN 'COMPETITOR' WHEN ap.spectator THEN 'SPECTATOR' END AS participation,
            t.slug AS team_slug, t.display_name AS team_name, t.color AS team_color, ct.tier,
            COALESCE(t.captain_account_id = a.id, false) AS is_captain,
            COALESCE(w.balance, 0)::bigint AS balance,
            EXISTS (SELECT 1 FROM account_plugin_admins pa WHERE pa.account_id = a.id) AS is_admin,
            EXISTS (SELECT 1 FROM account_server_operators so WHERE so.account_id = a.id) AS is_operator,
            hba.account_id IS NOT NULL AS is_hidden
       FROM accounts a
       LEFT JOIN account_participation ap ON ap.account_id = a.id
       LEFT JOIN team_memberships tm ON tm.account_id = a.id
       LEFT JOIN teams t ON t.id = tm.team_id AND t.archived_at IS NULL
       LEFT JOIN competitor_tiers ct ON ct.account_id = a.id
       LEFT JOIN wallets w ON w.account_id = a.id
       LEFT JOIN hidden_balance_accounts hba ON hba.account_id = a.id
      ORDER BY a.username`,
  );
  return rows.map((r) => ({
    id: r.id, username: r.username, emailVerified: r.email_verified, participation: r.participation,
    teamSlug: r.team_slug, teamName: r.team_name, teamColor: r.team_color, tier: r.tier == null ? null : Number(r.tier),
    isCaptain: r.is_captain, balance: Number(r.balance), isAdmin: r.is_admin, isOperator: r.is_operator, isHidden: r.is_hidden,
  }));
}

export interface OpsTeam { id: string; slug: string; name: string; color: string; captain: string | null; competitors: number; members: number; wealth: number }

export async function listTeams(): Promise<OpsTeam[]> {
  const rows = await appQuery<{ id: string; slug: string; name: string; color: string; captain: string | null; competitors: number; members: number; wealth: number }>(
    `SELECT t.id, t.slug, t.display_name AS name, t.color, ca.username AS captain,
            COUNT(tm.account_id) FILTER (WHERE ap.competitor)::int AS competitors,
            COUNT(tm.account_id)::int AS members,
            COALESCE(SUM(w.balance) FILTER (WHERE ap.competitor), 0)::bigint AS wealth
       FROM teams t
       LEFT JOIN accounts ca ON ca.id = t.captain_account_id
       LEFT JOIN team_memberships tm ON tm.team_id = t.id
       LEFT JOIN account_participation ap ON ap.account_id = tm.account_id
       LEFT JOIN wallets w ON w.account_id = tm.account_id
      WHERE t.archived_at IS NULL
      GROUP BY t.id, t.slug, t.display_name, t.color, ca.username, t.sort_order
      ORDER BY t.sort_order, t.display_name`,
  );
  return rows.map((r) => ({ ...r, wealth: Number(r.wealth) }));
}

export interface CommandRow { id: string; type: string; status: string; actor: string; submittedAt: Date; finishedAt: Date | null; errorCode: string | null; errorDetail: string | null; reason: string | null; payload: Record<string, unknown> }

export async function recentCommands(opts: { limit?: number; typePrefix?: string } = {}): Promise<CommandRow[]> {
  const rows = await appQuery<{ id: string; type: string; status: string; actor: string; submitted_at: Date; finished_at: Date | null; error_code: string | null; error_detail: string | null; reason: string | null; payload: Record<string, unknown> }>(
    `SELECT c.id, c.type, c.status, a.username AS actor, c.submitted_at, c.finished_at, c.error_code, c.error_detail, c.reason, c.payload
       FROM web_commands c JOIN accounts a ON a.id = c.actor_account_id
      WHERE ($1::text IS NULL OR c.type LIKE $1 || '%')
        AND c.type NOT LIKE 'auth.mfa.%'
      ORDER BY c.submitted_at DESC LIMIT $2`,
    [opts.typePrefix ?? null, Math.min(Math.max(opts.limit ?? 20, 1), 200)],
  );
  return rows.map((r) => ({ id: r.id, type: r.type, status: r.status, actor: r.actor, submittedAt: new Date(r.submitted_at), finishedAt: r.finished_at ? new Date(r.finished_at) : null, errorCode: r.error_code, errorDetail: r.error_detail, reason: r.reason, payload: r.payload ?? {} }));
}

export interface AuditRow { id: string; occurredAt: Date; origin: string; actor: string; action: string; targetKind: string | null; targetId: string | null; reason: string | null; outcome: string | null; commandId: string | null }

export async function listAudit(f: { origin?: string; actor?: string; action?: string; before?: Date; limit?: number }): Promise<AuditRow[]> {
  const rows = await appQuery<{ id: string; occurred_at: Date; origin: string; actor_label: string; action: string; target_kind: string | null; target_id: string | null; reason: string | null; outcome: string | null; command_id: string | null }>(
    `SELECT id, occurred_at, origin, actor_label, action, target_kind, target_id, reason, outcome, command_id
       FROM private_audit
      WHERE ($1::text IS NULL OR origin = $1)
        AND ($2::text IS NULL OR actor_label ILIKE $2)
        AND ($3::text IS NULL OR action ILIKE $3 || '%')
        AND ($4::timestamptz IS NULL OR occurred_at < $4)
      ORDER BY occurred_at DESC LIMIT $5`,
    [f.origin ?? null, f.actor ? f.actor.replace(/_/g, "\\_") : null, f.action ? f.action.replace(/_/g, "\\_") : null, f.before ?? null, Math.min(Math.max(f.limit ?? 100, 1), 500)],
  );
  return rows.map((r) => ({ id: r.id, occurredAt: new Date(r.occurred_at), origin: r.origin, actor: r.actor_label, action: r.action, targetKind: r.target_kind, targetId: r.target_id, reason: r.reason, outcome: r.outcome, commandId: r.command_id }));
}

export interface ScheduleRow { id: string; kind: string; label: string; startsAt: Date | null; endsAt: Date | null; notes: string }

export async function listSchedule(): Promise<ScheduleRow[]> {
  const rows = await appQuery<{ id: string; kind: string; label: string; starts_at: Date | null; ends_at: Date | null; notes: string | null }>(
    `SELECT id, kind, label, starts_at, ends_at, notes FROM competition_schedule ORDER BY starts_at NULLS LAST, label`,
  );
  return rows.map((r) => ({ id: r.id, kind: r.kind, label: r.label, startsAt: r.starts_at ? new Date(r.starts_at) : null, endsAt: r.ends_at ? new Date(r.ends_at) : null, notes: r.notes ?? "" }));
}

export interface CompetitionState { timezone: string; finalCutoffAt: Date | null; frozenAt: Date | null; resultsPublishedAt: Date | null }

export async function getCompetitionState(): Promise<CompetitionState> {
  const rows = await appQuery<{ timezone: string; final_cutoff_at: Date | null; frozen_at: Date | null; results_published_at: Date | null }>(
    `SELECT timezone, final_cutoff_at, frozen_at, results_published_at FROM competition_state WHERE id = 1`,
  );
  const r = rows[0];
  return { timezone: r?.timezone ?? "Europe/London", finalCutoffAt: r?.final_cutoff_at ? new Date(r.final_cutoff_at) : null, frozenAt: r?.frozen_at ? new Date(r.frozen_at) : null, resultsPublishedAt: r?.results_published_at ? new Date(r.results_published_at) : null };
}

export interface PolicyRow { key: string; value: string; updatedAt: Date; updatedBy: string | null }

/** Stored policy values (the plugin treats anything missing or invalid as the default). */
export async function listPolicy(): Promise<PolicyRow[]> {
  const rows = await appQuery<{ key: string; value: string; updated_at: Date; updated_by: string | null }>(
    `SELECT p.key, p.value, p.updated_at, a.username AS updated_by
     FROM platform_policy p LEFT JOIN accounts a ON a.id = p.updated_by ORDER BY p.key`,
  );
  return rows.map((r) => ({ key: r.key, value: r.value, updatedAt: new Date(r.updated_at), updatedBy: r.updated_by }));
}
