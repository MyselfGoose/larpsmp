import type { NextConfig } from "next";

// React's development build uses eval() for debugging; production never gets 'unsafe-eval'.
const devEval = process.env.NODE_ENV === "development" ? " 'unsafe-eval'" : "";

const nextConfig: NextConfig = {
  // The public site reads live data; never cache DB-backed pages at the CDN layer by default.
  // Lets a production build be rehearsed next to a running `next dev` (NEXT_DIST_DIR=.next-prod).
  distDir: process.env.NEXT_DIST_DIR || ".next",
  poweredByHeader: false,
  reactStrictMode: true,
  async headers() {
    // Baseline security headers appropriate for a public, read-only site (WEB-F §G).
    return [
      {
        source: "/:path*",
        headers: [
          // Production sits behind Caddy on HTTPS; tell browsers never to fall back to http.
          ...(process.env.NODE_ENV === "production" ? [{ key: "Strict-Transport-Security", value: "max-age=31536000" }] : []),
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "X-Frame-Options", value: "DENY" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=(), payment=()" },
          {
            key: "Content-Security-Policy",
            value: `default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'${devEval}; connect-src 'self'; base-uri 'self'; form-action 'self'; object-src 'none'; frame-ancestors 'none'`,
          },
        ],
      },
    ];
  },
};

export default nextConfig;
