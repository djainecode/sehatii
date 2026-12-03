import dayjs from 'dayjs';
import { useTranslation } from 'react-i18next';
import { Ltr } from '../../../shared/ui/Ltr';
import { formatTime, inAlgiers, weekdayShort } from '../../../shared/lib/format';

/**
 * "Sat 07/11 · 09:20–09:40": the weekday is translated text, the date and times are one left-to-right run,
 * so the order stays right in Arabic (checklist 06, mixed text).
 */
export function When({ start, end }: { start: string; end?: string }) {
  const { i18n } = useTranslation();
  const d = inAlgiers(start);
  return (
    <>
      {weekdayShort(i18n.language, d)} <Ltr>{`${d.format('DD/MM')} · ${formatTime(start)}${end ? `–${formatTime(end)}` : ''}`}</Ltr>
    </>
  );
}

/** "Sat 07/11/2026" from a local date, with the same split. */
export function DayDate({ date, withYear = true }: { date: string; withYear?: boolean }) {
  const { i18n } = useTranslation();
  const d = dayjs(date);
  return (
    <>
      {weekdayShort(i18n.language, d)} <Ltr>{d.format(withYear ? 'DD/MM/YYYY' : 'DD/MM')}</Ltr>
    </>
  );
}
