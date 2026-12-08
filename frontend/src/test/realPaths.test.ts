import viteConfig from '../../vite.config.ts?raw';

// Every backend path that a merged screen calls must stay in REAL_PATHS in vite.config.ts. When two branches both
// add lines there, a merge can quietly drop the other branch's lines, and nothing else would notice: the calls just
// go to the mock. Add a path here whenever a screen is connected to the real backend.
const MUST_BE_REAL = [
  '/api/v1/auth/login',
  '/api/v1/me',
  '/api/v1/search/doctors?wilayaCode=16',
  '/api/v1/doctors/amel-benali/slots?date=2026-12-10',
  '/api/v1/patient/appointments',
  '/api/v1/patient/appointments/5',
  '/api/v1/guest/appointments/5',
  '/api/v1/practice/agenda?from=2026-12-10',
  '/api/v1/practice/appointments/7',
  '/api/v1/practice/profile',
  '/api/v1/practice/offerings/3/deactivate',
  '/api/v1/patient/appointments/5/cancel',
  '/api/v1/guest/appointments/5/reschedule',
  '/api/v1/patient/appointments/5/reschedule-slots?date=2026-12-10',
  '/api/v1/practice/appointments/7/cancel',
  '/api/v1/practice/appointments/7/mark-attended',
  '/api/v1/practice/appointments/7/mark-no-show',
  '/api/v1/me/notifications?page=1&size=20',
  '/api/v1/me/notifications/unread-count',
  '/api/v1/me/notifications/3/read',
  '/api/v1/me/notifications/read-all',
  '/api/v1/links/confirm-attendance',
  '/api/v1/links/attendance/inspect',
  '/api/v1/patient/appointments/5/confirm-attendance',
  '/api/v1/guest/appointments/5/confirm-attendance',
  '/api/v1/applications',
  '/api/v1/admin/applications?status=SUBMITTED&page=1&size=20',
  '/api/v1/admin/applications/12',
  '/api/v1/admin/applications/12/documents/3',
  '/api/v1/admin/applications/12/approve',
  '/api/v1/admin/applications/12/reject',
  '/api/v1/practice/windows',
  '/api/v1/practice/windows/4',
  '/api/v1/practice/windows/4/deactivate',
  '/api/v1/practice/days-off',
  '/api/v1/practice/days-off/2',
  '/api/v1/links/set-password',
];

function realPaths(): RegExp[] {
  const block = viteConfig.match(/const REAL_PATHS = \[([\s\S]*?)\];/);
  if (!block) throw new Error('REAL_PATHS not found in vite.config.ts');
  return [...block[1].matchAll(/^\s*'(\^[^']+)'/gm)].map((m) => new RegExp(m[1].replace(/\\\\/g, '\\')));
}

describe('REAL_PATHS in vite.config.ts', () => {
  it.each(MUST_BE_REAL)('sends %s to the real backend', (url) => {
    expect(realPaths().some((r) => r.test(url))).toBe(true);
  });
});
