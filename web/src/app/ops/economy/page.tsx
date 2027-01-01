import { OpsHead } from "@/components/ops/OpsHead";
import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { appQuery } from "@/lib/db-app";
import { CommandForm } from "@/components/CommandForm";
import { MoneyPanel, type MoneyRules } from "./MoneyPanel";
import { listPolicy } from "@/lib/private/ops";
import { POLICY_SETTINGS, effectiveValue } from "@/lib/policy-settings";

export const metadata: Metadata = { title: "Economy · Ops" };
export const dynamic = "force-dynamic";

async function load() {
  const [accounts, settings, hidden, overrides] = await Promise.all([
    appQuery<{ username: string; balance: number; team_name: string | null; competitor: boolean | null }>(
      `SELECT pa.username, COALESCE(w.balance, 0)::bigint AS balance, t.display_name AS team_name, pa.competitor
       FROM private_accounts pa
       JOIN wallets w ON w.account_id = pa.id
       LEFT JOIN teams t ON t.id = pa.team_id AND t.archived_at IS NULL
       ORDER BY w.balance DESC, pa.username`,
    ),
    appQuery<{ kill_money_global: boolean; team_totals_visible: boolean; player_balances_visible: boolean }>(
      "SELECT kill_money_global, team_totals_visible, player_balances_visible FROM economy_settings WHERE id = 1",
    ),
    appQuery<{ username: string }>(
      "SELECT a.username FROM hidden_balance_accounts h JOIN accounts a ON a.id = h.account_id ORDER BY a.username",
    ),
    appQuery<{ username: string; enabled: boolean }>(
      `SELECT a.username, o.enabled FROM economy_kill_money_player_overrides o JOIN accounts a ON a.id = o.account_id
       ORDER BY a.username`,
    ),
  ]);
  return { accounts, settings: settings[0] ?? null, hidden, overrides };
}

function Flag({ on, onLabel, offLabel }: { on: boolean | undefined; onLabel: string; offLabel: string }) {
  if (on === undefined) return <span className="flag">unknown</span>;
  return <span className={`flag ${on ? "flag--on" : "flag--off"}`}>{on ? onLabel : offLabel}</span>;
}

