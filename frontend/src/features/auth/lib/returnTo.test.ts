import { safeReturnTo } from './returnTo';

describe('the page after a login (returnTo)', () => {
  it('follows a path inside the app', () => {
    expect(safeReturnTo('/patient/appointments')).toBe('/patient/appointments');
    expect(safeReturnTo('/doctor/agenda?date=2026-12-14')).toBe('/doctor/agenda?date=2026-12-14');
    expect(safeReturnTo('/')).toBe('/');
  });

  it('refuses anything else, so the role start page is used', () => {
    expect(safeReturnTo(null)).toBeNull();
    expect(safeReturnTo(undefined)).toBeNull();
    expect(safeReturnTo('')).toBeNull();
    expect(safeReturnTo('//evil.example')).toBeNull();
    expect(safeReturnTo('/\\evil.example')).toBeNull();
    expect(safeReturnTo('https://evil.example/')).toBeNull();
    expect(safeReturnTo('patient/appointments')).toBeNull();
    expect(safeReturnTo('javascript:alert(1)')).toBeNull();
  });
});
