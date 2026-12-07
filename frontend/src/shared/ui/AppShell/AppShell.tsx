import { Outlet, Link, useLocation, useNavigate } from 'react-router-dom';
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
  IconFileCheck,
  IconUsers,
  IconDatabase,
  IconListDetails,
  IconHistory,
  IconAdjustments,
} from '@tabler/icons-react';
import { useSession } from '../../../app/session';
import { useLogout } from '../../../features/auth/api/useLogout';
import { NotificationBell } from '../../../features/notifications/components/NotificationBell';
import { EmailVerificationBanner } from '../../../features/auth/components/EmailVerificationBanner';
import { MyAppointmentsLink } from '../../../features/appointments/components/MyAppointmentsLink';
import classes from './AppShell.module.css';
import { FEATURES } from '../../lib/features';

const LANGUAGES = [
  { value: 'en', label: 'English' },
  { value: 'ar', label: 'العربية' },
  { value: 'fr', label: 'Français' },
];

export function AppShell() {
  const { t, i18n } = useTranslation();
  const { account, sessionExpired, clearSessionExpired } = useSession();
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const logout = useLogout();

  // Guest pages (/m...) show the language switch only: no bell, no account items.
  const guestPage = pathname === '/m' || pathname.startsWith('/m/');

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
      {/* Session expired banner (the login page shows its own) */}
      {sessionExpired && pathname !== '/login' && (
        <div className={classes.sessionExpiredBanner}>
          <Text size="sm">{t('sessionExpired.message')}</Text>
          <Button
            size="xs"
            variant="light"
            color="orange"
            onClick={() => { clearSessionExpired(); navigate('/login'); }}
          >
            {t('sessionExpired.action')}
          </Button>
        </div>
      )}

      {/* Email verification banner (CMP-09): only for an account whose email is not verified */}
      {!guestPage && account && !account.emailVerified && <EmailVerificationBanner />}

      {/* Header */}
      <header className={classes.header}>
        <div className={classes.headerInner}>
          {/* Logo */}
          <Link to="/" className={classes.logo}>
            {t('app.name')}
          </Link>

          {/* Right side */}
          <Group gap="sm">
            {!guestPage && <MyAppointmentsLink />}
            {/* Language switch */}
            <Select
              data={LANGUAGES}
              value={i18n.language.split('-')[0]}
              onChange={handleLanguageChange}
              size="xs"
              w={110}
              aria-label={t('nav.language')}
              withCheckIcon={false}
              allowDeselect={false}
            />

            {guestPage ? null : account ? (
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
                        {t('nav.myAppointments')}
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
                        {FEATURES.policiesPage && (
                          <Menu.Item leftSection={<IconAdjustments size={16} />} component={Link} to="/doctor/policies">
                            {t('nav.policies')}
                          </Menu.Item>
                        )}
                      </>
                    )}
                    {account.role === 'ADMIN' && (
                      <>
                        {FEATURES.adminDashboard && (
                          <Menu.Item leftSection={<IconLayoutDashboard size={16} />} component={Link} to="/admin">
                            {t('nav.dashboard')}
                          </Menu.Item>
                        )}
                        <Menu.Item leftSection={<IconFileCheck size={16} />} component={Link} to="/admin/applications">
                          {t('nav.applications')}
                        </Menu.Item>
                        {FEATURES.adminUsers && (
                          <Menu.Item leftSection={<IconUsers size={16} />} component={Link} to="/admin/users">
                            {t('nav.users')}
                          </Menu.Item>
                        )}
                        {FEATURES.adminReferenceData && (
                          <Menu.Item leftSection={<IconDatabase size={16} />} component={Link} to="/admin/reference">
                            {t('nav.reference')}
                          </Menu.Item>
                        )}
                        {FEATURES.adminServiceCatalog && (
                          <Menu.Item leftSection={<IconListDetails size={16} />} component={Link} to="/admin/services">
                            {t('nav.services')}
                          </Menu.Item>
                        )}
                        {FEATURES.adminAuditLog && (
                          <Menu.Item leftSection={<IconHistory size={16} />} component={Link} to="/admin/audit">
                            {t('nav.audit')}
                          </Menu.Item>
                        )}
                      </>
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
                  {t('nav.login')}
                </Button>
                <Button component={Link} to="/register" size="sm">
                  {t('nav.register')}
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
        <div className={classes.footerInner}>
          <Text size="xs" c="dimmed">
            {t('footer.rights', { year: new Date().getFullYear() })}
          </Text>
          <div className={classes.footerLinks}>
            <Anchor component={Link} to="/practitioners/apply" size="xs">
              {t('footer.practitioner')}
            </Anchor>
            <Anchor href="mailto:support@sehatii.dz" size="xs" c="dimmed">
              support@sehatii.dz
            </Anchor>
          </div>
        </div>
      </footer>
    </div>
  );
}
