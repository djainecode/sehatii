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
  Container,
} from '@mantine/core';
import {
  IconUser,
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
                      <>
                        <Menu.Item
                          leftSection={<IconCalendar size={16} />}
                          component={Link}
                          to="/appointments"
                        >
                          {t('nav.appointments')}
                        </Menu.Item>
                      </>
                    )}
                    {account.role === 'DOCTOR' && (
                      <>
                        <Menu.Item
                          leftSection={<IconCalendar size={16} />}
                          component={Link}
                          to="/agenda"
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
                        to="/admin"
                      >
                        {t('nav.home')}
                      </Menu.Item>
                    )}
                    <Menu.Item
                      leftSection={<IconUser size={16} />}
                      component={Link}
                      to="/profile"
                    >
                      {t('nav.profile')}
                    </Menu.Item>
                    <Menu.Divider />
                    <Menu.Item
                      leftSection={<IconLogout size={16} />}
                      color="red"
                      onClick={handleLogout}
                    >
                      {t('nav.logout')}
                    </Menu.Item>
                  </Menu.Dropdown>
                </Menu>
              </>
            ) : (
              <Group gap="xs">
                <Button variant="subtle" size="sm" component={Link} to="/login">
                  {t('nav.login')}
                </Button>
                <Button size="sm" component={Link} to="/register">
                  {t('nav.register')}
                </Button>
              </Group>
            )}
          </Group>
        </div>
      </header>

      {/* Email verification banner */}
      {account && !account.emailVerified && <EmailVerificationBanner />}

      {/* Page content */}
      <main className={classes.main}>
        <Outlet />
      </main>

      {/* Footer */}
      <footer className={classes.footer}>
        <div className={classes.footerInner}>
          <Text size="xs" c="dimmed">
            {t('footer.rights', { year: new Date().getFullYear() })}
          </Text>
          <div className={classes.footerLinks}>
            <Anchor size="xs" c="dimmed" component={Link} to="#">
              {t('footer.terms')}
            </Anchor>
            <Anchor size="xs" c="dimmed" component={Link} to="#">
              {t('footer.privacy')}
            </Anchor>
            <Anchor size="xs" c="dimmed" component={Link} to="#">
              {t('footer.contact')}
            </Anchor>
          </div>
        </div>
      </footer>
    </div>
  );
}
