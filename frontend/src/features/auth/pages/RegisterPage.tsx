import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  Container, Paper, Title, Text, TextInput, PasswordInput,
  Button, Anchor, Stack, Divider,
} from '@mantine/core';
import { useForm } from '@mantine/form';
import { useRegister, RegisterInput } from '../api/useRegister';
import { useVerifyRegistrationOtp, useResendRegistrationOtp } from '../api/useOtp';
import { OtpStep } from '../components/OtpStep';
import { FormErrorFieldSet } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import type { ApiError } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import classes from './AuthPage.module.css';

type Step = 'form' | 'otp';

export function RegisterPage() {
  const { t, i18n } = useTranslation('auth');
  const navigate = useNavigate();
  const registerMutation = useRegister();
  const verifyMutation = useVerifyRegistrationOtp();
  const resendMutation = useResendRegistrationOtp();

  const [step, setStep] = useState<Step>('form');
  const [challengeId, setChallengeId] = useState('');
  const [maskedPhone, setMaskedPhone] = useState('');
  const [registerPayload, setRegisterPayload] = useState<RegisterInput | null>(null);
  const [apiError, setApiError] = useState<ApiError | null>(null);
  const [otpError, setOtpError] = useState<string | null>(null);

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
      const payload: RegisterInput = {
        ...values,
        language: i18n.language.split('-')[0],
      };
      const data = await registerMutation.mutateAsync(payload);
      setChallengeId(data.challengeId);
      setMaskedPhone(data.maskedPhone ?? values.phone);
      setRegisterPayload(payload);
      setStep('otp');
    } catch (err) {
      setApiError(err as ApiError);
    }
  });

  const handleVerify = async (code: string) => {
    setOtpError(null);
    try {
      await verifyMutation.mutateAsync({ challengeId, code });
      navigate('/', { replace: true });
    } catch (err) {
      const e = err as ApiError;
      setOtpError(e.code ?? 'OTP_INVALID');
    }
  };

  const handleResend = async () => {
    if (!registerPayload) return;
    try {
      const data = await resendMutation.mutateAsync(registerPayload);
      setChallengeId(data.challengeId);
      setMaskedPhone(data.maskedPhone ?? registerPayload.phone);
    } catch (err) {
      const e = err as ApiError;
      setOtpError(e.code ?? 'OTP_RESEND_TOO_SOON');
    }
  };

  if (step === 'otp') {
    return (
      <Container size={440} py="xl" className={classes.container}>
        <Paper withBorder shadow="md" p="xl" radius="md">
          <Stack gap="md">
            <Title order={2} ta="center">{t('otp.title')}</Title>
            <OtpStep
              phone={maskedPhone}
              onVerify={handleVerify}
              onResend={handleResend}
              isVerifying={verifyMutation.isPending}
              error={otpError}
            />
          </Stack>
        </Paper>
      </Container>
    );
  }

  return (
    <Container size={440} py="xl" className={classes.container}>
      <Paper withBorder shadow="md" p="xl" radius="md">
        <Stack gap="md">
          <div>
            <Title order={2} ta="center">{t('register.title')}</Title>
            <Text c="dimmed" size="sm" ta="center" mt={4}>{t('register.subtitle')}</Text>
          </div>

          <FormErrorFieldSet error={apiError} />

          <form onSubmit={handleSubmit} noValidate>
            <Stack gap="sm">
              <TextInput
                label={t('register.firstName')}
                required
                autoComplete="given-name"
                {...form.getInputProps('firstName')}
              />
              <TextInput
                label={t('register.familyName')}
                required
                autoComplete="family-name"
                {...form.getInputProps('familyName')}
              />
              <TextInput
                label={t('register.email')}
                type="email"
                required
                autoComplete="email"
                {...form.getInputProps('email')}
              />
              <TextInput
                label={t('register.phone')}
                placeholder={t('register.phonePlaceholder')}
                type="tel"
                required
                autoComplete="tel"
                inputMode="tel"
                {...form.getInputProps('phone')}
              />
              <PasswordInput
                label={t('register.password')}
                description={t('register.passwordHint')}
                required
                autoComplete="new-password"
                {...form.getInputProps('password')}
              />
              <Button type="submit" fullWidth mt="xs" loading={registerMutation.isPending}>
                {t('register.submit')}
              </Button>
            </Stack>
          </form>

          <Divider />

          <Text size="sm" ta="center">
            {t('register.haveAccount')}{' '}
            <Anchor component={Link} to="/login">
              {t('register.login')}
            </Anchor>
          </Text>
        </Stack>
      </Paper>
    </Container>
  );
}
