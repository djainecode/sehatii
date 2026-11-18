import { useMutation } from '@tanstack/react-query';
import { api, setLoggedIn } from '../../../shared/api/client';
import { useAuthStore, Account } from '../../../app/authStore';
import type { ApiError } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import type { RegisterInput } from './useRegister';

export function useVerifyRegistrationOtp() {
  const setAccount = useAuthStore((s) => s.setAccount);

  return useMutation({
    mutationFn: async ({ challengeId, code }: { challengeId: string; code: string }) => {
      const { data, error, response } = await api.POST('/api/v1/auth/registration/verify', {
        body: { challengeId, code },
      });
      if (!response.ok || error) {
        throw (error as ApiError | undefined) ?? { code: 'INTERNAL_ERROR' };
      }
      return data!;
    },
    onSuccess: (data) => {
      if (data?.authenticated && data.account) {
        setLoggedIn(true);
        setAccount(data.account as Account);
      }
    },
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
        throw (error as ApiError | undefined) ?? { code: 'INTERNAL_ERROR' };
      }
      return data!;
    },
  });
}
