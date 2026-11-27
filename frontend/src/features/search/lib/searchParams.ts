import { MAX_HORIZON_DAYS, PAGE_SIZE } from '../../../shared/lib/config';
import { addDaysLocal, todayLocal } from '../../../shared/lib/format';
import dayjs from 'dayjs';
import type { SearchParams } from '../api/useSearchDoctors';

const VISIT = ['IN_PERSON', 'VIDEO', 'HOME'] as const;
const SORT = ['EARLIEST', 'NAME', 'PRICE'] as const;
const isDate = (v: string | null): v is string => !!v && /^\d{4}-\d{2}-\d{2}$/.test(v) && dayjs(v).isValid();
const wholeNumber = (v: string | null) => (v !== null && /^\d+$/.test(v) ? Number(v) : undefined);

/** Reads the address. A bad parameter (page 0, size 99) falls back to the default; the client never sends it to the server. */
export function parseSearch(sp: URLSearchParams): SearchParams {
  const visit = sp.get('visitType') as (typeof VISIT)[number] | null;
  const sort = sp.get('sort') as (typeof SORT)[number] | null;
  const page = wholeNumber(sp.get('page'));
  const size = wholeNumber(sp.get('size'));
  const from = sp.get('from');
  const to = sp.get('to');
  const today = todayLocal();
  const limit = addDaysLocal(today, MAX_HORIZON_DAYS);
  let minPrice = wholeNumber(sp.get('minPrice'));
  let maxPrice = wholeNumber(sp.get('maxPrice'));
  if (minPrice !== undefined && maxPrice !== undefined && minPrice > maxPrice) {
    minPrice = undefined;
    maxPrice = undefined;
  }
  const visitType = visit && VISIT.includes(visit) ? visit : 'IN_PERSON';
  return {
    visitType,
    specialtyCode: sp.get('specialtyCode') || undefined,
    serviceCode: sp.get('serviceCode') || undefined,
    wilayaCode: visitType === 'VIDEO' ? undefined : sp.get('wilayaCode') || undefined,
    communeCode: visitType === 'VIDEO' ? undefined : sp.get('communeCode') || undefined,
    from: isDate(from) && from >= today && from <= limit ? from : undefined,
    to: isDate(to) && to >= today && to <= limit ? to : undefined,
    spokenLanguage: sp.get('spokenLanguage') || undefined,
    coverageAgreement: sp.get('coverageAgreement') === 'true' ? true : undefined,
    minPrice,
    maxPrice,
    sort: sort && SORT.includes(sort) ? sort : 'EARLIEST',
    page: page && page >= 1 ? page : 1,
    size: size && size >= 1 && size <= 50 ? size : PAGE_SIZE,
  };
}

/** Builds the address. Defaults are left out so shared links stay short. */
export function toSearchString(p: Partial<SearchParams>): string {
  const sp = new URLSearchParams();
  const put = (k: string, v: string | number | boolean | undefined) => {
    if (v !== undefined && v !== '') sp.set(k, String(v));
  };
  put('visitType', p.visitType && p.visitType !== 'IN_PERSON' ? p.visitType : undefined);
  put('specialtyCode', p.specialtyCode);
  put('serviceCode', p.serviceCode);
  put('wilayaCode', p.visitType === 'VIDEO' ? undefined : p.wilayaCode);
  put('communeCode', p.visitType === 'VIDEO' ? undefined : p.communeCode);
  put('from', p.from);
  put('to', p.to);
  put('spokenLanguage', p.spokenLanguage);
  put('coverageAgreement', p.coverageAgreement ? true : undefined);
  put('minPrice', p.minPrice);
  put('maxPrice', p.maxPrice);
  put('sort', p.sort && p.sort !== 'EARLIEST' ? p.sort : undefined);
  put('page', p.page && p.page > 1 ? p.page : undefined);
  const s = sp.toString();
  return s ? `?${s}` : '';
}

/** The next Friday on or after today: the week starts on Saturday, so "this week" runs today to Friday. */
export function endOfWeek(today: string): string {
  const d = dayjs(today);
  const diff = (5 - d.day() + 7) % 7; // 5 = Friday
  return d.add(diff, 'day').format('YYYY-MM-DD');
}
