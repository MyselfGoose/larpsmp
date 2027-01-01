import type { WealthPoint } from "@/lib/schema";
import { formatClock, formatMoney, formatWhen, teamInk } from "@/lib/format";

/** Team wealth over time as stepped lines with direct end labels and a data-table fallback. */
export function WealthChart({ points, timeZone = "Europe/London" }: { points: WealthPoint[]; timeZone?: string }) {
  const first = points[0], last = points[points.length - 1];
  if (!first || !last) return null;
  const byTeam = new Map<string, WealthPoint[]>();
  for (const p of points) byTeam.set(p.team_id, [...(byTeam.get(p.team_id) ?? []), p]);
  const dayOf = (d: Date) => d.toLocaleDateString("en-GB", { timeZone });
  // Time of day alone would read as time running backwards once the range crosses midnight.
  const label = (d: Date) => (dayOf(first.taken_at) === dayOf(last.taken_at) ? formatClock(d, timeZone) : formatWhen(d, timeZone));
  const t0 = first.taken_at.getTime(), t1 = last.taken_at.getTime();
  const rawMax = Math.max(...points.map((p) => p.wealth), 1), rawMin = Math.min(...points.map((p) => p.wealth));
  const step = Math.max(10, Math.pow(10, Math.floor(Math.log10(Math.max(rawMax - rawMin, 10)))));
  const lo = Math.max(0, Math.floor((rawMin - step * 0.5) / step) * step), hi = Math.ceil((rawMax + step * 0.5) / step) * step;
  const series = [...byTeam.values()];
  const draw = (W: number, H: number, L: number, R: number, cls: string) => {
    const T = 12, B = 26;
    const x = (t: number) => L + ((t - t0) / Math.max(t1 - t0, 1)) * (W - L - R);
    const y = (w: number) => T + (1 - (w - lo) / Math.max(hi - lo, 1)) * (H - T - B);
    const ticks = [0, 0.25, 0.5, 0.75, 1].map((f) => Math.round((lo + (hi - lo) * f) / 5) * 5);
    const labels = series.map((s) => ({ s, y: y(s[s.length - 1]!.wealth) })).sort((a, b) => a.y - b.y);
    for (let i = 1; i < labels.length; i++) if (labels[i]!.y - labels[i - 1]!.y < 16) labels[i]!.y = labels[i - 1]!.y + 16;
    return (
        <svg className={`chart ${cls}`} viewBox={`0 0 ${W} ${H}`} role="img" aria-label={`Team wealth from ${label(first.taken_at)} to ${label(last.taken_at)}`}>
          {ticks.map((v) => (
            <g key={v}>
              <line className="grid-line" x1={L} x2={W - R} y1={y(v)} y2={y(v)} />
              <text x={L - 8} y={y(v) + 4} textAnchor="end">{formatMoney(v)}</text>
            </g>
          ))}
          <text x={L} y={H - 6}>{label(first.taken_at)}</text>
          <text x={W - R} y={H - 6} textAnchor="end">{label(last.taken_at)}</text>
          {series.map((s) => {
            let d = `M${x(s[0]!.taken_at.getTime())} ${y(s[0]!.wealth)}`;
            for (let i = 1; i < s.length; i++) d += `H${x(s[i]!.taken_at.getTime())}V${y(s[i]!.wealth)}`;
            return <path key={s[0]!.team_id} d={d} fill="none" stroke={teamInk(s[0]!.team_color)} strokeWidth={2} />;
          })}
          {labels.map(({ s, y: ly }) => (
            <text key={s[0]!.team_id} x={W - R + 8} y={ly + 4} style={{ fill: teamInk(s[0]!.team_color), fontWeight: 600 }}>{s[0]!.team_name}</text>
          ))}
        </svg>
    );
  };
  return (
    <figure style={{ margin: 0 }}>
      {draw(760, 260, 56, 70, "chart--wide")}
      {draw(360, 300, 54, 62, "chart--narrow")}
      <details className="chart-table">
        <summary>Show the numbers</summary>
        <div className="table-wrap" tabIndex={0}>
          <table className="data-table">
            <thead><tr><th scope="col">Team</th><th scope="col" className="num">Start</th><th scope="col" className="num">Now</th><th scope="col" className="num">Peak</th></tr></thead>
            <tbody>
              {series.map((s) => (
                <tr key={s[0]!.team_id}><td>{s[0]!.team_name}</td><td className="num">{formatMoney(s[0]!.wealth)}</td><td className="num">{formatMoney(s[s.length - 1]!.wealth)}</td><td className="num">{formatMoney(Math.max(...s.map((p) => p.wealth)))}</td></tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </figure>
  );
}
