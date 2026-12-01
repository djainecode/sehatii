
import {
  useRef,
  useState,
  useEffect,
  useCallback,
  type KeyboardEvent,
  type ClipboardEvent,
} from 'react';
import { useTranslation } from 'react-i18next';
import { Stack, Button, Text, Group } from '@mantine/core';
import classes from './OtpStep.module.css';

const OTP_LENGTH = 6;
const RESEND_DELAY = 60; // seconds
const MAX_ATTEMPTS = 3;

interface Props {
  phone: string;
  onVerify: (code: string) => Promise<void>;
  onResend: () => Promise<void>;
  isVerifying: boolean;
  error: string | null;
  attemptsLeft?: number;
  resendAvailableAt?: string;
  expiresAt?: string;
}

export function OtpStep({
  phone,
  onVerify,
  onResend,
  isVerifying,
  error,
  attemptsLeft = MAX_ATTEMPTS,
  resendAvailableAt,
}: Props) {
  const { t } = useTranslation('auth');
  const { t: tErr } = useTranslation('errors');

  const [digits, setDigits] = useState<string[]>(
    Array(OTP_LENGTH).fill(''),
  );

  const calculateInitialTimer = useCallback(() => {
    if (resendAvailableAt) {
      const ms = new Date(resendAvailableAt).getTime() - Date.now();
      return Math.max(0, Math.ceil(ms / 1000));
    }

    return RESEND_DELAY;
  }, [resendAvailableAt]);

  const [resendTimer, setResendTimer] = useState(calculateInitialTimer);
  const [resending, setResending] = useState(false);
  const inputsRef = useRef<(HTMLInputElement | null)[]>([]);

  useEffect(() => {
    setResendTimer(calculateInitialTimer());
  }, [calculateInitialTimer]);

  // Countdown timer
  useEffect(() => {
    if (resendTimer <= 0) return;

    const id = setTimeout(() => {
      setResendTimer((prev) => prev - 1);
    }, 1000);

    return () => clearTimeout(id);
  }, [resendTimer]);

  const handleChange = (index: number, value: string) => {
    const digit = value.replace(/\D/g, '').slice(-1);
    const next = [...digits];

    next[index] = digit;
    setDigits(next);

    if (digit && index < OTP_LENGTH - 1) {
      inputsRef.current[index + 1]?.focus();
    }
  };

  const handleKeyDown = (
    index: number,
    e: KeyboardEvent<HTMLInputElement>,
  ) => {
    if (e.key === 'Backspace' && !digits[index] && index > 0) {
      inputsRef.current[index - 1]?.focus();
    }

    if (e.key === 'ArrowLeft' && index > 0) {
      inputsRef.current[index - 1]?.focus();
    }

    if (e.key === 'ArrowRight' && index < OTP_LENGTH - 1) {
      inputsRef.current[index + 1]?.focus();
    }
  };

  const handlePaste = (e: ClipboardEvent<HTMLInputElement>) => {
    e.preventDefault();

    const pasted = e.clipboardData
      .getData('text')
      .replace(/\D/g, '')
      .slice(0, OTP_LENGTH);

    if (!pasted) return;

    const next = [...digits];

    for (let i = 0; i < pasted.length; i++) {
      next[i] = pasted[i];
    }

    setDigits(next);

    inputsRef.current[
      Math.min(pasted.length, OTP_LENGTH - 1)
    ]?.focus();
  };

  const code = digits.join('');
  const isComplete = code.length === OTP_LENGTH;

  const isDead =
    error === 'OTP_EXPIRED' ||
    error === 'OTP_ATTEMPTS_EXCEEDED';

  const handleSubmit = async () => {
    if (!isComplete || isVerifying || isDead) return;

    await onVerify(code);
  };

  const handleResend = async () => {
    setResending(true);

    try {
      await onResend();
      setDigits(Array(OTP_LENGTH).fill(''));
      setResendTimer(RESEND_DELAY);
      inputsRef.current[0]?.focus();
    } finally {
      setResending(false);
    }
  };

  const hasError = !!error;

  return (
    <Stack gap="md">
      <Text size="sm" c="dimmed" ta="center">
        {t('otp.instruction', { phone })}
      </Text>

      <div
        className={classes.otpInputGroup}
        role="group"
        aria-label={t('otp.title')}
      >
        {digits.map((d, i) => (
          <input
            key={i}
            ref={(el) => {
              inputsRef.current[i] = el;
            }}
            type="text"
            inputMode="numeric"
            maxLength={1}
            value={d}
            onChange={(e) => handleChange(i, e.target.value)}
            onKeyDown={(e) => handleKeyDown(i, e)}
            onPaste={handlePaste}
            className={`${classes.otpInput} ${hasError ? classes.error : ''}`}
            aria-label={`${t('otp.title')} ${i + 1}`}
            autoFocus={i === 0}
            autoComplete={i === 0 ? 'one-time-code' : 'off'}
            disabled={isDead}
          />
        ))}
      </div>

      {error && (
        <Text size="sm" c="red" ta="center">
          {tErr(error as never, {
            attemptsLeft,
            defaultValue: tErr('INTERNAL_ERROR'),
          })}
        </Text>
      )}

      {!isDead && attemptsLeft < MAX_ATTEMPTS && attemptsLeft > 0 && (
        <Text size="sm" c="orange" ta="center">
          {t('otp.attemptsLeft', { count: attemptsLeft })}
        </Text>
      )}

      {!isDead && (
        <Button
          fullWidth
          onClick={handleSubmit}
          loading={isVerifying}
          disabled={!isComplete || isDead}
        >
          {t('otp.submit')}
        </Button>
      )}

      <Group justify="center">
        {resendTimer > 0 ? (
          <Text size="sm" c="dimmed" className={classes.timer}>
            {t('otp.resendIn', { seconds: resendTimer })}
          </Text>
        ) : (
          <Button
            variant="subtle"
            size="sm"
            onClick={handleResend}
            loading={resending}
          >
            {t('otp.resend')}
          </Button>
        )}
      </Group>
    </Stack>
  );
}
