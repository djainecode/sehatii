import { useMutation, useQuery } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';
import { createDemoBooking, demoOtpStart, demoOtpVerify } from '../../../shared/mock/demoStore';

export type GuestBookingRequest = components['schemas']['GuestBookingRequest'];
export type PatientBookingRequest = components['schemas']['PatientBookingRequest'];
export type BookingResult = components['schemas']['BookingResult'];
export type GuestBookingResult = components['schemas']['GuestBookingResult'];

export function useGuestOtpStart() {
  return useMutation({
    mutationFn: async (phone: string) => __USE_MOCK__ ? demoOtpStart(phone) : unwrap(await api.POST('/api/v1/guest/otp/start', { body: { phone } })),
  });
}

export function useGuestOtpVerify() {
  return useMutation({
    mutationFn: async (body: { challengeId: string; code: string }) =>
      __USE_MOCK__ ? demoOtpVerify(body.code) : unwrap(await api.POST('/api/v1/guest/otp/verify', { body })),
  });
}

export function useBookAsGuest(slug: string) {
  return useMutation({
    mutationFn: async (body: GuestBookingRequest): Promise<GuestBookingResult> =>
      __USE_MOCK__
        ? (createDemoBooking({ owner: 'guest', slug, offeringId: body.offeringId, typeId: body.consultationTypeId ?? null, startAt: body.startAt, patientAddress: body.patientAddress ?? null, phone: body.phone, email: body.email }) as unknown as GuestBookingResult)
        : unwrap(await api.POST('/api/v1/guest/appointments', { body })),
  });
}

export function useBookAsPatient(slug: string) {
  return useMutation({
    mutationFn: async (body: PatientBookingRequest): Promise<BookingResult> =>
      __USE_MOCK__
        ? (createDemoBooking({ owner: 'patient', slug, offeringId: body.offeringId, typeId: body.consultationTypeId ?? null, startAt: body.startAt, patientAddress: body.patientAddress ?? null }) as unknown as BookingResult)
        : unwrap(await api.POST('/api/v1/patient/appointments', { body })),
  });
}

/** The logged-in patient's identity (name and phone) shown read-only on the review page. */
export function useMyProfile(enabled: boolean) {
  return useQuery({
    queryKey: ['me', 'profile'],
    enabled,
    queryFn: async () => unwrap(await api.GET('/api/v1/me/profile')),
  });
}
