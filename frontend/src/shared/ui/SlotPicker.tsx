import { useEffect, useMemo, useState } from 'react';
import { Anchor, Button, Group, SimpleGrid, Skeleton, Stack, Text, UnstyledButton } from '@mantine/core';
import { IconChevronLeft, IconChevronRight } from '@tabler/icons-react';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import type { components } from '../api/schema';
import { addDaysLocal, formatDayShort, formatTime, localDateOf, todayLocal } from '../lib/format';
import { MAX_HORIZON_DAYS } from '../lib/config';
import { DirIcon } from './DirIcon';
import { ErrorNotice } from './ErrorNotice';
import { Ltr } from './Ltr';
import classes from './SlotPicker.module.css';

export type Availability = components['schemas']['Availability'];
export type SlotList = components['schemas']['SlotList'];

/** Where a picker gets its data. The fetchers live in a feature's api/ folder; the picker never calls fetch itself. */
export type SlotSource = {
  /** Identifies the offering, type and appointment; changes when any of them changes. */
  key: unknown[];
  fetchAvailability: (from: string, to: string) => Promise<Availability>;
  fetchSlots: (date: string) => Promise<SlotList>;
};

type Props = {
  source: SlotSource | null;
  /** How many days the strip shows: 4 phone / 7 wide on the doctor page and the reschedule page. */
  visibleDays: number;
  /** Chips in a row: 3 on a phone, 4 on a wide reschedule picker. */
  columns?: number;
  /** Chips shown before "See all times". */
  chipsLimit?: number;
  selectedStart: string | null;
  onSelect: (startAt: string) => void;
  /** Exactly this start is never offered (the appointment being moved). */
  hideStart?: string;
};

