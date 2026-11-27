import { useEffect, useState } from 'react';
import { Alert, Anchor, Button, Group, PinInput, Stack, Text } from '@mantine/core';
import { IconAlertCircle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { ApiError } from '../api/errors';
import { Ltr } from './Ltr';

type Props = {
  /** The masked phone, from the server. */
  maskedPhone: string;
  /** When a new code may be requested (server instant). */
  resendAvailableAt: string;
  submitLabel: string;
  pending: boolean;
  /** The last error of the verify call (OTP_INVALID, OTP_EXPIRED, OTP_ATTEMPTS_EXCEEDED ...). */
  error?: unknown;
  resending: boolean;
  /** The last error of the resend call (OTP_RESEND_TOO_SOON, OTP_RATE_LIMITED). */
  resendError?: unknown;
  onSubmit: (code: string) => void;
  onResend: () => void;
  onChangeNumber: () => void;
  onCodeEdited?: () => void;
  validityNote?: boolean;
};

function useCountdown(targetIso: string): number {
  const [left, setLeft] = useState(() => Math.max(0, Math.ceil((Date.parse(targetIso) - Date.now()) / 1000)));
  useEffect(() => {
    const tick = () => setLeft(Math.max(0, Math.ceil((Date.parse(targetIso) - Date.now()) / 1000)));
    tick();
    const id = window.setInterval(tick, 1000);
    return () => window.clearInterval(id);
  }, [targetIso]);
  return left;
}

const mmss = (s: number) => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;

/** CMP-03: six cells, always left-to-right, with attempts, countdown and resend. */
export function OtpCodeStep(p: Props) {
  const { t } = useTranslation('shared');
  const [code, setCode] = useState('');
  const left = useCountdown(p.resendAvailableAt);

  const apiErr = p.error instanceof ApiError ? p.error : undefined;
  const dead = apiErr?.code === 'OTP_ATTEMPTS_EXCEEDED';
  const expired = apiErr?.code === 'OTP_EXPIRED';
  const wrong = apiErr?.code === 'OTP_INVALID';
  const attemptsLeft = wrong ? Number(apiErr?.params.attemptsLeft) : NaN;
  const hourly = (p.resendError instanceof ApiError && p.resendError.code === 'OTP_RATE_LIMITED') || (apiErr?.code === 'OTP_RATE_LIMITED');

  let message: string | null = null;
  if (wrong) message = Number.isFinite(attemptsLeft) ? t('otp.wrong', { count: attemptsLeft }) : t('errors.OTP_INVALID');
  else if (dead) message = t('otp.dead');
  else if (expired) message = t('otp.expired');
  else if (hourly) message = t('otp.hourly');

  const canSubmit = code.length === 6 && !p.pending && !dead && !expired;

  return (
    <Stack gap="md">
      <Stack gap={4}>
        <Text id="otp-label">{t('otp.sentTo')}</Text>
        <Text fw={600}>
          <Ltr>{p.maskedPhone}</Ltr>
        </Text>
        {p.validityNote !== false && (
          <Text size="sm" c="dimmed">
            {t('otp.validFor')}
          </Text>
        )}
      </Stack>

      <div dir="ltr">
        <PinInput
          length={6}
          type="number"
          inputMode="numeric"
          oneTimeCode
          size="lg"
          value={code}
          onChange={(v) => {
            setCode(v);
            p.onCodeEdited?.();
          }}
          onComplete={(v) => !p.pending && !dead && !expired && p.onSubmit(v)}
          error={!!message && (wrong || dead || expired)}
          aria-label={t('otp.codeLabel')}
          autoFocus
          disabled={p.pending}
        />
      </div>

      {message && (
        <Alert color="red" icon={<IconAlertCircle aria-hidden />} role="alert" p="xs">
          {message}
        </Alert>
      )}

      <Button size="md" fullWidth disabled={!canSubmit} loading={p.pending} onClick={() => p.onSubmit(code)} style={{ minHeight: 'var(--touch-target)' }}>
        {p.submitLabel}
      </Button>

      <Group justify="space-between" align="center">
        {left > 0 && !dead && !expired ? (
          <Text size="sm" c="dimmed" aria-live="off">
            {t('otp.resendIn', { time: mmss(left) })}
          </Text>
        ) : (
          <Button variant="subtle" size="compact-md" loading={p.resending} disabled={hourly} onClick={p.onResend} style={{ minHeight: 'var(--touch-target)' }}>
            {t('otp.resend')}
          </Button>
        )}
        <Anchor component="button" type="button" size="sm" onClick={p.onChangeNumber} style={{ minHeight: 'var(--touch-target)' }}>
          {t('otp.changeNumber')}
        </Anchor>
      </Group>
    </Stack>
  );
}
