import { useMemo, useState } from 'react';
import { Alert, Anchor, Button, Card, Container, Grid, Group, Skeleton, Stack, Text, Title } from '@mantine/core';
import { IconArrowLeft } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { Link, Navigate, useLocation, useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { rescheduleSlotSource, useAppointment, useReschedule, type Kind } from '../api/appointments';
import { AppointmentSummary } from '../components/AppointmentSummary';
import { SlotPicker } from '../../../shared/ui/SlotPicker';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr } from '../../../shared/ui/Ltr';
import { NotFoundPage } from '../../../shared/ui/SystemPages';
import { ApiError } from '../../../shared/api/errors';
import { useIdempotencyKey } from '../../../shared/lib/idempotency';
import { useIsWide } from '../../../shared/lib/useIsWide';
import { errorMessage } from '../../../shared/lib/errorMessage';
import { formatDate, formatTime } from '../../../shared/lib/format';
import classes from '../../booking/pages/ReviewPage.module.css';

/** SHR-10: reschedule. The doctor, offering and type are fixed; the server leaves the current start out of the slots. */
export default function ReschedulePage({ kind }: { kind: Kind }) {
  const { t } = useTranslation('appointments');
  const { id } = useParams();
  const n = Number(id);
  const navigate = useNavigate();
  const state = useLocation().state as { t?: string } | null;
  const qc = useQueryClient();
  const wide = useIsWide();
  const q = useAppointment(kind, Number.isFinite(n) ? n : undefined);
  const move = useReschedule(kind, n);
  const key = useIdempotencyKey();
  const [start, setStart] = useState<string | null>(null);
  const [slotError, setSlotError] = useState<string | null>(null);
  const source = useMemo(() => rescheduleSlotSource(kind, n), [kind, n]);

  const detail = kind === 'patient' ? `/appointments/${n}` : `/m/appointments/${n}`;

  if (!Number.isFinite(n) || (q.error instanceof ApiError && q.error.status === 404)) return <NotFoundPage />;
  if (q.isLoading) return <Container size="lg" py="lg"><Skeleton height={300} /></Container>;
  if (kind === 'guest' && q.error instanceof ApiError && q.error.code === 'GUEST_SESSION_EXPIRED') {
    return <Navigate to="/m" replace state={{ t: state?.t, intent: 'reschedule' }} />;
  }
  if (q.isError || !q.data) return <Container size="sm" py="lg"><ErrorNotice error={q.error} onRetry={() => void q.refetch()} /></Container>;
  const a = q.data;

  const code = move.error instanceof ApiError ? move.error.code : undefined;
  const locked = code === 'MODIFICATION_LOCKED' || a.blockedReasons.reschedule === 'LOCKED';
  const notBookable = code === 'DOCTOR_NOT_BOOKABLE';

  const confirm = () => {
    if (!start) return;
    setSlotError(null);
    move.mutate(
      { startAt: start, idempotencyKey: key.get() },
      {
        onSuccess: (res) => {
          const to = kind === 'patient' ? `/appointments/${res.appointment.id}` : `/m/appointments/${res.appointment.id}`;
          navigate(to, {
            replace: true,
            state: 'manageUrl' in res && typeof res.manageUrl === 'string'
              ? { t: res.manageUrl.split('#t=')[1], newManageUrl: res.manageUrl }
              : null,
          });
        },
        onError: (e) => {
          const c = e instanceof ApiError ? e.code : undefined;
          if (kind === 'guest' && c === 'GUEST_SESSION_EXPIRED') {
            navigate('/m', { replace: true, state: { t: state?.t, intent: 'reschedule' } });
            return;
          }
          if (c === 'SLOT_TAKEN' || c === 'SLOT_NOT_AVAILABLE' || c === 'LEAD_TIME_NOT_MET') {
            setSlotError(errorMessage(t, e));
            setStart(null);
            key.renew();
            void qc.invalidateQueries({ queryKey: ['slots'] });
            void qc.invalidateQueries({ queryKey: ['availability'] });
          }
          if (c === 'APPOINTMENT_STARTED' || c === 'INVALID_STATE_TRANSITION') {
            void qc.invalidateQueries({ queryKey: ['appointments', kind, n] });
            navigate(detail, { replace: true });
          }
        },
      },
    );
  };

  const confirmButton = (
    <Button size="md" fullWidth={!wide} disabled={!start || move.isPending} loading={move.isPending} onClick={confirm} style={{ minHeight: 'var(--touch-target)' }}>
      {t('reschedule.confirm')}
    </Button>
  );
  const showGenericError = move.error && !['SLOT_TAKEN', 'SLOT_NOT_AVAILABLE', 'LEAD_TIME_NOT_MET', 'MODIFICATION_LOCKED', 'DOCTOR_NOT_BOOKABLE', 'APPOINTMENT_STARTED', 'INVALID_STATE_TRANSITION'].includes(code ?? '');

  return (
    <Container size="lg" py="lg" className={wide ? undefined : classes.withBar}>
      <Stack gap="md">
        <Anchor component={Link} to={detail} style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}>
          <DirIcon>
            <IconArrowLeft size={16} aria-hidden />
          </DirIcon>{' '}
          {t('reschedule.back')}
        </Anchor>
        <Title order={1} fz="h2">
          {t('reschedule.title')}
        </Title>

        {(locked || notBookable) && (
          <Alert color="red" role="alert" title={notBookable ? t('common:errors.DOCTOR_NOT_BOOKABLE') : t('common:errors.MODIFICATION_LOCKED')}>
            <Group gap="sm" mt="xs">
              <Button component={Link} to={detail} variant="light">
                {t('reschedule.back')}
              </Button>
              <Button variant="outline" color="red" onClick={() => navigate(detail, { state: { t: state?.t, openCancel: true } })}>
                {t('reschedule.cancelInstead')}
              </Button>
            </Group>
          </Alert>
        )}

        <Grid gap="lg">
          <Grid.Col span={{ base: 12, md: 5 }}>
            <Stack gap="md">
              <AppointmentSummary data={{ doctor: a.doctor, offering: a.offering, startAt: a.startAt, endAt: a.endAt, consultationType: a.consultationType, patientAddress: a.patientAddress }} />
              {a.lateIfCancelledNow && (
                <Alert color="yellow" role="status">
                  {t('cancelSheet.late', { n: a.cancellationWindowHours })}
                </Alert>
              )}
              <Anchor component="button" type="button" ta="start" onClick={() => navigate(detail, { state: { t: state?.t, openCancel: true } })}>
                {t('reschedule.cancelInstead')}
              </Anchor>
            </Stack>
          </Grid.Col>
          <Grid.Col span={{ base: 12, md: 7 }}>
            <Card withBorder padding="md">
              <Stack gap="md">
                <Title order={2} fz="lg">
                  {t('reschedule.pick')}
                </Title>
                {slotError && (
                  <Alert color="yellow" role="alert">
                    {slotError}
                  </Alert>
                )}
                {!locked && !notBookable && (
                  <SlotPicker source={source} visibleDays={wide ? 7 : 4} columns={wide ? 4 : 3} selectedStart={start} onSelect={setStart} hideStart={a.startAt} />
                )}
                {showGenericError && <ErrorNotice error={move.error} onRetry={confirm} />}
                {wide && !locked && !notBookable && confirmButton}
              </Stack>
            </Card>
          </Grid.Col>
        </Grid>
      </Stack>

      {!wide && !locked && !notBookable && (
        <div className={classes.bar}>
          <Stack gap={4}>
            <Text size="sm">
              {t('reschedule.fromTo')}: <Ltr>{formatDate(a.startAt)} {formatTime(a.startAt)}</Ltr> → {start ? <Ltr>{formatDate(start)} {formatTime(start)}</Ltr> : '—'}
            </Text>
            {confirmButton}
          </Stack>
        </div>
      )}
    </Container>
  );
}
