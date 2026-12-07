import { useEffect, useState } from 'react';
import { Alert, Anchor, Button, Card, Grid, Group, Stack, Text } from '@mantine/core';
import { IconInfoCircle, IconPhone } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import type { Appointment, Kind } from '../api/appointments';
import { useCancelAppointment, useConfirmAttendance } from '../api/appointments';
import { AppointmentSummary } from './AppointmentSummary';
import { ApiError } from '../../../shared/api/errors';
import { ConfirmSheet } from '../../../shared/ui/ConfirmSheet';
import { AttendanceChip, StatusBadge } from '../../../shared/ui/StatusBadge';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { formatDate, formatDayTime, formatTime } from '../../../shared/lib/format';
import { errorMessage } from '../../../shared/lib/errorMessage';

type Props = {
  kind: Kind;
  appointment: Appointment;
  /** Re-reads the appointment from the server. */
  refetch: () => void;
  rescheduleTo: string;
  rescheduleState?: unknown;
  /** Where a link to another appointment of the same person leads. */
  appointmentPath: (id: number) => string;
  /** Opens the cancel sheet right after the gate (reminder link: intent=cancel). */
  openCancelOnMount?: boolean;
  /** A guest whose session ended goes back to the gate. */
  onGuestSessionExpired?: () => void;
};

