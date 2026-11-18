import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, Button, Group } from '@mantine/core';
import { IconMailExclamation } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
export function EmailVerificationBanner() {
    const { t } = useTranslation();
    const [status, setStatus] = useState('idle');
    const handleResend = async () => {
        setStatus('sending');
        try {
            const { response } = await api.POST('/api/v1/me/email-verification/resend', {});
            setStatus(response.ok ? 'sent' : 'error');
        }
        catch {
            setStatus('error');
        }
    };
    return (_jsx(Alert, { icon: _jsx(IconMailExclamation, { size: 16 }), color: status === 'sent' ? 'teal' : status === 'error' ? 'red' : 'yellow', radius: 0, children: _jsxs(Group, { justify: "space-between", align: "center", wrap: "nowrap", children: [_jsx("span", { children: status === 'sent'
                        ? t('emailVerification.resendSuccess')
                        : status === 'error'
                            ? t('emailVerification.resendError')
                            : t('emailVerification.banner') }), status !== 'sent' && (_jsx(Button, { size: "xs", variant: "light", color: "yellow", onClick: handleResend, loading: status === 'sending', style: { whiteSpace: 'nowrap' }, children: t('emailVerification.resend') }))] }) }));
}
