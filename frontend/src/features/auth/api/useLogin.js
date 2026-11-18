import { useMutation } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { useAuthStore } from '../../../app/authStore';
export function useLogin() {
    const setAccount = useAuthStore((s) => s.setAccount);
    return useMutation({
        mutationFn: async (data) => {
            const { data: body, error, response } = await api.POST('/api/v1/auth/login', {
                body: data,
            });
            if (!response.ok || error) {
                const err = error;
                throw err ?? { code: 'INTERNAL_ERROR' };
            }
            return body;
        },
        onSuccess: (data) => {
            if (data.authenticated && data.account) {
                setAccount(data.account);
            }
        },
    });
}
