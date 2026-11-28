import { createContext, useContext, useEffect, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import i18n from './i18n';
import { api, setLoggedIn, setOnSessionExpired } from '../shared/api/client';
import type { components } from '../shared/api/schema';

export type Account = components['schemas']['AccountSummary'];
type Session = { loading: boolean; account: Account | null; refetch: () => void };

const SessionContext = createContext<Session>({ loading: true, account: null, refetch: () => {} });
export const useSession = () => useContext(SessionContext);

let csrfDone: Promise<unknown> | null = null;

/** The two startup calls: GET /auth/csrf, then GET /me. */
async function loadMe(): Promise<Account | null> {
  csrfDone ??= fetch('/api/v1/auth/csrf', { credentials: 'include' }).catch(() => null);
  await csrfDone;
  const { data } = await api.GET('/api/v1/me');
  const account = data?.authenticated ? data.account : null;
  setLoggedIn(!!account);
  // At login the account's language wins.
  if (account && account.language !== i18n.language.slice(0, 2)) void i18n.changeLanguage(account.language);
  return account;
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const qc = useQueryClient();
  const me = useQuery({ queryKey: ['me'], queryFn: loadMe, staleTime: 60_000, retry: false });

  useEffect(() => {
    setOnSessionExpired(() => {
      setLoggedIn(false);
      qc.setQueryData(['me'], null);
    });
  }, [qc]);

  return (
    <SessionContext.Provider value={{ loading: me.isLoading, account: me.data ?? null, refetch: () => void me.refetch() }}>
      {children}
    </SessionContext.Provider>
  );
}
