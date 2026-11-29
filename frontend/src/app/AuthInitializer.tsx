import { useEffect, useState, type ReactNode } from 'react';
import { useAuthStore, type Account } from './authStore';
import { Center, Loader } from '@mantine/core';
import { api, setLoggedIn } from '../shared/api/client';

export function AuthInitializer({ children }: { children: ReactNode }) {
  const [ready, setReady] = useState(false);
  const setAccount = useAuthStore((s) => s.setAccount);

  useEffect(() => {
    let mounted = true;

    async function init() {
      // 1. GET /api/v1/auth/csrf: answers 204 and sets the XSRF-TOKEN cookie
      try {
        await api.GET('/api/v1/auth/csrf', {});
      } catch {
        // Fallback / proxy handle
      }

      // 2. GET /api/v1/me
      try {
        const { data, response } = await api.GET('/api/v1/me', {});
        if (!mounted) return;

        if (response.ok && data?.authenticated && data.account) {
          setAccount(data.account as Account);
        } else {
          setLoggedIn(false);
        }
      } catch {
        if (!mounted) return;
        setLoggedIn(false);
      } finally {
        if (mounted) {
          setReady(true);
        }
      }
    }

    init();

    return () => {
      mounted = false;
    };
  }, [setAccount]);

  if (!ready) {
    return (
      <Center style={{ minHeight: '100vh' }}>
        <Loader size="lg" color="teal" />
      </Center>
    );
  }

  return <>{children}</>;
}
