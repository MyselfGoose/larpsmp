import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { Section } from "@/components/ui";
import { requireAccount } from "@/lib/dal";
import { listAccountSessions } from "@/lib/session";
import { competitionZone } from "@/lib/zone";
import { SessionList } from "./SessionList";

export const metadata: Metadata = { title: "Security" };
export const dynamic = "force-dynamic";

export default async function SecurityPage() {
  const session = await requireAccount();
  const sessions = await listAccountSessions(session.accountId);
  const zone = await competitionZone();
  return (
    <div className="cols">
      <Section title="Signed-in browsers">
        <SessionList sessions={sessions} zone={zone} />
      </Section>
      <Section title="Lost a device?">
        <CommandForm
          type="self.sessions.revoke_all"
          title="Sign out everywhere"
          description="Signs out every web session and in-game remember-me login for your account, including this one. You’ll need your password to sign back in."
          submitLabel="Sign out everywhere"
          confirm="This signs you out on every device, including this browser."
          danger
          compact
        />
      </Section>
    </div>
  );
}
