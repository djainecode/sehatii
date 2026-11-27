import { formatDayTime, formatTime, localDateOf } from './format';

describe('format (Algeria time, Latin digits, 24 h)', () => {
  it('shows UTC instants in Algiers time (UTC+1)', () => {
    expect(formatTime('2026-11-07T08:20:00Z')).toBe('09:20');
    expect(localDateOf('2026-11-07T23:30:00Z')).toBe('2026-11-08');
  });
  it('keeps Latin digits in Arabic', () => {
    expect(formatDayTime('ar', '2026-11-07T08:20:00Z')).toBe('السبت 07/11 · 09:20');
  });
});
