import createClient from 'openapi-fetch';
import type { paths } from './schema';

const SAFE = new Set(['GET', 'HEAD', 'OPTIONS']);

// The app sets this when it knows it is logged in (after GET /me or a login) and clears it on logout.
let loggedIn = false;
export function setLoggedIn(value: boolean) { loggedIn = value; }

// The app registers what to do when a refresh fails during a session (show the "session expired" banner).
let onSessionExpired: () => void = () => {};
export function setOnSessionExpired(handler: () => void) { onSessionExpired = handler; }

function readCookie(name: string): string | null {
  const match = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'));
  return match ? decodeURIComponent(match[1]) : null;
}

function withCsrf(request: Request): Request {
  if (SAFE.has(request.method)) return request;
  const token = readCookie('XSRF-TOKEN') ?? (__USE_MOCK__ ? 'mock' : null);
  if (!token) return request;
  const headers = new Headers(request.headers);
  headers.set('X-XSRF-TOKEN', token);
  return new Request(request, { headers });
}

async function codeOf(response: Response): Promise<string | undefined> {
  const body = await response.clone().json().catch(() => null);
  return body?.code;
}

let refreshing: Promise<boolean> | null = null;

function refreshOnce(): Promise<boolean> {
  if (!refreshing) {
    refreshing = fetch(withCsrf(new Request('/api/v1/auth/refresh', { method: 'POST', credentials: 'include' })))
      .then((r) => r.ok)
      .catch(() => false)
      .finally(() => { refreshing = null; });
  }
  return refreshing;
}

async function fetchWithRules(input: Request): Promise<Response> {
  const retry = input.clone();
  let response = await fetch(withCsrf(input));
  const path = new URL(input.url, window.location.origin).pathname;

  // 403 CSRF_INVALID: get a fresh CSRF cookie, then retry once.
  if (response.status === 403 && (await codeOf(response)) === 'CSRF_INVALID') {
    await fetch('/api/v1/auth/csrf', { credentials: 'include' });
    return fetch(withCsrf(retry.clone()));
  }

  // 401 NOT_AUTHENTICATED: refresh only during a session, never on auth or guest calls.
  const isStartupMe = path === '/api/v1/me' && input.method === 'GET';
  if (response.status !== 401 || path.startsWith('/api/v1/auth/') || path.startsWith('/api/v1/guest/')) return response;
  if (!loggedIn && !isStartupMe) return response;
  if ((await codeOf(response)) !== 'NOT_AUTHENTICATED') return response;
  if (!(await refreshOnce())) {
    if (loggedIn) { loggedIn = false; onSessionExpired(); }
    return response;
  }
  response = await fetch(withCsrf(retry));
  return response;
}

export const api = createClient<paths>({
  baseUrl: '',
  credentials: 'include',
  fetch: fetchWithRules,
});
