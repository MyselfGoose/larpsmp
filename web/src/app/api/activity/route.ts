import { NextResponse } from "next/server";
import { getActivityFeed } from "@/lib/queries";
import { clampLimit, clampOffset, toPublicActivityItem } from "@/lib/activity";

export const dynamic = "force-dynamic";

export async function GET(request: Request) {
  const url = new URL(request.url);
  const limit = clampLimit(Number(url.searchParams.get("limit")));
  const offset = clampOffset(Number(url.searchParams.get("offset")));
  try {
    const page = await getActivityFeed(offset, limit);
    return NextResponse.json({
      rows: page.rows.map(toPublicActivityItem),
      offset: page.offset,
      limit: page.limit,
      hasMore: page.hasMore,
    });
  } catch (error) {
    console.error("activity api failed:", error);
    return NextResponse.json({ error: "activity temporarily unavailable" }, { status: 503 });
  }
}
