import { useMutation } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
export function useRegister() {
    return useMutation({
        mutationFn: async (data) => {
            const validLanguage = data.language === 'ar' || data.language === 'fr' ? data.language : 'en';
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
                const err = error;
                throw err ?? { code: 'INTERNAL_ERROR' };
            }
            return body;
        },
    });
}
