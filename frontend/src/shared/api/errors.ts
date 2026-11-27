import type { components } from './schema';

export type Problem = components['schemas']['Problem'];
export type ErrorCode = components['schemas']['ErrorCode'];

/** Thrown by every API hook so screens can branch on the stable `code`. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: ErrorCode | undefined;
  readonly problem: Problem | undefined;
  readonly retryAfter: number | undefined;
  constructor(status: number, problem: Problem | undefined, retryAfter?: number) {
    super(problem?.code ?? `HTTP_${status}`);
    this.status = status;
    this.code = problem?.code;
    this.problem = problem;
    this.retryAfter = retryAfter;
  }
  get fieldErrors() {
    return this.problem?.fieldErrors ?? [];
  }
  get params(): Record<string, unknown> {
    return (this.problem?.params as Record<string, unknown> | undefined) ?? {};
  }
}

/** Unwraps an openapi-fetch result: returns data or throws ApiError. */
export function unwrap<T>(result: { data?: T; error?: unknown; response: Response }): T {
  if (result.data !== undefined && result.response.ok) return result.data;
  const retry = Number(result.response.headers.get('Retry-After'));
  throw new ApiError(
    result.response.status,
    (result.error as Problem | undefined) ?? undefined,
    Number.isFinite(retry) && retry > 0 ? retry : undefined,
  );
}
