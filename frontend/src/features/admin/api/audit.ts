import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type AuditEntry = components['schemas']['AuditEntry'];

export type AuditQuery = { action?: string; actorEmail?: string; from?: string; to?: string; page: number; size: number };

/** EP-162: newest first; from and to default to the last 7 days, at most 12 months back (BR-31). */
export function useAuditEntries(q: AuditQuery) {
  return useQuery({
    queryKey: ['admin', 'audit', q],
    placeholderData: keepPreviousData,
    queryFn: async () =>
      unwrap(
        await api.GET('/api/v1/admin/audit', {
          params: { query: { action: q.action, actorEmail: q.actorEmail, from: q.from, to: q.to, page: q.page, size: q.size } },
        }),
      ),
  });
}

/** EP-163: the action filter's choices. */
export function useAuditActions() {
  return useQuery({
    queryKey: ['admin', 'audit', 'actions'],
    staleTime: 10 * 60_000,
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/audit/actions')),
  });
}
