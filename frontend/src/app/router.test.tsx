import { useState, type ReactNode } from 'react';
import { beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MantineProvider } from '@mantine/core';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { I18nextProvider } from 'react-i18next';
import i18n from './i18n';
import '../shared/i18n/i18n';
import { theme, cssVariablesResolver } from './theme';
import { SessionProvider, useSession, type Account } from './session';
import { useLogout } from '../features/auth/api/useLogout';
import { routes } from './router';

// A fake backend: POST /auth/login and /auth/logout change who is logged in, GET /me reads it.
const backend = vi.hoisted(() => ({
  me: null as Account | null,
  loginAs: null as Account | null,
}));

vi.mock('../shared/api/client', () => {
  const response = (status: number) => ({ ok: status < 400, status, headers: new Headers() });
  const notFound = () => ({ data: undefined, error: { code: 'NOT_FOUND' }, response: response(404) });
  return {
    setLoggedIn: () => {},
    setOnSessionExpired: () => {},
    api: {
      GET: async (path: string) =>
        path === '/api/v1/me'
          ? { data: { authenticated: backend.me !== null, account: backend.me }, response: response(200) }
          : notFound(),
      POST: async (path: string) => {
        if (path === '/api/v1/auth/login') {
          backend.me = backend.loginAs;
          return { data: { authenticated: true, account: backend.loginAs }, response: response(200) };
        }
        if (path === '/api/v1/auth/logout') {
          backend.me = null;
          return { data: undefined, response: response(204) };
        }
        return notFound();
      },
    },
  };
});

const account = (role: Account['role']): Account => ({
  accountId: 1,
  role,
  firstName: 'Test',
  familyName: role,
  email: `${role.toLowerCase()}@test.dz`,
  emailVerified: true,
  language: 'en',
});

function Providers({ children }: { children: ReactNode }) {
  const [queryClient] = useState(() => new QueryClient({ defaultOptions: { queries: { retry: false } } }));
  return (
    <I18nextProvider i18n={i18n}>
      <QueryClientProvider client={queryClient}>
        <MantineProvider theme={theme} cssVariablesResolver={cssVariablesResolver}>
          <SessionProvider>{children}</SessionProvider>
        </MantineProvider>
      </QueryClientProvider>
    </I18nextProvider>
  );
}

function renderApp(path: string) {
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  render(
    <Providers>
      <RouterProvider router={router} />
    </Providers>,
  );
  return router;
}

async function logInAs(role: Account['role']) {
  backend.loginAs = account(role);
  const router = renderApp('/login');
  const user = userEvent.setup();
  await user.type(await screen.findByLabelText(/email or phone/i), `${role.toLowerCase()}@test.dz`);
  await user.type(screen.getByLabelText(/^password/i), 'a-password');
  await user.click(screen.getByRole('button', { name: 'Log in' }));
  return router;
}

beforeAll(async () => {
  // GET /auth/csrf at startup goes through plain fetch.
  vi.stubGlobal('fetch', async () => ({ ok: true, status: 204 }));
  globalThis.ResizeObserver ??= class {
    observe() {}
    unobserve() {}
    disconnect() {}
  } as unknown as typeof ResizeObserver;
  await i18n.changeLanguage('en');
});

beforeEach(() => {
  backend.me = null;
  backend.loginAs = null;
});

describe('one router, one session', () => {
  it('a patient logs in, lands on / and can open /appointments', async () => {
    const router = await logInAs('PATIENT');
    await waitFor(() => expect(router.state.location.pathname).toBe('/'));

    await act(() => router.navigate('/appointments'));
    expect(await screen.findByRole('heading', { name: 'My appointments' }, { timeout: 5000 })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/appointments');
  });

  it('a doctor logs in and lands on /doctor/agenda', async () => {
    const router = await logInAs('DOCTOR');
    await waitFor(() => expect(router.state.location.pathname).toBe('/doctor/agenda'));
    expect(await screen.findByRole('heading', { name: 'Agenda' }, { timeout: 5000 })).toBeInTheDocument();
  });

  it('an admin logs in and lands on /admin/applications', async () => {
    const router = await logInAs('ADMIN');
    await waitFor(() => expect(router.state.location.pathname).toBe('/admin/applications'));
    expect(await screen.findByRole('heading', { name: 'Applications' }, { timeout: 5000 })).toBeInTheDocument();
  });

  it('a patient opening /doctor/agenda sees the 403 page', async () => {
    backend.me = account('PATIENT');
    const router = renderApp('/doctor/agenda');
    expect(await screen.findByText('Not available for your account')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Agenda' })).not.toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/doctor/agenda');
  });

  it('a doctor opening /appointments sees the 403 page', async () => {
    backend.me = account('DOCTOR');
    renderApp('/appointments');
    expect(await screen.findByText('Not available for your account')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'My appointments' }, { timeout: 5000 })).not.toBeInTheDocument();
  });

  it('logout refreshes the session', async () => {
    backend.me = account('PATIENT');

    function Probe() {
      const { account: who, loading } = useSession();
      const logout = useLogout();
      if (loading) return null;
      return (
        <>
          <span>{who ? who.role : 'nobody'}</span>
          <button type="button" onClick={() => void logout()}>
            out
          </button>
        </>
      );
    }

    render(
      <Providers>
        <Probe />
      </Providers>,
    );
    expect(await screen.findByText('PATIENT')).toBeInTheDocument();
    await userEvent.setup().click(screen.getByRole('button', { name: 'out' }));
    expect(await screen.findByText('nobody')).toBeInTheDocument();
  });
});
