import { useState } from 'react';
import { Alert, Anchor, Button, Drawer, Group, Modal, Stack, Text, Title } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import {
  practiceMoveSlotSource,
  useCancelPracticeAppointment,
  useMarkAttended,
  useMarkNoShow,
  useMovePracticeAppointment,
  type PracticeAppointment,
} from '../api/agenda';
import { ApiError } from '../../../shared/api/errors';
import { ConfirmSheet } from '../../../shared/ui/ConfirmSheet';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { OfferingBadge } from '../../../shared/ui/OfferingBadge';
import { SlotPicker } from '../../../shared/ui/SlotPicker';
import { AttendanceChip, StatusBadge } from '../../../shared/ui/StatusBadge';
import { formatTime } from '../../../shared/lib/format';
import { When } from './When';
import { useIdempotencyKey } from '../../../shared/lib/idempotency';
import { useIsWide } from '../../../shared/lib/useIsWide';

const REASON_MAX = 300;

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <Group gap="sm" wrap="nowrap" align="flex-start">
      <Text size="sm" c="dimmed" w={90} style={{ flexShrink: 0 }}>
        {label}
      </Text>
      <Text size="sm" style={{ minWidth: 0, overflowWrap: 'anywhere' }}>
        {children}
      </Text>
    </Group>
  );
}

/** DOC-02 G: move dialog. CMP-04 for the same offering and type, lead time not applied; one step. */
function MoveDialog({ appointment, opened, onClose, onMoved }: { appointment: PracticeAppointment; opened: boolean; onClose: () => void; onMoved: () => void }) {
  const { t } = useTranslation('doctorSchedule');
  const wide = useIsWide();
  const move = useMovePracticeAppointment();
  const key = useIdempotencyKey();
  const [start, setStart] = useState<string | null>(null);
  const [refresh, setRefresh] = useState(0);
  const [taken, setTaken] = useState<string | null>(null);

  const confirm = () => {
    if (!start) return;
    move.mutate(
      { id: appointment.id, startAt: start, idempotencyKey: key.get() },
      {
        onSuccess: () => {
          key.renew();
          onMoved();
        },
        onError: (e) => {
          // A taken time: the picker refreshes, the old appointment is untouched (DOC-02 G).
          if (e instanceof ApiError && (e.code === 'SLOT_TAKEN' || e.code === 'SLOT_NOT_AVAILABLE')) {
            setTaken(start);
            setStart(null);
            setRefresh((n) => n + 1);
            key.renew();
          }
        },
      },
    );
  };

  const takenError = move.error instanceof ApiError && (move.error.code === 'SLOT_TAKEN' || move.error.code === 'SLOT_NOT_AVAILABLE');
  const body = (
    <Stack gap="sm">
      <Text size="sm">
        <Name>{appointment.patient.firstName}</Name> <Name>{appointment.patient.familyName}</Name> · <When start={appointment.startAt} />
        {appointment.consultationType && ` · ${appointment.consultationType.name}`}
      </Text>
      <Text size="sm" c="dimmed">
        {t('move.help')}
      </Text>
      {takenError && taken && (
        <Alert color="red" role="alert">
          {t('move.taken', { time: formatTime(taken) })}
        </Alert>
      )}
      <SlotPicker
        source={practiceMoveSlotSource(appointment, refresh)}
        visibleDays={wide ? 7 : 4}
        columns={wide ? 4 : 3}
        selectedStart={start}
        onSelect={setStart}
        hideStart={appointment.startAt}
      />
      <Text size="xs" c="dimmed">
        {t('move.oneStep')}
      </Text>
      {move.error && !takenError ? <ErrorNotice error={move.error} /> : null}
      <Group justify="flex-end" gap="sm">
        <Button variant="default" onClick={onClose} disabled={move.isPending} style={{ minHeight: 'var(--touch-target)' }}>
          {t('panel.back')}
        </Button>
        <Button onClick={confirm} disabled={!start} loading={move.isPending} style={{ minHeight: 'var(--touch-target)' }}>
          {t('move.confirm')}
        </Button>
      </Group>
    </Stack>
  );
  return wide ? (
    <Modal opened={opened} onClose={onClose} title={t('move.title')} centered size="lg">
      {body}
    </Modal>
  ) : (
    <Drawer opened={opened} onClose={onClose} title={t('move.title')} position="bottom" size="auto">
      {body}
    </Drawer>
  );
}

type Props = { appointment: PracticeAppointment; onChanged: (message: string) => void };

/**
 * DOC-02 B and C: the appointment's panel (side panel wide, sheet on a phone). Exactly the FR-AGD-07 fields: name, type,
 * phone, email where present, address for a home visit, origin. Actions follow the server's allowedActions (S4-35).
 */
