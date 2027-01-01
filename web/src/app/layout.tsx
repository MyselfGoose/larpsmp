import type { Metadata, Viewport } from "next";
import Link from "next/link";
import { Big_Shoulders, Hanken_Grotesk, Spline_Sans_Mono } from "next/font/google";
import { Suspense } from "react";
import "./globals.css";
import { SiteNav } from "@/components/SiteNav";
import { AuthLink } from "@/components/AuthLink";
import { LiveStrip } from "@/components/LiveStrip";
import { getLive, getTeamStandings } from "@/lib/queries";
import { stripModel, type StripModel } from "@/lib/live";

const shoulders = Big_Shoulders({ subsets: ["latin"], weight: ["600", "800"], variable: "--font-shoulders", display: "swap" });
const sans = Hanken_Grotesk({ subsets: ["latin"], variable: "--font-sans", display: "swap" });
const mono = Spline_Sans_Mono({ subsets: ["latin"], variable: "--font-mono", display: "swap" });

export const metadata: Metadata = {
  title: { default: "LarpSMP — The money war", template: "%s — LarpSMP" },
  description: "Live standings for the LarpSMP money competition: team wealth, player balances, events and the ledger.",
  robots: { index: true, follow: true },
};
export const viewport: Viewport = { themeColor: "#101311", colorScheme: "dark" };

async function initialStrip(): Promise<StripModel> {
  try {
    const [live, teams] = await Promise.all([getLive(), getTeamStandings()]);
    return stripModel(live, new Map(teams.map((t) => [t.team_id, t.team_name])));
  } catch {
    return { state: "offline", label: "Unavailable", items: ["Live status could not be loaded"], beatAt: null };
  }
}

async function Strip() {
  return <LiveStrip initial={await initialStrip()} />;
}

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en-GB" className={`${shoulders.variable} ${sans.variable} ${mono.variable}`}>
      <body>
        <a className="skip-link" href="#main">Skip to content</a>
        <header className="masthead">
          <div className="container masthead__bar">
            <Link className="wordmark" href="/" aria-label="LarpSMP home">
              <span>
                <span className="wordmark__name">LarpSMP</span>
                <span className="wordmark__sub">The money war</span>
              </span>
            </Link>
            <SiteNav />
            <Suspense fallback={<span className="account-link" aria-hidden="true">&nbsp;</span>}>
              <AuthLink />
            </Suspense>
          </div>
        </header>
        <Suspense fallback={null}>
          <Strip />
        </Suspense>
        <main id="main">{children}</main>
        <footer className="footer">
          <div className="container">
            <span>LarpSMP · the plugin is the bank; this site only reads it.</span>
            <span>Whole dollars. Times in the competition time zone.</span>
            <Link href="/updates">Updates</Link>
          </div>
        </footer>
      </body>
    </html>
  );
}
