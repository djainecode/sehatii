import { useQuery } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type AccountStats = components['schemas']['AccountStats'];
export type DoctorStats = components['schemas']['DoctorStats'];
export type AppointmentStats = components['schemas']['AppointmentStats'];
export type NotificationStats = components['schemas']['NotificationStats'];

/** EP-150: accounts by role; active, suspended and setup pending are disjoint (RV-14). */
export function useAccountStats() {
  return useQuery({
    queryKey: ['admin', 'stats', 'accounts'],
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/stats/accounts')),
  });
}

/** EP-151: pending applications, and approved doctors listed in search or not. */
export function useDoctorStats() {
  return useQuery({
    queryKey: ['admin', 'stats', 'doctors'],
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/stats/doctors')),
  });
}

/** EP-152: appointments per status per day, at most 31 days (W-74). */
export function useAppointmentStats(from: string, to: string) {
  return useQuery({
    queryKey: ['admin', 'stats', 'appointments', from, to],
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/stats/appointments', { params: { query: { from, to } } })),
  });
}

/** EP-153: email and SMS deliveries marked failed (FR-NTF-08). */
export function useNotificationStats(from: string, to: string) {
  return useQuery({
    queryKey: ['admin', 'stats', 'notifications', from, to],
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/stats/notifications', { params: { query: { from, to } } })),
  });
}
