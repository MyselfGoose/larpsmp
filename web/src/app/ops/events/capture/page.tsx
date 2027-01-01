import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { CommandLog } from "@/components/ops/CommandLog";
import { OpsHead } from "@/components/ops/OpsHead";
import { RuntimePanel, str } from "@/components/ops/RuntimePanel";
import { requireCapability } from "@/lib/dal";
import { appQuery } from "@/lib/db-app";
import { formatWhen } from "@/lib/format";
import { competitionZone } from "@/lib/zone";
import { getOpsStatus, listTeams, recentCommands } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Capture — Ops" };
export const dynamic = "force-dynamic";

export default async function CaptureOpsPage() {
  await requireCapability("admin");
  const [zone, status, teams, log, history] = await Promise.all([
    competitionZone(), getOpsStatus(), listTeams(), recentCommands({ typePrefix: "capture.", limit: 10 }),
    appQuery<{ capture_id: string; day_key: string; point_id: string; winning_team_name: string | null; completed_at: Date }>(
      `SELECT capture_id, day_key, point_id, winning_team_name, completed_at FROM public_capture_history ORDER BY completed_at DESC LIMIT 30`),
  ]);
  const c = status.pub.capture ?? {};
  const team = teams.find((t) => t.id === c.teamId)?.name;
  const configured = Array.isArray((status.intel.capture as { points?: unknown } | undefined)?.points)
    ? ((status.intel.capture as { points: { id?: unknown; name?: unknown }[] }).points).filter((q) => typeof q.id === "string").map((q) => ({ id: q.id as string, name: typeof q.name === "string" && q.name ? q.name : (q.id as string) }))
    : [];
  const points = configured.length ? configured.map((q) => q.id) : [...new Set(history.map((h) => h.point_id))];
  const pointOptions = configured.length ? configured.map((q) => ({ value: q.id, label: q.name === q.id ? q.id : `${q.name} (${q.id})` })) : undefined;
  const rv = "/ops/events/capture";
  return (
    <>
      <OpsHead title="Capture">One capture session runs at a time. The holding team earns the point’s reward when progress reaches 100%.</OpsHead>
      <div className="grid grid--2">
        <RuntimePanel title="Live state" online={status.online} active={c.active === true} idle="No capture is running."
          rows={[["Point", c.pointId as string], ["Status", str(c.status)], ["Holding", team ?? (c.teamId ? "Unknown team" : "Contested / nobody")], ["Progress", typeof c.percent === "number" ? `${Math.floor(c.percent)}%` : null], ["Day", c.dayKey as string]]} />
        <section className="panel">
          <div className="panel__title">Controls</div>
          <CommandForm type="capture.start" submitLabel="Start capture" revalidate={rv} compact fields={{ point: { label: "Point", options: pointOptions, help: pointOptions ? undefined : points.length ? `Known points: ${points.join(", ")}` : "Point id from the capture config (plugin offline, so the list is unavailable)" } }} />
          <div className="controls" style={{ marginTop: 12 }}>
            <CommandForm type="capture.pause" submitLabel="Pause" bare revalidate={rv} />
            <CommandForm type="capture.resume" submitLabel="Resume" bare revalidate={rv} />
            <CommandForm type="capture.stop" submitLabel="Stop" bare danger confirm="Stops the session without paying anyone." revalidate={rv} />
            <CommandForm type="capture.reload" submitLabel="Reload config" bare revalidate={rv} />
            <CommandForm type="spawn.reload" submitLabel="Reload spawn config" bare revalidate={rv} />
          </div>
        </section>
      </div>
      <section className="panel" style={{ marginTop: 16 }}>
        <div className="panel__title">Remove a capture point</div>
        <CommandForm type="capture.delete" submitLabel="Delete point" compact danger confirm="Deletes the capture point definition. Completed captures stay in history." revalidate={rv}
          fields={{ point: { label: "Point", options: pointOptions, help: pointOptions ? undefined : "Point id to remove." } }} />
      </section>
      <div className="grid grid--2" style={{ marginTop: 16 }}>
        <section className="panel">
          <div className="panel__title">Completed captures</div>
          {history.length === 0 ? <p className="muted">None yet.</p> : (
            <ul className="ledger ledger--dated">{history.map((h) => <li key={h.capture_id}><time dateTime={new Date(h.completed_at).toISOString()}>{formatWhen(new Date(h.completed_at), zone)}</time><span>Point {h.point_id} · {h.day_key}</span><span>{h.winning_team_name ?? "No winner"}</span></li>)}</ul>
          )}
        </section>
        <section className="panel">
          <div className="panel__title">Recent capture commands</div>
          <CommandLog rows={log} zone={zone} empty="No capture commands yet." />
        </section>
      </div>
    </>
  );
}
