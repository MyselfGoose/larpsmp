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

// Every open page polls this. Recompute at most every few seconds and share the result, so a crowd of
// viewers costs three small queries per window instead of three per request.
const CACHE_MS = 3_000;
let cached: { at: number; versions: Record<string, string> } | null = null;
let inflight: Promise<Record<string, string>> | null = null;

async function computeVersions(): Promise<Record<string, string>> {
  const versions: Record<string, string> = {};

  for (const [topic, sql] of Object.entries(topicQueries)) {
    try {
      const rows = await query(sql);
      versions[topic] = hash(JSON.stringify(rows));
    } catch {
      versions[topic] = "error";
    }
  }

  return versions;
}

async function currentVersions(): Promise<Record<string, string>> {
  if (cached && Date.now() - cached.at < CACHE_MS) return cached.versions;
  inflight ??= computeVersions()
    .then((versions) => {
      cached = { at: Date.now(), versions };
      return versions;
    })
    .finally(() => {
      inflight = null;
    });
  return inflight;
}

export async function GET() {
  const versions = await currentVersions();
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
