import { Skeleton, UnstyledButton } from '@mantine/core';
import { IconLock } from '@tabler/icons-react';
import type { MouseEvent, ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { offeringPatternClass, type OfferingType } from '../../../shared/ui/OfferingBadge';
import { Ltr } from '../../../shared/ui/Ltr';
import { toHHMM, toMinutes } from '../lib/week';
import classes from './WeekTimeline.module.css';

/** Pixels for one hour of the grid. */
const HOUR_PX = 48;

export type TimelineDay = { key: string; label: ReactNode; dayOff?: boolean };

export type TimelineBand = {
  key: string | number;
  /** Column index, 0 = Saturday. */
  day: number;
  startTime: string;
  endTime: string;
  type: OfferingType;
  /** edit | selected | locked (has bookings) | other (claimed by another offering or inactive). */
  state: 'edit' | 'selected' | 'locked' | 'other';
  bookedCount?: number;
  label: string;
  onClick?: () => void;
};

export type TimelineBlock = {
  key: string | number;
  day: number;
  startTime: string;
  endTime: string;
  label: string;
  cancelled?: boolean;
  selected?: boolean;
  onClick: () => void;
};

type Props = {
  /** Saturday first; the grid mirrors itself in right-to-left. */
  days: TimelineDay[];
  /** Minutes from midnight: [from, to]. */
  range: [number, number];
  bands: TimelineBand[];
  blocks?: TimelineBlock[];
  /** A click on an empty part of a column (no dragging in v1, W-46): the day and the time, rounded to 5 minutes. */
  onEmptyArea?: (day: number, minutes: number) => void;
  loading?: boolean;
  ariaLabel: string;
};

/**
 * CMP-D1 week timeline (DOC-04 builder mode, DOC-02 agenda mode). Bands are windows, filled with their offering's
 * pattern and always labelled; a padlock with a count marks a window with bookings. Blocks are appointments, at their real
 * length. Phones use a day list instead.
 */
export function WeekTimeline({ days, range, bands, blocks = [], onEmptyArea, loading, ariaLabel }: Props) {
  const { t } = useTranslation('doctorSchedule');
  const [from, to] = range;
  const height = ((to - from) / 60) * HOUR_PX;
  const y = (hhmm: string) => ((toMinutes(hhmm) - from) / 60) * HOUR_PX;
  const hours = Array.from({ length: Math.floor((to - from) / 60) + 1 }, (_, i) => from + i * 60);

  if (loading) return <Skeleton height={height} radius="md" aria-label={t('loading')} />;

  const onColumnClick = (day: number) => (e: MouseEvent<HTMLDivElement>) => {
    if (!onEmptyArea || e.target !== e.currentTarget) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const minutes = from + Math.round((((e.clientY - rect.top) / HOUR_PX) * 60) / 5) * 5;
    onEmptyArea(day, Math.min(Math.max(minutes, from), to - 5));
  };

  return (
    <div className={classes.grid} role="group" aria-label={ariaLabel} style={{ ['--hour-px' as string]: `${HOUR_PX}px` }}>
      <div className={classes.corner} />
      {days.map((d) => (
        <div key={d.key} className={classes.head}>
          {d.label}
        </div>
      ))}

      <div className={classes.axis} style={{ blockSize: height }} aria-hidden>
        {hours.map((m) => (
          <span key={m} className={classes.hour} style={{ insetBlockStart: ((m - from) / 60) * HOUR_PX }}>
            {m < 24 * 60 && m > from ? toHHMM(m) : ''}
          </span>
        ))}
      </div>

      {days.map((d, day) => (
        <div
          key={d.key}
          className={`${classes.column} ${d.dayOff ? classes.dayOff : ''}`}
          style={{ blockSize: height }}
          data-clickable={onEmptyArea && !d.dayOff ? true : undefined}
          onClick={d.dayOff ? undefined : onColumnClick(day)}
        >
          {d.dayOff && <span className={classes.dayOffLabel}>{t('dayOff')}</span>}
          {bands
            .filter((b) => b.day === day)
            .map((b) => {
              const content = (
                <>
                  <span>{b.label}</span>{' '}
                  <Ltr>{`${b.startTime}–${b.endTime}`}</Ltr>
                  {b.state === 'locked' && (
                    <span className={classes.lock} aria-label={t('lockedCount', { count: b.bookedCount ?? 0 })}>
                      <IconLock size={12} aria-hidden />
                      <Ltr>{String(b.bookedCount ?? 0)}</Ltr>
                    </span>
                  )}
                </>
              );
              const style = { insetBlockStart: y(b.startTime), blockSize: Math.max(18, y(b.endTime) - y(b.startTime)) };
              const className = `${classes.band} ${offeringPatternClass(b.type)}`;
              return b.onClick ? (
                <UnstyledButton key={b.key} className={className} data-state={b.state} style={style} onClick={b.onClick} aria-label={`${b.label} ${b.startTime}–${b.endTime}`}>
                  {content}
                </UnstyledButton>
              ) : (
                <div key={b.key} className={className} data-state={b.state} style={style}>
                  {content}
                </div>
              );
            })}
          {blocks
            .filter((b) => b.day === day)
            .map((b) => (
              <UnstyledButton
                key={b.key}
                className={classes.block}
                data-cancelled={b.cancelled || undefined}
                data-selected={b.selected || undefined}
                style={{ insetBlockStart: y(b.startTime), blockSize: Math.max(16, y(b.endTime) - y(b.startTime)) }}
                onClick={b.onClick}
                aria-label={`${b.startTime} ${b.label}`}
              >
                {b.label}
              </UnstyledButton>
            ))}
        </div>
      ))}
    </div>
  );
}
