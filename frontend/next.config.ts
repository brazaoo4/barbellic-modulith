import type { NextConfig } from "next";

const backend = (process.env.BACKEND_INTERNAL_URL || "http://localhost:8080").replace(/\/$/, "");

const config: NextConfig = {
  output: "standalone",
  experimental: {
    // Allow Playwright-backed Hevy OAuth login and initial sync to complete cleanly through the proxy.
    proxyTimeout: 120_000,
  },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backend}/api/:path*` }];
  },
  async headers() {
    return [{
      source: "/sw.js",
      headers: [{ key: "Cache-Control", value: "no-cache, no-store, must-revalidate" }],
    }];
  },
};
export default config;
