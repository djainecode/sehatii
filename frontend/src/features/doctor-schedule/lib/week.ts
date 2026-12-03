import dayjs from 'dayjs';
import type { components } from '../../../shared/api/schema';

export type DayOfWeek = components['schemas']['DayOfWeek'];

/** The week starts on Saturday, in every language (checklist 06). */
export const WEEK: DayOfWeek[] = ['SATURDAY', 'SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'];

/** dayjs().day(): 0 = Sunday … 6 = Saturday. */
const BY_JS_DAY: DayOfWeek[] = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];

export const dayOfWeekOf = (localDate: string): DayOfWeek => BY_JS_DAY[dayjs(localDate).day()];

/** The Saturday on or before a local date (yyyy-MM-dd). */
export function weekStartOf(localDate: string): string {
  const d = dayjs(localDate);
  const back = (d.day() + 1) % 7; // Saturday → 0, Sunday → 1, … Friday → 6
  return d.subtract(back, 'day').format('YYYY-MM-DD');
}

/** "08:20" → 500. */
export const toMinutes = (hhmm: string) => {
  const [h, m] = hhmm.split(':').map(Number);
  return h * 60 + m;
};

/** 500 → "08:20". */
export const toHHMM = (minutes: number) => `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;

/** A local time on a 5-minute step ("HH:mm"), as the contract's LocalTime5 requires. */
export const isFiveMinuteTime = (hhmm: string) => /^([01]\d|2[0-3]):[0-5][05]$/.test(hhmm);

/** Slots of a window: a slot starts every `slot` minutes from the start; the tail shorter than one slot is left over. */
export function slotsOf(startTime: string, endTime: string, slot: number) {
  const length = toMinutes(endTime) - toMinutes(startTime);
  if (length <= 0 || slot <= 0) return { count: 0, starts: [] as string[], leftover: Math.max(0, length), lastStart: null as string | null };
  const count = Math.floor(length / slot);
  const starts = Array.from({ length: count }, (_, i) => toHHMM(toMinutes(startTime) + i * slot));
  return { count, starts, leftover: length - count * slot, lastStart: starts.at(-1) ?? null };
}

/**
 * Hours shown by the week grid (W-47): one hour before the earliest window to one hour after the latest,
 * at least 08:00 to 18:00; the full day when asked.
 */
export function hourRange(times: { startTime: string; endTime: string }[], fullDay: boolean): [number, number] {
  if (fullDay) return [0, 24 * 60];
  let from = 8 * 60;
  let to = 18 * 60;
  for (const w of times) {
    from = Math.min(from, Math.floor(toMinutes(w.startTime) / 60) * 60 - 60);
    to = Math.max(to, Math.ceil(toMinutes(w.endTime) / 60) * 60 + 60);
  }
  return [Math.max(0, from), Math.min(24 * 60, to)];
}

/** Two ranges of minutes overlap (ends exclusive). */
export const overlaps = (a: [number, number], b: [number, number]) => a[0] < b[1] && b[0] < a[1];
