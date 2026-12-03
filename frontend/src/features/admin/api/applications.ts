import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type ApplicationStatus = components['schemas']['ApplicationStatus'];
export type ApplicationListItem = components['schemas']['ApplicationListItem'];
export type ApplicationDetail = components['schemas']['ApplicationDetail'];

export type ApplicationsQuery = { status?: ApplicationStatus; setupPending?: boolean; page: number; size: number };

/** EP-051: ADM-02's list. Submitted oldest first, setup pending by expiry, All newest first (the server sorts). */
export function useApplications(q: ApplicationsQuery) {
  return useQuery({
    queryKey: ['admin', 'applications', q],
    placeholderData: keepPreviousData,
    queryFn: async () =>
      unwrap(
        await api.GET('/api/v1/admin/applications', {
          params: { query: { status: q.status, setupPending: q.setupPending, page: q.page, size: q.size } },
        }),
      ),
  });
}

/** EP-052: one application, with the duplicate checks computed when read (S4-49). */
export function useApplication(id: number | undefined) {
  return useQuery({
    queryKey: ['admin', 'application', id],
    enabled: id !== undefined && Number.isFinite(id),
    retry: false,
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/applications/{applicationId}', { params: { path: { applicationId: id! } } })),
  });
}

/** EP-053: the document is streamed by the server; the page shows it in an iframe or image and links to it. */
export const applicationDocumentUrl = (applicationId: number, documentId: number) =>
  `/api/v1/admin/applications/${applicationId}/documents/${documentId}`;

function useStore(id: number) {
  const qc = useQueryClient();
  return (detail: ApplicationDetail) => {
    qc.setQueryData(['admin', 'application', id], detail);
    void qc.invalidateQueries({ queryKey: ['admin', 'applications'] });
  };
}

/** EP-054: runs the three checks again in the same transaction; a refusal changes nothing (S4-50). */
export function useApproveApplication(id: number) {
  const store = useStore(id);
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/admin/applications/{applicationId}/approve', { params: { path: { applicationId: id } } })),
    onSuccess: store,
  });
}

/** EP-055: the reason is required and emailed to the applicant. */
export function useRejectApplication(id: number) {
  const store = useStore(id);
  return useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/admin/applications/{applicationId}/reject', { params: { path: { applicationId: id } }, body: { reason } })),
    onSuccess: store,
  });
}

/** EP-056: the applicant asked by email; no email is sent. */
export function useWithdrawApplication(id: number) {
  const store = useStore(id);
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/admin/applications/{applicationId}/withdraw', { params: { path: { applicationId: id } } })),
    onSuccess: store,
  });
}

/** EP-057: a new 7-day link replaces the old one. */
export function useResendSetupLink(applicationId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (accountId: number) =>
      unwrap(await api.POST('/api/v1/admin/accounts/{accountId}/resend-setup-link', { params: { path: { accountId } } })),
    onSuccess: (setup) => {
      qc.setQueryData<ApplicationDetail>(['admin', 'application', applicationId], (old) => (old ? { ...old, setup } : old));
      void qc.invalidateQueries({ queryKey: ['admin', 'applications'] });
    },
  });
}
