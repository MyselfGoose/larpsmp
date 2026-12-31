/** Team series mark: deterministic guilloche rosette from a seed string (team slug). Pure SVG, no randomness at render. */
function hash(s: string): number {
  let h = 2166136261;
  for (const c of s) h = Math.imul(h ^ c.charCodeAt(0), 16777619);
  return h >>> 0;
}

export function SeriesMark({ seed, color, size = 120, strokeWidth = 0.6 }: { seed: string; color: string; size?: number; strokeWidth?: number }) {
  const h = hash(seed);
  const petals = 5 + (h % 7);            // 5..11
  const loops = 3 + ((h >> 3) % 3);      // 3..5 rings
  const twist = 0.18 + ((h >> 6) % 10) / 40;
  const paths: string[] = [];
  for (let ring = 0; ring < loops; ring++) {
    const r0 = 18 + ring * (26 / loops);
    const amp = 6 + ring * 2.2;
    const steps = 360;
    let d = "";
    for (let i = 0; i <= steps; i++) {
      const t = (i / steps) * Math.PI * 2;
      const r = r0 + amp * Math.sin(petals * t + ring * twist * 6) * Math.cos((petals + 1) * t * 0.5);
      const x = 50 + r * Math.cos(t);
      const y = 50 + r * Math.sin(t);
      d += `${i ? "L" : "M"}${x.toFixed(2)} ${y.toFixed(2)}`;
    }
    paths.push(d + "Z");
  }
  return (
    <svg className="series-mark" viewBox="0 0 100 100" width={size} height={size} aria-hidden="true" focusable="false">
      <circle cx="50" cy="50" r="49" fill="none" stroke={color} strokeOpacity="0.35" strokeWidth={strokeWidth} />
      {paths.map((d, i) => (
        <path key={i} d={d} fill="none" stroke={color} strokeWidth={strokeWidth} strokeOpacity={0.55 + i * 0.12} />
      ))}
    </svg>
  );
}
