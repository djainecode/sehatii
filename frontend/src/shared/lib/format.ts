import dayjs from 'dayjs';
import utc from 'dayjs/plugin/utc';
import timezone from 'dayjs/plugin/timezone';

dayjs.extend(utc);
dayjs.extend(timezone);

export const TZ = 'Africa/Algiers';

/** An instant (UTC) shown in Algeria time. */
export const inAlgiers = (instant: string) => dayjs.utc(instant).tz(TZ);

// Latin digits in every language: we always format numbers with the default (English) locale
// and translate only the weekday names ourselves.
const WEEKDAYS: Record<string, string[]> = {
  en: ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'],
  fr: ['dim', 'lun', 'mar', 'mer', 'jeu', 'ven', 'sam'],
  ar: ['الأحد', 'الإثنين', 'الثلاثاء', 'الأربعاء', 'الخميس', 'الجمعة', 'السبت'],
};

export function weekdayShort(lang: string, d: dayjs.Dayjs): string {
  const key = lang.startsWith('ar') ? 'ar' : lang.startsWith('fr') ? 'fr' : 'en';
  return WEEKDAYS[key][d.day()];
}

/** 24-hour time, Algeria time. */
export const formatTime = (instant: string) => inAlgiers(instant).format('HH:mm');

/** Day, month, year as dd/MM/yyyy. */
export const formatDate = (instant: string) => inAlgiers(instant).format('DD/MM/YYYY');

/** Local date yyyy-MM-dd of an instant, in Algeria time. */
export const localDateOf = (instant: string) => inAlgiers(instant).format('YYYY-MM-DD');

/** "Sat 07/11" from a local date. */
export function formatDayShort(lang: string, localDate: string): string {
  const d = dayjs(localDate);
  return `${weekdayShort(lang, d)} ${d.format('DD/MM')}`;
}

/** "Sat 07/11 · 09:20" from an instant. */
export function formatDayTime(lang: string, instant: string): string {
  const d = inAlgiers(instant);
  return `${weekdayShort(lang, d)} ${d.format('DD/MM')} · ${d.format('HH:mm')}`;
}

export const todayLocal = () => dayjs().tz(TZ).format('YYYY-MM-DD');
export const addDaysLocal = (localDate: string, n: number) => dayjs(localDate).add(n, 'day').format('YYYY-MM-DD');

/** Amount followed by "DA". */
export const formatPrice = (amount: number) => `${amount} DA`;
