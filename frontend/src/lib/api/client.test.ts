import { beforeEach, describe, expect, it, vi } from "vitest";
import { api, changeSession } from "./client";
import { ApiError, responseError } from "./problem";

beforeEach(() => {
  changeSession();
  document.cookie = "XSRF-TOKEN=sample%2Ftest; Path=/";
});

describe("cookie API", () => {
  it.each(["POST", "PATCH", "PUT", "DELETE"] as const)("sends the decoded CSRF cookie on %s", async (method) => {
    const fetcher = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetcher);
    await api("/example", { method });
    expect(fetcher.mock.calls[0][1].headers.get("X-XSRF-TOKEN")).toBe("sample/test");
    expect(fetcher.mock.calls[0][1].credentials).toBe("include");
  });
  it("rotates once and retries each of three requests once, including a late 401", async () => {
    let refreshes = 0;
    const calls = new Map<string, number>();
    let release!: () => void;
    const late = new Promise<void>((resolve) => { release = resolve; });
    vi.stubGlobal("fetch", async (path: string, options: RequestInit) => {
      if (path.endsWith("/refresh")) {
        expect((options.headers as Headers).get("X-XSRF-TOKEN")).toBe("sample/test");
        refreshes++;
        return new Response(null);
      }
      if (path.endsWith("/me")) return new Response(null, { status: 401 });
      const count = (calls.get(path) || 0) + 1;
      calls.set(path, count);
      if (count === 1) {
        if (path.endsWith("/third")) await late;
        return new Response(null, { status: 401 });
      }
      release();
      return Response.json({ ok: true });
    });
    const replies = await Promise.all(["/first", "/second", "/third"].map((path) => api(path)));
    expect(refreshes).toBe(1);
    expect([...calls.values()]).toEqual([2, 2, 2]);
    expect(replies).toEqual(Array(3).fill({ ok: true }));
  });
  it("preserves registration-disabled problem details without rotating", async () => {
    const problem = { status: 403, title: "Registration Disabled", type: "https://barbellic.com/errors/registration-disabled", detail: "Public registration is disabled." };
    const fetcher = vi.fn().mockResolvedValue(Response.json(problem, { status: 403 }));
    vi.stubGlobal("fetch", fetcher);
    const error = await api("/auth/register", { method: "POST" }).catch((cause: ApiError) => cause);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).isRegistrationDisabled()).toBe(true);
    expect((error as ApiError).message).toBe(problem.detail);
    expect(fetcher).toHaveBeenCalledTimes(1);
    expect(fetcher.mock.calls[0][1].headers.has("X-XSRF-TOKEN")).toBe(false);
  });
  it("handles non-JSON upstream errors", async () => {
    const error = await responseError(new Response("Unavailable", { status: 503 }));
    expect(error.isUpstreamUnavailable()).toBe(true);
  });
});