/** CMP-04: day strip, time chips (a radio group) and the links. */
export function SlotPicker({ source, visibleDays, columns = 3, chipsLimit, selectedStart, onSelect, hideStart }: Props) {
  const { t, i18n } = useTranslation();
  const today = todayLocal();
  const [stripStart, setStripStart] = useState(today);
  const [selectedDate, setSelectedDate] = useState<string | null>(selectedStart ? localDateOf(selectedStart) : null);
  const [showAll, setShowAll] = useState(false);

  const keyBase = useMemo(() => JSON.stringify(source?.key ?? null), [source?.key]);

  const availability = useQuery({
    queryKey: ['availability', keyBase, today],
    enabled: !!source,
    queryFn: () => source!.fetchAvailability(today, addDaysLocal(today, MAX_HORIZON_DAYS - 1)),
  });

  const days = useMemo(() => availability.data?.days ?? [], [availability.data]);
  const horizonEnd = availability.data?.horizonEndDate ?? addDaysLocal(today, MAX_HORIZON_DAYS - 1);
  const countOf = useMemo(() => new Map(days.map((d) => [d.date, d.count])), [days]);
  const nothingInHorizon = availability.isSuccess && days.every((d) => d.count === 0);

  // Pick a day: the chosen start's day, else the first day with a time, else today.
  useEffect(() => {
    if (!availability.isSuccess) return;
    setSelectedDate((current) => {
      if (current) return current;
      return days.find((d) => d.count > 0)?.date ?? today;
    });
  }, [availability.isSuccess, days, today]);

  // A new offering or type resets the strip.
  useEffect(() => {
    setStripStart(today);
    setSelectedDate(selectedStart ? localDateOf(selectedStart) : null);
    setShowAll(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [keyBase]);

  const slots = useQuery({
    queryKey: ['slots', keyBase, selectedDate],
    enabled: !!source && !!selectedDate,
    queryFn: () => source!.fetchSlots(selectedDate!),
  });

  const visible = useMemo(() => {
    const list: string[] = [];
    for (let i = 0; i < visibleDays; i += 1) {
      const d = addDaysLocal(stripStart, i);
      if (d > horizonEnd) break;
      list.push(d);
    }
    return list;
  }, [stripStart, visibleDays, horizonEnd]);

  const canGoBack = stripStart > today;
  const canGoForward = addDaysLocal(stripStart, visibleDays) <= horizonEnd;
  const nextWithTime = (after: string) => days.find((d) => d.date > after && d.count > 0)?.date;

  if (!source) return null;

  if (availability.isError) return <ErrorNotice error={availability.error} onRetry={() => availability.refetch()} />;

  if (nothingInHorizon) {
    return (
      <Text c="dimmed" role="status">
        {t('booking:picker.nothingInHorizon')}
      </Text>
    );
  }

  const items = (slots.data?.items ?? []).filter((s) => s.startAt !== hideStart);
  const limit = chipsLimit && !showAll ? chipsLimit : items.length;
  const shown = items.slice(0, limit);
  const upcoming = selectedDate ? nextWithTime(selectedDate) : undefined;

  const jumpTo = (date: string) => {
    setSelectedDate(date);
    // Bring the day into the strip.
    if (!visible.includes(date)) setStripStart(date);
  };

  return (
    <Stack gap="md">
      {/* 1: day strip */}
      <Group gap="xs" wrap="nowrap" align="stretch">
        <Button
          variant="default"
          disabled={!canGoBack}
          onClick={() => setStripStart(addDaysLocal(stripStart, -visibleDays) < today ? today : addDaysLocal(stripStart, -visibleDays))}
          aria-label={t('actions.previous')}
          className={classes.nav}
        >
          <DirIcon>
            <IconChevronLeft size={18} aria-hidden />
          </DirIcon>
        </Button>
        <div className={classes.strip} role="tablist" aria-label={t('booking:picker.days')}>
          {availability.isLoading
            ? Array.from({ length: visibleDays }, (_, i) => <Skeleton key={i} height={56} />)
            : visible.map((d) => {
                const count = countOf.get(d);
                const empty = count === 0;
                const active = d === selectedDate;
                return (
                  <UnstyledButton
                    key={d}
                    role="tab"
                    aria-selected={active}
                    data-active={active || undefined}
                    data-empty={empty || undefined}
                    onClick={() => {
                      setSelectedDate(d);
                      setShowAll(false);
                    }}
                    className={classes.day}
                  >
                    <Ltr>{formatDayShort(i18n.language, d)}</Ltr>
                    {empty && <span className={classes.dash} aria-hidden>–</span>}
                  </UnstyledButton>
                );
              })}
        </div>
        <Button
          variant="default"
          disabled={!canGoForward}
          onClick={() => setStripStart(addDaysLocal(stripStart, visibleDays))}
          aria-label={t('actions.next')}
          className={classes.nav}
        >
          <DirIcon>
            <IconChevronRight size={18} aria-hidden />
          </DirIcon>
        </Button>
      </Group>

      {/* 2: time chips, a radio group */}
      {slots.isLoading || availability.isLoading ? (
        <SimpleGrid cols={columns} spacing="xs" aria-busy="true">
          {Array.from({ length: 6 }, (_, i) => (
            <Skeleton key={i} height={44} />
          ))}
        </SimpleGrid>
      ) : slots.isError ? (
        <ErrorNotice error={slots.error} onRetry={() => slots.refetch()} />
      ) : items.length === 0 ? (
        <Stack gap={4}>
          <Text c="dimmed" role="status">
            {t('booking:picker.emptyDay')}
          </Text>
          {upcoming && (
            <Anchor component="button" type="button" ta="start" onClick={() => jumpTo(upcoming)}>
              {t('booking:picker.nextAvailability', { day: formatDayShort(i18n.language, upcoming) })}
            </Anchor>
          )}
        </Stack>
      ) : (
        <>
          <SimpleGrid cols={columns} spacing="xs" role="radiogroup" aria-label={t('booking:picker.times')}>
            {shown.map((s) => {
              const checked = s.startAt === selectedStart;
              return (
                <Button
                  key={s.startAt}
                  role="radio"
                  aria-checked={checked}
                  variant={checked ? 'filled' : 'default'}
                  onClick={() => onSelect(s.startAt)}
                  className={classes.chip}
                >
                  <Ltr>{formatTime(s.startAt)}</Ltr>
                </Button>
              );
            })}
          </SimpleGrid>
          {/* 3: links */}
          <Group justify="space-between" gap="sm">
            {chipsLimit && items.length > chipsLimit ? (
              <Anchor component="button" type="button" onClick={() => setShowAll((v) => !v)}>
                {showAll ? t('booking:picker.showFewer') : t('booking:picker.seeAll')}
              </Anchor>
            ) : (
              <span />
            )}
            {upcoming && (
              <Anchor component="button" type="button" onClick={() => jumpTo(upcoming)}>
                {t('booking:picker.next', { day: formatDayShort(i18n.language, upcoming) })}
              </Anchor>
            )}
          </Group>
        </>
      )}
    </Stack>
  );
}
