import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { Outlet, Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Button, Text, Group, Select, Menu, Avatar, Anchor, } from '@mantine/core';
import { IconUser, IconLogout, IconCalendar, IconStethoscope, IconLayoutDashboard, } from '@tabler/icons-react';
import { useAuthStore } from '../../../app/authStore';
import { useLogout } from '../../../features/auth/api/useLogout';
import { NotificationBell } from '../../../features/notifications/components/NotificationBell';
import { EmailVerificationBanner } from '../../../features/auth/components/EmailVerificationBanner';
import classes from './AppShell.module.css';
const LANGUAGES = [
    { value: 'en', label: 'English' },
    { value: 'ar', label: 'العربية' },
    { value: 'fr', label: 'Français' },
];
export function AppShell() {
    const { t, i18n } = useTranslation();
    const account = useAuthStore((s) => s.account);
    const sessionExpired = useAuthStore((s) => s.sessionExpired);
    const setSessionExpired = useAuthStore((s) => s.setSessionExpired);
    const navigate = useNavigate();
    const logout = useLogout();
    const handleLanguageChange = (lang) => {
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
    return (_jsxs("div", { className: classes.shell, children: [sessionExpired && (_jsxs("div", { className: classes.sessionExpiredBanner, children: [_jsx(Text, { size: "sm", children: t('sessionExpired.message') }), _jsx(Button, { size: "xs", variant: "light", color: "orange", onClick: () => { setSessionExpired(false); navigate('/login'); }, children: t('sessionExpired.action') })] })), _jsx("header", { className: classes.header, children: _jsxs("div", { className: classes.headerInner, children: [_jsx(Link, { to: "/", className: classes.logo, children: t('appName') }), _jsxs(Group, { gap: "sm", children: [_jsx(Select, { data: LANGUAGES, value: i18n.language.split('-')[0], onChange: handleLanguageChange, size: "xs", w: 110, "aria-label": t('language.en'), withCheckIcon: false, allowDeselect: false }), account ? (_jsxs(_Fragment, { children: [_jsx(NotificationBell, {}), _jsxs(Menu, { shadow: "md", width: 200, position: "bottom-end", children: [_jsx(Menu.Target, { children: _jsxs(Button, { variant: "subtle", size: "sm", px: "xs", children: [_jsx(Avatar, { size: "sm", radius: "xl", color: "teal", mr: 6, children: (account.firstName?.[0] ?? account.email[0]).toUpperCase() }), _jsx(Text, { size: "sm", fw: 500, visibleFrom: "sm", children: displayName })] }) }), _jsxs(Menu.Dropdown, { children: [account.role === 'PATIENT' && (_jsx(_Fragment, { children: _jsx(Menu.Item, { leftSection: _jsx(IconCalendar, { size: 16 }), component: Link, to: "/appointments", children: t('nav.appointments') }) })), account.role === 'DOCTOR' && (_jsxs(_Fragment, { children: [_jsx(Menu.Item, { leftSection: _jsx(IconCalendar, { size: 16 }), component: Link, to: "/agenda", children: t('nav.agenda') }), _jsx(Menu.Item, { leftSection: _jsx(IconStethoscope, { size: 16 }), component: Link, to: "/doctor/profile", children: t('nav.profile') })] })), account.role === 'ADMIN' && (_jsx(Menu.Item, { leftSection: _jsx(IconLayoutDashboard, { size: 16 }), component: Link, to: "/admin", children: t('nav.home') })), _jsx(Menu.Item, { leftSection: _jsx(IconUser, { size: 16 }), component: Link, to: "/profile", children: t('nav.profile') }), _jsx(Menu.Divider, {}), _jsx(Menu.Item, { leftSection: _jsx(IconLogout, { size: 16 }), color: "red", onClick: handleLogout, children: t('nav.logout') })] })] })] })) : (_jsxs(Group, { gap: "xs", children: [_jsx(Button, { variant: "subtle", size: "sm", component: Link, to: "/login", children: t('nav.login') }), _jsx(Button, { size: "sm", component: Link, to: "/register", children: t('nav.register') })] }))] })] }) }), account && !account.emailVerified && _jsx(EmailVerificationBanner, {}), _jsx("main", { className: classes.main, children: _jsx(Outlet, {}) }), _jsx("footer", { className: classes.footer, children: _jsxs("div", { className: classes.footerInner, children: [_jsx(Text, { size: "xs", c: "dimmed", children: t('footer.rights', { year: new Date().getFullYear() }) }), _jsxs("div", { className: classes.footerLinks, children: [_jsx(Anchor, { size: "xs", c: "dimmed", component: Link, to: "#", children: t('footer.terms') }), _jsx(Anchor, { size: "xs", c: "dimmed", component: Link, to: "#", children: t('footer.privacy') }), _jsx(Anchor, { size: "xs", c: "dimmed", component: Link, to: "#", children: t('footer.contact') })] })] }) })] }));
}
