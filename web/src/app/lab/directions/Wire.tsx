import s from "./wire.module.css";
import { describe, hhmm, ink, money, type LabData } from "../data";

export function Wire({ data }: { data: LabData }) {
  return (
    <div className={s.root}>
      <div className={s.bug} role="status">
        <div className={s.brand}>LarpSMP</div>
        <div className={s.scores}>
          {data.teams.map((t) => (
            <div key={t.slug} className={s.score}><i style={{ background: ink(t.color) }} />{t.name.slice(0, 3).toUpperCase()} {money(t.wealth)}</div>
          ))}
        </div>
        <div className={s.clock}>DAY 3 · 02:41 · sample</div>
      </div>
      <div className={s.wrap}>
        <div className={s.cap}>Share of all money</div>
        <div className={s.tug}>
          <div className={s.tugbar} aria-label="Share of all money by team">
            {data.teams.map((t) => (
              <div key={t.slug} style={{ flex: t.share, background: ink(t.color) }}>{t.name} {(t.share * 100).toFixed(0)}%</div>
            ))}
          </div>
        </div>
        <div className={s.grid}>
          <section>
            <div className={s.cap}>Top earners</div>
            {data.players.map((p) => (
              <div key={p.username} className={s.lower}>
                <div className={s.pos}>{p.rank}</div>
                <div className={s.nm} style={{ boxShadow: `inset 4px 0 ${ink(p.color)}` }}>{p.username}<small>{p.team ?? "No team"}</small></div>
                <div className={s.val}>{money(p.balance)}</div>
              </div>
            ))}
          </section>
          <section>
            <div className={s.cap}>Latest</div>
            <ul className={s.feed} style={{ listStyle: "none", padding: 0, margin: 0 }}>
              {data.activity.map((a) => <li key={a.id}><time>{hhmm(a.at)}</time>{describe(a)}</li>)}
            </ul>
          </section>
        </div>
      </div>
    </div>
  );
}
