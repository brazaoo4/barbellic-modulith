import type { ProblemDetail } from "./types";

export class ApiError extends Error {
  readonly status: number;
  readonly type?: string;
  readonly title?: string;
  readonly detail?: string;
  constructor(problem: ProblemDetail) {
    super(problem.detail || problem.title || `The server returned ${problem.status}.`);
    this.name = "ApiError";
    this.status = problem.status;
    this.type = problem.type;
    this.title = problem.title;
    this.detail = problem.detail;
  }
  isRegistrationDisabled() { return this.status === 403 && this.type === "https://barbellic.com/errors/registration-disabled"; }
  isUpstreamUnavailable() { return this.status === 503; }
}

export async function responseError(response: Response) {
  let problem: Partial<ProblemDetail> = {};
  try { problem = await response.json() ?? {}; } catch { /* A proxy may send a non-JSON error. */ }
  return new ApiError({ ...problem, status: response.status, title: problem.title || response.statusText });
}

export function errorMessage(error: unknown) {
  if (error instanceof ApiError) return error.message;
  return "Couldn’t reach your server. Check your connection and try again.";
}
