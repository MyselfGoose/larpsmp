import Link from "next/link";
import { EmptyState, PageHead, Section } from "@/components/ui";
import { formatWhen } from "@/lib/format";
import { getFinaleLive, getLive, getSchedule } from "@/lib/queries";
import { stripModel } from "@/lib/live";

export const dynamic = "force-dynamic";
export const metadata = { title: "Events" };

const RECORDS = [
  { href: "/events/finale", title: "Day 5 finale", sub: "Stages, capture objectives and the five-egg escape, live." },
  { href: "/events/captures", title: "Captures", sub: "Every completed capture point and the team that took it." },
  { href: "/events/ace-hunt", title: "Ace Hunt", sub: "Hunt sessions and the order the aces fell." },
  { href: "/events/gladiators", title: "Gladiators", sub: "Bouts, pairings and winners." },
  { href: "/events/auctions", title: "Auctions", sub: "Lots, winning bids and who paid." },
];

export default async function EventsIndexPage() {
  const [finale, schedule, live] = await Promise.all([
    getFinaleLive().catch(() => null), getSchedule().catch(() => []), getLive().catch(() => null),
  ]);
  const strip = stripModel(live, new Map());
  const tz = live?.timezone ?? "Europe/London";
  const now = new Date();
  const upcoming = schedule.filter((s) => !s.ends_at || s.ends_at > now);
  return (
    <div className="container page">
      <PageHead title="Events" sub="Where money changes hands besides kills. Each event pays out through the plugin; results appear here as they’re recorded." />
      <div className="cols">
        <Section title="Records">
          <ul className="rows">
            {RECORDS.map((r) => (
              <li key={r.href}>
                <Link className="row row--link" href={r.href} style={{ gridTemplateColumns: "minmax(0,1fr) auto" }}>
                  <span className="row__who"><span>{r.title}<span className="row__sub">{r.sub}</span></span></span>
                  <span className="row__value">{r.href === "/events/finale" && finale ? <span className="chip chip--ok">Live</span> : null}</span>
                </Link>
              </li>
            ))}
          </ul>
        </Section>
        <Section title="Schedule">
          {strip.state === "live" ? <p className="callout" style={{ marginBottom: 12 }}><strong>Now:</strong> {strip.items.join(" · ")}</p> : null}
          {upcoming.length === 0 ? (
            <EmptyState title="Nothing scheduled">Admins post event times here; announcements in-game always come first.</EmptyState>
          ) : (
            <ul className="ledger">
              {upcoming.map((s) => (
                <li key={s.id} style={{ gridTemplateColumns: "9.5rem minmax(0,1fr)" }}>
                  <time dateTime={s.starts_at?.toISOString()}>{s.starts_at ? formatWhen(s.starts_at, tz) : "Time TBC"}</time>
                  <span>{s.label}{s.notes ? <span className="row__sub">{s.notes}</span> : null}</span>
                </li>
              ))}
            </ul>
          )}
        </Section>
      </div>
    </div>
  );
}
