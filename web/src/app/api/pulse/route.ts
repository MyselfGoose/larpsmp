import { createHash } from "node:crypto";
import { query } from "@/lib/db";
import { NextResponse } from "next/server";

function hash(data: string): string {
  return createHash("sha256").update(data).digest("hex").slice(0, 12);
}

const topicQueries: Record<string, string> = {
  standings: "SELECT * FROM public_team_standings ORDER BY rank",
  players: "SELECT * FROM public_player_standings ORDER BY rank",
  feed: "SELECT * FROM public_recent_activity ORDER BY created_at DESC LIMIT 50",
};

let seq = 0;

export async function GET() {
  const versions: Record<string, string> = {};

  for (const [topic, sql] of Object.entries(topicQueries)) {
    try {
      const rows = await query(sql);
      versions[topic] = hash(JSON.stringify(rows));
    } catch {
      versions[topic] = "error";
    }
  }

  seq += 1;

  return NextResponse.json(
    { versions, seq, serverNow: new Date().toISOString() },
    {
      headers: {
        "Cache-Control": "no-store",
      },
    },
  );
}
