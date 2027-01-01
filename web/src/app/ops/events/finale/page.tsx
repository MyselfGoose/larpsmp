import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { CommandLog } from "@/components/ops/CommandLog";
import { OpsHead } from "@/components/ops/OpsHead";
import { RuntimePanel, str } from "@/components/ops/RuntimePanel";
import { requireCapability } from "@/lib/dal";
import { competitionZone } from "@/lib/zone";
import { getOpsStatus, recentCommands } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Finale — Ops" };
export const dynamic = "force-dynamic";

export default async function FinaleOpsPage() {
  await requireCapability("admin_elevated");
  const zone = await competitionZone();
  const [status, log] = await Promise.all([getOpsStatus(), recentCommands({ typePrefix: "finale.", limit: 10 })]);
  const f = status.pub.finale ?? {};
  const intel = status.intel.finale ?? {};
  const rv = "/ops/events/finale";
  const problems = [
    typeof intel.restoreFailures === "number" && intel.restoreFailures > 0 ? `${intel.restoreFailures} body restore failure(s)` : null,
    intel.eggRewardPending === true ? "An egg reward is pending settlement" : null,
    intel.capturePending === true ? "A capture reward is pending settlement" : null,
  ].filter(Boolean) as string[];
  return (
    <>
      <OpsHead title="Finale">Day 5: two capture stages with intermissions, then the five-egg escape. Pause stops timers for everyone.</OpsHead>
      {problems.length ? <p className="callout callout--warn" style={{ marginBottom: 16 }}>{problems.join(" · ")}</p> : null}
      <div className="grid grid--2">
        <RuntimePanel title="Live state" online={status.online} active={f.active === true} idle="The finale isn’t running."
          rows={[["Phase", str(f.phase)], ["Stage", f.stage as number], ["Paused", f.paused === true ? "Yes" : "No"], ["Capture point", typeof f.capturePointIndex === "number" ? f.capturePointIndex + 1 : null], ["Egg", typeof f.eggIndex === "number" ? `${f.eggIndex} · ${str(f.eggState) ?? ""}` : null], ["Eggs delivered", f.eggsDelivered as number], ["Participants", f.participants as number]]} />
        <section className="panel">
          <div className="panel__title">Controls</div>
          <div className="controls">
            <CommandForm type="finale.start" submitLabel="Start finale" bare revalidate={rv} confirm="Teleports and kits every competitor." />
            <CommandForm type="finale.pause" submitLabel="Pause" bare revalidate={rv} />
            <CommandForm type="finale.resume" submitLabel="Resume" bare revalidate={rv} />
            <CommandForm type="finale.skip_stage" submitLabel="Skip stage" bare revalidate={rv} confirm="Moves straight to the next stage." />
            <CommandForm type="finale.egg" submitLabel="Egg action" bare revalidate={rv} fields={{ action: { options: [{ value: "return", label: "Return egg" }, { value: "skip", label: "Skip egg" }] } }} />
            <CommandForm type="finale.stop" submitLabel="Stop finale" bare danger confirm="Ends the finale for everyone." revalidate={rv} />
            <CommandForm type="finale.reload" submitLabel="Reload config" bare revalidate={rv} />
          </div>
          <p className="muted" style={{ marginTop: 8 }}>Egg carry time and the egg reward are read when the server starts; changing them needs a restart.</p>
        </section>
      </div>
      <section className="panel" style={{ marginTop: 16 }}><div className="panel__title">Recent finale commands</div><CommandLog rows={log} zone={zone} empty="No finale commands yet." /></section>
    </>
  );
}
