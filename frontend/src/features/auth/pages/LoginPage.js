import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Paper, Title, Text, TextInput, PasswordInput, Button, Anchor, Stack, Divider, Alert, } from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconInfoCircle } from '@tabler/icons-react';
import { useLogin } from '../api/useLogin';
import { FormErrorFieldSet } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import { useAuthStore } from '../../../app/authStore';
import classes from './AuthPage.module.css';
export function LoginPage() {
    const { t } = useTranslation('auth');
    const navigate = useNavigate();
    const login = useLogin();
    const sessionExpired = useAuthStore((s) => s.sessionExpired);
    const setSessionExpired = useAuthStore((s) => s.setSessionExpired);
    const account = useAuthStore((s) => s.account);
    const [apiError, setApiError] = useState(null);
    const form = useForm({
        initialValues: { login: '', password: '' },
        validate: {
            login: (v) => (!v.trim() ? t('login.loginField') + ' ' + t('errors.REQUIRED', { ns: 'errors', defaultValue: 'required' }) : null),
            password: (v) => (!v ? t('login.password') + ' ' + t('errors.REQUIRED', { ns: 'errors', defaultValue: 'required' }) : null),
        },
    });
    // Redirect if already logged in
    if (account) {
        navigate(account.role === 'DOCTOR' ? '/agenda' : account.role === 'ADMIN' ? '/admin' : '/', { replace: true });
    }
    const handleSubmit = form.onSubmit(async (values) => {
        setApiError(null);
        try {
            const data = await login.mutateAsync(values);
            setSessionExpired(false);
            const role = data.account?.role;
            navigate(role === 'DOCTOR' ? '/agenda' : role === 'ADMIN' ? '/admin' : '/', { replace: true });
        }
        catch (err) {
            setApiError(err);
        }
    });
    return (_jsx(Container, { size: 440, py: "xl", className: classes.container, children: _jsx(Paper, { withBorder: true, shadow: "md", p: "xl", radius: "md", children: _jsxs(Stack, { gap: "md", children: [_jsxs("div", { children: [_jsx(Title, { order: 2, ta: "center", children: t('login.title') }), _jsx(Text, { c: "dimmed", size: "sm", ta: "center", mt: 4, children: t('login.subtitle') })] }), sessionExpired && (_jsx(Alert, { icon: _jsx(IconInfoCircle, { size: 16 }), color: "orange", children: t('login.sessionExpiredBanner') })), _jsx(FormErrorFieldSet, { error: apiError }), _jsx("form", { onSubmit: handleSubmit, noValidate: true, children: _jsxs(Stack, { gap: "sm", children: [_jsx(TextInput, { label: t('login.loginField'), placeholder: t('login.loginPlaceholder'), required: true, autoComplete: "username", ...form.getInputProps('login') }), _jsx(PasswordInput, { label: t('login.password'), required: true, autoComplete: "current-password", ...form.getInputProps('password') }), _jsx(Anchor, { component: Link, to: "/forgot-password", size: "sm", ta: "end", children: t('login.forgotPassword') }), _jsx(Button, { type: "submit", fullWidth: true, mt: "xs", loading: login.isPending, children: t('login.submit') })] }) }), _jsx(Divider, {}), _jsxs(Text, { size: "sm", ta: "center", children: [t('login.noAccount'), ' ', _jsx(Anchor, { component: Link, to: "/register", children: t('login.register') })] })] }) }) }));
}
