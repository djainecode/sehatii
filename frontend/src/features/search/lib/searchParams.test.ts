import { endOfWeek, parseSearch, toSearchString } from './searchParams';

describe('search address', () => {
  it('falls back to defaults on bad parameters', () => {
    const p = parseSearch(new URLSearchParams('page=0&size=99&sort=X&visitType=Y'));
    expect(p).toMatchObject({ page: 1, size: 10, sort: 'EARLIEST', visitType: 'IN_PERSON' });
  });
  it('drops the place for video and keeps shared links short', () => {
    expect(toSearchString({ visitType: 'VIDEO', wilayaCode: '16', sort: 'EARLIEST', page: 1 })).toBe('?visitType=VIDEO');
  });
  it('this week runs to Friday (the week starts on Saturday)', () => {
    expect(endOfWeek('2026-11-19')).toBe('2026-11-20');
    expect(endOfWeek('2026-11-21')).toBe('2026-11-27');
  });
});
