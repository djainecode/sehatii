import { looksLikeAlgerianMobile, maskPhone } from './phone';

it('accepts Algerian mobile shapes only', () => {
  for (const ok of ['0550 12 34 56', '+213550123456', '00213 661 23 45 67']) expect(looksLikeAlgerianMobile(ok)).toBe(true);
  for (const bad of ['0450123456', '055012345', 'abc']) expect(looksLikeAlgerianMobile(bad)).toBe(false);
});

it('masks all but the first two and last two digits', () => {
  expect(maskPhone('0720 12 34 20')).toBe('07******20');
  expect(maskPhone('+213661234567')).toBe('06******67');
});
