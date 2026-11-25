import { useQuery } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { ApiError, unwrap } from '../../../shared/api/errors';
import { availabilityDemo, doctorDemo, slotsDemo } from '../../../shared/mock/demoDoctors';
import { acceptLanguage } from '../../../shared/api/lang';
import type { components } from '../../../shared/api/schema';
import type { SlotSource } from '../../../shared/ui/SlotPicker';

export type PublicDoctor = components['schemas']['PublicDoctor'];
export type PublicOffering = components['schemas']['PublicOffering'];

export function usePublicDoctor(slug: string | undefined) {
  return useQuery({
    queryKey: ['doctor', slug, acceptLanguage()],
    enabled: !!slug,
    retry: false,
    queryFn: async () => {
      if (__USE_MOCK__) {
        const d = doctorDemo(slug!, acceptLanguage());
        if (!d) throw new ApiError(404, undefined);
        return d;
      }
      return unwrap(await api.GET('/api/v1/doctors/{slug}', { params: { path: { slug: slug! }, header: { 'Accept-Language': acceptLanguage() } } }));
    },
  });
}

/** The public slot source: used on the doctor page. */
export function publicSlotSource(slug: string, offeringId: number, consultationTypeId: number | null): SlotSource {
  return {
    key: ['public', slug, offeringId, consultationTypeId],
    fetchAvailability: async (from, to) =>
      __USE_MOCK__ ? availabilityDemo(offeringId, consultationTypeId, from, to) : unwrap(
        await api.GET('/api/v1/doctors/{slug}/availability', {
          params: { path: { slug }, query: { offeringId, consultationTypeId: consultationTypeId ?? undefined, from, to } },
        }),
      ),
    fetchSlots: async (date) =>
      __USE_MOCK__ ? slotsDemo(offeringId, consultationTypeId, date) : unwrap(
        await api.GET('/api/v1/doctors/{slug}/slots', {
          params: { path: { slug }, query: { offeringId, date, consultationTypeId: consultationTypeId ?? undefined } },
        }),
      ),
  };
}
