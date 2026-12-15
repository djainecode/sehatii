import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MantineProvider, Container } from '@mantine/core';
import { MemoryRouter } from 'react-router-dom';
import i18n from '../../i18n/i18n';
import { MyAppointmentsLink } from '../../../features/appointments/components/MyAppointmentsLink';

vi.mock('../../../app/session', () => ({ useSession: () => ({ account: { role: 'PATIENT' } }) }));
vi.mock('../../../features/appointments/api/appointments', () => ({ useMyAppointments: () => ({ data: undefined }) }));

describe('AppShell: the page width', () => {
  it('finds the static class that AppShell.module.css widens (.main > .mantine-Container-root)', () => {
    const { container } = render(
      <MantineProvider>
        <Container size="lg">x</Container>
      </MantineProvider>,
    );
    expect(container.querySelector('.mantine-Container-root')).not.toBeNull();
  });
});

describe('AppShell: the header and the pager labels', () => {
  it('labels the patient link from nav.myAppointments, not a raw key', async () => {
    await i18n.changeLanguage('en');
    render(
      <MantineProvider>
        <MemoryRouter>
          <MyAppointmentsLink />
        </MemoryRouter>
      </MantineProvider>,
    );
    expect(screen.getByRole('link', { name: /My appointments/ })).toBeInTheDocument();
    expect(screen.queryByText('nav.appointments')).toBeNull();
  });

  it('says 1 result, not 1 results, in English and French', async () => {
    await i18n.changeLanguage('en');
    expect(i18n.t('pager.results', { count: 1 })).toBe('1 result');
    expect(i18n.t('pager.results', { count: 12 })).toBe('12 results');
    await i18n.changeLanguage('fr');
    expect(i18n.t('pager.results', { count: 1 })).toBe('1 résultat');
    expect(i18n.t('pager.results', { count: 12 })).toBe('12 résultats');
    await i18n.changeLanguage('en');
  });
});