/** The body of PAT-03 and of GST-02 once the gate is passed: details, status, actions. */
export function AppointmentDetail({ kind, appointment: a, refetch, rescheduleTo, rescheduleState, appointmentPath, openCancelOnMount, onGuestSessionExpired }: Props) {
  const { t, i18n } = useTranslation('appointments');
  const [sheet, setSheet] = useState(!!openCancelOnMount && a.allowedActions.cancel);
  const [notice, setNotice] = useState<string | null>(null);
  const cancel = useCancelAppointment(kind, a.id);
  const confirm = useConfirmAttendance(kind, a.id);

  // Errors that change what the page may offer: refresh and say so.
  const handleActionError = (e: unknown) => {
    if (e instanceof ApiError) {
      if (e.code === 'GUEST_SESSION_EXPIRED') return onGuestSessionExpired?.();
      if (e.code === 'APPOINTMENT_STARTED' || e.code === 'INVALID_STATE_TRANSITION') {
        setSheet(false);
        setNotice(errorMessage(t, e));
        refetch();
      }
    }
  };

  useEffect(() => {
    if (cancel.error) handleActionError(cancel.error);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cancel.error]);
  useEffect(() => {
    if (confirm.error) handleActionError(confirm.error);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [confirm.error]);

  const status = a.status;
  const started = a.blockedReasons.cancel === 'STARTED' || a.blockedReasons.reschedule === 'STARTED';
  const live = status === 'CONFIRMED' && !started;
  const doctorName = (
    <>
      <Name>{a.doctor.firstName}</Name> <Name>{a.doctor.familyName}</Name>
    </>
  );
  const moved = a.cancellation?.movedTo ?? null;
  const movedWhen = moved ? formatDayTime(i18n.language, moved.startAt) : '';
  const doctorLink = (
    <Anchor component={Link} to={`/doctors/${a.doctor.slug}`}>
      {t('detail.chooseAnother')}
    </Anchor>
  );

  /** The line under the status for each status (PAT-03 table). */
  const statusBlock = () => {
    if (status === 'CONFIRMED' && started) return <Text>{t('detail.started')}</Text>;
    if (status === 'COMPLETED') return <Text>{t('detail.completed')}</Text>;
    if (status === 'NO_SHOW') return <Text>{t('detail.noShow')}</Text>;
    if (status === 'CANCELLED_BY_PATIENT')
      return (
        <Stack gap={4}>
          <Text>{t('detail.youCancelled')}</Text>
          {a.cancellation?.reasonKind === 'RESCHEDULED' && moved && (
            <>
              <Text>
                {t('detail.youMoved', { when: '' })}
                <Ltr>{movedWhen}</Ltr>{' '}
                <Anchor component={Link} to={appointmentPath(moved.id)}>
                  {t('detail.openNew')}
                </Anchor>
              </Text>
              {kind === 'guest' && <Text size="sm" c="dimmed">{t('detail.useNewLink')}</Text>}
            </>
          )}
        </Stack>
      );
    if (status === 'CANCELLED_BY_DOCTOR')
      return (
        <Stack gap={4}>
          <Text>{t('detail.doctorCancelled')}</Text>
          {a.cancellation?.reasonKind === 'WRITTEN' && a.cancellation.reason && (
            <Card withBorder padding="sm">
              <Text size="sm" fw={600}>
                {t('detail.reasonFromDoctor')}
              </Text>
              <Text size="sm">{a.cancellation.reason}</Text>
            </Card>
          )}
          {a.cancellation?.reasonKind === 'RESCHEDULED' && moved && (
            <Text>
              {t('detail.doctorMoved', { when: '' })}
              <Ltr>{movedWhen}</Ltr>{' '}
              {kind === 'patient' ? (
                <Anchor component={Link} to={appointmentPath(moved.id)}>
                  {t('detail.openNew')}
                </Anchor>
              ) : (
                <Text span c="dimmed">
                  {t('detail.useNewLink')}
                </Text>
              )}
            </Text>
          )}
          {/* reasonKind NONE (an admin's cancel-all): no reason block at all. */}
        </Stack>
      );
    return null;
  };

  const finished = status !== 'CONFIRMED';
  const lateNotice = a.lateIfCancelledNow ? t('cancelSheet.late', { n: a.cancellationWindowHours }) : undefined;

  const actions = (
    <Card withBorder padding="md">
      <Stack gap="sm">
        <Group gap="xs">
          <StatusBadge status={status} />
          {a.attendanceConfirmedAt && <AttendanceChip />}
        </Group>
        {statusBlock()}

        {live && (
          <>
            {a.allowedActions.confirmAttendance && (
              <Button loading={confirm.isPending} onClick={() => confirm.mutate()} style={{ minHeight: 'var(--touch-target)' }}>
                {t('actions.confirmAttendance')}
              </Button>
            )}
            {a.allowedActions.reschedule && (
              <Button component={Link} to={rescheduleTo} state={rescheduleState} variant="default" style={{ minHeight: 'var(--touch-target)' }}>
                {t('actions.reschedule')}
              </Button>
            )}
            {a.blockedReasons.reschedule === 'LOCKED' && (
              <Text size="sm" c="dimmed">
                {t('policy.rescheduleLocked')}
              </Text>
            )}
            {a.allowedActions.cancel && (
              <Button color="red" variant="outline" onClick={() => setSheet(true)} style={{ minHeight: 'var(--touch-target)' }}>
                {t('actions.cancel')}
              </Button>
            )}
          </>
        )}

        {confirm.error && !(confirm.error instanceof ApiError && ['APPOINTMENT_STARTED', 'INVALID_STATE_TRANSITION', 'GUEST_SESSION_EXPIRED'].includes(confirm.error.code ?? '')) && (
          <ErrorNotice error={confirm.error} />
        )}

        {a.doctor.publicPhone && (status === 'CONFIRMED' || status === 'COMPLETED' || status === 'NO_SHOW' || status === 'CANCELLED_BY_DOCTOR') && (
          <Button component="a" href={`tel:${a.doctor.publicPhone}`} variant="light" leftSection={<IconPhone size={16} aria-hidden />} style={{ minHeight: 'var(--touch-target)' }}>
            {t('actions.call')} <Ltr>{a.doctor.publicPhone}</Ltr>
          </Button>
        )}

        {/* W-21: a dead end offers one link, to the doctor page. */}
        {finished && !(moved && kind === 'patient' && status === 'CANCELLED_BY_PATIENT') && doctorLink}
      </Stack>
    </Card>
  );

  return (
    <Stack gap="md">
      {notice && (
        <Alert color="blue" icon={<IconInfoCircle aria-hidden />} role="status" withCloseButton onClose={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      <Grid gap="lg">
        <Grid.Col span={{ base: 12, md: 7 }} order={{ base: 2, md: 1 }}>
          <Stack gap="md">
            <AppointmentSummary
              withMapLink
              data={{
                doctor: a.doctor,
                offering: a.offering,
                startAt: a.startAt,
                endAt: a.endAt,
                consultationType: a.consultationType,
                patientAddress: a.patientAddress,
              }}
            />
          </Stack>
        </Grid.Col>
        <Grid.Col span={{ base: 12, md: 5 }} order={{ base: 1, md: 2 }}>
          {actions}
        </Grid.Col>
      </Grid>

      <ConfirmSheet
        opened={sheet}
        onClose={() => {
          setSheet(false);
          cancel.reset();
        }}
        title={t('cancelSheet.title')}
        context={
          <>
            <Ltr>{formatDate(a.startAt)}</Ltr> · <Ltr>{formatTime(a.startAt)}</Ltr> · {doctorName}
          </>
        }
        lateNotice={lateNotice}
        keepLabel={t('cancelSheet.keep')}
        confirmLabel={a.lateIfCancelledNow ? t('cancelSheet.anyway') : t('cancelSheet.confirm')}
        pending={cancel.isPending}
        error={
          cancel.error instanceof ApiError && ['APPOINTMENT_STARTED', 'INVALID_STATE_TRANSITION', 'GUEST_SESSION_EXPIRED'].includes(cancel.error.code ?? '')
            ? undefined
            : cancel.error
        }
        onConfirm={() => cancel.mutate(undefined, { onSuccess: () => setSheet(false) })}
      />
    </Stack>
  );
}
