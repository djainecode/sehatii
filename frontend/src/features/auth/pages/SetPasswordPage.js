import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Paper, Title, Text, PasswordInput, Button, Stack, Alert, } from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconCheck } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
import { FormErrorFieldSet } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import classes from './AuthPage.module.css';
export function SetPasswordPage() {
    const { t } = useTranslation('auth');
    const [searchParams] = useSearchParams();
    const token = searchParams.get('token') ?? '';
    const navigate = useNavigate();
    const [apiError, setApiError] = useState(null);
    const [success, setSuccess] = useState(false);
    const [loading, setLoading] = useState(false);
    const form = useForm({
        initialValues: { password: '' },
        validate: {
            password: (v) => (v.length < 8 ? t('register.passwordHint') : null),
        },
    });
    const handleSubmit = form.onSubmit(async (values) => {
        setApiError(null);
        setLoading(true);
        try {
            const { response, error } = await api.POST('/api/v1/links/set-password', {
                body: { token, newPassword: values.password },
            });
            if (!response.ok || error) {
                throw error ?? { code: 'INTERNAL_ERROR' };
            }
            setSuccess(true);
            setTimeout(() => navigate('/login'), 2000);
        }
        catch (err) {
            setApiError(err);
        }
        finally {
            setLoading(false);
        }
    });
    return (_jsx(Container, { size: 440, py: "xl", className: classes.container, children: _jsx(Paper, { withBorder: true, shadow: "md", p: "xl", radius: "md", children: _jsxs(Stack, { gap: "md", children: [_jsxs("div", { children: [_jsx(Title, { order: 2, ta: "center", children: t('setPassword.title') }), _jsx(Text, { c: "dimmed", size: "sm", ta: "center", mt: 4, children: t('setPassword.subtitle') })] }), success ? (_jsx(Alert, { icon: _jsx(IconCheck, { size: 16 }), color: "teal", children: t('setPassword.success') })) : (_jsxs(_Fragment, { children: [_jsx(FormErrorFieldSet, { error: apiError }), _jsx("form", { onSubmit: handleSubmit, noValidate: true, children: _jsxs(Stack, { gap: "sm", children: [_jsx(PasswordInput, { label: t('setPassword.password'), description: t('setPassword.passwordHint'), required: true, autoComplete: "new-password", ...form.getInputProps('password') }), _jsx(Button, { type: "submit", fullWidth: true, mt: "xs", loading: loading, children: t('setPassword.submit') })] }) })] }))] }) }) }));
}
