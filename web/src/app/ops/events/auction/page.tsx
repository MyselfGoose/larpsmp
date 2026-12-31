import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { getEventHeartbeat } from "../runtime";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";
import { EventCommandForm } from "../EventCommandForm";

export const metadata: Metadata = {
  title: "Auction — Ops",
};

export default async function AuctionOpsPage() {
  await requireCapability("admin");
  const hb = await getEventHeartbeat();
  const auction = hb.runtime.auction as Record<string, unknown> | undefined;

  const lots = await appQuery<{
    id: string;
    session_id: string;
    lot_number: string;
    theme: string | null;
    status: string;
    winner_team_name: string | null;
    winning_bid: string | null;
    created_at: string;
  }>(
    `SELECT al.id, al.session_id, al.lot_number, al.theme, al.status,
            al.winner_team_name, al.winning_bid, al.created_at
     FROM public_auction_lots al
     ORDER BY al.created_at DESC
     LIMIT 50`,
  );

  return (
    <div className="ops-page">
      <h1>Auction Operations</h1>
      <p className="me-subtitle">
        <Link href="/ops/events">&larr; Events</Link>
        {hb.stale && " — Server offline or stale"}
      </p>

      <section className="ops-section">
        <h2>Live State</h2>
        {!auction ? (
          <p className="me-empty">No auction runtime data available.</p>
        ) : (
          <div className="me-profile-card">
            <div className="me-profile-row">
              <span className="me-label">Phase</span>
              <span>{(auction.phase as string) ?? "Idle"}</span>
            </div>
            {auction.currentLot != null && (
              <div className="me-profile-row">
                <span className="me-label">Current lot</span>
                <span>{JSON.stringify(auction.currentLot)}</span>
              </div>
            )}
            {auction.highBid != null && (
              <div className="me-profile-row">
                <span className="me-label">High bid</span>
                <span>${String(auction.highBid)}</span>
              </div>
            )}
          </div>
        )}
      </section>

      <section className="ops-section">
        <h2>Controls</h2>
        <EventCommandForm
          actions={[
            { type: "auction.session.start", label: "Start auction session" },
            { type: "auction.session.end", label: "End auction session" },
            { type: "auction.open", label: "Open lot" },
            { type: "auction.countdown", label: "Start countdown" },
            { type: "auction.close", label: "Close lot" },
            { type: "auction.forfeit", label: "Forfeit lot" },
            { type: "auction.delivered", label: "Mark delivered" },
          ]}
        />
      </section>

      <section className="ops-section">
        <h2>Lots ({lots.length})</h2>
        {lots.length === 0 ? (
          <p className="me-empty">No auction lots yet.</p>
        ) : (
          <table className="ops-table">
            <thead>
              <tr>
                <th>#</th>
                <th>Theme</th>
                <th>Status</th>
                <th>Winner</th>
                <th className="ops-table__right">Bid</th>
              </tr>
            </thead>
            <tbody>
              {lots.map((lot) => (
                <tr key={lot.id}>
                  <td>{lot.lot_number}</td>
                  <td>{lot.theme ?? "—"}</td>
                  <td>{lot.status}</td>
                  <td>{lot.winner_team_name ?? "—"}</td>
                  <td className="ops-table__right">
                    {lot.winning_bid ? `$${parseInt(lot.winning_bid, 10).toLocaleString()}` : "—"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </div>
  );
}
