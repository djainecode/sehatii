import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useEffect, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Paper, Title, Text, Button, Stack, Center, Loader } from '@mantine/core';
import { IconCircleCheck, IconCircleX, IconClockExclamation } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
import classes from './AuthPage.module.css';
export function LinkResultPage() {
    const { t } = useTranslation('common');
    const { kind } = useParams();
    const [searchParams] = useSearchParams();
    const token = searchParams.get('token') ?? '';
    const [status, setStatus] = useState(() => {
        if (kind === 'email-verify' || kind === 'verify-email')
            return 'loading';
        return kind ?? 'invalid';
    });
    useEffect(() => {
        if (kind === 'email-verify' || kind === 'verify-email') {
            if (!token) {
                setStatus('invalid');
                return;
            }
            api.POST('/api/v1/links/verify-email', { body: { token } })
                .then(({ response, error }) => {
                if (response.ok) {
                    setStatus('email-verified');
                }
                else {
                    const code = error?.code;
                    if (code === 'LINK_EXPIRED')
                        setStatus('expired');
                    else
                        setStatus('invalid');
                }
            })
                .catch(() => setStatus('invalid'));
        }
    }, [kind, token]);
    const configs = {
        loading: {
            icon: _jsx(Loader, { size: "lg", color: "teal" }),
            color: 'teal',
            title: t('status.loading'),
            message: '',
        },
        'email-verified': {
            icon: _jsx(IconCircleCheck, { size: 64 }),
            color: 'teal',
            title: 'Email Verified',
            message: 'Your email has been verified successfully. You can now use all platform features.',
        },
        'attendance-confirmed': {
            icon: _jsx(IconCircleCheck, { size: 64 }),
            color: 'teal',
            title: 'Attendance Confirmed',
            message: 'Thank you for confirming your attendance.',
        },
        expired: {
            icon: _jsx(IconClockExclamation, { size: 64 }),
            color: 'orange',
            title: 'Link Expired',
            message: 'This link has expired. Please request a new one.',
        },
        invalid: {
            icon: _jsx(IconCircleX, { size: 64 }),
            color: 'red',
            title: 'Invalid Link',
            message: 'This link is invalid or has already been used.',
        },
    };
    const current = configs[status] ?? configs.invalid;
    return (_jsx(Container, { size: 440, py: "xl", className: classes.container, children: _jsx(Paper, { withBorder: true, shadow: "md", p: "xl", radius: "md", children: _jsx(Center, { children: _jsxs(Stack, { align: "center", gap: "md", children: [_jsx(Text, { c: current.color, children: current.icon }), _jsx(Title, { order: 2, ta: "center", children: current.title }), current.message && (_jsx(Text, { c: "dimmed", ta: "center", children: current.message })), status !== 'loading' && (_jsx(Button, { component: Link, to: "/", mt: "sm", children: t('actions.back') }))] }) }) }) }));
}
