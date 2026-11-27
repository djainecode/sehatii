import type { components } from './schema';

export type Problem = components['schemas']['Problem'];
export type ErrorCode = components['schemas']['ErrorCode'];

export interface FieldError {
  field: string;
  code: string;
  params?: Record<string, unknown>;
}

/** Thrown by every API hook so screens can branch on the stable `code`. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly problem: Problem | undefined;
  readonly retryAfter: number | undefined;
  readonly retryAfterSeconds: number | undefined;
  readonly requestId: string | undefined;

  constructor(status: number, problem: Problem | undefined, retryAfter?: number, requestId?: string) {
    super(problem?.code ?? `HTTP_${status}`);
    this.status = status;
    this.code = (problem?.code as string) ?? 'INTERNAL_ERROR';
    this.problem = problem;
    this.retryAfter = retryAfter;
    this.retryAfterSeconds = retryAfter;
    this.requestId = requestId ?? (problem?.requestId as string | undefined);
  }

  get fieldErrors(): FieldError[] {
    return (this.problem?.fieldErrors as FieldError[] | undefined) ?? [];
  }

  get params(): Record<string, unknown> {
    return (this.problem?.params as Record<string, unknown> | undefined) ?? {};
  }
}

/** The error a hook throws: the body as the backend sent it, plus Retry-After when there is one. */
export function toApiError(error: unknown, response: Response): ApiError {
  const body = (error ?? {}) as Partial<Problem>;
  const retry = Number(response.headers.get('Retry-After'));
  const retryAfter = Number.isFinite(retry) && retry > 0 ? retry : undefined;
  const requestId = (body.requestId as string | undefined) ?? response.headers.get('X-Request-Id') ?? undefined;
  return new ApiError(response.status, body as Problem, retryAfter, requestId);
}

/** Unwraps an openapi-fetch result: returns data or throws ApiError. */
export function unwrap<T>(result: { data?: T; error?: unknown; response: Response }): T {
  if (result.data !== undefined && result.response.ok) return result.data;
  const retry = Number(result.response.headers.get('Retry-After'));
  const retryAfter = Number.isFinite(retry) && retry > 0 ? retry : undefined;
  const requestId = ((result.error as Problem | undefined)?.requestId as string | undefined) ?? result.response.headers.get('X-Request-Id') ?? undefined;
  throw new ApiError(
    result.response.status,
    (result.error as Problem | undefined) ?? undefined,
    retryAfter,
    requestId,
  );
}
