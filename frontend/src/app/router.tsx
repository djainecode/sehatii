import { lazy, Suspense, type ReactElement } from 'react';
import { Container, Skeleton } from '@mantine/core';
import { createBrowserRouter, Navigate, Outlet, useLocation, type RouteObject } from 'react-router-dom';
import { AppShell } from '../shared/ui/AppShell/AppShell';
import { useSession, type Role } from './session';

import { NotFoundPage } from '../features/errors/NotFoundPage';
import { ServerErrorPage } from '../features/errors/ServerErrorPage';
import { ForbiddenPage } from '../shared/ui/SystemPages';

import { LoginPage } from '../features/auth/pages/LoginPage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { SetPasswordPage } from '../features/auth/pages/SetPasswordPage';
import { LinkResultPage } from '../features/auth/pages/LinkResultPage';
import { ConfirmAttendancePage } from '../features/auth/pages/ConfirmAttendancePage';
import { SimulatedSmsPage } from '../features/notifications/pages/SimulatedSmsPage';

import { ProfilePage } from '../features/placeholders';
import { FEATURES } from '../shared/lib/features';

// Developer 3: the doctor side and admin. Pages load on demand.
const DoctorApplicationPage = lazy(() => import('../features/doctor-onboarding/pages/ApplicationPage'));
const ApplicationsQueuePage = lazy(() => import('../features/admin/pages/ApplicationsQueuePage'));
const ApplicationReviewPage = lazy(() => import('../features/admin/pages/ApplicationReviewPage'));
const OfferingsListPage = lazy(() => import('../features/doctor-profile/pages/OfferingsListPage'));
const OfferingEditPage = lazy(() => import('../features/doctor-profile/pages/OfferingEditPage'));
const ServicesPage = lazy(() => import('../features/doctor-profile/pages/ServicesPage'));
const DoctorProfileEditPage = lazy(() => import('../features/doctor-profile/pages/ProfileEditPage'));
const ScheduleBuilderPage = lazy(() => import('../features/doctor-schedule/pages/ScheduleBuilderPage'));
const AgendaPage = lazy(() => import('../features/doctor-schedule/pages/AgendaPage'));
const AddAppointmentPage = lazy(() => import('../features/doctor-schedule/pages/AddAppointmentPage'));
const DoctorPoliciesPage = lazy(() => import('../features/doctor-profile/pages/PoliciesPage'));
const AdminDashboardPage = lazy(() => import('../features/admin/pages/DashboardPage'));
const UsersPage = lazy(() => import('../features/admin/pages/UsersPage'));
const ReferenceDataPage = lazy(() => import('../features/admin/pages/ReferenceDataPage'));
const ServiceCatalogPage = lazy(() => import('../features/admin/pages/ServiceCatalogPage'));
const AuditLogPage = lazy(() => import('../features/admin/pages/AuditLogPage'));

// Developer 2: the patient side. Pages load on demand.
const HomePage = lazy(() => import('../features/search/pages/HomePage'));
const SearchPage = lazy(() => import('../features/search/pages/SearchPage'));
const DoctorPage = lazy(() => import('../features/booking/pages/DoctorPage'));
const GuestBookingPage = lazy(() => import('../features/booking/pages/GuestBookingPage'));
const ReviewPage = lazy(() => import('../features/booking/pages/ReviewPage'));
const ConfirmationPage = lazy(() => import('../features/booking/pages/ConfirmationPage'));
const MyAppointmentsPage = lazy(() => import('../features/appointments/pages/MyAppointmentsPage'));
const AppointmentPage = lazy(() => import('../features/appointments/pages/AppointmentPage'));
const ReschedulePage = lazy(() => import('../features/appointments/pages/ReschedulePage'));
const GuestManagePage = lazy(() => import('../features/appointments/pages/GuestManagePage'));
const GuestGatePage = lazy(() => import('../features/appointments/pages/GuestManagePage').then((m) => ({ default: m.GuestGatePage })));

const pageSkeleton = (
  <Container py="xl">
    <Skeleton height={200} />
  </Container>
);

const page = (el: ReactElement) => <Suspense fallback={pageSkeleton}>{el}</Suspense>;

/**
 * Role guard. Not logged in: /login?returnTo=<this page>. Logged in with another role: the 403 page.
 * Reads the one session source (app/session.tsx).
 */
function RequireAuth({ role }: { role?: Role }) {
  const { account, loading } = useSession();
  const { pathname, search } = useLocation();

  if (loading) return pageSkeleton;

  if (!account) {
    // The mock server starts logged out (pick a role with MOCK_ROLE), so the mock lets visitors through.
    if (__USE_MOCK__) return <Outlet />;
    return <Navigate to={`/login?returnTo=${encodeURIComponent(pathname + search)}`} replace />;
  }

  if (role && account.role !== role) return <ForbiddenPage />;

  return <Outlet />;
}

