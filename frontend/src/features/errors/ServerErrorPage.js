import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useTranslation } from 'react-i18next';
import { Container, Title, Text, Button, Center, Stack } from '@mantine/core';
import { IconServerOff } from '@tabler/icons-react';
export function ServerErrorPage() {
    const { t } = useTranslation();
    return (_jsx(Container, { py: "xl", children: _jsx(Center, { children: _jsxs(Stack, { align: "center", gap: "md", children: [_jsx(IconServerOff, { size: 80, color: "var(--mantine-color-red-6)" }), _jsx(Title, { order: 1, children: t('serverError.title') }), _jsx(Text, { c: "dimmed", ta: "center", children: t('serverError.message') }), _jsx(Button, { onClick: () => window.location.reload(), children: t('actions.retry') })] }) }) }));
}