export function AppointmentPanel({ appointment: a, onChanged }: Props) {
  const { t } = useTranslation('doctorSchedule');
  const attended = useMarkAttended();
  const noShow = useMarkNoShow();
  const cancel = useCancelPracticeAppointment();
  const [cancelOpen, setCancelOpen] = useState(false);
  const [moveOpen, setMoveOpen] = useState(false);
  const acts = a.allowedActions;
  const pending = attended.isPending || noShow.isPending || cancel.isPending;
  const stateError = [attended.error, noShow.error, cancel.error].find((e) => e instanceof ApiError && e.code === 'INVALID_STATE_TRANSITION');
  const otherError = [attended.error, noShow.error].find((e) => e && e !== stateError);
  const moved = a.cancellation?.movedTo;

  return (
    <Stack gap="sm">
      <Title order={2} fz="h4">
        <Name>{a.patient.firstName}</Name> <Name>{a.patient.familyName}</Name>
      </Title>
      <Group gap="xs" wrap="wrap">
        <Text size="sm">
          <When start={a.startAt} end={a.endAt} />
        </Text>
        <OfferingBadge type={a.offering.type} />
      </Group>
      <Group gap="xs">
        <StatusBadge status={a.status} />
        {a.attendanceConfirmedAt && <AttendanceChip />}
      </Group>

      <Stack gap={6}>
        {a.consultationType && <Row label={t('panel.type')}>{a.consultationType.name}</Row>}
        {a.patient.phone && (
          <Row label={t('panel.phone')}>
            <Anchor href={`tel:${a.patient.phone}`}>
              <Ltr>{a.patient.phone}</Ltr>
            </Anchor>
          </Row>
        )}
        {/* The email row shows only when present (correction CN-5). */}
        {a.patient.email && (
          <Row label={t('panel.email')}>
            <Ltr>{a.patient.email}</Ltr>
          </Row>
        )}
        {a.patientAddress && <Row label={t('panel.address')}>{a.patientAddress}</Row>}
        <Row label={t('panel.origin')}>{t(`origin.${a.patient.origin}`)}</Row>
        {a.cancellation?.reason && <Row label={t('panel.reason')}>{a.cancellation.reason}</Row>}
        {moved && (
          <Row label={t('panel.movedTo')}>
            <When start={moved.startAt} />
          </Row>
        )}
      </Stack>
      {a.offering.type === 'VIDEO' && a.patient.email && (
        <Text size="xs" c="dimmed">
          {t('panel.videoEmail')}
        </Text>
      )}
      <Text size="xs" c="dimmed">
        {t('panel.privacy')}
      </Text>

      {stateError ? (
        <Alert color="blue" role="status">
          {t('panel.changed')}
        </Alert>
      ) : null}
      {otherError ? <ErrorNotice error={otherError} /> : null}

      {(acts.markAttended || acts.markNoShow || acts.move || acts.cancel) && (
        <Group gap="xs" wrap="wrap">
          {acts.markAttended && (
            <Button
              loading={attended.isPending}
              disabled={pending}
              onClick={() => attended.mutate(a.id, { onSuccess: () => onChanged(t('panel.markedAttended')) })}
              style={{ minHeight: 'var(--touch-target)' }}
            >
              {t('panel.attended')}
            </Button>
          )}
          {acts.markNoShow && (
            <Button
              variant="outline"
              loading={noShow.isPending}
              disabled={pending}
              onClick={() => noShow.mutate(a.id, { onSuccess: () => onChanged(t('panel.markedNoShow')) })}
              style={{ minHeight: 'var(--touch-target)' }}
            >
              {t('panel.noShow')}
            </Button>
          )}
          {acts.move && (
            <Button variant="default" disabled={pending} onClick={() => setMoveOpen(true)} style={{ minHeight: 'var(--touch-target)' }}>
              {t('panel.move')}
            </Button>
          )}
          {acts.cancel && (
            <Button variant="subtle" color="red" disabled={pending} onClick={() => setCancelOpen(true)} style={{ minHeight: 'var(--touch-target)' }}>
              {t('panel.cancel')}
            </Button>
          )}
        </Group>
      )}
      {acts.markNoShow && (
        <Text size="xs" c="dimmed">
          {t('panel.unmarked')}
        </Text>
      )}

      <ConfirmSheet
        opened={cancelOpen}
        onClose={() => setCancelOpen(false)}
        title={t('panel.cancelTitle')}
        context={
          <>
            <Name>{a.patient.firstName}</Name> <Name>{a.patient.familyName}</Name> · <When start={a.startAt} />
          </>
        }
        reason={{ label: t('panel.reasonLabel'), helper: t('panel.reasonHelper', { max: REASON_MAX }), maxLength: REASON_MAX }}
        keepLabel={t('panel.back')}
        confirmLabel={t('panel.cancelConfirm')}
        pending={cancel.isPending}
        error={cancel.error && cancel.error !== stateError ? cancel.error : null}
        onConfirm={(reason) =>
          cancel.mutate(
            { id: a.id, reason: reason ?? '' },
            {
              onSuccess: () => {
                setCancelOpen(false);
                onChanged(t('panel.cancelled'));
              },
              onError: (e) => {
                if (e instanceof ApiError && e.code === 'INVALID_STATE_TRANSITION') setCancelOpen(false);
              },
            },
          )
        }
      />
      {acts.move && (
        <MoveDialog
          appointment={a}
          opened={moveOpen}
          onClose={() => setMoveOpen(false)}
          onMoved={() => {
            setMoveOpen(false);
            onChanged(t('move.done'));
          }}
        />
      )}
    </Stack>
  );
}
