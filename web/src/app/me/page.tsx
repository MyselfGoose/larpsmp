import type { Metadata } from "next";
import { requireAccount } from "@/lib/dal";
import { getPlayerProfile } from "@/lib/private/player";
import { LogoutButton } from "./LogoutButton";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Dashboard",
};

function formatMoney(amount: number): string {
  return `$${amount.toLocaleString()}`;
}

export default async function MePage() {
  const session = await requireAccount();
  const profile = await getPlayerProfile(session.accountId);

  return (
    <div className="me-page">
      <h1>Welcome, {session.username}</h1>

      {profile && profile.participation === "COMPETITOR" && (
        <div className="me-profile-card">
          <div className="me-profile-row">
            <span className="me-label">Team</span>
            <span>
              {profile.teamName ? (
                <span style={profile.teamColorHex ? { color: profile.teamColorHex } : undefined}>
                  {profile.teamName}
                </span>
              ) : (
                "—"
              )}
            </span>
          </div>
          <div className="me-profile-row">
            <span className="me-label">Tier</span>
            <span>{profile.tier ?? "—"}</span>
          </div>
          {profile.isCaptain && (
            <div className="me-profile-row">
              <span className="me-label">Role</span>
              <span>Captain</span>
            </div>
          )}
          <div className="me-profile-row">
            <span className="me-label">Balance</span>
            <span className="me-balance">{formatMoney(profile.balance)}</span>
            {profile.balanceHidden && (
              <span className="me-badge">Hidden publicly</span>
            )}
          </div>
          {profile.rank && (
            <div className="me-profile-row">
              <span className="me-label">Rank</span>
              <span>#{profile.rank}</span>
            </div>
          )}
          {profile.teamWealth !== null && (
            <div className="me-profile-row">
              <span className="me-label">Team wealth</span>
              <span>
                {formatMoney(profile.teamWealth)}
                {profile.contributionPercent !== null && (
                  <> ({profile.contributionPercent}% yours)</>
                )}
              </span>
            </div>
          )}
        </div>
      )}

      {profile && profile.participation === "SPECTATOR" && (
        <div className="me-profile-card">
          <p>You are a <strong>spectator</strong>.</p>
        </div>
      )}

      {profile && !profile.participation && (
        <div className="me-profile-card">
          <p>No participation role assigned yet.</p>
        </div>
      )}

      <nav className="me-nav">
        <Link href="/me/wallet">Wallet History</Link>
        <Link href="/me/kills">Kills &amp; Deaths</Link>
        {profile?.teamId && <Link href="/me/team">Team Roster</Link>}
        <Link href="/me/security">Sessions &amp; Security</Link>
        {session.isAdmin && (
          <Link href="/ops">
            Operations Centre
            {!session.mfaVerifiedAt && " (needs elevation)"}
          </Link>
        )}
      </nav>

      <LogoutButton />
    </div>
  );
}
