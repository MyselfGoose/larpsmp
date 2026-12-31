import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { CommandLog } from "@/components/ops/CommandLog";
import { OpsHead } from "@/components/ops/OpsHead";
import { RuntimePanel, str } from "@/components/ops/RuntimePanel";
import { requireCapability } from "@/lib/dal";
import { appQuery } from "@/lib/db-app";
import { getOpsStatus, listTeams, recentCommands } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Capture — Ops" };
export const dynamic = "force-dynamic";

export default async function CaptureOpsPage() {
  await requireCapability("admin_elevated");
  const [status, teams, log, history] = await Promise.all([
    getOpsStatus(), listTeams(), recentCommands({ typePrefix: "capture.", limit: 10 }),
    appQuery<{ capture_id: string; day_key: string; point_id: string; winning_team_name: string | null; completed_at: Date }>(
      `SELECT capture_id, day_key, point_id, winning_team_name, completed_at FROM public_capture_history ORDER BY completed_at DESC LIMIT 30`),
  ]);
  const c = status.pub.capture ?? {};
  const team = teams.find((t) => t.id === c.teamId)?.name;
  const points = [...new Set(history.map((h) => h.point_id))];
  const rv = "/ops/events/capture";
  return (
    <>
      <OpsHead title="Capture">One capture session runs at a time. The holding team earns the point’s reward when progress reaches 100%.</OpsHead>
      <div className="grid grid--2">
        <RuntimePanel title="Live state" online={status.online} active={c.active === true} idle="No capture is running."
          rows={[["Point", c.pointId as string], ["Status", str(c.status)], ["Holding", team ?? (c.teamId ? "Unknown team" : "Contested / nobody")], ["Progress", typeof c.percent === "number" ? `${Math.floor(c.percent)}%` : null], ["Day", c.dayKey as string]]} />
        <section className="panel">
          <div className="panel__title">Controls</div>
          <CommandForm type="capture.start" submitLabel="Start capture" revalidate={rv} compact fields={{ point: { label: "Point", help: points.length ? `Known points: ${points.join(", ")}` : "Point id from the capture config" } }} />
          <div className="controls" style={{ marginTop: 12 }}>
            <CommandForm type="capture.pause" submitLabel="Pause" bare revalidate={rv} />
            <CommandForm type="capture.resume" submitLabel="Resume" bare revalidate={rv} />
            <CommandForm type="capture.stop" submitLabel="Stop" bare danger confirm="Stops the session without paying anyone." revalidate={rv} />
            <CommandForm type="capture.reload" submitLabel="Reload config" bare revalidate={rv} />
          </div>
        </section>
      </div>
      <div className="grid grid--2" style={{ marginTop: 16 }}>
        <section className="panel">
          <div className="panel__title">Completed captures</div>
          {history.length === 0 ? <p className="muted">None yet.</p> : (
            <ul className="ledger">{history.map((h) => <li key={h.capture_id}><time>{new Date(h.completed_at).toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit", timeZone: "Europe/London" })}</time><span>Point {h.point_id} · {h.day_key}</span><span>{h.winning_team_name ?? "No winner"}</span></li>)}</ul>
          )}
        </section>
        <section className="panel">
          <div className="panel__title">Recent capture commands</div>
          <CommandLog rows={log} empty="No capture commands yet." />
        </section>
      </div>
    </>
  );
}
