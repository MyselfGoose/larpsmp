import { NextResponse } from "next/server";
import { getKillStandings, getPlayerStandings, getTeamStandings } from "@/lib/queries";

// Always hit the DB; this endpoint backs the ~5s client poll.
export const dynamic = "force-dynamic";

export async function GET(
  request: Request,
  { params }: { params: Promise<{ kind: string }> },
) {
  const { kind } = await params;
  const raw = Number(new URL(request.url).searchParams.get("limit"));
  const limit = Number.isInteger(raw) && raw > 0 && raw <= 100 ? raw : undefined;
  try {
    switch (kind) {
      case "teams":
        return NextResponse.json({ rows: await getTeamStandings() }, { headers: { "Cache-Control": "no-store" } });
      case "players":
        return NextResponse.json({ rows: await getPlayerStandings(limit) });
      case "kills":
        return NextResponse.json({ rows: await getKillStandings(limit) });
      default:
        return NextResponse.json({ error: "unknown leaderboard" }, { status: 404 });
    }
  } catch (error) {
    // Never leak SQL/connection detail to clients (WEB-F §G).
    console.error(`standings api (${kind}) failed:`, error);
    return NextResponse.json({ error: "standings temporarily unavailable" }, { status: 503 });
  }
}
