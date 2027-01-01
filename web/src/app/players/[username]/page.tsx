import Link from "next/link";
import { notFound } from "next/navigation";
import { ActivityFeed } from "@/components/ActivityFeed";
import { ErrorState, Money, PageHead, Section, TeamName } from "@/components/ui";
import { toPublicActivityItem } from "@/lib/activity";
import { getPlayerDetail } from "@/lib/queries";
import { competitionZone } from "@/lib/zone";
import { formatTier, ordinal } from "@/lib/format";

export const dynamic = "force-dynamic";

export async function generateMetadata({ params }: { params: Promise<{ username: string }> }) {
  const { username } = await params;
  return { title: decodeURIComponent(username) };
}

export default async function PlayerProfilePage({ params }: { params: Promise<{ username: string }> }) {
  const name = decodeURIComponent((await params).username);
  let detail;
  try {
    detail = await getPlayerDetail(name);
  } catch (error) {
    console.error("player profile failed:", error);
    return <div className="container page"><ErrorState title="Player unavailable" /></div>;
  }
  if (!detail) notFound();
  const { player, kills, killRank, activity } = detail;
  const zone = await competitionZone();
  return (
    <div className="container page">
      <PageHead title={player.username} crumbs={<Link href="/players">Players</Link>} sub={<><TeamName name={player.team_name} color={player.team_color} slug={player.team_slug} id={player.team_id} /> · {formatTier(player.tier)}</>} />
      <div className="cols">
        <Section title="Recent activity">
          <ActivityFeed initialRows={activity.map(toPublicActivityItem)} offset={1} limit={20} pager={false} timeZone={zone} />
        </Section>
        <Section title="Record">
          <dl className="kv">
            <div><dt>Balance</dt><dd><Money value={player.balance} /></dd></div>
            <div><dt>Money rank</dt><dd>{player.rank != null ? ordinal(player.rank) : <span className="muted">Hidden</span>}</dd></div>
            <div><dt>Kills</dt><dd className="num">{kills}</dd></div>
            <div><dt>Kill rank</dt><dd>{killRank ? ordinal(killRank) : <span className="muted">Not ranked</span>}</dd></div>
          </dl>
        </Section>
      </div>
    </div>
  );
}
