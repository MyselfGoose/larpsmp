import { notFound } from "next/navigation";
import { loadLabData } from "../data";
import { Mint } from "../directions/Mint";
import { Wire } from "../directions/Wire";
import { Dossier } from "../directions/Dossier";
import { Exchange } from "../directions/Exchange";

export const dynamic = "force-dynamic";

const DIRECTIONS = { mint: Mint, wire: Wire, dossier: Dossier, exchange: Exchange } as const;

export default async function LabDirection({ params }: { params: Promise<{ direction: string }> }) {
  const { direction } = await params;
  const View = DIRECTIONS[direction as keyof typeof DIRECTIONS];
  if (!View) notFound();
  const data = await loadLabData();
  return <View data={data} />;
}