export default async function EconomyPage({ searchParams }: { searchParams: Promise<{ player?: string }> }) {
  const session = await requireCapability("admin");
  const { player: initialPlayer } = await searchParams;
  const [{ accounts, settings, hidden, overrides }, stored] = await Promise.all([load(), listPolicy()]);
  const policy = (key: string) => effectiveValue(POLICY_SETTINGS.find((x) => x.key === key)!, stored.find((r) => r.key === key)?.value);
  const me = accounts.find((a) => a.username.toLowerCase() === session.username.toLowerCase());
  const rules: MoneyRules = {
    selfMoney: policy("admin.self.money") as MoneyRules["selfMoney"],
    teamMoney: policy("admin.team.money") as MoneyRules["teamMoney"],
    stepUpOver: Number(policy("admin.money.step_up_over")),
    windowMinutes: Number(policy("admin.money.window_minutes")),
    windowStepUpOver: Number(policy("admin.money.window_step_up_over")),
    selfTeam: me?.competitor ? me.team_name : null,
  };
  const total = accounts.reduce((sum, a) => sum + a.balance, 0);
  const players = accounts.map((a) => ({ value: a.username, label: a.username }));

  return (
    <>
      <OpsHead title="Economy">Every change goes through the plugin&apos;s money service and lands in the ledger and the audit log. Visibility applies in-game and on the public site alike.</OpsHead>

      <div className="grid grid--2">
        <section className="panel">
          <h2 className="panel__title">Adjust a balance</h2>
          <MoneyPanel initialPlayer={initialPlayer} self={session.username} rules={rules} accounts={accounts.map((a) => ({ username: a.username, balance: a.balance, teamName: a.team_name }))} />
        </section>

        <section className="panel">
          <h2 className="panel__title">Current settings</h2>
          <dl className="kv">
            <div><dt>Kill money</dt><dd><Flag on={settings?.kill_money_global} onLabel="On" offLabel="Off" /></dd></div>
            <div><dt>Team totals</dt><dd><Flag on={settings?.team_totals_visible} onLabel="Shown" offLabel="Hidden" /></dd></div>
            <div><dt>Player balances</dt><dd><Flag on={settings?.player_balances_visible} onLabel="Shown" offLabel="Hidden" /></dd></div>
            <div><dt>Hidden players</dt><dd>{hidden.length ? hidden.map((h) => h.username).join(", ") : "None"}</dd></div>
            <div><dt>Kill-money overrides</dt><dd>{overrides.length ? overrides.map((o) => `${o.username} ${o.enabled ? "on" : "off"}`).join(", ") : "None"}</dd></div>
          </dl>
        </section>
      </div>

      <section className="panel" style={{ marginTop: 16 }}>
        <h2 className="panel__title">Balances <span className="panel__meta">${total.toLocaleString()} total</span></h2>
        <div className="table-wrap" tabIndex={0}>
          <table className="data-table">
            <thead><tr><th>Player</th><th>Team</th><th>Role</th><th className="num">Balance</th></tr></thead>
            <tbody>
              {accounts.map((a) => (
                <tr key={a.username}>
                  <td>{a.username}</td>
                  <td>{a.team_name ?? "—"}</td>
                  <td>{a.competitor ? "Competitor" : "—"}</td>
                  <td className="num">${a.balance.toLocaleString()}</td>
                </tr>
              ))}
              {accounts.length === 0 && <tr><td colSpan={4} className="empty">No wallets yet. Players get one when they first join the server.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>

      <section className="panel">
        <h2 className="panel__title">Kill money and rewards</h2>
        <div className="grid grid--3">
          <CommandForm compact type="killmoney.global" title="Kill money (global)" description="Master switch: whether a kill moves money between players." submitLabel="Apply" fields={{ state: { label: "State" } }} revalidate="/ops/economy" />
          <CommandForm compact type="killmoney.player" title="Per-player override" description="Force kill money on or off for one player, whatever the global setting is." submitLabel="Apply override" fields={{ player: { options: players } }} revalidate="/ops/economy" />
          <CommandForm compact type="killreward.set" title="Kill reward by victim tier" description="What a kill pays, by the victim’s tier." submitLabel="Set reward" revalidate="/ops/economy" fields={{ tier: { label: "Victim tier (1-4)" }, amount: { label: "Reward ($)" } }} />
          <CommandForm compact type="killmoney.event" title="Event kill money" description="Switch kill money for one event only." submitLabel="Apply to event" revalidate="/ops/economy" fields={{ eventId: { label: "Event id", placeholder: "e.g. gladiators" } }} />
          <CommandForm compact type="killmoney.event_player" title="Event participant" description="Add or remove a player from an event’s kill-money pool." submitLabel="Update participant" revalidate="/ops/economy" fields={{ eventId: { label: "Event id" }, player: { options: players } }} />
        </div>
      </section>

      <section className="panel">
        <h2 className="panel__title">Public visibility</h2>
        <div className="grid grid--3">
          <CommandForm compact type="visibility.teamtotals" title="Team totals" description="Show or hide team wealth on the public site and in-game. While the policy “Hiding team totals also hides player balances” is on (the default), player balances and money amounts in the public feed are hidden with it, so visitors cannot add them up." submitLabel="Apply" confirm="This changes what every visitor sees, straight away." revalidate="/ops/economy" />
          <CommandForm compact type="visibility.allplayers" title="All player balances" description="Show or hide every player’s balance publicly." submitLabel="Apply" confirm="This changes what every visitor sees, straight away." revalidate="/ops/economy" />
          <CommandForm compact type="visibility.player" title="One player" description="Hide or show a single player’s balance. While team totals are visible, it can be worked out from the total minus the teammates." submitLabel="Apply" fields={{ player: { options: players } }} revalidate="/ops/economy" />
        </div>
      </section>
    </>
  );
}
