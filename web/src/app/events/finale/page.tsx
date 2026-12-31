import Link from "next/link";
import { FinaleLive } from "@/components/FinaleLive";
import { ErrorState } from "@/components/ui";
import { getFinaleLive } from "@/lib/queries";

export const dynamic = "force-dynamic";
export const metadata = { title: "Finale — live" };

export default async function FinalePage() {
  let initial = null;
  let failed = false;
  try {
    initial = await getFinaleLive();
  } catch (error) {
    console.error("finale live page failed:", error);
    failed = true;
  }

  return (
    <div className="container page">
      <div className="page-head"><div><div className="crumbs"><Link href="/events">Events</Link></div><h1 className="page-title">Day 5 finale</h1><p className="page-sub">The live stage, capture objectives and the five-egg escape.</p></div></div>
      {failed ? <ErrorState title="Finale status unavailable" /> : <FinaleLive initial={initial} />}
    </div>
  );
}
