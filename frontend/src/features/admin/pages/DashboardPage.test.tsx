import { beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, within } from '@testing-library/react';
import i18n from 'i18next';
import DashboardPage from './DashboardPage';
import { ok, renderScreen } from '../test-utils';

const api = vi.hoisted(() => ({ GET: vi.fn() }));
vi.mock('../../../shared/api/client', () => ({ api }));

const day = (date: string, confirmed: number, completed: number) => ({
  date,
  counts: [
    { status: 'CONFIRMED', count: confirmed },
    { status: 'COMPLETED', count: completed },
    { status: 'NO_SHOW', count: 0 },
    { status: 'CANCELLED_BY_PATIENT', count: 1 },
    { status: 'CANCELLED_BY_DOCTOR', count: 0 },
  ],
});

beforeEach(async () => {
  await i18n.changeLanguage('en');
  api.GET.mockImplementation(async (path: string) => {
    switch (path) {
      case '/api/v1/admin/stats/accounts':
        return ok({
          byRole: [
            { role: 'PATIENT', active: 120, suspended: 2, setupPending: 0 },
            { role: 'DOCTOR', active: 8, suspended: 1, setupPending: 3 },
            { role: 'ADMIN', active: 2, suspended: 0, setupPending: 1 },
          ],
        });
      case '/api/v1/admin/stats/doctors':
        return ok({ pendingApplications: 4, listed: 7, notListed: 5 });
      case '/api/v1/admin/stats/appointments':
        return ok({ from: '2026-11-27', to: '2026-12-03', days: [day('2026-12-02', 3, 2), day('2026-12-03', 5, 0)] });
      case '/api/v1/admin/stats/notifications':
        return ok({ from: '2026-11-27', to: '2026-12-03', failed: { email: 2, sms: 1 } });
    }
    throw new Error(`unexpected ${path}`);
  });
});

describe('ADM-01 dashboard', () => {
  it('shows the counter tiles, linked to the filtered lists (CMP-A1)', async () => {
    renderScreen(<DashboardPage />, '/admin');
    const pending = await screen.findByRole('link', { name: '4 Pending applications' });
    expect(pending).toHaveAttribute('href', '/admin/applications?status=submitted');
    expect(screen.getByRole('link', { name: '120 Patients' })).toHaveAttribute('href', '/admin/users?role=PATIENT');
    // Doctors: active + suspended + setup pending is the total (RV-14).
    expect(screen.getByRole('link', { name: '12 Doctors' })).toBeInTheDocument();
    expect(screen.getByText('8 active · 1 suspended · 3 setup pending')).toBeInTheDocument();
    expect(screen.getByText('Email 2 · SMS 1')).toBeInTheDocument();
  });

  it('lists appointments per day, newest first, with totals per status', async () => {
    renderScreen(<DashboardPage />, '/admin');
    const table = await screen.findByRole('table');
    const rows = within(table).getAllByRole('row');
    // Header, two days, totals.
    expect(rows).toHaveLength(4);
    expect(rows[1]).toHaveTextContent('03/12');
    const totals = within(rows[3]).getAllByRole('columnheader').map((c) => c.textContent);
    expect(totals).toEqual(['Total', '8', '2', '0', '2', '0']);
  });

  it('asks the server for the last 7 days by default', async () => {
    renderScreen(<DashboardPage />, '/admin');
    await screen.findByRole('table');
    const call = api.GET.mock.calls.find(([p]) => p === '/api/v1/admin/stats/appointments');
    const { from, to } = call![1].params.query;
    expect((new Date(to).getTime() - new Date(from).getTime()) / 86_400_000).toBe(6);
  });
});
