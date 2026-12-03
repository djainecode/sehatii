import { useState, type ReactNode } from 'react';
import { render } from '@testing-library/react';
import { MantineProvider } from '@mantine/core';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import '../../shared/i18n/i18n';

// jsdom has no ResizeObserver; Mantine's ScrollArea and Table.ScrollContainer use it.
if (!('ResizeObserver' in globalThis)) {
  globalThis.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  } as unknown as typeof ResizeObserver;
}

function Providers({ children, path }: { children: ReactNode; path: string }) {
  const [client] = useState(() => new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } }));
  return (
    <QueryClientProvider client={client}>
      <MantineProvider>
        <MemoryRouter initialEntries={[path]}>{children}</MemoryRouter>
      </MantineProvider>
    </QueryClientProvider>
  );
}

/** Renders a screen with the query client, Mantine and a router, in English. */
export function renderScreen(ui: ReactNode, path = '/') {
  return render(<Providers path={path}>{ui}</Providers>);
}

export const ok = <T,>(data: T, status = 200) => ({ data, error: undefined, response: { ok: true, status, headers: new Headers() } });
export const fail = (status: number, body: Record<string, unknown>) => ({
  data: undefined,
  error: { fieldErrors: [], params: {}, ...body },
  response: { ok: false, status, headers: new Headers() },
});