export const routes: RouteObject[] = [
  // Development only, outside the app shell (SHR-13)
  ...(import.meta.env.DEV ? [{ path: '/dev/sms', element: <SimulatedSmsPage /> }] : []),

  {
    element: <AppShell />,
    errorElement: <ServerErrorPage />,
    children: [
      // Public: search, the doctor page, guest booking
      { path: '/', element: page(<HomePage />) },
      { path: '/home', element: <Navigate to="/" replace /> },
      { path: '/search', element: page(<SearchPage />) },
      { path: '/doctors/:slug', element: page(<DoctorPage />) },
      { path: '/book/guest', element: page(<GuestBookingPage />) },
      { path: '/booking/confirmed/:appointmentId', element: page(<ConfirmationPage />) },

      // Guest manage link: sehatii.app/m#t=<token> (the token never goes in a path)
      { path: '/m', element: page(<GuestGatePage />) },
      { path: '/m/appointments/:id', element: page(<GuestManagePage />) },
      { path: '/m/appointments/:id/reschedule', element: page(<ReschedulePage kind="guest" />) },

      // Account screens
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: '/setup', element: <SetPasswordPage /> },
      { path: '/reset-password', element: <SetPasswordPage /> },
      { path: '/verify-email', element: <LinkResultPage /> },
      { path: '/confirm-attendance', element: <ConfirmAttendancePage /> },
      { path: '/practitioners/apply', element: page(<DoctorApplicationPage />) },

      // Patient only
      {
        element: <RequireAuth role="PATIENT" />,
        children: [
          { path: '/book/review', element: page(<ReviewPage />) },
          { path: '/appointments', element: page(<MyAppointmentsPage />) },
          { path: '/appointments/:id', element: page(<AppointmentPage />) },
          { path: '/appointments/:id/reschedule', element: page(<ReschedulePage kind="patient" />) },
        ],
      },

      // Doctor only
      {
        element: <RequireAuth role="DOCTOR" />,
        children: [
          { path: '/doctor/agenda', element: page(<AgendaPage />) },
          { path: '/agenda', element: <Navigate to="/doctor/agenda" replace /> },
          { path: '/doctor/appointments/new', element: FEATURES.manualAppointments ? page(<AddAppointmentPage />) : <Navigate to="/doctor/agenda" replace /> },

          { path: '/doctor/schedule', element: page(<ScheduleBuilderPage />) },
          { path: '/schedule', element: <Navigate to="/doctor/schedule" replace /> },

          { path: '/doctor/offerings', element: page(<OfferingsListPage />) },
          { path: '/offerings', element: <Navigate to="/doctor/offerings" replace /> },

          { path: '/doctor/offerings/:id', element: page(<OfferingEditPage />) },
          { path: '/offerings/:id/edit', element: page(<OfferingEditPage />) },

          { path: '/doctor/services', element: page(<ServicesPage />) },
          { path: '/services', element: <Navigate to="/doctor/services" replace /> },

          { path: '/doctor/profile', element: page(<DoctorProfileEditPage />) },
          { path: '/doctor/policies', element: FEATURES.policiesPage ? page(<DoctorPoliciesPage />) : <Navigate to="/doctor/agenda" replace /> },
          { path: '/policies', element: <Navigate to="/doctor/policies" replace /> },
        ],
      },

      // Admin only
      {
        element: <RequireAuth role="ADMIN" />,
        children: [
          { path: '/admin/applications', element: page(<ApplicationsQueuePage />) },
          { path: '/admin/applications/:id', element: page(<ApplicationReviewPage />) },
          { path: '/admin', element: FEATURES.adminDashboard ? page(<AdminDashboardPage />) : <Navigate to="/admin/applications" replace /> },
          { path: '/admin/dashboard', element: <Navigate to="/admin" replace /> },
          { path: '/admin/users', element: FEATURES.adminUsers ? page(<UsersPage />) : <Navigate to="/admin/applications" replace /> },
          { path: '/admin/reference', element: FEATURES.adminReferenceData ? page(<ReferenceDataPage />) : <Navigate to="/admin/applications" replace /> },
          { path: '/admin/services', element: FEATURES.adminServiceCatalog ? page(<ServiceCatalogPage />) : <Navigate to="/admin/applications" replace /> },
          { path: '/admin/audit', element: FEATURES.adminAuditLog ? page(<AuditLogPage />) : <Navigate to="/admin/applications" replace /> },
        ],
      },

      // Any logged-in account
      {
        element: <RequireAuth />,
        children: [
          { path: '/settings', element: <ProfilePage /> },
          { path: '/profile', element: <Navigate to="/settings" replace /> },
        ],
      },

      // 404
      { path: '*', element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
