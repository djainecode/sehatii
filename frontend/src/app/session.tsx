import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import i18n from './i18n';
import { api, setLoggedIn, setOnSessionExpired } from '../shared/api/client';
import type { components } from '../shared/api/schema';

export type Account = components['schemas']['AccountSummary'];
export type Role = Account['role'];

/**
 * The one session source: the ['me'] query (GET /api/v1/me).
 * After a login, a logout or a registration verify, call
 * queryClient.invalidateQueries({ queryKey: ME_KEY }) so every guard and header sees the change.
 */
export const ME_KEY = ['me'] as const;

type Session = {
  loading: boolean;
  account: Account | null;
  /** A refresh failed during a session. Cleared as soon as an account is loaded again. */
  sessionExpired: boolean;
  clearSessionExpired: () => void;
  refetch: () => void;
};

const SessionContext = createContext<Session>({
  loading: true,
  account: null,
  sessionExpired: false,
  clearSessionExpired: () => {},
  refetch: () => {},
});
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
  const me = useQuery({ queryKey: ME_KEY, queryFn: loadMe, staleTime: 60_000, retry: false });
  const [sessionExpired, setSessionExpired] = useState(false);
  const account = me.data ?? null;

  useEffect(() => {
    setOnSessionExpired(() => {
      setLoggedIn(false);
      qc.setQueryData(ME_KEY, null);
      setSessionExpired(true);
    });
  }, [qc]);

  useEffect(() => {
    if (account) setSessionExpired(false);
  }, [account]);

  return (
    <SessionContext.Provider
      value={{
        loading: me.isLoading,
        account,
        sessionExpired,
        clearSessionExpired: () => setSessionExpired(false),
        refetch: () => void me.refetch(),
      }}
    >
      {children}
    </SessionContext.Provider>
  );
}
