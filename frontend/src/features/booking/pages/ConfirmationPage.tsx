import { useState } from 'react';
import { Alert, Anchor, Button, Card, Container, Group, Skeleton, Stack, Text, TextInput, Title } from '@mantine/core';
import { IconCircleCheck } from '@tabler/icons-react';
import { Link, Navigate, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAppointment } from '../../appointments/api/appointments';
import { AppointmentSummary } from '../../appointments/components/AppointmentSummary';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr } from '../../../shared/ui/Ltr';
import { NotFoundPage } from '../../errors/NotFoundPage';
import { ApiError } from '../../../shared/api/errors';
import { useSession } from '../../../shared/hooks/useSession';
import type { BookingResult, GuestBookingResult } from '../api/booking';

type NavState = { booking?: BookingResult | GuestBookingResult; phone?: string } | null;

/** SHR-04: addressed by the appointment id. A guest's link is kept in this tab's history entry, never in the address. */
export default function ConfirmationPage() {
  const { t } = useTranslation('booking');
  const [sp] = useSearchParams();
  const id = Number(sp.get('id'));
  const location = useLocation();
  const navigate = useNavigate();
  const { account, loading } = useSession();
  const booking = (location.state as NavState)?.booking;
  const guestResult = booking && 'manageUrl' in booking ? booking : undefined;
  const kind = guestResult || !account ? 'guest' : 'patient';
  const appt = useAppointment(kind, Number.isFinite(id) ? id : undefined);
  const [copied, setCopied] = useState(false);

  if (!Number.isFinite(id)) return <NotFoundPage />;
  if (loading) return <Container size="xs" py="xl"><Skeleton height={240} /></Container>;

  if (appt.isError) {
    const e = appt.error;
    if (e instanceof ApiError && e.status === 404) return <NotFoundPage />;
    // Guest session over: the token opens the GST-02 gate.
    if (e instanceof ApiError && (e.code === 'GUEST_SESSION_EXPIRED' || e.status === 401) && kind === 'guest') {
      const url = guestResult?.manageUrl;
      const token = url?.split('#t=')[1];
      return token ? <Navigate to="/m" state={{ t: token }} replace /> : <Navigate to="/m" replace />;
    }
    return (
      <Container size="xs" py="xl">
        <Stack gap="sm">
          <Alert color="blue">{t('confirmed.alreadyMade')}</Alert>
          <ErrorNotice error={e} onRetry={() => void appt.refetch()} />
        </Stack>
      </Container>
    );
  }
  const a = appt.data;
  const link = guestResult ? `sehatii.app/m#t=${guestResult.manageUrl.split('#t=')[1] ?? ''}` : null;
  const channels = booking?.channelsUsed ?? [];
  const emailed = channels.includes('EMAIL');
  const texted = channels.includes('SMS');

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(link!);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      document.getElementById('manage-link')?.querySelector('input')?.select();
    }
  };

  return (
    <Container size="xs" py="xl" style={{ maxWidth: 'var(--narrow-column)' }}>
      <Stack gap="lg">
        <Group gap="sm" wrap="nowrap">
          <IconCircleCheck size={32} color="var(--mantine-color-teal-7)" aria-hidden />
          <Title order={1} fz="h2">
            {t('confirmed.title')}
          </Title>
        </Group>

        {a ? (
          <AppointmentSummary
            withMapLink
            data={{ doctor: a.doctor, offering: a.offering, startAt: a.startAt, endAt: a.endAt, consultationType: a.consultationType, patientAddress: a.patientAddress }}
          />
        ) : (
          <Skeleton height={200} aria-busy="true" />
        )}

        {/* The channel notice comes from the booking answer, so it shows on first arrival only. */}
        {booking &&
          (kind === 'guest' ? (
            emailed || texted ? (
              <Stack gap={4}>
                {emailed && guestResult?.maskedEmail && (
                  <Text>
                    {t('confirmed.sentTo')} <Ltr>{guestResult.maskedEmail}</Ltr>
                  </Text>
                )}
                {texted && (
                  <Text>
                    {t('confirmed.sentSms')} {(location.state as NavState)?.phone && <Ltr>{(location.state as NavState)!.phone}</Ltr>}
                  </Text>
                )}
              </Stack>
            ) : (
              <Alert color="yellow">{t('confirmed.noOtherMessage')}</Alert>
            )
          ) : (
            <Text>{emailed ? t('confirmed.patientEmailed') : t('confirmed.patientInApp')}</Text>
          ))}

        {link && (
          <Card withBorder padding="md">
            <Stack gap="xs">
              <Text fw={600}>{t('confirmed.manageLink')}</Text>
              <Group gap="xs" wrap="nowrap" align="flex-end">
                <TextInput id="manage-link" readOnly value={link} dir="ltr" style={{ flex: 1 }} aria-label={t('confirmed.manageLink')} onFocus={(e) => e.currentTarget.select()} />
                <Button onClick={copy} style={{ minHeight: 'var(--touch-target)' }}>
                  {copied ? t('shared:actions.copied') : t('shared:actions.copy')}
                </Button>
              </Group>
              <Text size="sm" c="dimmed">
                {t('confirmed.keepLink')}
              </Text>
            </Stack>
          </Card>
        )}

        <Stack gap="sm">
          {kind === 'patient' ? (
            <Button component={Link} to={`/appointments/${id}`} style={{ minHeight: 'var(--touch-target)' }}>
              {t('confirmed.openAppointment')}
            </Button>
          ) : (
            <Button component={Link} to={`/m/appointments/${id}`} style={{ minHeight: 'var(--touch-target)' }}>
              {t('confirmed.manage')}
            </Button>
          )}
          {kind === 'guest' && (
            <Anchor component={Link} to="/register" ta="center">
              {t('confirmed.createAccount')}
            </Anchor>
          )}
          <Anchor component="button" type="button" onClick={() => navigate('/')} ta="center">
            {t('confirmed.backToSearch')}
          </Anchor>
        </Stack>
      </Stack>
    </Container>
  );
}
