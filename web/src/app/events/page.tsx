import Link from "next/link";
import { getFinaleLive } from "@/lib/queries";

export const dynamic = "force-dynamic";
export const metadata = { title: "Events" };

const SECTIONS: ReadonlyArray<{ href: string; title: string; sub: string }> = [
  { href: "/events/captures", title: "Captures", sub: "Daily capture-point winners" },
  { href: "/events/ace-hunt", title: "Ace Hunt", sub: "Hunt sessions and scored deaths" },
  { href: "/events/gladiators", title: "Gladiators", sub: "Fight outcomes by session" },
  { href: "/events/auctions", title: "Auctions", sub: "Lot winners and amounts" },
  { href: "/activity", title: "Activity feed", sub: "Recent money movements" },
];

export default async function EventsIndexPage() {
  let finaleLive = false;
  try {
    finaleLive = (await getFinaleLive()) !== null;
  } catch {
    finaleLive = false;
  }

  return (
    <>
      <h1 className="page-title">Events</h1>
      <p className="page-sub">Browse how money and points moved during the competition.</p>
      <div className="card-grid">
        <Link className="card" href="/events/finale" style={{ padding: 18 }}>
          <div className="name" style={{ fontSize: 16 }}>
            Day 5 finale →
            {finaleLive && <span className="live-badge">● LIVE</span>}
          </div>
          <div className="sub">The live finale: stages, captures and the egg escape</div>
        </Link>
        {SECTIONS.map((s) => (
          <Link key={s.href} className="card" href={s.href} style={{ padding: 18 }}>
            <div className="name" style={{ fontSize: 16 }}>
              {s.title} →
            </div>
            <div className="sub">{s.sub}</div>
          </Link>
        ))}
      </div>
    </>
  );
}
