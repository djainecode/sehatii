import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  Container, Paper, Title, Text, TextInput, PasswordInput,
  Button, Anchor, Stack, Divider, Alert,
} from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconInfoCircle } from '@tabler/icons-react';
import { useLogin } from '../api/useLogin';
import { FormErrorFieldSet } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import { useAuthStore } from '../../../app/authStore';
import type { ApiError } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import classes from './AuthPage.module.css';

export function LoginPage() {
  const { t } = useTranslation('auth');
  const navigate = useNavigate();
  const login = useLogin();
  const sessionExpired = useAuthStore((s) => s.sessionExpired);
  const setSessionExpired = useAuthStore((s) => s.setSessionExpired);
  const account = useAuthStore((s) => s.account);
  const [apiError, setApiError] = useState<ApiError | null>(null);

  const form = useForm({
    initialValues: { login: '', password: '' },
    validate: {
      login: (v) => (!v.trim() ? t('login.loginField') + ' ' + t('errors.REQUIRED' as never, { ns: 'errors', defaultValue: 'required' }) : null),
      password: (v) => (!v ? t('login.password') + ' ' + t('errors.REQUIRED' as never, { ns: 'errors', defaultValue: 'required' }) : null),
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
    } catch (err) {
      setApiError(err as ApiError);
    }
  });

  return (
    <Container size={440} py="xl" className={classes.container}>
      <Paper withBorder shadow="md" p="xl" radius="md">
        <Stack gap="md">
          <div>
            <Title order={2} ta="center">{t('login.title')}</Title>
            <Text c="dimmed" size="sm" ta="center" mt={4}>{t('login.subtitle')}</Text>
          </div>

          {sessionExpired && (
            <Alert icon={<IconInfoCircle size={16} />} color="orange">
              {t('login.sessionExpiredBanner')}
            </Alert>
          )}

          <FormErrorFieldSet error={apiError} />

          <form onSubmit={handleSubmit} noValidate>
            <Stack gap="sm">
              <TextInput
                label={t('login.loginField')}
                placeholder={t('login.loginPlaceholder')}
                required
                autoComplete="username"
                {...form.getInputProps('login')}
              />
              <PasswordInput
                label={t('login.password')}
                required
                autoComplete="current-password"
                {...form.getInputProps('password')}
              />
              <Anchor
                component={Link}
                to="/forgot-password"
                size="sm"
                ta="end"
              >
                {t('login.forgotPassword')}
              </Anchor>
              <Button type="submit" fullWidth mt="xs" loading={login.isPending}>
                {t('login.submit')}
              </Button>
            </Stack>
          </form>

          <Divider />

          <Text size="sm" ta="center">
            {t('login.noAccount')}{' '}
            <Anchor component={Link} to="/register">
              {t('login.register')}
            </Anchor>
          </Text>
        </Stack>
      </Paper>
    </Container>
  );
}
