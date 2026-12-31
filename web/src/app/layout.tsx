import type { Metadata } from "next";
import Link from "next/link";
import { Bricolage_Grotesque, Hanken_Grotesk, Spline_Sans_Mono } from "next/font/google";
import "./globals.css";
import { SiteNav } from "@/components/SiteNav";
import { AuthLink } from "@/components/AuthLink";
import { Suspense } from "react";

const display = Bricolage_Grotesque({
  subsets: ["latin"],
  variable: "--font-display",
  display: "swap",
});
const sans = Hanken_Grotesk({
  subsets: ["latin"],
  variable: "--font-sans",
  display: "swap",
});
const mono = Spline_Sans_Mono({
  subsets: ["latin"],
  variable: "--font-mono",
  display: "swap",
});

export const metadata: Metadata = {
  title: {
    default: "LarpSMP — Standings",
    template: "%s — LarpSMP",
  },
  description:
    "Live standings for the LarpSMP money competition: team wealth, player balances, and kill leaders.",
  robots: { index: true, follow: true },
};

export default function RootLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" className={`${display.variable} ${sans.variable} ${mono.variable}`}>
      <body>
        <a className="skip-link" href="#main">
          Skip to content
        </a>
        <header className="site-header">
          <div className="container bar">
            <Link className="brand" href="/" aria-label="LarpSMP home">
              <span className="brand-mark" aria-hidden="true">
                $
              </span>
              <span className="brand-type">
                <span className="brand-name">LarpSMP</span>
                <span className="brand-sub">The Money War · Public Standings</span>
              </span>
            </Link>
            <SiteNav />
            <Suspense>
              <AuthLink />
            </Suspense>
          </div>
        </header>
        <main id="main" className="main">
          <div className="container">{children}</div>
        </main>
        <footer className="site-footer">
          <div className="container">
            <span>LarpSMP · public standings</span>
            <span>All balances are whole dollars.</span>
          </div>
        </footer>
      </body>
    </html>
  );
}
