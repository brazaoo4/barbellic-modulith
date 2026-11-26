import { defineConfig } from "@playwright/test";

const baseURL = "http://127.0.0.1:3163";
export default defineConfig({
  testDir: "./tests/e2e",
  fullyParallel: true,
  workers: 3,
  use: { baseURL, serviceWorkers: "block", trace: "retain-on-failure", screenshot: "only-on-failure" },
  projects: [
    { name: "mobile", use: { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true } },
    { name: "desktop", use: { viewport: { width: 1280, height: 800 } } },
  ],
  webServer: {
    command: "npm run build && npm run start",
    env: { PORT: "3163", HOSTNAME: "127.0.0.1" },
    url: `${baseURL}/offline`,
    timeout: 120_000,
  },
});
