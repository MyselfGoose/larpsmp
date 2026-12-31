import { notFound } from "next/navigation";
import { Big_Shoulders, Barlow_Condensed, IBM_Plex_Mono, IBM_Plex_Sans_Condensed, Chivo, Chivo_Mono } from "next/font/google";

const bigShoulders = Big_Shoulders({ subsets: ["latin"], variable: "--lab-mint-display", weight: ["600", "800"] });
const barlow = Barlow_Condensed({ subsets: ["latin"], variable: "--lab-wire-display", weight: ["500", "700", "800"] });
const plexMono = IBM_Plex_Mono({ subsets: ["latin"], variable: "--lab-dossier-mono", weight: ["400", "600"] });
const plexCond = IBM_Plex_Sans_Condensed({ subsets: ["latin"], variable: "--lab-dossier-sans", weight: ["400", "600"] });
const chivo = Chivo({ subsets: ["latin"], variable: "--lab-ex-sans", weight: ["400", "600", "800"] });
const chivoMono = Chivo_Mono({ subsets: ["latin"], variable: "--lab-ex-mono", weight: ["500", "700"] });

/** Design lab: prototypes only, never served in production. */
export default function LabLayout({ children }: { children: React.ReactNode }) {
  if (process.env.NODE_ENV === "production") notFound();
  return (
    <div className={`${bigShoulders.variable} ${barlow.variable} ${plexMono.variable} ${plexCond.variable} ${chivo.variable} ${chivoMono.variable}`}>
      {children}
    </div>
  );
}
