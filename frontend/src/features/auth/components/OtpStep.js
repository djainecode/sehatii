import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useRef, useState, useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { Stack, Button, Text, Group } from '@mantine/core';
import classes from './OtpStep.module.css';
const OTP_LENGTH = 6;
const RESEND_DELAY = 60; // seconds
const MAX_ATTEMPTS = 3;
export function OtpStep({ phone, onVerify, onResend, isVerifying, error, attemptsLeft = MAX_ATTEMPTS }) {
    const { t } = useTranslation('auth');
    const [digits, setDigits] = useState(Array(OTP_LENGTH).fill(''));
    const [resendTimer, setResendTimer] = useState(RESEND_DELAY);
    const [resending, setResending] = useState(false);
    const inputsRef = useRef([]);
    // Countdown timer
    useEffect(() => {
        if (resendTimer <= 0)
            return;
        const id = setTimeout(() => setResendTimer((t) => t - 1), 1000);
        return () => clearTimeout(id);
    }, [resendTimer]);
    const handleChange = (index, value) => {
        const digit = value.replace(/\D/g, '').slice(-1);
        const next = [...digits];
        next[index] = digit;
        setDigits(next);
        if (digit && index < OTP_LENGTH - 1) {
            inputsRef.current[index + 1]?.focus();
        }
    };
    const handleKeyDown = (index, e) => {
        if (e.key === 'Backspace' && !digits[index] && index > 0) {
            inputsRef.current[index - 1]?.focus();
        }
        if (e.key === 'ArrowInlineStart' && index > 0) {
            inputsRef.current[index - 1]?.focus();
        }
        if (e.key === 'ArrowInlineEnd' && index < OTP_LENGTH - 1) {
            inputsRef.current[index + 1]?.focus();
        }
    };
    const handlePaste = (e) => {
        e.preventDefault();
        const pasted = e.clipboardData.getData('text').replace(/\D/g, '').slice(0, OTP_LENGTH);
        if (!pasted)
            return;
        const next = [...digits];
        for (let i = 0; i < pasted.length; i++) {
            next[i] = pasted[i];
        }
        setDigits(next);
        inputsRef.current[Math.min(pasted.length, OTP_LENGTH - 1)]?.focus();
    };
    const code = digits.join('');
    const isComplete = code.length === OTP_LENGTH;
    const handleSubmit = async () => {
        if (!isComplete || isVerifying)
            return;
        await onVerify(code);
    };
    const handleResend = async () => {
        setResending(true);
        try {
            await onResend();
            setDigits(Array(OTP_LENGTH).fill(''));
            setResendTimer(RESEND_DELAY);
            inputsRef.current[0]?.focus();
        }
        finally {
            setResending(false);
        }
    };
    const hasError = !!error;
    return (_jsxs(Stack, { gap: "md", children: [_jsx(Text, { size: "sm", c: "dimmed", ta: "center", children: t('otp.instruction', { phone }) }), _jsx("div", { className: classes.otpInputGroup, role: "group", "aria-label": t('otp.title'), children: digits.map((d, i) => (_jsx("input", { ref: (el) => { inputsRef.current[i] = el; }, type: "text", inputMode: "numeric", maxLength: 1, value: d, onChange: (e) => handleChange(i, e.target.value), onKeyDown: (e) => handleKeyDown(i, e), onPaste: handlePaste, className: `${classes.otpInput} ${hasError ? classes.error : ''}`, "aria-label": `${t('otp.title')} ${i + 1}`, autoFocus: i === 0, autoComplete: i === 0 ? 'one-time-code' : 'off' }, i))) }), error && (_jsx(Text, { size: "sm", c: "red", ta: "center", children: error })), attemptsLeft < MAX_ATTEMPTS && attemptsLeft > 0 && (_jsx(Text, { size: "sm", c: "orange", ta: "center", children: t('otp.attemptsLeft', { count: attemptsLeft }) })), _jsx(Button, { fullWidth: true, onClick: handleSubmit, loading: isVerifying, disabled: !isComplete, children: t('otp.submit') }), _jsx(Group, { justify: "center", children: resendTimer > 0 ? (_jsx(Text, { size: "sm", c: "dimmed", className: classes.timer, children: t('otp.resendIn', { seconds: resendTimer }) })) : (_jsx(Button, { variant: "subtle", size: "sm", onClick: handleResend, loading: resending, children: t('otp.resend') })) })] }));
}
