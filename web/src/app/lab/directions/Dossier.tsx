import s from "./dossier.module.css";
import { describe, hhmm, money, type LabData } from "../data";

const INK_PAPER: Record<string, string> = { red: "#A92E1E", blue: "#2E46B8", yellow: "#8A6410" };
const paperInk = (c: string | null) => (c && INK_PAPER[c]) || "#1D2420";

export function Dossier({ data }: { data: LabData }) {
  return (
    <div className={s.root}>
      <div className={s.sheet}>
        <div className={s.frame}>
          <div className={s.title}>
            <div>Sheet 3 of 5 · Theatre: LarpSMP<h1>Situation report — the money war</h1></div>
            <div>Total in play<h1>{money(data.total)}</h1></div>
            <div><span className={s.stamp}>Live · sample</span></div>
          </div>
          <div className={s.body}>
            <div className={s.cell}>
              <div className={s.ref}>A1 · Standing of forces</div>
              {data.teams.map((t) => (
                <div key={t.slug} className={s.team} style={{ color: paperInk(t.color) }}>
                  <span className={s.tag}>{t.name.slice(0, 1)}{t.rank}</span>
                  <span className={s.n} style={{ color: "#1D2420" }}>{t.name}<br /><span className={s.ref}>{t.rank === 1 ? "Holds the lead" : `${money(t.gap)} behind`}</span></span>
                  <span className={s.w}>{money(t.wealth)}</span>
                </div>
              ))}
            </div>
            <div className={s.cell}>
              <div className={s.ref}>B1 · Field log</div>
              <ul className={s.file} style={{ listStyle: "none", padding: 0, margin: "8px 0 0" }}>
                {data.activity.map((a) => <li key={a.id}><time>{hhmm(a.at)}</time>{describe(a)}</li>)}
              </ul>
            </div>
          </div>
          <div className={s.dossiers}>
            {data.players.map((p) => (
              <div key={p.username} className={s.card}><span className={s.ref}>File {String(p.rank).padStart(3, "0")}</span><b>{p.username}</b>{p.team ?? "Unattached"} · {money(p.balance)}</div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
