import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type Window = components['schemas']['Window'];
export type WindowCreate = components['schemas']['WindowCreate'];
export type DayOff = components['schemas']['DayOff'];

const WINDOWS_KEY = ['practice', 'windows'] as const;
const DAYS_OFF_KEY = ['practice', 'days-off'] as const;

/** EP-090: every active window of every offering, with its future booking count and version (S4-30). */
export function useWindows() {
  return useQuery({ queryKey: WINDOWS_KEY, queryFn: async () => unwrap(await api.GET('/api/v1/practice/windows')) });
}

/** EP-095: upcoming days off only, soonest first. */
export function useDaysOff() {
  return useQuery({ queryKey: DAYS_OFF_KEY, queryFn: async () => unwrap(await api.GET('/api/v1/practice/days-off')) });
}

function useRefresh() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: WINDOWS_KEY });
    void qc.invalidateQueries({ queryKey: ['practice', 'offerings'] });
    void qc.invalidateQueries({ queryKey: ['practice', 'setup-status'] });
    void qc.invalidateQueries({ queryKey: ['practice', 'agenda'] });
  };
}

/** EP-091: one window per chosen day, all or nothing (S4-31). */
export function useCreateWindows() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (body: WindowCreate) => unwrap(await api.POST('/api/v1/practice/windows', { body })),
    onSuccess: refresh,
  });
}

/** EP-092: refused while it has future appointments (BR-11). */
export function useUpdateWindow() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async ({ id, ...body }: components['schemas']['WindowUpdate'] & { id: number }) =>
      unwrap(await api.PUT('/api/v1/practice/windows/{windowId}', { params: { path: { windowId: id } }, body })),
    onSuccess: refresh,
  });
}

/** EP-093: DOC-04's Delete. 204 with no body; the screen refetches EP-090. */
export function useDeactivateWindow() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async ({ id, version }: { id: number; version: number }) => {
      const r = await api.POST('/api/v1/practice/windows/{windowId}/deactivate', { params: { path: { windowId: id } }, body: { version } });
      if (!r.response.ok) unwrap(r);
    },
    onSuccess: refresh,
  });
}

/** EP-094: only an empty window; the check and the move are one transaction (FR-OFF-07). */
export function useMoveWindow() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async ({ id, targetOfferingId, version }: { id: number; targetOfferingId: number; version: number }) =>
      unwrap(await api.POST('/api/v1/practice/windows/{windowId}/move', { params: { path: { windowId: id } }, body: { targetOfferingId, version } })),
    onSuccess: refresh,
  });
}

/** EP-096: refused over future appointments, or when it overlaps or touches another day off. */
export function useCreateDayOff() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: { from: string; to: string }) => unwrap(await api.POST('/api/v1/practice/days-off', { body })),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: DAYS_OFF_KEY });
      void qc.invalidateQueries({ queryKey: ['practice', 'agenda'] });
    },
  });
}

/** EP-097: days off are removed, not deactivated. */
export function useDeleteDayOff() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) => {
      const r = await api.DELETE('/api/v1/practice/days-off/{dayOffId}', { params: { path: { dayOffId: id } } });
      if (!r.response.ok) unwrap(r);
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: DAYS_OFF_KEY });
      void qc.invalidateQueries({ queryKey: ['practice', 'agenda'] });
    },
  });
}
