import { useMutation } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import type { ApiError } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';

export interface RegisterInput {
  firstName: string;
  familyName: string;
  email: string;
  phone: string;
  password: string;
  language?: 'ar' | 'fr' | 'en' | string;
  birthDate?: string | null;
}

export function useRegister() {
  return useMutation({
    mutationFn: async (data: RegisterInput) => {
      const validLanguage: 'ar' | 'fr' | 'en' =
        data.language === 'ar' || data.language === 'fr' ? data.language : 'en';

      const { data: body, error, response } = await api.POST('/api/v1/auth/registration/start', {
        body: {
          firstName: data.firstName,
          familyName: data.familyName,
          phone: data.phone,
          email: data.email,
          password: data.password,
          language: validLanguage,
          birthDate: data.birthDate ?? null,
        },
      });
      if (!response.ok || error) {
        const err = error as ApiError | undefined;
        throw err ?? { code: 'INTERNAL_ERROR' };
      }
      return body!;
    },
  });
}
