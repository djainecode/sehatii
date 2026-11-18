import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
// SHR-13: Simulated SMS panel — dev tool only.
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { Container, Title, Table, Text, Badge, Stack, Paper, Alert, } from '@mantine/core';
import { IconDeviceMobile } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
export function SimulatedSmsPage() {
    const { t } = useTranslation();
    const { data, isLoading, isError } = useQuery({
        queryKey: ['dev-sms'],
        queryFn: async () => {
            const { data, response } = await api.GET('/api/v1/dev/sms-messages', {});
            if (!response.ok)
                throw new Error('Failed');
            return data;
        },
        refetchInterval: 5000,
    });
    const messages = (data?.items ?? []);
    return (_jsx(Container, { py: "xl", children: _jsxs(Stack, { gap: "md", children: [_jsx(Title, { order: 2, children: t('smsPanel.title') }), _jsx(Alert, { color: "orange", icon: _jsx(IconDeviceMobile, { size: 16 }), children: "Developer tool \u2014 simulated SMS gateway messages." }), isLoading && _jsx(Text, { c: "dimmed", children: t('status.loading') }), isError && _jsx(Text, { c: "red", children: t('status.error') }), !isLoading && messages.length === 0 && (_jsx(Text, { c: "dimmed", children: t('smsPanel.empty') })), messages.length > 0 && (_jsx(Paper, { withBorder: true, children: _jsxs(Table, { children: [_jsx(Table.Thead, { children: _jsxs(Table.Tr, { children: [_jsx(Table.Th, { children: t('smsPanel.phone') }), _jsx(Table.Th, { children: t('smsPanel.message') }), _jsx(Table.Th, { children: t('smsPanel.sentAt') })] }) }), _jsx(Table.Tbody, { children: messages.map((m) => (_jsxs(Table.Tr, { children: [_jsx(Table.Td, { children: _jsx(Badge, { variant: "light", color: "teal", children: m.phone }) }), _jsx(Table.Td, { children: _jsx(Text, { size: "sm", style: { fontFamily: 'monospace' }, children: m.text }) }), _jsx(Table.Td, { children: _jsx(Text, { size: "sm", c: "dimmed", children: m.at ? new Date(m.at).toLocaleString() : '' }) })] }, m.id))) })] }) }))] }) }));
}
