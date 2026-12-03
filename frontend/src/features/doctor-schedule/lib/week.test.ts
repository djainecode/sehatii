import { dayOfWeekOf, hourRange, isFiveMinuteTime, slotsOf, toHHMM, toMinutes, weekStartOf } from './week';

describe('week helpers (DOC-02, DOC-04)', () => {
  it('starts the week on Saturday', () => {
    expect(weekStartOf('2026-11-07')).toBe('2026-11-07'); // a Saturday
    expect(weekStartOf('2026-11-13')).toBe('2026-11-07'); // the Friday after
    expect(weekStartOf('2026-11-08')).toBe('2026-11-07'); // Sunday
    expect(dayOfWeekOf('2026-11-07')).toBe('SATURDAY');
    expect(dayOfWeekOf('2026-11-13')).toBe('FRIDAY');
  });

  it('converts local times', () => {
    expect(toMinutes('08:20')).toBe(500);
    expect(toHHMM(500)).toBe('08:20');
    expect(isFiveMinuteTime('08:05')).toBe(true);
    expect(isFiveMinuteTime('08:07')).toBe(false);
  });

  it('counts the slots of a window and names the tail', () => {
    expect(slotsOf('08:00', '12:00', 20)).toMatchObject({ count: 12, leftover: 0, lastStart: '11:40' });
    expect(slotsOf('08:00', '08:50', 20)).toMatchObject({ count: 2, leftover: 10 });
    expect(slotsOf('08:00', '08:10', 20)).toMatchObject({ count: 0, leftover: 10 });
  });

  it('shows at least 08:00 to 18:00, with one hour around the windows', () => {
    expect(hourRange([], false)).toEqual([480, 1080]);
    expect(hourRange([{ startTime: '07:30', endTime: '19:15' }], false)).toEqual([360, 1260]);
    expect(hourRange([], true)).toEqual([0, 1440]);
  });
});
