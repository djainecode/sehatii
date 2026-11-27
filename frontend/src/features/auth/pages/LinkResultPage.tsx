import { useEffect, useRef, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Paper, Title, Text, Button, Stack, Center, Loader, Anchor } from '@mantine/core';
import { IconCircleCheck, IconCircleX } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
import { useFragmentToken } from '../../../shared/links/useFragmentToken';
import { useAuthStore } from '../../../app/authStore';
import classes from './AuthPage.module.css';

type LinkStatus = 'loading' | 'email-verified' | 'invalid';

export function LinkResultPage() {
  const { t } = useTranslation('common');
  const { t: tErr } = useTranslation('errors');
  const location = useLocation();
  const token = useFragmentToken(location.pathname);
  const account = useAuthStore((s) => s.account);
  const setAccount = useAuthStore((s) => s.setAccount);

  const [status, setStatus] = useState<LinkStatus>('loading');
  const sent = useRef(false);

  useEffect(() => {
    if (!token) {
      setStatus('invalid');
      return;
    }
    if (sent.current) return;
    sent.current = true;

    api.POST('/api/v1/links/verify-email', { body: { token } })
      .then(async ({ response }) => {
        if (response.ok) {
          setStatus('email-verified');
          if (account) {
            setAccount({ ...account, emailVerified: true });
          }
          // Also fetch fresh GET /me if authenticated to ensure server sync
          try {
            const { data } = await api.GET('/api/v1/me', {});
            if (data?.authenticated && data.account) {
              setAccount(data.account as Parameters<typeof setAccount>[0]);
            }
          } catch {
            // Keep local state
          }
        } else {
          setStatus('invalid');
        }
      })
      .catch(() => setStatus('invalid'));
  }, [token, account, setAccount]);

  return (
    <Container size={440} py="xl" className={classes.container}>
      <Paper withBorder shadow="md" p="xl" radius="md">
        <Center>
          <Stack align="center" gap="md">
            {status === 'loading' && (
              <>
                <Loader size="lg" color="teal" />
                <Title order={2} ta="center">
                  {t('status.loading')}
                </Title>
              </>
            )}

            {status === 'email-verified' && (
              <>
                <Text c="teal">
                  <IconCircleCheck size={64} />
                </Text>
                <Title order={2} ta="center">
                  Email Verified
                </Title>
                <Text c="dimmed" ta="center">
                  Your email has been verified successfully. You can now use all platform features.
                </Text>
                <Button component={Link} to="/" mt="sm">
                  {t('actions.back')}
                </Button>
              </>
            )}

            {status === 'invalid' && (
              <>
                <Text c="red">
                  <IconCircleX size={64} />
                </Text>
                <Title order={2} ta="center">
                  Invalid Link
                </Title>
                <Text c="dimmed" ta="center">
                  {tErr('LINK_INVALID', { defaultValue: 'This link is invalid, expired or already used.' })}
                </Text>
                <Text size="sm" c="dimmed" ta="center">
                  Contact support:{' '}
                  <Anchor href="mailto:support@sehatii.dz">support@sehatii.dz</Anchor>
                </Text>
                <Button component={Link} to="/" mt="sm">
                  {t('actions.back')}
                </Button>
              </>
            )}
          </Stack>
        </Center>
      </Paper>
    </Container>
  );
}
