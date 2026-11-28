import type { ReactNode } from 'react';
import { Container, Skeleton } from '@mantine/core';
import { Navigate, useLocation } from 'react-router-dom';
import { useSession } from './session';
import { ForbiddenPage } from '../shared/ui/SystemPages';

/** Patient screens: not logged in goes to login with returnTo; a doctor or admin gets the 403 page. */
export function RequirePatient({ children }: { children: ReactNode }) {
  const { account, loading } = useSession();
  const { pathname, search } = useLocation();
  if (loading) {
    return (
      <Container size="sm" py="xl">
        <Skeleton height={200} />
      </Container>
    );
  }
  if (__USE_MOCK__) return <>{children}</>; // the mock has no login screen yet
  if (!account) return <Navigate to={`/login?returnTo=${encodeURIComponent(pathname + search)}`} replace />;
  if (account.role !== 'PATIENT') return <ForbiddenPage />;
  return <>{children}</>;
}
