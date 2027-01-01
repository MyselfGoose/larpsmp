import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { CommandLog } from "@/components/ops/CommandLog";
import { OpsHead } from "@/components/ops/OpsHead";
import { RuntimePanel, str } from "@/components/ops/RuntimePanel";
import { requireCapability } from "@/lib/dal";
import { competitionZone } from "@/lib/zone";
import { appQuery } from "@/lib/db-app";
import { getOpsStatus, listAccounts, listTeams, recentCommands } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Gladiators — Ops" };
export const dynamic = "force-dynamic";

export default async function GladiatorOpsPage() {
  await requireCapability("admin_elevated");
  const zone = await competitionZone();
  const [status, teams, accounts, log, fights] = await Promise.all([
    getOpsStatus(), listTeams(), listAccounts(), recentCommands({ typePrefix: "gladiators.", limit: 10 }),
    appQuery<{ fight_id: string; bout_index: number; fight_kind: string; team_a_name: string | null; team_b_name: string | null; winning_team_name: string | null; status: string }>(
      `SELECT fight_id, bout_index, fight_kind, team_a_name, team_b_name, winning_team_name, status FROM public_gladiator_results
        WHERE session_id = (SELECT session_id FROM public_gladiator_results ORDER BY started_at DESC NULLS LAST LIMIT 1) ORDER BY bout_index`),
  ]);
  const g = status.pub.gladiators ?? {};
  const teamOpts = teams.map((t) => ({ value: t.slug, label: t.name }));
  const players = accounts.filter((a) => a.participation === "COMPETITOR").map((a) => ({ value: a.username, label: `${a.username}${a.teamName ? ` (${a.teamName})` : ""}` }));
  const rv = "/ops/events/gladiator";
  return (
    <>
      <OpsHead title="Gladiators">Set each team’s three fighters, open the event, then run bouts one at a time. The payout runs once, after the last bout.</OpsHead>
      <div className="grid grid--2">
        <RuntimePanel title="Live state" online={status.online} active={g.active === true} idle="Gladiators isn’t open."
          rows={[["Phase", str(g.phase)], ["Bout", typeof g.scheduleIndex === "number" && typeof g.scheduleLength === "number" ? `${Math.min(g.scheduleIndex + 1, g.scheduleLength)} of ${g.scheduleLength}` : null], ["Fight on", g.fightActive === true ? "Yes" : "No"], ["Fights recorded", g.fightsRecorded as number], ["Payout", g.payoutCompleted === true ? "Paid" : "Not yet"]]} />
        <section className="panel">
          <div className="panel__title">Run the event</div>
          <div className="controls">
            <CommandForm type="gladiators.open" submitLabel="Open" bare revalidate={rv} />
            <CommandForm type="gladiators.fight" submitLabel="Bout" bare revalidate={rv} fields={{ action: { options: [{ value: "start", label: "Start bout" }, { value: "skip", label: "Skip bout" }, { value: "cancel", label: "Cancel bout" }] } }} />
            <CommandForm type="gladiators.barriers" submitLabel="Barriers" bare revalidate={rv} fields={{ action: { options: [{ value: "fill", label: "Raise" }, { value: "clear", label: "Lower" }] } }} />
            <CommandForm type="gladiators.payout" submitLabel="Pay out" bare revalidate={rv} confirm="Pays the gladiator rewards. Runs once per session." />
            <CommandForm type="gladiators.stop" submitLabel="Stop" bare danger confirm="Ends Gladiators now." revalidate={rv} />
            <CommandForm type="gladiators.reload" submitLabel="Reload config" bare revalidate={rv} />
          </div>
          <div style={{ marginTop: 12 }}><CommandForm type="gladiators.winner" title="Declare bout winner" submitLabel="Declare" compact revalidate={rv} fields={{ team: { options: teamOpts } }} /></div>
        </section>
      </div>
      <div className="grid grid--3" style={{ marginTop: 16 }}>
        <CommandForm type="gladiators.lineup" title="Set lineup" submitLabel="Save lineup" revalidate={rv} fields={{ team: { options: teamOpts }, p1: { label: "Fighter 1", options: players }, p2: { label: "Fighter 2", options: players }, p3: { label: "Fighter 3", options: players } }} />
        <CommandForm type="gladiators.lineup_clear" title="Clear lineup" submitLabel="Clear" revalidate={rv} fields={{ team: { options: teamOpts } }} />
        <CommandForm type="gladiators.quota" title="Fight quota" submitLabel="Set quota" revalidate={rv} fields={{ player: { options: players }, count: { label: "Fights" } }} />
        <CommandForm type="gladiators.duel" title="Challenge duel" submitLabel="Set duel" revalidate={rv} fields={{ playerA: { label: "Player A", options: players }, playerB: { label: "Player B", options: players } }} />
        <section className="cmd-form"><h3 className="cmd-form__title">Cancel pending duel</h3><div style={{ marginTop: 12 }}><CommandForm type="gladiators.duel_cancel" submitLabel="Cancel duel" bare revalidate={rv} /></div></section>
      </div>
      <div className="grid grid--2" style={{ marginTop: 16 }}>
        <section className="panel">
          <div className="panel__title">Bouts</div>
          {fights.length === 0 ? <p className="muted">No bouts recorded yet.</p> : <ul className="ledger">{fights.map((f) => <li key={f.fight_id}><span className="num">{f.bout_index + 1}</span><span>{f.team_a_name ?? "?"} vs {f.team_b_name ?? "?"}<span className="row__sub">{f.fight_kind.toLowerCase()} · {f.status.toLowerCase()}</span></span><span>{f.winning_team_name ?? "—"}</span></li>)}</ul>}
        </section>
        <section className="panel"><div className="panel__title">Recent Gladiators commands</div><CommandLog rows={log} zone={zone} empty="No Gladiators commands yet." /></section>
      </div>
    </>
  );
}
