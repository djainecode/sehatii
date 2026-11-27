import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';
import type { SlotSource } from '../../../shared/ui/SlotPicker';
import { availabilityDemo, slotsDemo } from '../../../shared/mock/demoDoctors';
import { cancelDemo, confirmDemo, demoIdOfToken, demoOfferingOf, demoOtpStart, getDemoAppointment, isDemoId, isDemoToken, listDemoAppointments, rescheduleDemo } from '../../../shared/mock/demoStore';

export type Appointment = components['schemas']['Appointment'];
export type AppointmentListItem = components['schemas']['AppointmentListItem'];
/** A patient reads through /patient/..., a guest through /guest/... (authorised by the guest session cookie). */
type AppointmentPage = components['schemas']['AppointmentPage'];
export type Kind = 'patient' | 'guest';

// ---- PAT-02: my upcoming appointments (the server applies FR-CAN-07) ----
export function useMyAppointments(page: number, size: number) {
  return useQuery({
    queryKey: ['appointments', 'list', page, size],
    queryFn: async () => (__USE_MOCK__ ? (listDemoAppointments(page, size) as unknown as AppointmentPage) : unwrap(await api.GET('/api/v1/patient/appointments', { params: { query: { page, size } } }))),
  });
}

// ---- PAT-03 / GST-02 / SHR-04 / SHR-10: one appointment, readable in every status ----
export function useAppointment(kind: Kind, id: number | undefined) {
  return useQuery({
    queryKey: ['appointments', kind, id],
    enabled: id !== undefined && Number.isFinite(id),
    retry: false,
    queryFn: async () =>
      __USE_MOCK__ && isDemoId(id!)
        ? getDemoAppointment(id!)
        : kind === 'patient'
        ? unwrap(await api.GET('/api/v1/patient/appointments/{appointmentId}', { params: { path: { appointmentId: id! } } }))
        : unwrap(await api.GET('/api/v1/guest/appointments/{appointmentId}', { params: { path: { appointmentId: id! } } })),
  });
}

/** After a server answer, put the fresh appointment in the cache so every screen agrees. */
function useStore(kind: Kind) {
  const qc = useQueryClient();
  return (a: Appointment) => {
    qc.setQueryData(['appointments', kind, a.id], a);
    void qc.invalidateQueries({ queryKey: ['appointments', 'list'] });
  };
}

export function useCancelAppointment(kind: Kind, id: number) {
  const store = useStore(kind);
  return useMutation({
    mutationFn: async () =>
      __USE_MOCK__ && isDemoId(id)
        ? cancelDemo(id)
        : kind === 'patient'
        ? unwrap(await api.POST('/api/v1/patient/appointments/{appointmentId}/cancel', { params: { path: { appointmentId: id } } }))
        : unwrap(await api.POST('/api/v1/guest/appointments/{appointmentId}/cancel', { params: { path: { appointmentId: id } } })),
    onSuccess: store,
  });
}

export function useConfirmAttendance(kind: Kind, id: number) {
  const store = useStore(kind);
  return useMutation({
    mutationFn: async () =>
      __USE_MOCK__ && isDemoId(id)
        ? confirmDemo(id)
        : kind === 'patient'
        ? unwrap(await api.POST('/api/v1/patient/appointments/{appointmentId}/confirm-attendance', { params: { path: { appointmentId: id } } }))
        : unwrap(await api.POST('/api/v1/guest/appointments/{appointmentId}/confirm-attendance', { params: { path: { appointmentId: id } } })),
    onSuccess: store,
  });
}

export function useReschedule(kind: Kind, id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: { startAt: string; idempotencyKey: string }) =>
      __USE_MOCK__ && isDemoId(id)
        ? (rescheduleDemo(id, body.startAt) as never)
        : kind === 'patient'
        ? unwrap(await api.POST('/api/v1/patient/appointments/{appointmentId}/reschedule', { params: { path: { appointmentId: id } }, body }))
        : unwrap(await api.POST('/api/v1/guest/appointments/{appointmentId}/reschedule', { params: { path: { appointmentId: id } }, body })),
    onSuccess: (res) => {
      qc.setQueryData(['appointments', kind, res.appointment.id], res.appointment);
      void qc.invalidateQueries({ queryKey: ['appointments', kind, id] });
      void qc.invalidateQueries({ queryKey: ['appointments', 'list'] });
    },
  });
}

/** Slots for moving an appointment. The server leaves the current start out and ignores the appointment's own occupancy. */
export function rescheduleSlotSource(kind: Kind, id: number): SlotSource {
  return {
    key: ['reschedule', kind, id],
    fetchAvailability: async (from, to) =>
      __USE_MOCK__ && demoOfferingOf(id) ? availabilityDemo(demoOfferingOf(id)!, null, from, to) : kind === 'patient'
        ? unwrap(await api.GET('/api/v1/patient/appointments/{appointmentId}/reschedule-availability', { params: { path: { appointmentId: id }, query: { from, to } } }))
        : unwrap(await api.GET('/api/v1/guest/appointments/{appointmentId}/reschedule-availability', { params: { path: { appointmentId: id }, query: { from, to } } })),
    fetchSlots: async (date) =>
      __USE_MOCK__ && demoOfferingOf(id) ? slotsDemo(demoOfferingOf(id)!, null, date) : kind === 'patient'
        ? unwrap(await api.GET('/api/v1/patient/appointments/{appointmentId}/reschedule-slots', { params: { path: { appointmentId: id }, query: { date } } }))
        : unwrap(await api.GET('/api/v1/guest/appointments/{appointmentId}/reschedule-slots', { params: { path: { appointmentId: id }, query: { date } } })),
  };
}

// ---- GST-02: the gate (the guest OTP for managing a booking) ----
export function useGuestManageStart() {
  return useMutation({
    mutationFn: async (token: string) => __USE_MOCK__ && isDemoToken(token) ? { ...demoOtpStart('+213 5•• •• •• 56'), challengeId: `demo-gate-${demoIdOfToken(token)}` } : unwrap(await api.POST('/api/v1/guest/manage/start', { body: { token } })),
  });
}

export function useGuestManageVerify() {
  return useMutation({
    mutationFn: async (body: { challengeId: string; code: string }) =>
      __USE_MOCK__ && body.challengeId.startsWith('demo-gate-')
        ? { appointmentId: Number(body.challengeId.replace('demo-gate-', '')) }
        : unwrap(await api.POST('/api/v1/guest/manage/verify', { body })),
  });
}
