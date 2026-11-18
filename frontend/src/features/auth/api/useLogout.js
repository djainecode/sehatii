import { useAuthStore } from '../../../app/authStore';
import { api } from '../../../shared/api/client';
export function useLogout() {
    const logout = useAuthStore((s) => s.logout);
    return async () => {
        try {
            await api.POST('/api/v1/auth/logout', {});
        }
        finally {
            logout();
        }
    };
}
