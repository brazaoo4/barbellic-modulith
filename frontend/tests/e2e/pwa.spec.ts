import { expect, test } from "@playwright/test";
import { mockJournal } from "./fixtures";

test.use({ serviceWorkers: "allow" });
test("installable manifest and first offline navigation without private cached responses", async ({ context, page, request }) => {
  const state = await mockJournal(context);
  state.loggedIn = false;
  const manifest = await (await request.get("/manifest.webmanifest")).json();
  expect(manifest.display).toBe("standalone");
  expect(manifest.start_url).toBe("/");
  for (const size of [192, 512]) {
    const icon = manifest.icons.find((entry: { sizes: string }) => entry.sizes === `${size}x${size}`);
    const bytes = await (await request.get(icon.src)).body();
    expect(bytes.readUInt32BE(16)).toBe(size); expect(bytes.readUInt32BE(20)).toBe(size);
  }
  await page.goto("/login");
  await page.evaluate(() => navigator.serviceWorker.ready.then(() => true));
  await page.waitForFunction(() => !!navigator.serviceWorker.controller);
  await page.evaluate(() => fetch("/api/v1/auth/me"));
  const paths = await page.evaluate(async () => {
    const cache = await caches.open("barbellic-static-v1");
    return (await cache.keys()).map((r) => new URL(r.url).pathname);
  });
  expect(paths).toContain("/offline");
  expect(paths.every((path) => path === "/offline" || path.startsWith("/icons/") || path.startsWith("/_next/static/"))).toBe(true);
  await context.setOffline(true);
  await page.goto("/workouts/first-offline-visit");
  await expect(page.getByRole("heading", { name: "You’re offline" })).toBeVisible();
  await expect(page.getByRole("navigation")).toHaveCount(0);
  await context.setOffline(false);
  await page.getByRole("button", { name: "Try again" }).click();
  await expect(page.getByRole("heading", { name: "Welcome back" })).toBeVisible();
});
