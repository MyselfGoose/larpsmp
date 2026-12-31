type Row = [label: string, value: React.ReactNode];

/** Live runtime from the plugin heartbeat (refreshes on navigation; the heartbeat beats every few seconds). */
export function RuntimePanel({ title, active, online, rows, idle }: { title: string; active: boolean; online: boolean; rows: Row[]; idle: string }) {
  return (
    <section className="panel">
      <div className="panel__title">{title} <span className={`chip ${!online ? "chip--error" : active ? "chip--ok" : "chip--neutral"}`}>{!online ? "Server offline" : active ? "Live" : "Idle"}</span></div>
      {!online ? <p className="muted">No fresh heartbeat. State below may be out of date; controls will queue and expire if the server stays down.</p> : null}
      {active ? (
        <dl className="kv">{rows.filter(([, v]) => v !== null && v !== undefined && v !== "").map(([l, v]) => <div key={l}><dt>{l}</dt><dd>{v}</dd></div>)}</dl>
      ) : <p className="muted">{idle}</p>}
    </section>
  );
}

export const str = (v: unknown) => (typeof v === "string" ? v.toLowerCase().replace(/_/g, " ") : v == null ? null : String(v));
export const ids = (v: unknown) => (Array.isArray(v) ? v.map(String) : []);
