import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { useSession } from '../../../app/session';
import type { components } from '../../../shared/api/schema';

type UnreadCount = components['schemas']['UnreadCount'];

export function useNotifications() {
  const { account } = useSession();
  return useQuery({
    queryKey: ['notifications'],
    enabled: !!account,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/notifications', {
        params: { query: { page: 1, size: 20 } },
      });
      if (!response.ok) throw new Error('Failed to load notifications');
      return data;
    },
    refetchInterval: 30_000,
  });
}

export function useUnreadNotificationCount() {
  const { account } = useSession();
  return useQuery({
    queryKey: ['notifications-unread-count'],
    enabled: !!account,
    queryFn: async (): Promise<UnreadCount> => {
      const { data, response } = await api.GET('/api/v1/me/notifications/unread-count', {});
      if (!response.ok || !data) return { unread: 0 };
      return data;
    },
    refetchInterval: 30_000,
  });
}

export function useMarkNotificationRead() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) => {
      await api.POST('/api/v1/me/notifications/{notificationId}/read', {
        params: { path: { notificationId: id } },
      });
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['notifications'] });
      qc.invalidateQueries({ queryKey: ['notifications-unread-count'] });
    },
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
