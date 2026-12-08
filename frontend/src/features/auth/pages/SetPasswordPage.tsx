import { useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  Container, Paper, Title, Text, PasswordInput, Button, Stack, Alert,
} from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconCheck } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
import { useFragmentToken } from '../../../shared/links/useFragmentToken';
import { FormErrorFieldSet } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import type { ApiError } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import classes from './AuthPage.module.css';

export function SetPasswordPage() {
  const { t } = useTranslation('auth');
  const location = useLocation();
  const token = useFragmentToken(location.pathname) ?? '';
  const navigate = useNavigate();
  const [apiError, setApiError] = useState<ApiError | null>(null);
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
        throw (error as ApiError | undefined) ?? { code: 'INTERNAL_ERROR' };
      }
      setSuccess(true);
      setTimeout(() => navigate('/login'), 2000);
    } catch (err) {
      setApiError(err as ApiError);
    } finally {
      setLoading(false);
    }
  });

  return (
    <Container size={440} py="xl" className={classes.container}>
      <Paper withBorder shadow="md" p="xl" radius="md">
        <Stack gap="md">
          <div>
            <Title order={2} ta="center">{t('setPassword.title')}</Title>
            <Text c="dimmed" size="sm" ta="center" mt={4}>{t('setPassword.subtitle')}</Text>
          </div>

          {success ? (
            <Alert icon={<IconCheck size={16} />} color="teal">
              {t('setPassword.success')}
            </Alert>
          ) : (
            <>
              <FormErrorFieldSet error={apiError} />
              <form onSubmit={handleSubmit} noValidate>
                <Stack gap="sm">
                  <PasswordInput
                    label={t('setPassword.password')}
                    description={t('setPassword.passwordHint')}
                    required
                    autoComplete="new-password"
                    {...form.getInputProps('password')}
                  />
                  <Button type="submit" fullWidth mt="xs" loading={loading}>
                    {t('setPassword.submit')}
                  </Button>
                </Stack>
              </form>
            </>
          )}
        </Stack>
      </Paper>
    </Container>
  );
}
