import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Title, Text, Button, Center, Stack } from '@mantine/core';
import { IconError404 } from '@tabler/icons-react';
export function NotFoundPage() {
    const { t } = useTranslation();
    return (_jsx(Container, { py: "xl", children: _jsx(Center, { children: _jsxs(Stack, { align: "center", gap: "md", children: [_jsx(IconError404, { size: 80, color: "var(--mantine-color-teal-6)" }), _jsx(Title, { order: 1, children: t('notFound.title') }), _jsx(Text, { c: "dimmed", ta: "center", children: t('notFound.message') }), _jsx(Button, { component: Link, to: "/", children: t('notFound.action') })] }) }) }));
}
