import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Paper, Title, Text, TextInput, PasswordInput, Button, Anchor, Stack, Divider, } from '@mantine/core';
import { useForm } from '@mantine/form';
import { useRegister } from '../api/useRegister';
import { useVerifyRegistrationOtp, useResendRegistrationOtp } from '../api/useOtp';
import { OtpStep } from '../components/OtpStep';
import { FormErrorFieldSet } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import classes from './AuthPage.module.css';
export function RegisterPage() {
    const { t, i18n } = useTranslation('auth');
    const navigate = useNavigate();
    const registerMutation = useRegister();
    const verifyMutation = useVerifyRegistrationOtp();
    const resendMutation = useResendRegistrationOtp();
    const [step, setStep] = useState('form');
    const [challengeId, setChallengeId] = useState('');
    const [maskedPhone, setMaskedPhone] = useState('');
    const [registerPayload, setRegisterPayload] = useState(null);
    const [apiError, setApiError] = useState(null);
    const [otpError, setOtpError] = useState(null);
    const form = useForm({
        initialValues: {
            firstName: '',
            familyName: '',
            email: '',
            phone: '',
            password: '',
        },
        validate: {
            firstName: (v) => (!v.trim() ? t('register.firstName') + ' required' : null),
            familyName: (v) => (!v.trim() ? t('register.familyName') + ' required' : null),
            email: (v) => (!v.includes('@') ? 'Invalid email' : null),
            phone: (v) => (!v.trim() ? t('register.phone') + ' required' : null),
            password: (v) => (v.length < 8 ? t('register.passwordHint') : null),
        },
    });
    const handleSubmit = form.onSubmit(async (values) => {
        setApiError(null);
        try {
            const payload = {
                ...values,
                language: i18n.language.split('-')[0],
            };
            const data = await registerMutation.mutateAsync(payload);
            setChallengeId(data.challengeId);
            setMaskedPhone(data.maskedPhone ?? values.phone);
            setRegisterPayload(payload);
            setStep('otp');
        }
        catch (err) {
            setApiError(err);
        }
    });
    const handleVerify = async (code) => {
        setOtpError(null);
        try {
            await verifyMutation.mutateAsync({ challengeId, code });
            navigate('/', { replace: true });
        }
        catch (err) {
            const e = err;
            setOtpError(e.code ?? 'OTP_INVALID');
        }
    };
    const handleResend = async () => {
        if (!registerPayload)
            return;
        try {
            const data = await resendMutation.mutateAsync(registerPayload);
            setChallengeId(data.challengeId);
            setMaskedPhone(data.maskedPhone ?? registerPayload.phone);
        }
        catch (err) {
            const e = err;
            setOtpError(e.code ?? 'OTP_RESEND_TOO_SOON');
        }
    };
    if (step === 'otp') {
        return (_jsx(Container, { size: 440, py: "xl", className: classes.container, children: _jsx(Paper, { withBorder: true, shadow: "md", p: "xl", radius: "md", children: _jsxs(Stack, { gap: "md", children: [_jsx(Title, { order: 2, ta: "center", children: t('otp.title') }), _jsx(OtpStep, { phone: maskedPhone, onVerify: handleVerify, onResend: handleResend, isVerifying: verifyMutation.isPending, error: otpError })] }) }) }));
    }
    return (_jsx(Container, { size: 440, py: "xl", className: classes.container, children: _jsx(Paper, { withBorder: true, shadow: "md", p: "xl", radius: "md", children: _jsxs(Stack, { gap: "md", children: [_jsxs("div", { children: [_jsx(Title, { order: 2, ta: "center", children: t('register.title') }), _jsx(Text, { c: "dimmed", size: "sm", ta: "center", mt: 4, children: t('register.subtitle') })] }), _jsx(FormErrorFieldSet, { error: apiError }), _jsx("form", { onSubmit: handleSubmit, noValidate: true, children: _jsxs(Stack, { gap: "sm", children: [_jsx(TextInput, { label: t('register.firstName'), required: true, autoComplete: "given-name", ...form.getInputProps('firstName') }), _jsx(TextInput, { label: t('register.familyName'), required: true, autoComplete: "family-name", ...form.getInputProps('familyName') }), _jsx(TextInput, { label: t('register.email'), type: "email", required: true, autoComplete: "email", ...form.getInputProps('email') }), _jsx(TextInput, { label: t('register.phone'), placeholder: t('register.phonePlaceholder'), type: "tel", required: true, autoComplete: "tel", inputMode: "tel", ...form.getInputProps('phone') }), _jsx(PasswordInput, { label: t('register.password'), description: t('register.passwordHint'), required: true, autoComplete: "new-password", ...form.getInputProps('password') }), _jsx(Button, { type: "submit", fullWidth: true, mt: "xs", loading: registerMutation.isPending, children: t('register.submit') })] }) }), _jsx(Divider, {}), _jsxs(Text, { size: "sm", ta: "center", children: [t('register.haveAccount'), ' ', _jsx(Anchor, { component: Link, to: "/login", children: t('register.login') })] })] }) }) }));
}
