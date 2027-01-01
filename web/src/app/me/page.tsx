import type { Metadata } from "next";
import Link from "next/link";
import { CommandForm } from "@/components/CommandForm";
import { EmptyState, Section } from "@/components/ui";
import { requireAccount } from "@/lib/dal";
import { formatMoney, formatWhen, ordinal } from "@/lib/format";
import { competitionZone } from "@/lib/zone";
import { walletLabel } from "@/lib/wallet-labels";
import { getAuctionRep, getPlayerProfile, getWalletHistory } from "@/lib/private/player";

export const metadata: Metadata = { title: "Your portal" };
export const dynamic = "force-dynamic";

export default async function MePage() {
  const session = await requireAccount();
  const zone = await competitionZone();
  const profile = await getPlayerProfile(session.accountId);
  const recent = await getWalletHistory(session.accountId, 5, 0);
  const rep = profile?.isCaptain && profile.teamId ? await getAuctionRep(profile.teamId) : null;

  if (!profile || !profile.participation) {
    return <EmptyState title="You don’t have a role yet">An admin assigns you as a competitor or spectator before the event. Your balance and team appear here once that happens.</EmptyState>;
  }
  if (profile.participation === "SPECTATOR") {
    return <EmptyState title="You’re spectating">Spectators don’t hold money or count toward team wealth. Follow the live board from the standings page.</EmptyState>;
  }

  return (
    <div className="cols">
      <div>
        <div className="balance-plate">
          <span className="muted">Your balance</span>
          <span className="figure">{formatMoney(profile.balance)}</span>
          <span className="muted">
            {profile.rank ? `${ordinal(profile.rank)} richest player` : profile.balanceHidden ? "Hidden from the public board" : "Not publicly ranked"}
            {profile.contributionPercent != null ? ` · ${profile.contributionPercent}% of ${profile.teamName}’s wealth` : ""}
          </span>
        </div>
        <Section title="Latest in your wallet" link={{ href: "/me/wallet", label: "Full history" }}>
          {recent.entries.length === 0 ? (
            <EmptyState title="No transactions yet">Your starting balance, kills, deaths and rewards appear here as they happen.</EmptyState>
          ) : (
            <ul className="ledger ledger--dated">
              {recent.entries.map((e) => (
                <li key={e.id}>
                  <time dateTime={e.createdAt}>{formatWhen(new Date(e.createdAt), zone)}</time>
                  <span>{walletLabel(e.type)}{e.counterparty ? <span className="row__sub">with {e.counterparty}</span> : null}</span>
                  <span className={`ledger__amt ${e.delta < 0 ? "ledger__amt--out" : e.delta > 0 ? "ledger__amt--in" : ""}`}>{e.delta > 0 ? "+" : e.delta < 0 ? "−" : ""}{formatMoney(Math.abs(e.delta))}</span>
                </li>
              ))}
            </ul>
          )}
        </Section>
      </div>
      <div>
        <Section title="Your team">
          <dl className="kv">
            <div><dt>Team</dt><dd>{profile.teamName ?? <span className="muted">Not assigned</span>}</dd></div>
            <div><dt>Team wealth</dt><dd>{profile.teamWealth != null ? <span className="money">{formatMoney(profile.teamWealth)}</span> : <span className="muted">Hidden right now</span>}</dd></div>
            <div><dt>Tier</dt><dd>{profile.tier ?? <span className="muted">Unset</span>}</dd></div>
          </dl>
          {profile.teamId ? <p style={{ marginTop: 12 }}><Link href="/me/team">See the roster</Link></p> : null}
        </Section>
        {rep ? (
          <Section title="Auction bidder">
            {!rep.sessionOpen ? (
              <EmptyState title="No auction is open">When admins open an auction, you can choose who bids for {profile.teamName} here or in-game.</EmptyState>
            ) : (
              <>
                <p style={{ marginBottom: 12 }}>{rep.rep ? <>Bidding for your team: <strong>{rep.rep}</strong>.</> : "Nobody is registered to bid for your team yet."}{rep.locked ? " Bidders are locked because the first lot has opened." : ""}</p>
                {!rep.locked ? (
                  <CommandForm
                    type="captain.auction_rep"
                    title={rep.rep ? "Change your bidder" : "Choose your bidder"}
                    description="Only this player can bid for the team. You can change it until the first lot opens."
                    submitLabel="Register bidder"
                    revalidate="/me"
                    fields={{ player: { label: "Player", options: rep.candidates.map((c) => ({ value: c, label: c })) } }}
                    compact
                  />
                ) : null}
              </>
            )}
          </Section>
        ) : null}
      </div>
    </div>
  );
}
