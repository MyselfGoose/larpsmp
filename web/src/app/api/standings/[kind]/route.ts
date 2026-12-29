import { NextResponse } from "next/server";
import { getKillStandings, getPlayerStandings, getTeamStandings } from "@/lib/queries";

// Always hit the DB; this endpoint backs the ~5s client poll.
export const dynamic = "force-dynamic";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ kind: string }> },
) {
  const { kind } = await params;
  try {
    switch (kind) {
      case "teams":
        return NextResponse.json({ rows: await getTeamStandings() });
      case "players":
        return NextResponse.json({ rows: await getPlayerStandings() });
      case "kills":
        return NextResponse.json({ rows: await getKillStandings() });
      default:
        return NextResponse.json({ error: "unknown leaderboard" }, { status: 404 });
    }
  } catch (error) {
    // Never leak SQL/connection detail to clients (WEB-F §G).
    console.error(`standings api (${kind}) failed:`, error);
    return NextResponse.json({ error: "standings temporarily unavailable" }, { status: 503 });
  }
}
