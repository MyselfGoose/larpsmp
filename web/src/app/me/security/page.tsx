import type { Metadata } from "next";
import { requireAccount } from "@/lib/dal";
import { listAccountSessions } from "@/lib/session";
import { SessionList } from "./SessionList";

export const metadata: Metadata = {
  title: "Sessions & Security",
};

export default async function SecurityPage() {
  const session = await requireAccount();
  const sessions = await listAccountSessions(session.accountId);

  return (
    <div className="security-page">
      <h1>Sessions &amp; Security</h1>
      <p>Manage your active web sessions. Revoking a session signs it out immediately.</p>

      <h2>Active sessions</h2>
      <SessionList sessions={sessions} />
    </div>
  );
}
