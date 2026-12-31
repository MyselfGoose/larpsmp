import s from "./exchange.module.css";
import { describe, hhmm, ink, money, type LabData } from "../data";

function Flaps({ value }: { value: string }) {
  return <span className={s.flaps} aria-label={value}>{[...value].map((c, i) => <span key={i} className={s.flap} aria-hidden>{c}</span>)}</span>;
}

export function Exchange({ data }: { data: LabData }) {
  return (
    <div className={s.root}>
      <div className={s.tape} aria-label="Latest activity">
        {data.activity.map((a) => (
          <span key={a.id}>{hhmm(a.at)} {describe(a)} {a.amount != null && (a.type === "REMOVE" || a.type === "DEATH_PAYMENT" ? <em>▼</em> : <b>▲</b>)}</span>
        ))}
      </div>
      <div className={s.wrap}>
        <div className={s.top}>
          <div className={s.mark}>LarpSMP Exchange<span>Three teams trade one currency for five days. Market closes at the final cutoff.</span></div>
          <div className={s.status}>● MARKET OPEN · DAY 3 · sample</div>
        </div>
        <div className={s.board} role="table" aria-label="Team standings">
          <div className={s.bh} role="row"><span>Sym</span><span>Team</span><span>Holdings</span><span>vs leader</span><span className={s.share}>Share</span></div>
          {data.teams.map((t, i) => (
            <div key={t.slug} className={`${s.br} ${i === 0 ? s.lead : ""}`} role="row">
              <span className={s.sym} style={{ background: ink(t.color) }}>{t.name.slice(0, 3).toUpperCase()}</span>
              <span className={s.name}>{t.name}</span>
              <Flaps value={money(t.wealth)} />
              <span className={`${s.chg} ${i === 0 ? s.up : s.down}`}>{i === 0 ? "▲ LEADS" : `▼ ${money(t.gap)}`}</span>
              <span className={`${s.chg} ${s.share}`}>{(t.share * 100).toFixed(1)}%</span>
            </div>
          ))}
        </div>
        <div className={s.cols}>
          <section>
            <div className={s.h}>Largest holdings</div>
            {data.players.map((p) => (
              <div key={p.username} className={s.hold}><span className={s.r}>{p.rank}</span><span><i className={s.sw} style={{ background: ink(p.color) }} />{p.username}</span><span className={s.v}>{money(p.balance)}</span></div>
            ))}
          </section>
          <section>
            <div className={s.h}>Most kills</div>
            {data.killers.map((k, i) => (
              <div key={k.username} className={s.hold}><span className={s.r}>{i + 1}</span><span><i className={s.sw} style={{ background: ink(k.color) }} />{k.username}</span><span className={s.v}>{k.kills}</span></div>
            ))}
          </section>
        </div>
      </div>
    </div>
  );
}
