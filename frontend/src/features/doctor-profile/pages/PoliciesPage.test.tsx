import { beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import i18n from 'i18next';
import PoliciesPage from './PoliciesPage';
import { fail, ok, renderScreen } from '../../admin/test-utils';

const api = vi.hoisted(() => ({ GET: vi.fn(), PUT: vi.fn(), POST: vi.fn() }));
vi.mock('../../../shared/api/client', () => ({ api }));
// The editing tests run with the deferred features on; the read-only test turns them off, as the first pass ships.
const flags = vi.hoisted(() => ({ FEATURES: { policyEditing: true, bookingModeSwitch: true } }));
vi.mock('../../../shared/lib/features', () => flags);

const policies = {
  bookingMode: 'APPOINTMENTS',
  minimumLevel: 'GUEST',
  modificationPolicy: 'FREE',
  cancellationWindowHours: 6,
  horizonWeeks: 3,
  defaultSlotLengthMinutes: 20,
  defaultPrice: 2500,
  priceVisibility: 'SHOWN',
  profileExposure: 'FULL',
  allowedChannels: ['IN_APP', 'EMAIL'],
  allowed: {
    minimumLevel: ['GUEST', 'REGISTERED'],
    modificationPolicy: ['FREE', 'LOCKED'],
    cancellationWindowHours: [2, 6, 12, 24, 48],
    horizonWeeks: [1, 2, 3, 4],
    defaultSlotLengthMinutes: [15, 20, 30],
    priceVisibility: ['SHOWN', 'HIDDEN'],
    profileExposure: ['MINIMAL', 'FULL_AT_BOOKING', 'FULL'],
    allowedChannels: ['IN_APP', 'EMAIL', 'SMS'],
  },
  platformDefaults: {
    minimumLevel: 'GUEST',
    modificationPolicy: 'FREE',
    cancellationWindowHours: 6,
    horizonWeeks: 3,
    defaultSlotLengthMinutes: 20,
    priceVisibility: 'SHOWN',
    profileExposure: 'FULL',
    allowedChannels: ['IN_APP', 'EMAIL'],
  },
};

const card = (title: string) => screen.getByRole('heading', { name: title }).closest('.mantine-Card-root') as HTMLElement;

beforeEach(async () => {
  await i18n.changeLanguage('en');
  flags.FEATURES.policyEditing = true;
  flags.FEATURES.bookingModeSwitch = true;
  api.GET.mockResolvedValue(ok(policies));
  api.PUT.mockReset();
  api.POST.mockReset();
});

describe('DOC-08 policies', () => {
  it('saves only the card that changed, and keeps in-app always on', async () => {
    api.PUT.mockResolvedValue(ok({ ...policies, allowedChannels: ['IN_APP', 'EMAIL', 'SMS'] }));
    const user = userEvent.setup();
    renderScreen(<PoliciesPage />, '/doctor/policies');
    await screen.findByRole('heading', { name: 'Notification channels' });

    const channels = card('Notification channels');
    const save = within(channels).getByRole('button', { name: 'Save' });
    expect(save).toBeDisabled();
    expect(within(channels).getByRole('checkbox', { name: /In the app/ })).toBeDisabled();
    await user.click(within(channels).getByRole('checkbox', { name: /SMS/ }));
    expect(save).toBeEnabled();
    // Other cards stay untouched.
    expect(within(card('Prices')).getByRole('button', { name: 'Save' })).toBeDisabled();

    await user.click(save);
    expect(api.PUT).toHaveBeenCalledTimes(1);
    expect(api.PUT).toHaveBeenCalledWith('/api/v1/practice/policies/channels', { body: { allowedChannels: ['IN_APP', 'EMAIL', 'SMS'] } });
  });

  it('marks the platform default value', async () => {
    renderScreen(<PoliciesPage />, '/doctor/policies');
    await screen.findByRole('heading', { name: 'Who can book' });
    expect(within(card('Who can book')).getByLabelText('Guests with a verified phone (default)')).toBeChecked();
  });

  it('shows the blocked notice when future appointments stop phone-only mode', async () => {
    api.POST.mockResolvedValue(fail(409, { code: 'MODE_SWITCH_BLOCKED', params: { count: 6, firstDate: '2026-11-09' } }));
    const user = userEvent.setup();
    renderScreen(<PoliciesPage />, '/doctor/policies');
    await user.click(await screen.findByRole('button', { name: 'Switch to phone only' }));
    expect(await screen.findByText(/You have 6 future in-person appointments/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Open the agenda/ })).toHaveAttribute('href', '/doctor/agenda?view=day&date=2026-11-09');
  });

  it('reads the values only in the first pass', async () => {
    flags.FEATURES.policyEditing = false;
    flags.FEATURES.bookingModeSwitch = false;
    renderScreen(<PoliciesPage />, '/doctor/policies');
    await screen.findByRole('heading', { name: 'Who can book' });
    expect(screen.getByText(/You'll be able to change them in a later version/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Switch to phone only' })).not.toBeInTheDocument();
    expect(within(card('Who can book')).getByLabelText('Guests with a verified phone (default)')).toBeChecked();
    expect(within(card('Who can book')).getByLabelText('Guests with a verified phone (default)')).toBeDisabled();
  });
});
