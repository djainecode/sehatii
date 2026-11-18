import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  Container, Paper, Title, Text, TextInput, Button, Stack, Alert,
} from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconCheck } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
import { FormErrorFieldSet } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import type { ApiError } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';
import classes from './AuthPage.module.css';

export function ForgotPasswordPage() {
  const { t } = useTranslation('auth');
  const [apiError, setApiError] = useState<ApiError | null>(null);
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
        throw (error as ApiError | undefined) ?? { code: 'INTERNAL_ERROR' };
      }
      setSuccess(true);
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
            <Title order={2} ta="center">{t('forgotPassword.title')}</Title>
            <Text c="dimmed" size="sm" ta="center" mt={4}>
              {t('forgotPassword.instruction')}
            </Text>
          </div>

          {success ? (
            <Alert icon={<IconCheck size={16} />} color="teal">
              {t('forgotPassword.success')}
            </Alert>
          ) : (
            <>
              <FormErrorFieldSet error={apiError} />
              <form onSubmit={handleSubmit} noValidate>
                <Stack gap="sm">
                  <TextInput
                    label={t('forgotPassword.loginField')}
                    type="email"
                    required
                    autoComplete="email"
                    {...form.getInputProps('email')}
                  />
                  <Button type="submit" fullWidth mt="xs" loading={loading}>
                    {t('forgotPassword.submit')}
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
