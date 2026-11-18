import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useTranslation } from 'react-i18next';
import { ActionIcon, Indicator, Popover, Stack, Text, Button, ScrollArea, Group, Divider, } from '@mantine/core';
import { IconBell } from '@tabler/icons-react';
import { useAuthStore } from '../../../app/authStore';
import { useNotifications, useUnreadNotificationCount, useMarkAllNotificationsRead } from '../api/useNotifications';
export function NotificationBell() {
    const { t } = useTranslation();
    const account = useAuthStore((s) => s.account);
    const { data, isLoading } = useNotifications();
    const { data: countData } = useUnreadNotificationCount();
    const markAll = useMarkAllNotificationsRead();
    if (!account)
        return null;
    const notifications = (data?.items ?? []);
    const unreadCount = countData
        ? ('unread' in countData ? countData.unread : ('count' in countData ? countData.count : 0))
        : notifications.filter((n) => !n.readAt).length;
    return (_jsxs(Popover, { width: 340, position: "bottom-end", shadow: "md", withinPortal: true, children: [_jsx(Popover.Target, { children: _jsx(Indicator, { label: unreadCount > 0 ? String(unreadCount) : undefined, disabled: unreadCount === 0, size: 16, color: "red", offset: 4, children: _jsx(ActionIcon, { variant: "subtle", size: "lg", "aria-label": t('notifications.title'), children: _jsx(IconBell, { size: 20 }) }) }) }), _jsxs(Popover.Dropdown, { children: [_jsxs(Group, { justify: "space-between", mb: "xs", children: [_jsx(Text, { fw: 600, size: "sm", children: t('notifications.title') }), unreadCount > 0 && (_jsx(Button, { size: "xs", variant: "subtle", onClick: () => markAll.mutate(), loading: markAll.isPending, children: t('notifications.markAllRead') }))] }), _jsx(Divider, { mb: "xs" }), isLoading ? (_jsx(Text, { size: "sm", c: "dimmed", ta: "center", py: "md", children: t('status.loading') })) : notifications.length === 0 ? (_jsx(Text, { size: "sm", c: "dimmed", ta: "center", py: "md", children: t('notifications.empty') })) : (_jsx(ScrollArea, { h: 280, children: _jsx(Stack, { gap: 6, children: notifications.map((n) => (_jsx(NotificationItem, { item: n }, n.id))) }) }))] })] }));
}
function NotificationItem({ item }) {
    const isRead = !!item.readAt;
    return (_jsxs(Stack, { gap: 2, p: "xs", style: {
            borderRadius: 'var(--mantine-radius-sm)',
            background: isRead ? 'transparent' : 'var(--mantine-color-teal-0)',
        }, children: [_jsx(Text, { size: "sm", fw: isRead ? 500 : 700, children: item.title }), _jsx(Text, { size: "xs", c: "dark.3", children: item.body }), _jsx(Text, { size: "xs", c: "dimmed", children: item.createdAt ? new Date(item.createdAt).toLocaleString() : '' })] }));
}
