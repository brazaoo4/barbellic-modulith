import { expect, test, type Page, type TestInfo } from "@playwright/test";
import { exerciseId, mockJournal, workoutId } from "./fixtures";

async function capture(page: Page, info: TestInfo, name: string) {
  const dismiss = page.getByRole("button", { name: "Dismiss message" });
  if (await dismiss.isVisible()) await dismiss.click();
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.evaluate(() => document.fonts.ready);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.screenshot({ path: info.outputPath(`${name}.png`), animations: "disabled" });
}

test("registration policy, login, CSRF bootstrap and logout", async ({ context, page }, info) => {
  const state = await mockJournal(context);
  state.loggedIn = false; state.registrationOff = true;
  await page.goto("/register");
  await page.getByLabel("Display name").fill("Alex");
  await page.getByLabel("Email", { exact: true }).fill("lifter@example.com");
  await page.getByLabel("Password", { exact: true }).fill("example-passphrase");
  await page.getByRole("button", { name: "Create account", exact: true }).click();
  await expect(page.getByText("Public registration is turned off", { exact: false })).toBeVisible();
  await page.getByRole("link", { name: "Log in" }).click();
  await expect(page.getByRole("heading", { name: "Welcome back" })).toBeVisible();
  await capture(page, info, "login");
  await page.getByLabel("Email", { exact: true }).fill("lifter@example.com");
  await page.getByLabel("Password", { exact: true }).fill("example-passphrase");
  await page.getByRole("button", { name: "Log in" }).click();
  await expect(page.getByText("Training Load", { exact: true })).toBeVisible();
  const login = state.calls.findIndex((call) => call.path === "/auth/login");
  expect(state.calls[login + 1].path).toBe("/auth/me");
  await page.getByRole("link", { name: "Settings", exact: true }).click();
  await page.getByRole("button", { name: "Log out" }).click();
  await expect(page).toHaveURL(/\/login$/);
  expect(state.calls.find((call) => call.path === "/auth/logout")?.csrf).toBe("journal-csrf");
});

test("three simultaneous 401s rotate once and replay three reads", async ({ context, page }) => {
  const state = await mockJournal(context);
  const paths = ["/progression/dashboard", "/progression/volume/weekly", "/progression/body-measurements"];
  const failed = new Set<string>();
  let release!: () => void;
  const allArrived = new Promise<void>((resolve) => { release = resolve; });
  await context.route("**/api/v1/progression/**", async (route) => {
    const path = new URL(route.request().url()).pathname.replace("/api/v1", "");
    if (paths.includes(path) && !failed.has(path)) {
      failed.add(path);
      if (failed.size === 3) { state.expired = true; release(); }
      await allArrived;
      await route.fulfill({ status: 401, json: { status: 401 } });
    } else await route.fallback();
  });
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "Body progress" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Weekly Volume" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Training Load" })).toBeVisible();
  expect(failed.size).toBe(3);
  expect(state.calls.filter((c) => c.path === "/auth/refresh")).toHaveLength(1);
  for (const path of paths) expect(state.calls.filter((c) => c.path === path)).toHaveLength(1);
});

test("two tabs share the rotated session", async ({ context, page }) => {
  const state = await mockJournal(context), second = await context.newPage();
  await Promise.all([page.goto("/"), second.goto("/")]);
  await Promise.all([page, second].map((tab) => expect(tab.getByRole("heading", { name: "Training Load" })).toBeVisible()));
  state.expired = true;
  await Promise.all([page.reload(), second.reload()]);
  await Promise.all([page, second].map((tab) => expect(tab.getByRole("heading", { name: "Training Load" })).toBeVisible()));
  expect(state.calls.filter((c) => c.path === "/auth/refresh")).toHaveLength(1);
});

