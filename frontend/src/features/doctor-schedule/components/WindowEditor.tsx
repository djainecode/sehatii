import { useEffect, useState } from 'react';
import { Alert, Anchor, Button, Checkbox, Group, Select, SimpleGrid, Stack, Text } from '@mantine/core';
import { TimeInput } from '@mantine/dates';
import { IconAlertTriangle, IconChevronRight, IconInfoCircle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { useCreateWindows, useDeactivateWindow, useMoveWindow, useUpdateWindow, type Window } from '../api/schedule';
import type { Offering } from '../../doctor-profile/api/offerings';
import { ApiError } from '../../../shared/api/errors';
import { BlockedNotice } from '../../../shared/ui/BlockedNotice';
import { FEATURES } from '../../../shared/lib/features';
import { ConfirmSheet } from '../../../shared/ui/ConfirmSheet';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr } from '../../../shared/ui/Ltr';
import { WEEK, isFiveMinuteTime, slotsOf, toMinutes, type DayOfWeek } from '../lib/week';

export type EditorTarget =
  | { mode: 'add'; days: DayOfWeek[]; startTime?: string; endTime?: string }
  | { mode: 'edit'; window: Window };

type Props = {
  target: EditorTarget;
  offering: Offering;
  offerings: Offering[];
  onDone: (message: string) => void;
  onClose: () => void;
  /** "edit there": switch the tab to the offering that owns a clashing window. */
  onShowOffering: (offeringId: number) => void;
};

const DEFAULT_START = '08:00';
const DEFAULT_END = '12:00';

/**
 * DOC-04 B, C and G: the add sheet (several days at once, all or nothing), the edit sheet of an empty window (with the move
 * to another offering), and the read-only sheet of a window with bookings. On wide screens it is the side panel.
 * Changing the Offering field disables Day, Start and End, and the reverse, so each Save is one call (correction CN-5).
 */
