import s from "./mint.module.css";
import { Rosette } from "./Rosette";
import { describe, hhmm, ink, money, type LabData } from "../data";

export function Mint({ data }: { data: LabData }) {
  const [lead, ...rest] = data.teams;
  return (
    <div className={s.root}>
      <div className={s.wire} role="status"><span className={s.dot} /> <b>LIVE</b> · Capture window · Point B · Red holding 64% · 02:41 left · sample</div>
      <div className={s.wrap}>
        <header className={s.head}>
          <div className={s.legend}>LarpSMP · The Money War<small>Issued by the bank of the server · five days · three series</small></div>
          <div className={s.day}>Day 3 of 5<br />Ace Hunt 19:00</div>
        </header>
        <section className={s.plates} aria-label="Team wealth">
          {[lead, ...rest].filter(Boolean).map((t, i) => (
            <article key={t!.slug} className={`${s.plate} ${i === 0 ? s.lead : ""}`}>
              <div className={s.ros}><Rosette seed={t!.slug} color={ink(t!.color)} size={i === 0 ? 220 : 170} /></div>
              <div className={s.series}>Series {String.fromCharCode(65 + i)} · No. {t!.rank}</div>
              <div className={s.tname} style={{ color: ink(t!.color) }}>{t!.name}</div>
              <div className={s.denom}>{money(t!.wealth)}</div>
              <div className={s.gap}>{i === 0 ? `leads by ${money(t!.wealth - (rest[0]?.wealth ?? 0))}` : `−${money(t!.gap)} behind`} · {(t!.share * 100).toFixed(0)}% of all money</div>
              {i === 0 && (
                <div className={s.share} aria-hidden>
                  {data.teams.map((x) => <span key={x.slug} style={{ flex: x.share, background: ink(x.color) }} />)}
                </div>
              )}
            </article>
          ))}
        </section>
        <div className={s.cols}>
          <section>
            <h2 className={s.h2}>The ledger · latest</h2>
            {data.activity.map((a) => (
              <div key={a.id} className={`${s.row} ${s.log}`} style={{ gridTemplateColumns: "1fr" }}><span><time>{hhmm(a.at)}</time>{describe(a)}</span></div>
            ))}
          </section>
          <section>
            <h2 className={s.h2}>Richest players</h2>
            {data.players.map((p) => (
              <div key={p.username} className={s.row}>
                <span className={s.rank}>{String(p.rank).padStart(2, "0")}</span>
                <span className={s.who}><Rosette seed={p.team ?? p.username} color={ink(p.color)} size={20} strokeWidth={2} />{p.username}</span>
                <span className={s.amt}>{money(p.balance)}</span>
              </div>
            ))}
          </section>
        </div>
      </div>
    </div>
  );
}
