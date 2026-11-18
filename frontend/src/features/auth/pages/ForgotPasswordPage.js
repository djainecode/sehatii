import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Container, Paper, Title, Text, TextInput, Button, Stack, Alert, } from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconCheck } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
import { FormErrorFieldSet } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import classes from './AuthPage.module.css';
export function ForgotPasswordPage() {
    const { t } = useTranslation('auth');
    const [apiError, setApiError] = useState(null);
    const [success, setSuccess] = useState(false);
    const [loading, setLoading] = useState(false);
    const form = useForm({
        initialValues: { email: '' },
        validate: {
            email: (v) => (!v.includes('@') ? 'Invalid email' : null),
        },
    });
    const handleSubmit = form.onSubmit(async (values) => {
        setApiError(null);
        setLoading(true);
        try {
            const { response, error } = await api.POST('/api/v1/auth/password-reset', {
                body: { email: values.email },
            });
            if (!response.ok || error) {
                throw error ?? { code: 'INTERNAL_ERROR' };
            }
            setSuccess(true);
        }
        catch (err) {
            setApiError(err);
        }
        finally {
            setLoading(false);
        }
    });
    return (_jsx(Container, { size: 440, py: "xl", className: classes.container, children: _jsx(Paper, { withBorder: true, shadow: "md", p: "xl", radius: "md", children: _jsxs(Stack, { gap: "md", children: [_jsxs("div", { children: [_jsx(Title, { order: 2, ta: "center", children: t('forgotPassword.title') }), _jsx(Text, { c: "dimmed", size: "sm", ta: "center", mt: 4, children: t('forgotPassword.instruction') })] }), success ? (_jsx(Alert, { icon: _jsx(IconCheck, { size: 16 }), color: "teal", children: t('forgotPassword.success') })) : (_jsxs(_Fragment, { children: [_jsx(FormErrorFieldSet, { error: apiError }), _jsx("form", { onSubmit: handleSubmit, noValidate: true, children: _jsxs(Stack, { gap: "sm", children: [_jsx(TextInput, { label: t('forgotPassword.loginField'), type: "email", required: true, autoComplete: "email", ...form.getInputProps('email') }), _jsx(Button, { type: "submit", fullWidth: true, mt: "xs", loading: loading, children: t('forgotPassword.submit') })] }) })] }))] }) }) }));
}
