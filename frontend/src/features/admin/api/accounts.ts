import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type Role = components['schemas']['Role'];
export type AccountStatus = components['schemas']['AccountStatus'];
export type AccountListItem = components['schemas']['AccountListItem'];
export type AccountDetail = components['schemas']['AccountDetail'];
export type AdminDoctor = components['schemas']['AdminDoctor'];
export type LockedFieldsUpdate = components['schemas']['LockedFieldsUpdate'];
export type FutureAppointmentsSummary = components['schemas']['FutureAppointmentsSummary'];

export type AccountsQuery = { role?: Role; status?: AccountStatus; setupPending?: boolean; q?: string; page: number; size: number };

const ACCOUNTS_KEY = ['admin', 'accounts'] as const;

/** EP-154: ADM-04's list. `q` needs at least 2 characters; a phone matches in local or international form. */
export function useAccounts(q: AccountsQuery) {
  return useQuery({
    queryKey: [...ACCOUNTS_KEY, q],
    placeholderData: keepPreviousData,
    queryFn: async () =>
      unwrap(
        await api.GET('/api/v1/admin/accounts', {
          params: {
            query: {
              role: q.role,
              status: q.status,
              setupPending: q.setupPending,
              q: q.q && q.q.trim().length >= 2 ? q.q.trim() : undefined,
              page: q.page,
              size: q.size,
            },
          },
        }),
      ),
  });
}

/** EP-155: the drawer's account part. */
export function useAccount(id: number | null) {
  return useQuery({
    queryKey: ['admin', 'account', id],
    enabled: id !== null,
    retry: false,
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/accounts/{accountId}', { params: { path: { accountId: id! } } })),
  });
}

/** EP-164: the drawer's doctor part and the locked-field form. */
export function useAdminDoctor(id: number | null) {
  return useQuery({
    queryKey: ['admin', 'doctor', id],
    enabled: id !== null,
    retry: false,
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/doctors/{accountId}', { params: { path: { accountId: id! } } })),
  });
}

/** EP-160: the cancel-all preview. */
export function useFutureAppointments(id: number | null, enabled: boolean) {
  return useQuery({
    queryKey: ['admin', 'doctor', id, 'future'],
    enabled: id !== null && enabled,
    retry: false,
    queryFn: async () =>
      unwrap(await api.GET('/api/v1/admin/doctors/{accountId}/future-appointments', { params: { path: { accountId: id! } } })),
  });
}

function useStoreAccount(id: number) {
  const qc = useQueryClient();
  return (a: AccountDetail) => {
    qc.setQueryData(['admin', 'account', id], a);
    void qc.invalidateQueries({ queryKey: ACCOUNTS_KEY });
    void qc.invalidateQueries({ queryKey: ['admin', 'stats'] });
    void qc.invalidateQueries({ queryKey: ['admin', 'doctor', id] });
  };
}

/** EP-156: reason required; sign-in stops and a doctor leaves search. */
export function useSuspendAccount(id: number) {
  const store = useStoreAccount(id);
  return useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/admin/accounts/{accountId}/suspend', { params: { path: { accountId: id } }, body: { reason } })),
    onSuccess: store,
  });
}

/** EP-157: reason required; restores sign-in and, for a doctor, the listing. */
export function useReactivateAccount(id: number) {
  const store = useStoreAccount(id);
  return useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/admin/accounts/{accountId}/reactivate', { params: { path: { accountId: id } }, body: { reason } })),
    onSuccess: store,
  });
}

/** EP-057 from ADM-04: a doctor or an admin whose setup isn't completed. */
export function useResendAccountSetupLink(id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/admin/accounts/{accountId}/resend-setup-link', { params: { path: { accountId: id } } })),
    onSuccess: (setupLink) => {
      qc.setQueryData<AccountDetail>(['admin', 'account', id], (old) => (old ? { ...old, setupLink } : old));
      void qc.invalidateQueries({ queryKey: ACCOUNTS_KEY });
    },
  });
}

/** EP-158: the new admin gets a one-time setup link. */
export function useCreateAdmin() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (email: string) => unwrap(await api.POST('/api/v1/admin/admins', { body: { email } })),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ACCOUNTS_KEY });
      void qc.invalidateQueries({ queryKey: ['admin', 'stats'] });
    },
  });
}

/** EP-159: on the doctor's request; the slug never changes. */
export function useUpdateLockedFields(id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: LockedFieldsUpdate) =>
      unwrap(await api.PUT('/api/v1/admin/doctors/{accountId}/locked-fields', { params: { path: { accountId: id } }, body })),
    onSuccess: (d) => {
      qc.setQueryData(['admin', 'doctor', id], d);
      void qc.invalidateQueries({ queryKey: ['admin', 'account', id] });
      void qc.invalidateQueries({ queryKey: ACCOUNTS_KEY });
    },
  });
}

/** EP-161: a suspended doctor only; patients get the normal, neutral notice. The reason goes to the audit log. */
export function useCancelAllFuture(id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (reason: string) =>
      unwrap(
        await api.POST('/api/v1/admin/doctors/{accountId}/cancel-future-appointments', { params: { path: { accountId: id } }, body: { reason } }),
      ),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['admin', 'doctor', id, 'future'] }),
  });
}
