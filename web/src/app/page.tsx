import { ActivityFeed } from "@/components/ActivityFeed";
import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { WealthPlates } from "@/components/WealthPlates";
import { EmptyState, ErrorState, Section } from "@/components/ui";
import { toPublicActivityItem } from "@/lib/activity";
import { formatWhen, zoneLabel } from "@/lib/format";
import { getActivityFeed, getKillStandings, getLive, getPlayerStandings, getSchedule, getTeamStandings } from "@/lib/queries";

export const dynamic = "force-dynamic";

async function load() {
  try {
    const [teams, players, killers, feed, live, schedule] = await Promise.all([
      getTeamStandings(), getPlayerStandings(6), getKillStandings(3), getActivityFeed(0, 8), getLive(), getSchedule(),
    ]);
    return { ok: true as const, teams, players, killers, feed: feed.rows.map(toPublicActivityItem), live, schedule };
  } catch (error) {
    console.error("home: load failed:", error);
    return { ok: false as const };
  }
}

export default async function HomePage() {
  const d = await load();
  if (!d.ok) return <div className="container page"><ErrorState /></div>;
  const tz = d.live?.timezone ?? "Europe/London";
  const now = new Date();
  const next = d.schedule.find((s) => s.starts_at && s.starts_at > now);
  const cutoff = d.live?.final_cutoff_at;

  return (
    <div className="container page">
      <div className="page-head">
        <div>
          <h1 className="page-title">The money war</h1>
          <p className="page-sub">Twelve players, three teams, one bank. The team holding the most money when the bank closes wins.</p>
        </div>
        <dl className="kv" style={{ minWidth: 260 }}>
          {cutoff ? <div><dt>Bank closes</dt><dd className="num">{formatWhen(cutoff, tz)} {zoneLabel(cutoff, tz)}</dd></div> : null}
          {next?.starts_at ? <div><dt>Next up</dt><dd>{next.label} · <span className="num">{formatWhen(next.starts_at, tz)}</span></dd></div> : null}
        </dl>
      </div>

      {d.teams.length > 0 ? (
        <WealthPlates initial={d.teams} />
      ) : (
        <EmptyState title="Teams aren’t set up yet">The wealth board appears once admins create teams and assign competitors.</EmptyState>
      )}

      <div className="cols section">
        <Section title="The ledger" link={{ href: "/activity", label: "Full ledger" }}>
          <ActivityFeed initialRows={d.feed} limit={8} pager={false} groupDays={false} />
        </Section>
        <div>
          <Section title="Richest players" link={{ href: "/leaderboards/players", label: "All players" }}>
            {d.players.length ? <LiveLeaderboard variant="players" endpoint="/api/standings/players?limit=6" initialRows={d.players} /> : <EmptyState title="No public balances">Balances are hidden or no competitors are assigned yet.</EmptyState>}
          </Section>
          <Section title="Most kills" link={{ href: "/leaderboards/kills", label: "Kill board" }}>
            {d.killers.length ? <LiveLeaderboard variant="kills" endpoint="/api/standings/kills?limit=3" initialRows={d.killers} /> : <EmptyState title="No kills yet">The first death payout puts someone on this board.</EmptyState>}
          </Section>
        </div>
      </div>
    </div>
  );
}
