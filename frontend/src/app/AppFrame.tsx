// STAND-IN for CMP-01 (the lead owns the real shell). It is just enough header and footer to run Developer 2's screens.
import { Anchor, AppShell, Burger, Button, Container, Drawer, Group, Menu, Stack, Text } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconLanguage } from '@tabler/icons-react';
import { Link, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useQueryClient } from '@tanstack/react-query';
import { LANGUAGES } from './i18n';
import { useSession } from './session';
import { useIsWide } from '../shared/lib/useIsWide';
import { api, setLoggedIn } from '../shared/api/client';
import { Badge } from '@mantine/core';
import { useMyAppointments } from '../features/appointments/api/appointments';

/** The count of bookings, shown in the mock setup only. */
function MockCount() {
  const q = useMyAppointments(1, 50);
  return q.data && q.data.totalItems > 0 ? (
    <Badge size="sm" circle ms={6}>
      {q.data.totalItems}
    </Badge>
  ) : null;
}

export function AppFrame() {
  const { t, i18n } = useTranslation();
  const { account } = useSession();
  const wide = useIsWide();
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [opened, { toggle, close }] = useDisclosure(false);

  // Guest pages (/m...) show the language chip only: no bell, no login items.
  const guestPage = pathname === '/m' || pathname.startsWith('/m/');
  const isPatient = account?.role === 'PATIENT';

  const logout = async () => {
    await api.POST('/api/v1/auth/logout');
    setLoggedIn(false);
    qc.clear();
    close();
    navigate('/');
  };

  const items = guestPage ? (
    []
  ) : [
    <Anchor key="s" component={Link} to="/" onClick={close}>
      {t('nav.search')}
    </Anchor>,
    ...(isPatient || __USE_MOCK__
      ? [
          <Anchor key="a" component={Link} to="/appointments" onClick={close}>
            {t('nav.myAppointments')}
            {__USE_MOCK__ && <MockCount />}
          </Anchor>,
        ]
      : []),
    ...(account
      ? [
          <Anchor key="o" component="button" type="button" onClick={logout}>
            {t('nav.logout')}
          </Anchor>,
        ]
      : [
          <Anchor key="l" component={Link} to="/login" onClick={close}>
            {t('nav.login')}
          </Anchor>,
          <Anchor key="r" component={Link} to="/register" onClick={close}>
            {t('nav.register')}
          </Anchor>,
        ]),
  ];

  const languageMenu = (
    <Menu shadow="md" position="bottom-end">
      <Menu.Target>
        <Button variant="subtle" leftSection={<IconLanguage size={18} aria-hidden />} aria-label={t('nav.language')} style={{ minHeight: 'var(--touch-target)' }}>
          {i18n.language.slice(0, 2).toUpperCase()}
        </Button>
      </Menu.Target>
      <Menu.Dropdown>
        {LANGUAGES.map((l) => (
          <Menu.Item key={l.code} onClick={() => void i18n.changeLanguage(l.code)} fw={i18n.language.startsWith(l.code) ? 700 : 400}>
            {l.label}
          </Menu.Item>
        ))}
      </Menu.Dropdown>
    </Menu>
  );

  return (
    <AppShell header={{ height: 60 }} padding={0}>
      <AppShell.Header>
        <Container size="lg" h="100%">
          <Group h="100%" justify="space-between" wrap="nowrap">
            <Group gap="md" wrap="nowrap">
              {!wide && items.length > 0 && <Burger opened={opened} onClick={toggle} aria-label={t('nav.menu')} />}
              <Anchor component={Link} to="/" fw={700} fz="xl" td="none">
                {t('app.name')}
              </Anchor>
            </Group>
            <Group gap="lg" wrap="nowrap">
              {wide && items}
              {languageMenu}
            </Group>
          </Group>
        </Container>
      </AppShell.Header>
      <Drawer opened={opened && !wide} onClose={close} title={t('app.name')} size="xs">
        <Stack gap="md">{items}</Stack>
      </Drawer>
      <AppShell.Main>
        <Outlet />
        <Container size="lg" py="xl">
          <Group justify="space-between">
            <Text size="sm" c="dimmed">
              {t('app.name')}
            </Text>
            <Anchor component={Link} to="/practitioners/apply" size="sm">
              {t('footer.practitioner')}
            </Anchor>
          </Group>
        </Container>
      </AppShell.Main>
    </AppShell>
  );
}
