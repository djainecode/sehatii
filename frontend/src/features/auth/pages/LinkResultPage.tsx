import { useEffect, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Paper, Title, Text, Button, Stack, Center, Loader } from '@mantine/core';
import { IconCircleCheck, IconCircleX, IconClockExclamation } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
import classes from './AuthPage.module.css';

type LinkStatus = 'loading' | 'email-verified' | 'attendance-confirmed' | 'expired' | 'invalid';

export function LinkResultPage() {
  const { t } = useTranslation('common');
  const { kind } = useParams<{ kind: string }>();
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') ?? '';

  const [status, setStatus] = useState<LinkStatus>(() => {
    if (kind === 'email-verify' || kind === 'verify-email') return 'loading';
    return (kind as LinkStatus) ?? 'invalid';
  });

  useEffect(() => {
    if (kind === 'email-verify' || kind === 'verify-email') {
      if (!token) {
        setStatus('invalid');
        return;
      }

      api.POST('/api/v1/links/verify-email', { body: { token } })
        .then(({ response, error }) => {
          if (response.ok) {
            setStatus('email-verified');
          } else {
            const code = (error as { code?: string } | undefined)?.code;
            if (code === 'LINK_EXPIRED') setStatus('expired');
            else setStatus('invalid');
          }
        })
        .catch(() => setStatus('invalid'));
    }
  }, [kind, token]);

  const configs: Record<LinkStatus, { icon: React.ReactNode; color: string; title: string; message: string }> = {
    loading: {
      icon: <Loader size="lg" color="teal" />,
      color: 'teal',
      title: t('status.loading'),
      message: '',
    },
    'email-verified': {
      icon: <IconCircleCheck size={64} />,
      color: 'teal',
      title: 'Email Verified',
      message: 'Your email has been verified successfully. You can now use all platform features.',
    },
    'attendance-confirmed': {
      icon: <IconCircleCheck size={64} />,
      color: 'teal',
      title: 'Attendance Confirmed',
      message: 'Thank you for confirming your attendance.',
    },
    expired: {
      icon: <IconClockExclamation size={64} />,
      color: 'orange',
      title: 'Link Expired',
      message: 'This link has expired. Please request a new one.',
    },
    invalid: {
      icon: <IconCircleX size={64} />,
      color: 'red',
      title: 'Invalid Link',
      message: 'This link is invalid or has already been used.',
    },
  };

  const current = configs[status] ?? configs.invalid;

  return (
    <Container size={440} py="xl" className={classes.container}>
      <Paper withBorder shadow="md" p="xl" radius="md">
        <Center>
          <Stack align="center" gap="md">
            <Text c={current.color}>{current.icon}</Text>
            <Title order={2} ta="center">
              {current.title}
            </Title>
            {current.message && (
              <Text c="dimmed" ta="center">
                {current.message}
              </Text>
            )}
            {status !== 'loading' && (
              <Button component={Link} to="/" mt="sm">
                {t('actions.back')}
              </Button>
            )}
          </Stack>
        </Center>
      </Paper>
    </Container>
  );
}
