
import { createBrowserRouter, RouterProvider, Outlet, Navigate, useLocation } from 'react-router-dom';
import { AppShell } from '../shared/ui/AppShell/AppShell';
import { useAuthStore } from './authStore';

import { NotFoundPage } from '../features/errors/NotFoundPage';
import { ServerErrorPage } from '../features/errors/ServerErrorPage';

import { LoginPage } from '../features/auth/pages/LoginPage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { SetPasswordPage } from '../features/auth/pages/SetPasswordPage';
import { LinkResultPage } from '../features/auth/pages/LinkResultPage';
import { SimulatedSmsPage } from '../features/notifications/pages/SimulatedSmsPage';

import {
  ProfilePage,
  DoctorApplicationPage,
  AgendaPage,
  AddAppointmentPage,
  ScheduleBuilderPage,
  OfferingsListPage,
  OfferingEditPage,
  ServicesPage,
  DoctorPoliciesPage,
  DoctorProfileEditPage,
  AdminDashboardPage,
  ApplicationsQueuePage,
  ApplicationReviewPage,
  DoctorsUsersPage,
  ReferenceDataPage,
  ServiceCatalogPage,
  AuditLogPage,
} from '../features/placeholders';

import { patientPublicRoutes, patientOnlyRoutes } from './patientRoutes';

/** Redirects users who are not logged in or have the wrong role. */
function RequireAuth({ role }: { role?: 'PATIENT' | 'DOCTOR' | 'ADMIN' }) {
  const account = useAuthStore((s) => s.account);
  const location = useLocation();

  if (!account && !__USE_MOCK__) {
    const returnTo = encodeURIComponent(location.pathname + location.search);
    return <Navigate to={`/login?returnTo=${returnTo}`} replace />;
  }

  if (role && account && account.role !== role) {
    return <Navigate to="/" replace />;
  }

  return <Outlet />;
}

export const router = createBrowserRouter([
  // Development only
  ...(import.meta.env.DEV ? [{ path: '/dev/sms', element: <SimulatedSmsPage /> }] : []),

  {
    element: <AppShell />,
    errorElement: <ServerErrorPage />,
    children: [
      // Public routes
      ...patientPublicRoutes,

      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: '/set-password', element: <SetPasswordPage /> },
      { path: '/verify-email', element: <LinkResultPage /> },
      { path: '/link/:kind', element: <LinkResultPage /> },

      // Patient-only routes
      {
        element: <RequireAuth role="PATIENT" />,
        children: [...patientOnlyRoutes],
      },

      // Doctor-only routes
      {
        element: <RequireAuth role="DOCTOR" />,
        children: [
          { path: '/apply', element: <DoctorApplicationPage /> },

          { path: '/doctor/agenda', element: <AgendaPage /> },
          { path: '/agenda', element: <Navigate to="/doctor/agenda" replace /> },
          { path: '/agenda/add', element: <AddAppointmentPage /> },

          { path: '/doctor/schedule', element: <ScheduleBuilderPage /> },
          { path: '/schedule', element: <Navigate to="/doctor/schedule" replace /> },

          { path: '/doctor/offerings', element: <OfferingsListPage /> },
          { path: '/offerings', element: <Navigate to="/doctor/offerings" replace /> },

          { path: '/doctor/offerings/:id', element: <OfferingEditPage /> },
          { path: '/offerings/:id/edit', element: <OfferingEditPage />,

          },
          { path: '/doctor/services', element: <ServicesPage /> },
          { path: '/services', element: <Navigate to="/doctor/services" replace /> },

          { path: '/doctor/policies', element: <DoctorPoliciesPage /> },
          { path: '/doctor/profile', element: <DoctorProfileEditPage /> },
        ],
      },

      // Admin-only routes
      {
        element: <RequireAuth role="ADMIN" />,
        children: [
          { path: '/admin', element: <AdminDashboardPage /> },
          { path: '/admin/dashboard', element: <AdminDashboardPage /> },
          { path: '/admin/applications', element: <ApplicationsQueuePage /> },
          { path: '/admin/applications/:id', element: <ApplicationReviewPage /> },
          { path: '/admin/accounts', element: <DoctorsUsersPage /> },
          { path: '/admin/reference', element: <ReferenceDataPage /> },
          { path: '/admin/catalog', element: <ServiceCatalogPage /> },
          { path: '/admin/audit', element: <AuditLogPage /> },
        ],
      },

      // Shared authenticated routes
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
]);

export function AppRouter() {
  return <RouterProvider router={router} />;
}
