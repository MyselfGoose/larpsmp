import type { WealthPoint } from "@/lib/schema";
import { formatClock, formatMoney, teamInk } from "@/lib/format";

/** Team wealth over time as stepped lines with direct end labels and a data-table fallback. */
export function WealthChart({ points, timeZone = "Europe/London" }: { points: WealthPoint[]; timeZone?: string }) {
  const first = points[0], last = points[points.length - 1];
  if (!first || !last) return null;
  const W = 760, H = 260, L = 56, R = 70, T = 12, B = 26;
  const byTeam = new Map<string, WealthPoint[]>();
  for (const p of points) byTeam.set(p.team_id, [...(byTeam.get(p.team_id) ?? []), p]);
  const t0 = first.taken_at.getTime(), t1 = last.taken_at.getTime();
  const rawMax = Math.max(...points.map((p) => p.wealth), 1), rawMin = Math.min(...points.map((p) => p.wealth));
  const step = Math.max(10, Math.pow(10, Math.floor(Math.log10(Math.max(rawMax - rawMin, 10)))));
  const lo = Math.max(0, Math.floor((rawMin - step * 0.5) / step) * step), hi = Math.ceil((rawMax + step * 0.5) / step) * step;
  const x = (t: number) => L + ((t - t0) / Math.max(t1 - t0, 1)) * (W - L - R);
  const y = (w: number) => T + (1 - (w - lo) / Math.max(hi - lo, 1)) * (H - T - B);
  const ticks = [0, 0.25, 0.5, 0.75, 1].map((f) => Math.round((lo + (hi - lo) * f) / 5) * 5);
  const series = [...byTeam.values()];
  const labels = series.map((s) => ({ s, y: y(s[s.length - 1]!.wealth) })).sort((a, b) => a.y - b.y);
  for (let i = 1; i < labels.length; i++) if (labels[i]!.y - labels[i - 1]!.y < 16) labels[i]!.y = labels[i - 1]!.y + 16;
  return (
    <figure style={{ margin: 0 }}>
      <svg className="chart" viewBox={`0 0 ${W} ${H}`} role="img" aria-label={`Team wealth from ${formatClock(first.taken_at, timeZone)} to ${formatClock(last.taken_at, timeZone)}`}>
        {ticks.map((v) => (
          <g key={v}>
            <line className="grid-line" x1={L} x2={W - R} y1={y(v)} y2={y(v)} />
            <text x={L - 8} y={y(v) + 4} textAnchor="end">{formatMoney(v)}</text>
          </g>
        ))}
        <text x={L} y={H - 6}>{formatClock(first.taken_at, timeZone)}</text>
        <text x={W - R} y={H - 6} textAnchor="end">{formatClock(last.taken_at, timeZone)}</text>
        {series.map((s) => {
          let d = `M${x(s[0]!.taken_at.getTime())} ${y(s[0]!.wealth)}`;
          for (let i = 1; i < s.length; i++) d += `H${x(s[i]!.taken_at.getTime())}V${y(s[i]!.wealth)}`;
          return <path key={s[0]!.team_id} d={d} fill="none" stroke={teamInk(s[0]!.team_color)} strokeWidth={2} />;
        })}
        {labels.map(({ s, y: ly }) => (
          <text key={s[0]!.team_id} x={W - R + 8} y={ly + 4} style={{ fill: teamInk(s[0]!.team_color), fontWeight: 600 }}>{s[0]!.team_name}</text>
        ))}
      </svg>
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
