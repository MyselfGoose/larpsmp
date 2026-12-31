import type { Metadata } from "next";
import { EmptyState, Section } from "@/components/ui";
import { requireAccount } from "@/lib/dal";
import { getPlayerKills, type KillRecord } from "@/lib/private/player";

export const metadata: Metadata = { title: "Kills and deaths" };
export const dynamic = "force-dynamic";

function List({ rows, mine }: { rows: KillRecord[]; mine: "kills" | "deaths" }) {
  return (
    <ul className="ledger">
      {rows.map((k) => (
        <li key={k.id}>
          <time dateTime={k.createdAt}>{new Date(k.createdAt).toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit", timeZone: "Europe/London" })}</time>
          <span>
            {mine === "kills" ? <>You killed <strong>{k.victimUsername}</strong></> : <><strong>{k.killerUsername}</strong> killed you</>}
            <span className="row__sub">{[k.otherTeamName, k.cause.toLowerCase().replace(/_/g, " ")].filter(Boolean).join(" · ")}</span>
          </span>
          <span>{k.friendlyFire ? <span className="chip chip--warn">Friendly fire</span> : k.eventKill ? <span className="chip chip--neutral">Event</span> : null}</span>
        </li>
      ))}
    </ul>
  );
}

export default async function KillsPage() {
  const session = await requireAccount();
  const { kills, deaths } = await getPlayerKills(session.accountId);
  return (
    <div className="cols cols--even">
      <Section title={`Kills · ${kills.length}`} id="kills">
        {kills.length ? <List rows={kills} mine="kills" /> : <EmptyState title="No kills yet">Each kill pays you the victim’s death payment; it shows here with the time and cause.</EmptyState>}
      </Section>
      <Section title={`Deaths · ${deaths.length}`} id="deaths">
        {deaths.length ? <List rows={deaths} mine="deaths" /> : <EmptyState title="No deaths yet">Stay that way.</EmptyState>}
      </Section>
    </div>
  );
}
