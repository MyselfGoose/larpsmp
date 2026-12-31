import { isFresh } from "@/lib/private/ops";
import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { requireCapability } from "@/lib/dal";
import { isElevated, isSteppedUp } from "@/lib/run-command";
import { getHeartbeat } from "@/lib/commands";
import { ElevateFlow } from "./ElevateFlow";

export const metadata: Metadata = { title: "Admin verification" };

function safeNext(raw: string | undefined): string {
  return raw && raw.startsWith("/ops") && !raw.startsWith("//") ? raw : "/ops";
}

export default async function ElevatePage({
  searchParams,
}: {
  searchParams: Promise<{ purpose?: string; next?: string }>;
}) {
  const session = await requireCapability("admin");
  const params = await searchParams;
  const purpose = params.purpose === "step_up" ? "step_up" : "elevate";
  const next = safeNext(params.next);
  if (purpose === "elevate" && isElevated(session)) redirect(next);
  if (purpose === "step_up" && isSteppedUp(session)) redirect(next);

  const hb = await getHeartbeat().catch(() => null);
  const online = isFresh(hb?.beatAt ?? null, 20_000) && hb?.processorState === "running";

  return (
    <div className="elevate ops-head">
      <h1>{purpose === "step_up" ? "Confirm it's you" : "Unlock admin controls"}</h1>
      <p>
        {purpose === "step_up"
          ? "This action needs a code sent in the last 30 minutes. The server emails one to your account address."
          : "The Minecraft server emails a one-time code to your account address. It unlocks admin controls in this browser for 12 hours."}
      </p>
      {!online && (
        <p className="callout callout--warn">
          The server is not responding right now, so it cannot send a code. Try again when it is back online.
        </p>
      )}
      <ElevateFlow purpose={purpose} next={next} disabled={!online} username={session.username} />
    </div>
  );
}
