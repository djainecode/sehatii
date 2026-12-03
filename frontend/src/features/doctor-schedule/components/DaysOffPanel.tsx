import { useState } from 'react';
import { Alert, Button, Group, Paper, SimpleGrid, Skeleton, Stack, Text, Title } from '@mantine/core';
import { DatePickerInput } from '@mantine/dates';
import { IconInfoCircle, IconTrash } from '@tabler/icons-react';
import dayjs from 'dayjs';
import { useTranslation } from 'react-i18next';
import { useCreateDayOff, useDaysOff, useDeleteDayOff } from '../api/schedule';
import { ApiError } from '../../../shared/api/errors';
import { BlockedNotice } from '../../../shared/ui/BlockedNotice';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr } from '../../../shared/ui/Ltr';
import { todayLocal } from '../../../shared/lib/format';

const show = (localDate: string) => dayjs(localDate).format('DD/MM/YYYY');

/**
 * DOC-04 F: days off. They apply to every offering; whole days, from today on, at most one year ahead (proposal);
 * overlapping or touching ranges are refused; past ranges are not listed.
 */
export function DaysOffPanel({ onSaved }: { onSaved: (message: string) => void }) {
  const { t } = useTranslation('doctorSchedule');
  const q = useDaysOff();
  const create = useCreateDayOff();
  const remove = useDeleteDayOff();
  const [from, setFrom] = useState<string | null>(null);
  const [to, setTo] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const today = todayLocal();
  const maxDate = dayjs(today).add(1, 'year').format('YYYY-MM-DD');

  const add = () => {
    if (!from || !to) return setFormError(t('daysOff.pickBoth'));
    if (to < from) return setFormError(t('daysOff.toAfterFrom'));
    setFormError(null);
    create.mutate(
      { from, to },
      {
        onSuccess: () => {
          setFrom(null);
          setTo(null);
          onSaved(t('daysOff.added'));
        },
      },
    );
  };

  const err = create.error instanceof ApiError ? create.error : null;
  const overlap = err?.code === 'DAY_OFF_OVERLAP' ? (err.params.clashingDayOff as { from: string; to: string } | undefined) : undefined;
  const booked = err?.code === 'DAY_OFF_HAS_BOOKINGS' ? err : null;

  return (
    <Stack gap="sm">
      <Alert color="blue" icon={<IconInfoCircle aria-hidden />}>
        {t('daysOff.note')}
      </Alert>
      <Title order={3} fz="h5">
        {t('daysOff.upcoming')}
      </Title>
      {q.isLoading ? (
        <Skeleton height={44} />
      ) : q.error || !q.data ? (
        <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />
      ) : q.data.items.length === 0 ? (
        <Text size="sm" c="dimmed">
          {t('daysOff.none')}
        </Text>
      ) : (
        <Stack gap="xs">
          {q.data.items.map((d) => (
            <Paper key={d.id} withBorder p="sm">
              <Group justify="space-between" wrap="nowrap">
                <div>
                  <Text size="sm" fw={500}>
                    <Ltr>{`${show(d.from)} – ${show(d.to)}`}</Ltr>
                  </Text>
                  <Text size="xs" c="dimmed">
                    {t('daysOff.days', { count: d.dayCount })}
                  </Text>
                </div>
                <Button
                  variant="subtle"
                  color="red"
                  leftSection={<IconTrash size={16} aria-hidden />}
                  loading={remove.isPending && remove.variables === d.id}
                  onClick={() => remove.mutate(d.id, { onSuccess: () => onSaved(t('daysOff.removed')) })}
                  style={{ minHeight: 'var(--touch-target)' }}
                >
                  {t('daysOff.remove')}
                </Button>
              </Group>
            </Paper>
          ))}
        </Stack>
      )}
      {remove.error ? <ErrorNotice error={remove.error} /> : null}
      <Text size="xs" c="dimmed">
        {t('daysOff.pastHidden')}
      </Text>

      <Title order={3} fz="h5" mt="sm">
        {t('daysOff.add')}
      </Title>
      <SimpleGrid cols={2}>
        <DatePickerInput
          label={t('daysOff.from')}
          placeholder="dd/mm/yyyy"
          valueFormat="DD/MM/YYYY"
          firstDayOfWeek={6}
          minDate={today}
          maxDate={maxDate}
          value={from}
          onChange={(v) => setFrom(v)}
          clearable
        />
        <DatePickerInput
          label={t('daysOff.to')}
          placeholder="dd/mm/yyyy"
          valueFormat="DD/MM/YYYY"
          firstDayOfWeek={6}
          minDate={from ?? today}
          maxDate={maxDate}
          value={to}
          onChange={(v) => setTo(v)}
          clearable
        />
      </SimpleGrid>
      {formError && (
        <Text size="sm" c="red" role="alert">
          {formError}
        </Text>
      )}
      {booked && (
        <BlockedNotice
          message={t('daysOff.booked', { count: Number(booked.params.count ?? 0) })}
          action={t('daysOff.bookedAction')}
          agendaDate={(booked.params.firstDate as string | undefined) ?? null}
        />
      )}
      {overlap && (
        <Alert color="red" role="alert">
          {t('daysOff.overlap')} <Ltr>{`${show(overlap.from)} – ${show(overlap.to)}`}</Ltr>
        </Alert>
      )}
      {create.error && !booked && !overlap ? <ErrorNotice error={create.error} /> : null}
      <Button onClick={add} loading={create.isPending} style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}>
        {t('daysOff.addButton')}
      </Button>
    </Stack>
  );
}
