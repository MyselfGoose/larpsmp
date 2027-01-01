import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { CommandLog } from "@/components/ops/CommandLog";
import { OpsHead } from "@/components/ops/OpsHead";
import { RuntimePanel, ids, str } from "@/components/ops/RuntimePanel";
import { requireCapability } from "@/lib/dal";
import { competitionZone } from "@/lib/zone";
import { appQuery } from "@/lib/db-app";
import { getOpsStatus, listAccounts, listTeams, recentCommands } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Ace Hunt — Ops" };
export const dynamic = "force-dynamic";

export default async function AceHuntOpsPage() {
  await requireCapability("admin_elevated");
  const zone = await competitionZone();
  const [status, teams, accounts, log, deaths] = await Promise.all([
    getOpsStatus(), listTeams(), listAccounts(), recentCommands({ typePrefix: "acehunt.", limit: 10 }),
    appQuery<{ session_id: string; ace_username: string | null; ace_team_name: string | null; killer_username: string | null; hunt_scored: boolean; death_order: number | null; died_at: Date }>(
      `SELECT session_id, ace_username, ace_team_name, killer_username, hunt_scored, death_order, died_at FROM public_ace_hunt_results ORDER BY died_at DESC LIMIT 20`),
  ]);
  const h = status.pub.acehunt ?? {};
  const name = (id: string) => teams.find((t) => t.id === id)?.name ?? "Unknown";
  const teamOpts = teams.map((t) => ({ value: t.slug, label: t.name }));
  const competitors = accounts.filter((a) => a.participation === "COMPETITOR").map((a) => ({ value: a.username, label: `${a.username}${a.teamName ? ` (${a.teamName})` : ""}` }));
  const rv = "/ops/events/ace-hunt";
  return (
    <>
      <OpsHead title="Ace Hunt">Each team protects its ace and hunts another team’s. Set aces and pairings, then prep, begin and stop.</OpsHead>
      <div className="grid grid--2">
        <RuntimePanel title="Live state" online={status.online} active={h.active === true} idle="No Ace Hunt session."
          rows={[["Phase", str(h.phase)], ["Aces alive", ids(h.livingAceTeams).map(name).join(", ") || "None"], ["Fell in order", ids(h.deathOrderTeams).map(name).join(" → ") || "None yet"]]} />
        <section className="panel">
          <div className="panel__title">Run the hunt</div>
          <div className="controls">
            <CommandForm type="acehunt.prep" submitLabel="Prep" bare revalidate={rv} />
            <CommandForm type="acehunt.begin" submitLabel="Begin" bare revalidate={rv} confirm="The hunt starts for every team." />
            <CommandForm type="acehunt.stop" submitLabel="Stop" bare danger confirm="Ends the hunt now." revalidate={rv} />
            <CommandForm type="acehunt.cycle" submitLabel="Cycle pairings" bare revalidate={rv} />
            <CommandForm type="acehunt.reload" submitLabel="Reload config" bare revalidate={rv} />
          </div>
        </section>
      </div>
      <div className="grid grid--3" style={{ marginTop: 16 }}>
        <CommandForm type="acehunt.ace" title="Set a team’s ace" submitLabel="Set ace" revalidate={rv} fields={{ team: { options: teamOpts }, player: { options: competitors } }} />
        <CommandForm type="acehunt.ace_clear" title="Clear a team’s ace" submitLabel="Clear" revalidate={rv} fields={{ team: { options: teamOpts } }} />
        <CommandForm type="acehunt.hunt" title="Set a pairing" submitLabel="Set pairing" revalidate={rv} fields={{ hunterTeam: { label: "Hunter team", options: teamOpts }, targetTeam: { label: "Target team", options: teamOpts } }} />
      </div>
      <div className="grid grid--2" style={{ marginTop: 16 }}>
        <section className="panel">
          <div className="panel__title">Ace deaths</div>
          {deaths.length === 0 ? <p className="muted">None yet.</p> : <ul className="ledger">{deaths.map((d) => <li key={`${d.session_id}-${d.died_at}`}><span className="num">{d.death_order ?? "–"}</span><span>{d.ace_username ?? "Ace"} ({d.ace_team_name ?? "?"}){d.killer_username ? ` killed by ${d.killer_username}` : ""}</span><span>{d.hunt_scored ? <span className="chip chip--ok">Scored</span> : null}</span></li>)}</ul>}
        </section>
        <section className="panel"><div className="panel__title">Recent Ace Hunt commands</div><CommandLog rows={log} zone={zone} empty="No Ace Hunt commands yet." /></section>
      </div>
    </>
  );
}
