import { NextResponse } from "next/server";
import { ping } from "@/lib/db";

export const dynamic = "force-dynamic";

export async function GET() {
  try {
    const ok = await ping();
    return NextResponse.json(
      { status: ok ? "ok" : "degraded" },
      { status: ok ? 200 : 503 },
    );
  } catch (error) {
    console.error("healthz: reader unreachable:", error);
    return NextResponse.json({ status: "error" }, { status: 503 });
  }
}
