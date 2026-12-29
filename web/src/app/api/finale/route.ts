import { NextResponse } from "next/server";
import { getFinaleLive } from "@/lib/queries";

// Always hit the DB; this endpoint backs the live finale poll.
export const dynamic = "force-dynamic";

export async function GET() {
  try {
    return NextResponse.json({ finale: await getFinaleLive() });
  } catch (error) {
    // Never leak SQL/connection detail to clients.
    console.error("finale live api failed:", error);
    return NextResponse.json({ error: "finale status temporarily unavailable" }, { status: 503 });
  }
}
