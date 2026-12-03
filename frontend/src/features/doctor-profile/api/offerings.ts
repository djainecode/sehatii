import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type Offering = components['schemas']['Offering'];
export type OfferingList = components['schemas']['OfferingList'];
export type OfferingCreate = components['schemas']['OfferingCreate'];
export type OfferingUpdate = components['schemas']['OfferingUpdate'];
export type Location = components['schemas']['Location'];
export type CoverageArea = components['schemas']['CoverageArea'];
export type Policies = components['schemas']['Policies'];
export type ModificationPolicy = components['schemas']['ModificationPolicy'];
export type CancellationWindowHours = components['schemas']['CancellationWindowHours'];

export const OFFERINGS_KEY = ['practice', 'offerings'] as const;

/** EP-065: my offerings, with the doctor's booking mode (RV-05). Shared by DOC-05, DOC-04, DOC-07. */
export function useOfferings() {
  return useQuery({
    queryKey: OFFERINGS_KEY,
    queryFn: async () => unwrap(await api.GET('/api/v1/practice/offerings')),
  });
}

/** EP-067: one offering, overrides with their effective values (S4-39). */
export function useOffering(id: number | undefined) {
  return useQuery({
    queryKey: ['practice', 'offering', id],
    enabled: id !== undefined,
    retry: false,
    queryFn: async () => unwrap(await api.GET('/api/v1/practice/offerings/{offeringId}', { params: { path: { offeringId: id! } } })),
  });
}

/** EP-079: my policies, the allowed values and the platform defaults (DOC-06 uses them for "Default (…)"). */
export function usePolicies() {
  return useQuery({
    queryKey: ['practice', 'policies'],
    queryFn: async () => unwrap(await api.GET('/api/v1/practice/policies')),
  });
}

function useRefreshOfferings() {
  const qc = useQueryClient();
  return (o: Offering) => {
    qc.setQueryData(['practice', 'offering', o.id], o);
    void qc.invalidateQueries({ queryKey: OFFERINGS_KEY });
    void qc.invalidateQueries({ queryKey: ['practice', 'setup-status'] });
  };
}

/** EP-066: at most one offering per type (OFFERING_TYPE_EXISTS). */
export function useCreateOffering() {
  const refresh = useRefreshOfferings();
  return useMutation({
    mutationFn: async (body: OfferingCreate) => unwrap(await api.POST('/api/v1/practice/offerings', { body })),
    onSuccess: refresh,
  });
}

/** EP-068: the slot length can't change with future appointments, nor to a value that breaks a type. */
export function useUpdateOffering(id: number) {
  const refresh = useRefreshOfferings();
  return useMutation({
    mutationFn: async (body: OfferingUpdate) =>
      unwrap(await api.PUT('/api/v1/practice/offerings/{offeringId}', { params: { path: { offeringId: id } }, body })),
    onSuccess: refresh,
  });
}

/** EP-069: refused while it has future appointments (FR-OFF-10). Its windows are switched off with it. */
export function useDeactivateOffering() {
  const refresh = useRefreshOfferings();
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) => unwrap(await api.POST('/api/v1/practice/offerings/{offeringId}/deactivate', { params: { path: { offeringId: id } } })),
    onSuccess: (o) => {
      refresh(o);
      void qc.invalidateQueries({ queryKey: ['practice', 'windows'] });
    },
  });
}

/** EP-070: back without windows; the doctor adds them again (CN3-01). */
export function useReactivateOffering() {
  const refresh = useRefreshOfferings();
  return useMutation({
    mutationFn: async (id: number) => unwrap(await api.POST('/api/v1/practice/offerings/{offeringId}/reactivate', { params: { path: { offeringId: id } } })),
    onSuccess: refresh,
  });
}
