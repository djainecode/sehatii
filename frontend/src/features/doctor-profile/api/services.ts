import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type PracticeServices = components['schemas']['PracticeServices'];
export type PracticeServicesUpdate = components['schemas']['PracticeServicesUpdate'];
export type ConsultationType = components['schemas']['ConsultationType'];
export type ConsultationTypeInput = components['schemas']['ConsultationTypeInput'];

const SERVICES_KEY = ['practice', 'services'] as const;
const TYPES_KEY = ['practice', 'consultation-types'] as const;

/** EP-071: the catalog of my specialty, my selection and my custom labels (S4-41). */
export function usePracticeServices() {
  return useQuery({ queryKey: SERVICES_KEY, queryFn: async () => unwrap(await api.GET('/api/v1/practice/services')) });
}

/** EP-072: the whole section at once. */
export function useSaveServices() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: PracticeServicesUpdate) => unwrap(await api.PUT('/api/v1/practice/services', { body })),
    onSuccess: (data) => {
      qc.setQueryData(SERVICES_KEY, data);
      void qc.invalidateQueries({ queryKey: ['practice', 'setup-status'] });
    },
  });
}

/** EP-073: the specialty-change notice (CN3-06) is shown once. */
export function useDismissSpecialtyNotice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      const r = await api.POST('/api/v1/practice/services/specialty-notice/dismiss');
      if (!r.response.ok) unwrap(r);
    },
    onSuccess: () =>
      qc.setQueryData<PracticeServices>(SERVICES_KEY, (old) => (old ? { ...old, specialtyChangeNotice: null } : old)),
  });
}

/** EP-074: my consultation types, with the allowed duration step (the lcm of the active offerings' slot lengths). */
export function useConsultationTypes() {
  return useQuery({ queryKey: TYPES_KEY, queryFn: async () => unwrap(await api.GET('/api/v1/practice/consultation-types')) });
}

function useRefreshTypes() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: TYPES_KEY });
    void qc.invalidateQueries({ queryKey: ['practice', 'setup-status'] });
  };
}

/** EP-075 (new) or EP-076 (edit). A new duration applies to new bookings only (FR-SVC-05). */
export function useSaveConsultationType(typeId: number | null) {
  const refresh = useRefreshTypes();
  return useMutation({
    mutationFn: async (body: ConsultationTypeInput) =>
      typeId === null
        ? unwrap(await api.POST('/api/v1/practice/consultation-types', { body }))
        : unwrap(await api.PUT('/api/v1/practice/consultation-types/{typeId}', { params: { path: { typeId } }, body })),
    onSuccess: refresh,
  });
}

/** EP-077 / EP-078: the card's active switch. Reactivating checks the duration against today's slot lengths. */
export function useSetTypeActive() {
  const refresh = useRefreshTypes();
  return useMutation({
    mutationFn: async ({ typeId, active }: { typeId: number; active: boolean }) =>
      active
        ? unwrap(await api.POST('/api/v1/practice/consultation-types/{typeId}/reactivate', { params: { path: { typeId } } }))
        : unwrap(await api.POST('/api/v1/practice/consultation-types/{typeId}/deactivate', { params: { path: { typeId } } })),
    onSuccess: refresh,
  });
}
