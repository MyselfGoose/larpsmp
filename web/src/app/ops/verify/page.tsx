import { isFresh } from "@/lib/private/ops";
import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { requireCapability } from "@/lib/dal";
import { isSteppedUp } from "@/lib/run-command";
import { getHeartbeat } from "@/lib/commands";
import { VerifyFlow } from "./VerifyFlow";

export const metadata: Metadata = { title: "Admin verification" };

function safeNext(raw: string | undefined): string {
  return raw && raw.startsWith("/ops") && !raw.startsWith("//") ? raw : "/ops";
}

export default async function VerifyPage({
  searchParams,
}: {
  searchParams: Promise<{ next?: string }>;
}) {
  const session = await requireCapability("admin");
  const params = await searchParams;
  const next = safeNext(params.next);
  if (isSteppedUp(session)) redirect(next);

  const hb = await getHeartbeat().catch(() => null);
  const online = isFresh(hb?.beatAt ?? null, 20_000) && hb?.processorState === "running";

  return (
    <div className="elevate ops-head">
      <h1>Confirm it&apos;s you</h1>
      <p>
        Your admin role already gives you the console. A few consequential actions (large money changes,
        granting or revoking admins, starting or stopping events) also ask for a fresh email code. The game
        server emails one to your account address, and it counts for 30 minutes in this browser.
      </p>
      {!online && (
        <p className="callout callout--warn">
          The server is not responding right now, so it cannot send a code. Try again when it is back online.
        </p>
      )}
      <VerifyFlow next={next} disabled={!online} username={session.username} />
    </div>
  );
}