test("dashboard, week inspection and paginated workout filters", async ({ context, page }, info) => {
  await mockJournal(context);
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "Tracked lifts" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Weekly Volume" })).toBeVisible();
  await expect(page.getByText("UTC weeks")).toHaveCount(0);
  await expect(page.locator(".desktop-nav").getByRole("button", { name: "kg" })).toHaveCount(0);
  await expect(page.getByText("Nov 23 · 3.4k kg · 3 sessions")).toBeVisible();
  await expect(page.getByText("Last 100 kg × 5 · Next 102.5 kg")).toBeVisible();
  await expect(page.getByText("Showing 1–6 of 8")).toBeVisible();
  await expect(page.locator(".meter-ticks > span")).toHaveCount(18);
  await capture(page, info, "dashboard");
  const slider = page.getByRole("slider", { name: "Inspect Weekly lifted volume" });
  await slider.focus(); await slider.press("Home");
  await expect(page.getByText("Sep 7 · 1.3k kg · 3 sessions")).toBeVisible();
  await page.getByRole("radio", { name: "4w", exact: true }).check();
  await expect(page.getByText("Nov 2", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Next" }).click();
  await expect(page.getByText("Showing 7–8 of 8")).toBeVisible();
  await expect(page.getByText("Leg Press")).toBeVisible();
  await page.getByRole("searchbox", { name: "Search tracked lifts" }).fill("squat");
  await expect(page.getByText("Showing 1–1 of 1")).toBeVisible();
  await expect(page.getByText("Back Squat")).toBeVisible();
  await page.getByRole("button", { name: "Clear search" }).click();
  await expect(page.getByText("Showing 1–6 of 8")).toBeVisible();
  await page.getByRole("link", { name: "View all" }).click();
  await page.getByRole("button", { name: "Next" }).click();
  await expect(page.getByText("2 / 2")).toBeVisible();
  await page.getByRole("radio", { name: "Flagged only" }).check();
  await expect(page.getByText("1 total")).toBeVisible();
  await page.getByRole("radio", { name: "Clean only" }).check();
  await expect(page.getByText("20 total")).toBeVisible();
});

test("disconnected lifters keep history and new users can skip onboarding", async ({ context, page }) => {
  const state = await mockJournal(context);
  state.hevy.status = "DISCONNECTED"; state.dashboard.recentWorkouts = []; state.dashboard.workoutsCompletedLast30Days = 0;
  await Promise.all([page.waitForResponse((res) => res.url().includes("workouts?page=0&size=1")), page.goto("/")]);
  await expect(page.getByRole("heading", { name: "Recent workouts" })).toBeVisible();
  await expect(page.getByText("Start with your first sync")).toHaveCount(0);
  state.history = [];
  await page.reload();
  await page.getByRole("link", { name: "Get started" }).click();
  await page.getByRole("radio", { name: "Hevy PRO Key" }).check();
  await page.getByLabel("Hevy PRO API key", { exact: true }).fill("fixture-key");
  await page.getByRole("button", { name: "Connect Hevy" }).click();
  await expect(page.getByRole("heading", { name: "Choose your notifications" })).toBeVisible();
  await page.getByRole("link", { name: "Skip to Dashboard" }).click();
  await expect(page.getByRole("heading", { name: "Training Load" })).toBeVisible();
});

test("duplicate lift blocks, pending reports, fresh Prompt Packs and rollback", async ({ context, page }, info) => {
  const state = await mockJournal(context);
  state.pendingReport = true;
  await page.addInitScript(() => {
    Object.defineProperty(navigator, "clipboard", { configurable: true, value: { writeText: () => Promise.reject(new Error("Denied")) } });
  });
  await page.goto(`/workouts/${workoutId}`);
  await expect(page.getByText("Preparing your workout review…")).toBeVisible();
  await page.getByRole("button", { name: "Fetch & Copy Prompt Pack" }).click();
  await expect(page.getByText("Your Prompt Pack is still being prepared.", { exact: false })).toBeVisible();
  const keep = page.getByRole("radio", { name: "Keep real", exact: true });
  state.patchFailure = true;
  await keep.first().click();
  await expect(page.getByText("The workout changed. Try again.")).toBeVisible();
  await expect(page.getByRole("radio", { name: "Excluded" }).first()).toBeChecked();
  state.patchFailure = false;
  await keep.first().check();
  await expect(keep.nth(1)).toBeChecked();
  await expect(page.getByText(/1,000 kg lifted/)).toBeVisible();
  await expect(page.getByText("1m · 40 m")).toBeVisible();
  await expect(page.locator(".excluded-set")).toHaveCount(0);
  state.pendingReport = false;
  await page.getByRole("button", { name: "Check again" }).click();
  await expect(page.getByRole("button", { name: "Copy Prompt Pack", exact: true })).toBeVisible();
  await capture(page, info, "workout");
  await page.getByLabel("Recovery note").fill("Slept 6.5h");
  await page.getByRole("button", { name: "Save note" }).click();
  await expect(page.getByText("Recovery note saved.")).toBeVisible();
  expect(state.notes[0].relatedWorkoutId).toBe(workoutId);
  state.report.portablePromptPackMarkdown = "# Updated pack\nIncludes the new recovery note.";
  await page.getByRole("button", { name: "Copy Prompt Pack", exact: true }).click();
  await expect(page.getByRole("dialog")).toBeVisible();
  await expect(page.getByLabel("Prompt Pack preview")).toHaveValue(state.report.portablePromptPackMarkdown);
});

test("exercise progress separates flagged sessions and coach keeps its note feed", async ({ context, page }, info) => {
  const state = await mockJournal(context);
  await page.goto(`/exercises/${exerciseId}`);
  await expect(page.getByText("Best Set")).toBeVisible();
  await expect(page.getByText("100 kg × 5", { exact: true }).first()).toBeVisible();
  await expect(page.getByText("Lifting heavier over your last 5 sessions")).toBeVisible();
  await expect(page.getByRole("button", { name: "How trend is calculated" })).toBeVisible();
  await page.getByRole("button", { name: "How trend is calculated" }).click();
  await expect(page.locator(".info-tip p")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  const tipBox = await page.locator(".info-tip p").boundingBox();
  expect(tipBox).not.toBeNull();
  const hitInsideTip = await page.evaluate(
    ({ x, y }) => Boolean(document.elementFromPoint(x, y)?.closest(".info-tip")),
    { x: tipBox!.x + tipBox!.width / 2, y: tipBox!.y + tipBox!.height - 6 },
  );
  expect(hitInsideTip).toBe(true);
  await page.getByRole("heading", { name: "Barbell Bench Press" }).click();
  await expect(page.locator(".info-tip p")).toHaveCount(0);
  await expect(page.getByRole("radio", { name: "Top weight" })).toBeChecked();
  await expect(page.locator("[data-series=flagged]")).toHaveCount(1);
  await capture(page, info, "exercise");
  await page.getByRole("radio", { name: "Volume" }).check();
  await expect(page.locator(".plot-pill")).toHaveText("Nov 24 · 1.9k kg · Top 100 kg × 5");
  await page.getByRole("radio", { name: "Est. 1RM" }).check();
  await expect(page.locator(".plot-pill")).toContainText("est. 1RM");
  await page.getByRole("radio", { name: "Keep real" }).click();
  await expect(page.locator("[data-series=flagged]")).toHaveCount(0);
  await Promise.all([
    page.waitForResponse((res) => res.url().includes(`/exercises/${exerciseId}/unilateral`) && res.request().method() === "PATCH"),
    page.getByRole("radio", { name: "Unilateral (÷2)" }).check(),
  ]);
  await expect(page.getByText("2/side", { exact: false }).first()).toBeVisible();
  expect(state.calls.some((c) => c.path === `/progression/exercises/${exerciseId}/unilateral` && c.method === "PATCH" && c.csrf === "journal-csrf")).toBe(true);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await Promise.all([
    page.waitForResponse((res) => res.url().includes(`/exercises/${exerciseId}/unilateral`) && res.request().method() === "PATCH"),
    page.getByRole("radio", { name: "Standard" }).check(),
  ]);
  await expect(page.getByText("2/side", { exact: false })).toHaveCount(0);
  state.admin.provider = "GEMINI";
  state.admin.modelName = "gemini-3.5-flash-lite";
  await page.getByRole("link", { name: "Coach", exact: true }).click();
  await expect(page.getByText("Gemini · gemini-3.5-flash-lite")).toBeVisible();
  await page.getByLabel("Recovery note").fill("Slept 6.5h, left shoulder feels tight");
  await page.getByRole("button", { name: "Save note" }).click();
  await expect(page.getByText("Sleep 6.5h", { exact: true })).toBeVisible();
  await capture(page, info, "coach");
  await context.grantPermissions(["clipboard-read", "clipboard-write"]);
  await page.getByRole("link", { name: "Open workout review" }).click();
  await expect(page.getByText("AI coaching is off")).toHaveCount(0);
  await expect(page.getByText(/No AI review generated for this workout yet/)).toBeVisible();
  await page.getByRole("button", { name: "Generate AI review" }).click();
  await expect(page.getByRole("heading", { name: "Session review" })).toBeVisible();
  await expect(page.getByText("102.5 kg").first()).toBeVisible();
  await page.getByLabel("Ask your coach").fill("Should I add weight next session?");
  await page.getByRole("button", { name: "Send message" }).click();
  await expect(page.getByText("Hold 100 kg until you hit 8 clean reps.")).toBeVisible();
  await expect(page.locator(".coach-thread").getByRole("heading", { name: "Session review" })).toBeVisible();
  await expect(page.locator(".coach-thread").getByText("Hold 100 kg until you hit 8 clean reps.")).toBeVisible();
  const coachBox = await page.locator(".coach-card").boundingBox();
  expect(coachBox).not.toBeNull();
  expect(coachBox!.height).toBeLessThanOrEqual(760);
  await capture(page, info, "workout-coach");
  await page.getByRole("button", { name: "Expand AI Coach" }).click();
  await expect(page.getByRole("dialog").getByText("Hold 100 kg until you hit 8 clean reps.")).toBeVisible();
  await page.screenshot({ path: info.outputPath("workout-coach-expanded.png"), animations: "disabled" });
  await page.getByRole("button", { name: "Close dialog" }).click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await page.getByRole("link", { name: "Barbell Bench Press" }).first().click();
  await expect(page).toHaveURL(new RegExp(`/exercises/${exerciseId}$`));
  await page.getByRole("button", { name: "Go back" }).click();
  await expect(page).toHaveURL(new RegExp(`/workouts/${workoutId}(#.*)?$`));
  await page.getByRole("button", { name: "Copy Prompt Pack", exact: true }).click();
  await expect(page.getByText("Prompt Pack copied.")).toBeVisible();
  expect((await page.evaluate(() => navigator.clipboard.readText())).replace(/\r\n/g, "\n")).toBe(state.report.portablePromptPackMarkdown);
});

test("body measurements use kilograms on the wire and retain the device preference", async ({ context, page }, info) => {
  const state = await mockJournal(context);
  await page.goto("/settings");
  await page.getByRole("radio", { name: "lb", exact: true }).check();
  await page.reload();
  await expect(page.getByRole("radio", { name: "lb", exact: true })).toBeChecked();
  await page.getByRole("link", { name: "Body measurements", exact: true }).click();
  await page.getByRole("radio", { name: "1y" }).check();
  await page.getByRole("button", { name: "Log measurement" }).click();
  await page.getByRole("button", { name: "Measured at", exact: false }).click();
  await expect(page.getByRole("group", { name: "Select date and time" })).toBeVisible();
  await capture(page, info, "body-picker");
  await page.getByRole("button", { name: "Done", exact: true }).click();
  await page.getByRole("button", { name: "Save measurement" }).click();
  await expect(page.getByText("Enter a weight or body fat percentage.")).toBeVisible();
  await page.getByLabel("Weight (lb)", { exact: true }).fill("220.46226218");
  await page.getByLabel("Notes", { exact: false }).fill("After training");
  await page.getByRole("button", { name: "Save measurement" }).click();
  await expect(page.getByText("After training")).toBeVisible();
  expect(state.measurements.at(-1)?.weightKg).toBeCloseTo(100, 8);
  expect(Date.parse(state.measurements.at(-1)!.takenAt)).toBeGreaterThan(0);
  await page.getByRole("button", { name: /Delete measurement from/ }).first().click();
  await page.getByRole("button", { name: "Delete measurement", exact: true }).click();
  await expect(page.getByText("After training")).toHaveCount(0);
});

test("missing workouts and non-admin direct links are handled without exposing admin settings", async ({ context, page }) => {
  const state = await mockJournal(context);
  await page.goto("/workouts/missing");
  await expect(page.getByRole("heading", { name: "Workout not found" })).toBeVisible();
  await page.goto("/settings/admin");
  await expect(page).toHaveURL(/\/settings$/);
  await expect(page.getByRole("link", { name: "Admin AI settings" })).toHaveCount(0);
  expect(state.calls.some((c) => c.path.startsWith("/admin/"))).toBe(false);
});

test("Hevy, Telegram, Discord and global AI settings", async ({ context, page }, info) => {
  const state = await mockJournal(context);
  state.user.role = "ROLE_ADMIN"; state.syncOutage = true; state.telegramOff = true;
  await page.goto("/settings");
  await expect(page.getByRole("button", { name: "Connect Discord", exact: true })).toBeVisible();
  await capture(page, info, "settings");
  await page.getByRole("button", { name: "Sync now" }).click();
  await expect(page.getByText(/Hevy is unavailable/)).toBeVisible();
  await page.getByRole("button", { name: "Disconnect Hevy" }).click();
  await page.getByRole("button", { name: "Confirm disconnect" }).click();
  await page.getByLabel("Hevy email", { exact: true }).fill("lifter@example.com");
  await page.getByLabel("Hevy password", { exact: true }).fill("fixture-password");
  await page.getByRole("button", { name: "Connect Hevy" }).click();
  await expect(page.getByRole("button", { name: "Sync now" })).toBeVisible();
  await page.getByRole("button", { name: "Connect Telegram" }).click();
  await expect(page.getByText("Telegram notifications are disabled on this server.")).toBeVisible();
  state.telegramOff = false;
  await page.getByRole("button", { name: "Connect Telegram" }).click();
  await expect(page.getByRole("link", { name: "Open in Telegram" })).toHaveAttribute("href", /^https:\/\/t\.me\//);
  state.channels.push({ channel: "TELEGRAM", connected: true, enabled: true, linkedAt: new Date().toISOString() });
  await page.getByRole("button", { name: "Disconnect Telegram" }).click();
  await expect(page.getByRole("button", { name: "Connect Telegram" })).toBeVisible();
  await page.getByLabel("Discord webhook URL", { exact: true }).fill("https://discord.com/api/webhooks/123/demo");
  await page.getByRole("button", { name: "Connect Discord" }).click();
  await expect(page.getByText("Webhook URL encrypted & write-only.")).toBeVisible();
  await page.getByRole("button", { name: "Remove webhook" }).click();
  await expect(page.getByLabel("Discord webhook URL", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Delete training data" }).click();
  await page.getByRole("button", { name: "Delete only" }).click();
  await expect(page.getByText(/Training data deleted/)).toBeVisible();
  expect(state.calls.some((c) => c.path === "/account/training-data" && c.method === "DELETE")).toBe(true);
  await page.getByRole("link", { name: "Admin AI settings" }).click();
  await page.getByLabel("Provider", { exact: true }).selectOption("GROQ");
  await page.getByLabel("API key", { exact: true }).fill("test-only-provider-key");
  await page.getByRole("button", { name: "Save settings" }).click();
  await expect(page.getByText("Admin override", { exact: true })).toBeVisible();
  await expect(page.getByLabel("API key", { exact: true })).toHaveValue("");
  await page.getByRole("button", { name: "Reset to server defaults" }).click();
  await page.getByRole("button", { name: "Confirm reset" }).click();
  await expect(page.getByText("Server .env default")).toBeVisible();
});
