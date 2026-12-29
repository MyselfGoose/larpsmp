import type { Metadata } from "next";
import Link from "next/link";
import "./globals.css";
import { SiteNav } from "@/components/SiteNav";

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
    <html lang="en">
      <body>
        <a className="skip-link" href="#main">
          Skip to content
        </a>
        <header className="site-header">
          <div className="container bar">
            <Link className="brand" href="/" aria-label="LarpSMP home">
              <span className="spark" aria-hidden="true" />
              LarpSMP
            </Link>
            <SiteNav />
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
