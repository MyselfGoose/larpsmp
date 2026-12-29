import Link from "next/link";

export const metadata = { title: "Events" };

const SECTIONS: ReadonlyArray<{ href: string; title: string; sub: string }> = [
  { href: "/events/captures", title: "Captures", sub: "Daily capture-point winners" },
  { href: "/events/ace-hunt", title: "Ace Hunt", sub: "Hunt sessions and scored deaths" },
  { href: "/events/gladiators", title: "Gladiators", sub: "Fight outcomes by session" },
  { href: "/events/auctions", title: "Auctions", sub: "Lot winners and amounts" },
  { href: "/activity", title: "Activity feed", sub: "Recent money movements" },
];

export default function EventsIndexPage() {
  return (
    <>
      <h1 className="page-title">Events</h1>
      <p className="page-sub">Browse how money and points moved during the competition.</p>
      <div className="card-grid">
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
