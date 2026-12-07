import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Paper, Title, Text, Button, Stack, Center, Loader, Anchor } from '@mantine/core';
import { IconCircleCheck, IconCircleX } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';
import { useFragmentToken } from '../../../shared/links/useFragmentToken';
import { formatDate, formatTime } from '../../../shared/lib/format';
import type { paths } from '../../../shared/api/schema';
import classes from './AuthPage.module.css';

type AttendanceConfirmed = paths['/api/v1/links/confirm-attendance']['post']['responses']['200']['content']['application/json'];
type Status = 'loading' | 'confirmed' | 'invalid';

export function ConfirmAttendancePage() {
  const { t } = useTranslation('common');
  const { t: tErr } = useTranslation('errors');
  const token = useFragmentToken('/confirm-attendance');

  const [status, setStatus] = useState<Status>('loading');
  const [result, setResult] = useState<AttendanceConfirmed | null>(null);
  const sent = useRef(false);

  useEffect(() => {
    if (!token) {
      setStatus('invalid');
      return;
    }
    if (sent.current) return;
    sent.current = true;

    api.POST('/api/v1/links/confirm-attendance', { body: { token } })
      .then(({ data, response }) => {
        if (response.ok && data) {
          setResult(data);
          setStatus('confirmed');
        } else {
          setStatus('invalid');
        }
      })
      .catch(() => setStatus('invalid'));
  }, [token]);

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

            {status === 'confirmed' && result && (
              <>
                <Text c="teal">
                  <IconCircleCheck size={64} />
                </Text>
                <Title order={2} ta="center">
                  {t('attendance.confirmedTitle', { defaultValue: 'Attendance confirmed' })}
                </Title>
                <Text ta="center">
                  {t('attendance.confirmedDetail', {
                    doctor: result.doctorName,
                    date: formatDate(result.startAt),
                    time: formatTime(result.startAt),
                    defaultValue: `Your appointment with Dr ${result.doctorName} on ${formatDate(result.startAt)} at ${formatTime(result.startAt)}`,
                  })}
                </Text>
                {result.placeLine?.label && (
                  <Text size="sm" c="dimmed" ta="center">
                    {result.placeLine.label}
                  </Text>
                )}
                {result.appointmentId != null ? (
                  <Button component={Link} to={`/appointments/${result.appointmentId}`} mt="sm">
                    {t('attendance.openAppointment', { defaultValue: 'Open the appointment' })}
                  </Button>
                ) : (
                  <Button component={Link} to="/" variant="subtle" mt="sm">
                    {t('actions.back')}
                  </Button>
                )}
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
                  Contact support: <Anchor href="mailto:support@sehatii.dz">support@sehatii.dz</Anchor>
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
