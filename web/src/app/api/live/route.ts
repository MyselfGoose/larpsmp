import { NextResponse } from "next/server";
import { getLive, getTeamStandings } from "@/lib/queries";
import { stripModel } from "@/lib/live";

export const dynamic = "force-dynamic";

/** Public live strip model. Derived only from public views; never exposes runtime 'intel'. */
export async function GET() {
  try {
    const [live, teams] = await Promise.all([getLive(), getTeamStandings()]);
    const model = stripModel(live, new Map(teams.map((t) => [t.team_id, t.team_name])));
    return NextResponse.json(model, { headers: { "Cache-Control": "no-store" } });
  } catch {
    return NextResponse.json({ state: "offline", label: "Unavailable", items: ["Live status could not be loaded"], beatAt: null }, { status: 503, headers: { "Cache-Control": "no-store" } });
  }
}
