import { MeTabs } from "@/components/portal/MeTabs";
import { requireAccount } from "@/lib/dal";
import { getPlayerProfile } from "@/lib/private/player";
import { LogoutButton } from "./LogoutButton";

export default async function MeLayout({ children }: { children: React.ReactNode }) {
  const session = await requireAccount();
  const profile = await getPlayerProfile(session.accountId).catch(() => null);
  return (
    <div className="container page">
      <div className="page-head" style={{ marginBottom: 0, borderBottom: 0 }}>
        <div>
          <h1 className="page-title">{session.username}</h1>
          <p className="page-sub">{profile?.participation === "COMPETITOR" ? `${profile.teamName ?? "No team"}${profile.tier ? ` · Tier ${profile.tier}` : ""}${profile.isCaptain ? " · Captain" : ""}` : profile?.participation === "SPECTATOR" ? "Spectator" : "No role assigned yet"}</p>
        </div>
        <LogoutButton />
      </div>
      <MeTabs hasTeam={!!profile?.teamId} isAdmin={session.isAdmin} />
      {children}
    </div>
  );
}
