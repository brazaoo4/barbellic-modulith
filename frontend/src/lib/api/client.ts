import { ApiError, responseError } from "./problem";

type Options = { method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE"; body?: unknown };
const publicWrites = ["/auth/login", "/auth/register"];
export const sessionEnded = "barbellic:session-ended";
let session = 0;
let generation = 0;
let refreshPromise: Promise<void> | undefined;

export function changeSession() {
  session++;
  refreshPromise = undefined;
}

function send(path: string, { method = "GET", body }: Options = {}) {
  const headers = new Headers({ Accept: "application/json, application/problem+json" });
  if (body !== undefined) headers.set("Content-Type", "application/json");
  if (method !== "GET" && !publicWrites.includes(path)) {
    const token = document.cookie.split(/;\s*/).find((item) => item.startsWith("XSRF-TOKEN="));
    if (token) headers.set("X-XSRF-TOKEN", decodeURIComponent(token.slice("XSRF-TOKEN=".length)));
  }
  return fetch(`/api/v1${path}`, { method, headers, credentials: "include", cache: "no-store", body: JSON.stringify(body) });
}

function sameSession(original: number) {
  if (original !== session) throw new ApiError({ status: 401, detail: "Your session changed. Please try again." });
}

async function rotate(original: number) {
  sameSession(original);
  const response = await send("/auth/refresh", { method: "POST" });
  if (!response.ok) throw await responseError(response);
}

function refresh(original: number) {
  if (refreshPromise) return refreshPromise;
  // Cookies are shared between tabs. A waiting tab must recheck the session after acquiring the lock.
  const operation = navigator.locks
    ? navigator.locks.request("barbellic:refresh", async () => {
        sameSession(original);
        const me = await send("/auth/me");
        if (me.ok) return;
        if (me.status !== 401) throw await responseError(me);
        await rotate(original);
      })
    : rotate(original);
  refreshPromise = operation.then(() => { generation++; }).catch((error: unknown) => {
    if (original === session && error instanceof ApiError && error.status === 401) {
      changeSession();
      window.dispatchEvent(new Event(sessionEnded));
    }
    throw error;
  }).finally(() => { if (original === session) refreshPromise = undefined; });
  return refreshPromise;
}

export async function api<T>(path: string, options: Options = {}): Promise<T> {
  const original = session;
  const sentGeneration = generation;
  let response = await send(path, options);
  if (response.status === 401 && !publicWrites.includes(path) && path !== "/auth/refresh") {
    sameSession(original);
    if (generation === sentGeneration) await refresh(original);
    sameSession(original);
    response = await send(path, options);
    if (response.status === 401 && original === session) {
      changeSession();
      window.dispatchEvent(new Event(sessionEnded));
    }
  }
  if (!response.ok) throw await responseError(response);
  const text = await response.text();
  return text ? JSON.parse(text) as T : undefined as T;
}
