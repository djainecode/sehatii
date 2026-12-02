import { useMutation, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { ME_KEY } from '../../../app/session';
import { toApiError, ApiError } from '../../../shared/api/errors';
import type { RegisterInput } from './useRegister';

export type { ApiError };

export function useVerifyRegistrationOtp() {
  const qc = useQueryClient();

  return useMutation({
    mutationFn: async ({ challengeId, code }: { challengeId: string; code: string }) => {
      const { data, error, response } = await api.POST('/api/v1/auth/registration/verify', {
        body: { challengeId, code },
      });
      if (!response.ok || error) {
        throw toApiError(error, response);
      }
      return data!;
    },
    // The verify logs the new patient in: GET /me again before the page moves on.
    onSuccess: () => qc.invalidateQueries({ queryKey: ME_KEY }),
  });
}

export function useResendRegistrationOtp() {
  return useMutation({
    mutationFn: async (payload: RegisterInput) => {
      const validLanguage: 'ar' | 'fr' | 'en' =
        payload.language === 'ar' || payload.language === 'fr' ? payload.language : 'en';

      const { data, error, response } = await api.POST('/api/v1/auth/registration/start', {
        body: {
          firstName: payload.firstName,
          familyName: payload.familyName,
          phone: payload.phone,
          email: payload.email,
          password: payload.password,
          language: validLanguage,
          birthDate: payload.birthDate ?? null,
        },
      });
      if (!response.ok || error) {
        throw toApiError(error, response);
      }
      return data!;
    },
  });
}
