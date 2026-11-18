import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
export function useNotifications() {
    return useQuery({
        queryKey: ['notifications'],
        queryFn: async () => {
            const { data, response } = await api.GET('/api/v1/me/notifications', {
                params: { query: { page: 1, size: 20 } },
            });
            if (!response.ok)
                throw new Error('Failed to load notifications');
            return data;
        },
        refetchInterval: 30_000,
    });
}
export function useUnreadNotificationCount() {
    return useQuery({
        queryKey: ['notifications-unread-count'],
        queryFn: async () => {
            const { data, response } = await api.GET('/api/v1/me/notifications/unread-count', {});
            if (!response.ok)
                return { count: 0 };
            return data ?? { count: 0 };
        },
        refetchInterval: 30_000,
    });
}
export function useMarkAllNotificationsRead() {
    const qc = useQueryClient();
    return useMutation({
        mutationFn: async () => {
            await api.POST('/api/v1/me/notifications/read-all', {});
        },
        onSuccess: () => {
            qc.invalidateQueries({ queryKey: ['notifications'] });
            qc.invalidateQueries({ queryKey: ['notifications-unread-count'] });
        },
    });
}
