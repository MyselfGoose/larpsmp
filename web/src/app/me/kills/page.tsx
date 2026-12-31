import type { Metadata } from "next";
import { requireAccount } from "@/lib/dal";
import { getPlayerKills } from "@/lib/private/player";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Kills & Deaths",
};

export default async function KillsPage() {
  const session = await requireAccount();
  const { kills, deaths } = await getPlayerKills(session.accountId);

  return (
    <div className="me-page">
      <h1>Kills &amp; Deaths</h1>
      <p className="me-subtitle">
        <Link href="/me">&larr; Dashboard</Link> &middot;{" "}
        {kills.length} kill{kills.length !== 1 ? "s" : ""},{" "}
        {deaths.length} death{deaths.length !== 1 ? "s" : ""}
      </p>

      <h2>Kills ({kills.length})</h2>
      {kills.length === 0 ? (
        <p className="me-empty">No kills yet.</p>
      ) : (
        <table className="ops-table">
          <thead>
            <tr>
              <th>Time</th>
              <th>Victim</th>
              <th>Victim Team</th>
            </tr>
          </thead>
          <tbody>
            {kills.map((k) => (
              <tr key={k.id}>
                <td>{new Date(k.createdAt).toLocaleString()}</td>
                <td>{k.victimUsername}</td>
                <td>{k.victimTeamName ?? "—"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      <h2>Deaths ({deaths.length})</h2>
      {deaths.length === 0 ? (
        <p className="me-empty">No deaths yet.</p>
      ) : (
        <table className="ops-table">
          <thead>
            <tr>
              <th>Time</th>
              <th>Killer</th>
              <th>Killer Team</th>
            </tr>
          </thead>
          <tbody>
            {deaths.map((d) => (
              <tr key={d.id}>
                <td>{new Date(d.createdAt).toLocaleString()}</td>
                <td>{d.killerUsername}</td>
                <td>{d.killerTeamName ?? "—"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}
