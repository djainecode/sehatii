import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';
import type { SlotSource } from '../../../shared/ui/SlotPicker';

export type Agenda = components['schemas']['Agenda'];
export type AgendaWindow = components['schemas']['AgendaWindow'];
export type PracticeAppointment = components['schemas']['PracticeAppointment'];
export type SetupStatus = components['schemas']['SetupStatus'];

const AGENDA_KEY = ['practice', 'agenda'] as const;

/** EP-115: one call per day or week (at most 7 days); cancelled appointments only with includeCancelled (W-50). */
export function useAgenda(from: string, to: string, includeCancelled: boolean) {
  return useQuery({
    queryKey: [...AGENDA_KEY, from, to, includeCancelled],
    placeholderData: keepPreviousData,
    retry: (count, error) => !(error instanceof Error && error.message === 'ACCOUNT_SUSPENDED') && count < 1,
    queryFn: async () => unwrap(await api.GET('/api/v1/practice/agenda', { params: { query: { from, to, includeCancelled } } })),
  });
}

/** EP-064: the setup checklist (CMP-10). */
export function useSetupStatus() {
  return useQuery({ queryKey: ['practice', 'setup-status'], queryFn: async () => unwrap(await api.GET('/api/v1/practice/setup-status')) });
}

function useRefreshAgenda() {
  const qc = useQueryClient();
  return () => void qc.invalidateQueries({ queryKey: AGENDA_KEY });
}

/** EP-126: from the start time; it becomes COMPLETED. */
export function useMarkAttended() {
  const refresh = useRefreshAgenda();
  return useMutation({
    mutationFn: async (id: number) => unwrap(await api.POST('/api/v1/practice/appointments/{appointmentId}/mark-attended', { params: { path: { appointmentId: id } } })),
    onSettled: refresh,
  });
}

/** EP-127: from the start until 24 hours after the end (BR-20). */
export function useMarkNoShow() {
  const refresh = useRefreshAgenda();
  return useMutation({
    mutationFn: async (id: number) => unwrap(await api.POST('/api/v1/practice/appointments/{appointmentId}/mark-no-show', { params: { path: { appointmentId: id } } })),
    onSettled: refresh,
  });
}

/** EP-124: with a reason the patient will see; never late, never counted against the patient. */
export function useCancelPracticeAppointment() {
  const refresh = useRefreshAgenda();
  return useMutation({
    mutationFn: async ({ id, reason }: { id: number; reason: string }) =>
      unwrap(await api.POST('/api/v1/practice/appointments/{appointmentId}/cancel', { params: { path: { appointmentId: id } }, body: { reason } })),
    onSettled: refresh,
  });
}

/** EP-125: before the start only; one step, the old one becomes cancelled by doctor with the reason "rescheduled". */
export function useMovePracticeAppointment() {
  const refresh = useRefreshAgenda();
  return useMutation({
    mutationFn: async ({ id, startAt, idempotencyKey }: { id: number; startAt: string; idempotencyKey: string }) =>
      unwrap(await api.POST('/api/v1/practice/appointments/{appointmentId}/move', { params: { path: { appointmentId: id } }, body: { startAt, idempotencyKey } })),
    onSettled: refresh,
  });
}

/**
 * The move dialog's slots (EP-104, EP-105): the same grid and horizon as online booking, without the lead time;
 * ignoreAppointmentId leaves the moved appointment's own occupancy out, and its current start out of the answer.
 * `refresh` changes the key so the picker reloads after SLOT_TAKEN.
 */
export function practiceMoveSlotSource(a: PracticeAppointment, refresh: number): SlotSource {
  const offeringId = a.offering.id;
  const consultationTypeId = a.consultationType?.id;
  return {
    key: ['practice-move', a.id, refresh],
    fetchAvailability: async (from, to) =>
      unwrap(
        await api.GET('/api/v1/practice/availability', {
          params: { query: { offeringId, consultationTypeId, from, to, ignoreAppointmentId: a.id } },
        }),
      ),
    fetchSlots: async (date) =>
      unwrap(await api.GET('/api/v1/practice/slots', { params: { query: { offeringId, date, consultationTypeId, ignoreAppointmentId: a.id } } })),
  };
}

export type ManualAppointmentRequest = components['schemas']['ManualAppointmentRequest'];

/** DOC-03's picker: EP-105 and EP-104 for an offering and type, without the lead time (FR-BKG-10). */
export function practiceSlotSource(offeringId: number, consultationTypeId: number | null): SlotSource {
  const typeId = consultationTypeId ?? undefined;
  return {
    key: ['practice-new', offeringId, consultationTypeId],
    fetchAvailability: async (from, to) =>
      unwrap(await api.GET('/api/v1/practice/availability', { params: { query: { offeringId, consultationTypeId: typeId, from, to } } })),
    fetchSlots: async (date) =>
      unwrap(await api.GET('/api/v1/practice/slots', { params: { query: { offeringId, date, consultationTypeId: typeId } } })),
  };
}

/** EP-117: a phone or walk-in appointment; the same key on a retry (CV-12). */
export function useCreateManualAppointment() {
  const refresh = useRefreshAgenda();
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: ManualAppointmentRequest) => unwrap(await api.POST('/api/v1/practice/appointments', { body })),
    onSuccess: () => {
      refresh();
      void qc.invalidateQueries({ queryKey: ['availability'] });
      void qc.invalidateQueries({ queryKey: ['slots'] });
    },
  });
}
