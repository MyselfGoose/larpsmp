import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { CommandLog } from "@/components/ops/CommandLog";
import { OpsHead } from "@/components/ops/OpsHead";
import { RuntimePanel, str } from "@/components/ops/RuntimePanel";
import { requireCapability } from "@/lib/dal";
import { competitionZone } from "@/lib/zone";
import { appQuery } from "@/lib/db-app";
import { formatMoney } from "@/lib/format";
import { getOpsStatus, listAccounts, recentCommands } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Auction — Ops" };
export const dynamic = "force-dynamic";

export default async function AuctionOpsPage() {
  await requireCapability("admin_elevated");
  const zone = await competitionZone();
  const [status, accounts, log, lots, reps] = await Promise.all([
    getOpsStatus(), listAccounts(), recentCommands({ typePrefix: "auction.", limit: 10 }),
    appQuery<{ lot_id: string; lot_number: number; theme: string | null; status: string; high_bid: number | null; winner_username: string | null; winner_team_name: string | null }>(
      `SELECT lot_id, lot_number, theme, status, high_bid, winner_username, winner_team_name FROM public_auction_lots
        WHERE session_id = (SELECT session_id FROM auction_sessions ORDER BY started_at DESC LIMIT 1) ORDER BY lot_number`),
    appQuery<{ team: string; username: string }>(
      `SELECT t.display_name AS team, a.username FROM auction_representatives r JOIN teams t ON t.id = r.team_id JOIN accounts a ON a.id = r.account_id
        WHERE r.session_id = (SELECT session_id FROM auction_sessions WHERE status IN ('SETUP','ACTIVE') ORDER BY started_at DESC LIMIT 1) ORDER BY t.display_name`),
  ]);
  const a = status.pub.auction ?? {};
  const lot = (a.lot ?? {}) as Record<string, unknown>;
  const competitors = accounts.filter((x) => x.participation === "COMPETITOR").map((x) => ({ value: x.username, label: `${x.username}${x.teamName ? ` (${x.teamName})` : ""}` }));
  const rv = "/ops/events/auction";
  return (
    <>
      <OpsHead title="Auction">Bids happen in-game only. The website runs the session and lots; it never places bids.</OpsHead>
      <div className="grid grid--2">
        <RuntimePanel title="Live state" online={status.online} active={a.active === true} idle="No auction session is open."
          rows={[["Session", str(a.status)], ["Lot", typeof lot.number === "number" ? `No. ${lot.number}${lot.theme ? ` · ${lot.theme}` : ""}` : "None open"], ["Lot status", str(lot.status)], ["Starting bid", typeof lot.startingBid === "number" ? formatMoney(lot.startingBid) : null], ["Next bid at least", typeof lot.minimumNextBid === "number" ? formatMoney(lot.minimumNextBid) : null]]} />
        <section className="panel">
          <div className="panel__title">Session</div>
          <div className="controls">
            <CommandForm type="auction.session_start" submitLabel="Open session" bare revalidate={rv} />
            <CommandForm type="auction.session_end" submitLabel="End session" bare danger confirm="Ends the auction session." revalidate={rv} />
          </div>
          <p className="muted" style={{ margin: "12px 0 6px" }}>Bidders: {reps.length ? reps.map((r) => `${r.team}: ${r.username}`).join(" · ") : "none registered"}</p>
          <CommandForm type="auction.rep" title="Register a bidder" description="Captains can do this themselves from their portal." submitLabel="Register" compact revalidate={rv} fields={{ player: { options: competitors } }} />
        </section>
      </div>
      <div className="grid grid--2" style={{ marginTop: 16 }}>
        <section className="panel">
          <div className="panel__title">Current lot</div>
          <CommandForm type="auction.open" submitLabel="Open lot" compact revalidate={rv} fields={{ theme: { label: "Theme" }, startingBid: { label: "Starting bid ($)" } }} />
          <div className="controls" style={{ marginTop: 12 }}>
            <CommandForm type="auction.countdown" submitLabel="Start countdown" bare revalidate={rv} />
            <CommandForm type="auction.close" submitLabel="Close lot" bare revalidate={rv} />
            <CommandForm type="auction.delivered" submitLabel="Mark delivered" bare revalidate={rv} />
            <CommandForm type="auction.forfeit" submitLabel="Forfeit" bare danger confirm="The winner forfeits this lot." revalidate={rv} />
          </div>
          <div style={{ marginTop: 12 }}><CommandForm type="auction.payee" title="Payee" description="Who receives the winning payment." submitLabel="Set payee" compact revalidate={rv} fields={{ player: { options: accounts.map((x) => ({ value: x.username, label: x.username })) } }} /></div>
        </section>
        <section className="panel">
          <div className="panel__title">Lots this session</div>
          {lots.length === 0 ? <p className="muted">No lots yet.</p> : (
            <ul className="ledger">{lots.map((l) => <li key={l.lot_id}><span className="num">{l.lot_number}</span><span>{l.theme ?? "Untitled"}<span className="row__sub">{l.status.toLowerCase()}{l.winner_username ? ` · ${l.winner_username} (${l.winner_team_name})` : ""}</span></span><span className="num">{l.high_bid != null ? formatMoney(l.high_bid) : "—"}</span></li>)}</ul>
          )}
        </section>
      </div>
      <section className="panel" style={{ marginTop: 16 }}><div className="panel__title">Recent auction commands</div><CommandLog rows={log} zone={zone} empty="No auction commands yet." /></section>
    </>
  );
}
