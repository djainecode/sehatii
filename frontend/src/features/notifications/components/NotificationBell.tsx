import { useTranslation } from 'react-i18next';
import {
  ActionIcon, Indicator, Popover, Stack, Text, Button, ScrollArea, Group, Divider,
} from '@mantine/core';
import { IconBell } from '@tabler/icons-react';
import { useAuthStore } from '../../../app/authStore';
import { useNotifications, useUnreadNotificationCount, useMarkAllNotificationsRead } from '../api/useNotifications';

interface NotificationItemData {
  id: number;
  event?: string;
  title: string;
  body: string;
  createdAt: string;
  readAt?: string | null;
}

export function NotificationBell() {
  const { t } = useTranslation();
  const account = useAuthStore((s) => s.account);
  const { data, isLoading } = useNotifications();
  const { data: countData } = useUnreadNotificationCount();
  const markAll = useMarkAllNotificationsRead();

  if (!account) return null;

  const notifications = (data?.items ?? []) as NotificationItemData[];
  const unreadCount = countData
    ? ('unread' in countData ? countData.unread : ('count' in countData ? countData.count : 0))
    : notifications.filter((n) => !n.readAt).length;

  return (
    <Popover width={340} position="bottom-end" shadow="md" withinPortal>
      <Popover.Target>
        <Indicator
          label={unreadCount > 0 ? String(unreadCount) : undefined}
          disabled={unreadCount === 0}
          size={16}
          color="red"
          offset={4}
        >
          <ActionIcon variant="subtle" size="lg" aria-label={t('notifications.title')}>
            <IconBell size={20} />
          </ActionIcon>
        </Indicator>
      </Popover.Target>
      <Popover.Dropdown>
        <Group justify="space-between" mb="xs">
          <Text fw={600} size="sm">{t('notifications.title')}</Text>
          {unreadCount > 0 && (
            <Button
              size="xs"
              variant="subtle"
              onClick={() => markAll.mutate()}
              loading={markAll.isPending}
            >
              {t('notifications.markAllRead')}
            </Button>
          )}
        </Group>
        <Divider mb="xs" />
        {isLoading ? (
          <Text size="sm" c="dimmed" ta="center" py="md">{t('status.loading')}</Text>
        ) : notifications.length === 0 ? (
          <Text size="sm" c="dimmed" ta="center" py="md">{t('notifications.empty')}</Text>
        ) : (
          <ScrollArea h={280}>
            <Stack gap={6}>
              {notifications.map((n) => (
                <NotificationItem key={n.id} item={n} />
              ))}
            </Stack>
          </ScrollArea>
        )}
      </Popover.Dropdown>
    </Popover>
  );
}

function NotificationItem({ item }: { item: NotificationItemData }) {
  const isRead = !!item.readAt;

  return (
    <Stack
      gap={2}
      p="xs"
      style={{
        borderRadius: 'var(--mantine-radius-sm)',
        background: isRead ? 'transparent' : 'var(--mantine-color-teal-0)',
      }}
    >
      <Text size="sm" fw={isRead ? 500 : 700}>
        {item.title}
      </Text>
      <Text size="xs" c="dark.3">
        {item.body}
      </Text>
      <Text size="xs" c="dimmed">
        {item.createdAt ? new Date(item.createdAt).toLocaleString() : ''}
      </Text>
    </Stack>
  );
}
