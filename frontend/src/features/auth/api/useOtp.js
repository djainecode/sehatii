import { useMutation } from '@tanstack/react-query';
import { api, setLoggedIn } from '../../../shared/api/client';
import { useAuthStore } from '../../../app/authStore';
export function useVerifyRegistrationOtp() {
    const setAccount = useAuthStore((s) => s.setAccount);
    return useMutation({
        mutationFn: async ({ challengeId, code }) => {
            const { data, error, response } = await api.POST('/api/v1/auth/registration/verify', {
                body: { challengeId, code },
            });
            if (!response.ok || error) {
                throw error ?? { code: 'INTERNAL_ERROR' };
            }
            return data;
        },
        onSuccess: (data) => {
            if (data?.authenticated && data.account) {
                setLoggedIn(true);
                setAccount(data.account);
            }
        },
    });
}
export function useResendRegistrationOtp() {
    return useMutation({
        mutationFn: async (payload) => {
            const validLanguage = payload.language === 'ar' || payload.language === 'fr' ? payload.language : 'en';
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
                throw error ?? { code: 'INTERNAL_ERROR' };
            }
            return data;
        },
    });
}
