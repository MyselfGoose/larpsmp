import { NextResponse } from "next/server";
import { getSession } from "@/lib/session";
import { getCommand } from "@/lib/commands";
import { toView } from "@/lib/run-command";

export const dynamic = "force-dynamic";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Status of one of the caller's own commands (never anyone else's). */
export async function GET(_req: Request, ctx: { params: Promise<{ id: string }> }) {
  const session = await getSession();
  if (!session) return NextResponse.json({ error: "unauthorized" }, { status: 401 });
  const { id } = await ctx.params;
  if (!UUID_RE.test(id)) return NextResponse.json({ error: "not_found" }, { status: 404 });
  const cmd = await getCommand(id, session.accountId);
  if (!cmd) return NextResponse.json({ error: "not_found" }, { status: 404 });
  return NextResponse.json(toView(cmd), { headers: { "Cache-Control": "no-store" } });
}
