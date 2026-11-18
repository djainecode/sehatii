import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, Button, Group } from '@mantine/core';
import { IconMailExclamation } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';

export function EmailVerificationBanner() {
  const { t } = useTranslation();
  const [status, setStatus] = useState<'idle' | 'sending' | 'sent' | 'error'>('idle');

  const handleResend = async () => {
    setStatus('sending');
    try {
      const { response } = await api.POST('/api/v1/me/email-verification/resend', {});
      setStatus(response.ok ? 'sent' : 'error');
    } catch {
      setStatus('error');
    }
  };

  return (
    <Alert
      icon={<IconMailExclamation size={16} />}
      color={status === 'sent' ? 'teal' : status === 'error' ? 'red' : 'yellow'}
      radius={0}
    >
      <Group justify="space-between" align="center" wrap="nowrap">
        <span>
          {status === 'sent'
            ? t('emailVerification.resendSuccess')
            : status === 'error'
            ? t('emailVerification.resendError')
            : t('emailVerification.banner')}
        </span>
        {status !== 'sent' && (
          <Button
            size="xs"
            variant="light"
            color="yellow"
            onClick={handleResend}
            loading={status === 'sending'}
            style={{ whiteSpace: 'nowrap' }}
          >
            {t('emailVerification.resend')}
          </Button>
        )}
      </Group>
    </Alert>
  );
}
