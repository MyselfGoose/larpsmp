import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // The public site reads live data; never cache DB-backed pages at the CDN layer by default.
  poweredByHeader: false,
  reactStrictMode: true,
  async headers() {
    // Baseline security headers appropriate for a public, read-only site (WEB-F §G).
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "X-Frame-Options", value: "DENY" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          {
            key: "Content-Security-Policy",
            value:
              "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; connect-src 'self'; base-uri 'self'; frame-ancestors 'none'",
          },
        ],
      },
    ];
  },
};

export default nextConfig;
