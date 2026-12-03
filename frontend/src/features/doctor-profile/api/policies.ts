import { useMutation, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';
import { OFFERINGS_KEY, type Policies } from './offerings';

export type BookingMode = components['schemas']['BookingMode'];
export type ModeSwitchResult = components['schemas']['ModeSwitchResult'];
export type CancellationPolicyUpdate = components['schemas']['CancellationPolicyUpdate'];
export type CalendarPolicyUpdate = components['schemas']['CalendarPolicyUpdate'];
export type PatientPolicyUpdate = components['schemas']['PatientPolicyUpdate'];
export type PricePolicyUpdate = components['schemas']['PricePolicyUpdate'];
export type ExposurePolicyUpdate = components['schemas']['ExposurePolicyUpdate'];
export type ChannelPolicyUpdate = components['schemas']['ChannelPolicyUpdate'];

/** The six DOC-08 cards and their bodies. Each card saves on its own (EP-080 to EP-085). */
export type PolicySection =
  | { section: 'cancellation'; body: CancellationPolicyUpdate }
  | { section: 'calendar'; body: CalendarPolicyUpdate }
  | { section: 'patients'; body: PatientPolicyUpdate }
  | { section: 'prices'; body: PricePolicyUpdate }
  | { section: 'exposure'; body: ExposurePolicyUpdate }
  | { section: 'channels'; body: ChannelPolicyUpdate };

export const POLICIES_KEY = ['practice', 'policies'] as const;

async function put(s: PolicySection): Promise<Policies> {
  switch (s.section) {
    case 'cancellation':
      return unwrap(await api.PUT('/api/v1/practice/policies/cancellation', { body: s.body }));
    case 'calendar':
      return unwrap(await api.PUT('/api/v1/practice/policies/calendar', { body: s.body }));
    case 'patients':
      return unwrap(await api.PUT('/api/v1/practice/policies/patients', { body: s.body }));
    case 'prices':
      return unwrap(await api.PUT('/api/v1/practice/policies/prices', { body: s.body }));
    case 'exposure':
      return unwrap(await api.PUT('/api/v1/practice/policies/exposure', { body: s.body }));
    case 'channels':
      return unwrap(await api.PUT('/api/v1/practice/policies/channels', { body: s.body }));
  }
}

function useStore() {
  const qc = useQueryClient();
  return (p: Policies) => {
    qc.setQueryData(POLICIES_KEY, p);
    // Offerings show inherited values ("Default (…)"), and the checklist counts the policies step.
    void qc.invalidateQueries({ queryKey: OFFERINGS_KEY });
    void qc.invalidateQueries({ queryKey: ['practice', 'offering'] });
    void qc.invalidateQueries({ queryKey: ['practice', 'setup-status'] });
    void qc.invalidateQueries({ queryKey: ['practice', 'profile'] });
  };
}

/** EP-080 to EP-085: one card; publishes PolicyChanged and writes an audit entry. */
export function useSavePolicySection() {
  const store = useStore();
  return useMutation({ mutationFn: put, onSuccess: store });
}

/** EP-140: to phone-only is refused with future in-person appointments or no public number (FL-22). */
export function useSwitchBookingMode() {
  const store = useStore();
  return useMutation({
    mutationFn: async (mode: BookingMode) => unwrap(await api.POST('/api/v1/practice/booking-mode', { body: { mode } })),
    onSuccess: (r: ModeSwitchResult) => store(r.policies),
  });
}
