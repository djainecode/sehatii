import { Outlet, Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  Button,
  Text,
  Group,
  Select,
  Menu,
  Avatar,
  Anchor,
} from '@mantine/core';
import {
  IconLogout,
  IconSettings,
  IconCalendar,
  IconStethoscope,
  IconLayoutDashboard,
} from '@tabler/icons-react';
import { useAuthStore } from '../../../app/authStore';
import { useLogout } from '../../../features/auth/api/useLogout';
import { NotificationBell } from '../../../features/notifications/components/NotificationBell';
import { EmailVerificationBanner } from '../../../features/auth/components/EmailVerificationBanner';
import { MyAppointmentsLink } from '../../../features/appointments/components/MyAppointmentsLink';
import classes from './AppShell.module.css';

const LANGUAGES = [
  { value: 'en', label: 'English' },
  { value: 'ar', label: 'العربية' },
  { value: 'fr', label: 'Français' },
];

export function AppShell() {
  const { t, i18n } = useTranslation('shared');
  const account = useAuthStore((s) => s.account);
  const sessionExpired = useAuthStore((s) => s.sessionExpired);
  const setSessionExpired = useAuthStore((s) => s.setSessionExpired);
  const navigate = useNavigate();
  const logout = useLogout();

  const handleLanguageChange = (lang: string | null) => {
    if (lang) {
      i18n.changeLanguage(lang);
    }
  };

  const handleLogout = async () => {
    await logout();
    navigate('/login');
  };

  const displayName = account
    ? [account.firstName, account.familyName].filter(Boolean).join(' ') || account.email
    : null;

  return (
    <div className={classes.shell}>
      {/* Session expired banner */}
      {sessionExpired && (
        <div className={classes.sessionExpiredBanner}>
          <Text size="sm">{t('sessionExpired.message')}</Text>
          <Button
            size="xs"
            variant="light"
            color="orange"
            onClick={() => { setSessionExpired(false); navigate('/login'); }}
          >
            {t('sessionExpired.action')}
          </Button>
        </div>
      )}

      {/* Email verification banner (CMP-09) */}
      <EmailVerificationBanner />

      {/* Header */}
      <header className={classes.header}>
        <div className={classes.headerInner}>
          {/* Logo */}
          <Link to="/" className={classes.logo}>
            {t('appName')}
          </Link>

          {/* Right side */}
          <Group gap="sm">
            <MyAppointmentsLink />
            {/* Language switch */}
            <Select
              data={LANGUAGES}
              value={i18n.language.split('-')[0]}
              onChange={handleLanguageChange}
              size="xs"
              w={110}
              aria-label={t('language.en')}
              withCheckIcon={false}
              allowDeselect={false}
            />

            {account ? (
              <>
                {/* Notification bell */}
                <NotificationBell />

                {/* User menu */}
                <Menu shadow="md" width={200} position="bottom-end">
                  <Menu.Target>
                    <Button variant="subtle" size="sm" px="xs">
                      <Avatar size="sm" radius="xl" color="teal" mr={6}>
                        {(account.firstName?.[0] ?? account.email[0]).toUpperCase()}
                      </Avatar>
                      <Text size="sm" fw={500} visibleFrom="sm">
                        {displayName}
                      </Text>
                    </Button>
                  </Menu.Target>
                  <Menu.Dropdown>
                    {account.role === 'PATIENT' && (
                      <Menu.Item
                        leftSection={<IconCalendar size={16} />}
                        component={Link}
                        to="/appointments"
                      >
                        {t('nav.appointments')}
                      </Menu.Item>
                    )}
                    {account.role === 'DOCTOR' && (
                      <>
                        <Menu.Item
                          leftSection={<IconCalendar size={16} />}
                          component={Link}
                          to="/doctor/agenda"
                        >
                          {t('nav.agenda')}
                        </Menu.Item>
                        <Menu.Item
                          leftSection={<IconStethoscope size={16} />}
                          component={Link}
                          to="/doctor/profile"
                        >
                          {t('nav.profile')}
                        </Menu.Item>
                      </>
                    )}
                    {account.role === 'ADMIN' && (
                      <Menu.Item
                        leftSection={<IconLayoutDashboard size={16} />}
                        component={Link}
                        to="/admin/applications"
                      >
                        {t('nav.home', { defaultValue: 'Applications' })}
                      </Menu.Item>
                    )}

                    <Menu.Item
                      leftSection={<IconSettings size={16} />}
                      component={Link}
                      to="/settings"
                    >
                      {t('nav.settings')}
                    </Menu.Item>

                    <Menu.Divider />

                    <Menu.Item
                      color="red"
                      leftSection={<IconLogout size={16} />}
                      onClick={handleLogout}
                    >
                      {t('nav.logout')}
                    </Menu.Item>
                  </Menu.Dropdown>
                </Menu>
              </>
            ) : (
              <Group gap="xs">
                <Button component={Link} to="/login" variant="subtle" size="sm">
                  {t('auth.login')}
                </Button>
                <Button component={Link} to="/register" size="sm">
                  {t('auth.register')}
                </Button>
              </Group>
            )}
          </Group>
        </div>
      </header>

      {/* Main content */}
      <main className={classes.main}>
        <Outlet />
      </main>

      {/* Footer */}
      <footer className={classes.footer}>
        <Group justify="center" gap="xs">
          <Text size="xs" c="dimmed">
            © {new Date().getFullYear()} Sehatii. {t('footer.allRightsReserved')}
          </Text>
          <Text size="xs" c="dimmed">•</Text>
          <Anchor href="mailto:support@sehatii.dz" size="xs" c="dimmed">
            support@sehatii.dz
          </Anchor>
        </Group>
      </footer>
    </div>
  );
}