export function WindowEditor({ target, offering, offerings, onDone, onClose, onShowOffering }: Props) {
  const { t } = useTranslation('doctorSchedule');
  const { t: tu } = useTranslation('practiceUi');
  const create = useCreateWindows();
  const update = useUpdateWindow();
  const deactivate = useDeactivateWindow();
  const move = useMoveWindow();

  const editing = target.mode === 'edit' ? target.window : null;
  const locked = !!editing && editing.futureBookingCount > 0;
  const [days, setDays] = useState<DayOfWeek[]>(target.mode === 'add' ? target.days : [editing!.dayOfWeek]);
  const [start, setStart] = useState(editing?.startTime ?? (target.mode === 'add' ? target.startTime : undefined) ?? DEFAULT_START);
  const [end, setEnd] = useState(editing?.endTime ?? (target.mode === 'add' ? target.endTime : undefined) ?? DEFAULT_END);
  const [targetOffering, setTargetOffering] = useState<string>(String(editing?.offeringId ?? offering.id));
  const [formError, setFormError] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);

  // A new target (another window or day) resets the sheet.
  useEffect(() => {
    create.reset();
    update.reset();
    move.reset();
    deactivate.reset();
    setFormError(null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [target]);

  const moving = !!editing && targetOffering !== String(editing.offeringId);
  const timesChanged = !!editing && (days[0] !== editing.dayOfWeek || start !== editing.startTime || end !== editing.endTime);
  const slot = offering.slotLength.effective;
  const preview = isFiveMinuteTime(start) && isFiveMinuteTime(end) ? slotsOf(start, end, slot) : null;
  const tooShort = !!preview && toMinutes(end) > toMinutes(start) && preview.count === 0;
  const pending = create.isPending || update.isPending || move.isPending || deactivate.isPending;
  const dayName = (d: DayOfWeek) => t(`day.${d}`);
  const offeringName = (id: number) => {
    const o = offerings.find((x) => x.id === id);
    return o ? tu(`offering.${o.type}`) : '';
  };

  const validate = () => {
    if (days.length === 0) return t('editor.pickDay');
    if (!isFiveMinuteTime(start) || !isFiveMinuteTime(end)) return t('editor.fiveMinutes');
    if (toMinutes(end) <= toMinutes(start)) return t('editor.endAfterStart');
    return null;
  };

  const save = () => {
    if (editing && moving) {
      move.mutate(
        { id: editing.id, targetOfferingId: Number(targetOffering), version: editing.version },
        { onSuccess: () => onDone(t('editor.moved', { offering: offeringName(Number(targetOffering)) })) },
      );
      return;
    }
    const problem = validate();
    setFormError(problem);
    if (problem) return;
    if (editing) {
      update.mutate({ id: editing.id, dayOfWeek: days[0], startTime: start, endTime: end, version: editing.version }, { onSuccess: () => onDone(tu('saved')) });
    } else {
      create.mutate({ offeringId: offering.id, days, startTime: start, endTime: end }, { onSuccess: () => onDone(tu('saved')) });
    }
  };

  const error = (create.error ?? update.error ?? move.error ?? deactivate.error) as unknown;
  const apiError = error instanceof ApiError ? error : null;
  const clash = apiError?.code === 'WINDOW_OVERLAP' ? (apiError.params.clashingWindow as Window | undefined) : undefined;
  const bookings = apiError?.code === 'WINDOW_HAS_BOOKINGS' ? apiError : null;
  const conflict = apiError?.code === 'VERSION_CONFLICT';

  if (locked && editing) {
    return (
      <Stack gap="sm">
        <Text fw={600}>
          {t('editor.windowTitle', { day: dayName(editing.dayOfWeek), offering: tu(`offering.${offering.type}`) })}
        </Text>
        <BlockedNotice
          message={t('editor.booked', { count: editing.futureBookingCount })}
          action={t('editor.bookedAction')}
          agendaDate={editing.firstBookingDate}
        />
        <Text size="sm" c="dimmed">
          {t('editor.extendLater')}
        </Text>
        <SimpleGrid cols={2}>
          <TimeInput label={t('editor.start')} value={editing.startTime} disabled dir="ltr" />
          <TimeInput label={t('editor.end')} value={editing.endTime} disabled dir="ltr" />
        </SimpleGrid>
        <Group justify="flex-end" gap="sm">
          <Button variant="default" onClick={onClose} style={{ minHeight: 'var(--touch-target)' }}>
            {t('editor.close')}
          </Button>
          <Button color="red" variant="subtle" disabled style={{ minHeight: 'var(--touch-target)' }}>
            {t('editor.delete')}
          </Button>
          <Button disabled style={{ minHeight: 'var(--touch-target)' }}>
            {t('editor.save')}
          </Button>
        </Group>
      </Stack>
    );
  }

  return (
    <Stack gap="sm">
      <Text fw={600}>
        {editing
          ? t('editor.windowTitle', { day: dayName(editing.dayOfWeek), offering: tu(`offering.${offering.type}`) })
          : t('editor.addTitle', { offering: tu(`offering.${offering.type}`) })}
      </Text>

      {editing ? (
        <Select
          label={t('editor.day')}
          data={WEEK.map((d) => ({ value: d, label: dayName(d) }))}
          value={days[0]}
          onChange={(v) => v && setDays([v as DayOfWeek])}
          disabled={moving}
          allowDeselect={false}
        />
      ) : (
        <Checkbox.Group label={t('editor.days')} value={days} onChange={(v) => setDays(WEEK.filter((d) => v.includes(d)))}>
          <Group gap="sm" mt={4}>
            {WEEK.map((d) => (
              <Checkbox key={d} value={d} label={t(`dayShort.${d}`)} styles={{ body: { minHeight: 'var(--touch-target)', alignItems: 'center' } }} />
            ))}
          </Group>
        </Checkbox.Group>
      )}

      <SimpleGrid cols={2}>
        <TimeInput label={t('editor.start')} value={start} onChange={(e) => setStart(e.currentTarget.value)} step={300} disabled={moving} dir="ltr" required />
        <TimeInput label={t('editor.end')} value={end} onChange={(e) => setEnd(e.currentTarget.value)} step={300} disabled={moving} dir="ltr" required />
      </SimpleGrid>

      {editing && FEATURES.windowMove && (
        <Select
          label={t('editor.offering')}
          description={t('editor.moveHelp')}
          inputWrapperOrder={['label', 'input', 'description']}
          data={offerings.filter((o) => o.active).map((o) => ({ value: String(o.id), label: tu(`offering.${o.type}`) }))}
          value={targetOffering}
          onChange={(v) => v && setTargetOffering(v)}
          disabled={timesChanged}
          allowDeselect={false}
        />
      )}

      {preview && !moving && (
        <Stack gap={4}>
          <Text size="sm">
            {t('editor.slots', { count: preview.count, slot })}
            {preview.lastStart && (
              <>
                {' · '}
                {t('editor.lastStart')} <Ltr>{preview.lastStart}</Ltr>
              </>
            )}
            {' · '}
            {t('editor.leftover', { count: preview.leftover })}
          </Text>
          {preview.starts.length > 0 && (
            <Text size="xs" c="dimmed">
              <Ltr>{preview.starts.slice(0, 6).join('  ') + (preview.starts.length > 6 ? '  …' : '')}</Ltr>
            </Text>
          )}
        </Stack>
      )}
      {tooShort && (
        <Alert color="yellow" icon={<IconAlertTriangle aria-hidden />}>
          {t('editor.tooShort')}
        </Alert>
      )}
      <Text size="xs" c="dimmed">
        <IconInfoCircle size={14} aria-hidden style={{ verticalAlign: 'middle' }} /> {t('editor.slotsInfo')}
      </Text>

      {formError && (
        <Text size="sm" c="red" role="alert">
          {formError}
        </Text>
      )}
      {clash && (
        <Alert color="red" icon={<IconAlertTriangle aria-hidden />} role="alert">
          <Stack gap={4}>
            <Text size="sm">
              {t('editor.overlap', { offering: offeringName(clash.offeringId), day: dayName(clash.dayOfWeek) })} <Ltr>{`${clash.startTime} – ${clash.endTime}`}</Ltr>
            </Text>
            <Text size="sm">{t('editor.nothingSaved')}</Text>
            {clash.offeringId !== offering.id && (
              <Anchor component="button" type="button" size="sm" onClick={() => onShowOffering(clash.offeringId)} ta="start">
                {t('editor.claimedBy', { offering: offeringName(clash.offeringId) })}{' '}
                <DirIcon>
                  <IconChevronRight size={14} aria-hidden />
                </DirIcon>
              </Anchor>
            )}
          </Stack>
        </Alert>
      )}
      {bookings && (
        <BlockedNotice
          message={t('editor.booked', { count: Number(bookings.params.count ?? 0) })}
          action={t('editor.bookedAction')}
          agendaDate={(bookings.params.firstDate as string | undefined) ?? null}
        />
      )}
      {conflict && (
        <Alert color="blue" role="status">
          {t('editor.conflict')}
        </Alert>
      )}
      {error && !clash && !bookings && !conflict ? <ErrorNotice error={error} /> : null}

      <Group justify="flex-end" gap="sm">
        {editing && (
          <Button color="red" variant="subtle" disabled={pending || moving} onClick={() => setConfirmDelete(true)} style={{ minHeight: 'var(--touch-target)' }}>
            {t('editor.delete')}
          </Button>
        )}
        <Button variant="default" onClick={onClose} disabled={pending} style={{ minHeight: 'var(--touch-target)' }}>
          {t('editor.cancel')}
        </Button>
        <Button onClick={save} loading={create.isPending || update.isPending || move.isPending} disabled={pending} style={{ minHeight: 'var(--touch-target)' }}>
          {editing ? t('editor.save') : t('editor.saveMany', { count: days.length })}
        </Button>
      </Group>

      {editing && (
        <ConfirmSheet
          opened={confirmDelete}
          onClose={() => setConfirmDelete(false)}
          title={t('editor.deleteTitle', { day: t(`dayShort.${editing.dayOfWeek}`), range: `${editing.startTime} – ${editing.endTime}` })}
          context={t('editor.deleteBody')}
          keepLabel={t('editor.keep')}
          confirmLabel={t('editor.delete')}
          pending={deactivate.isPending}
          error={deactivate.error}
          onConfirm={() =>
            deactivate.mutate(
              { id: editing.id, version: editing.version },
              {
                onSuccess: () => {
                  setConfirmDelete(false);
                  onDone(t('editor.deleted'));
                },
                onError: () => setConfirmDelete(false),
              },
            )
          }
        />
      )}
    </Stack>
  );
}
