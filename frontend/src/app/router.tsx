
import { createBrowserRouter, RouterProvider, Outlet, Navigate, useLocation } from 'react-router-dom';
import { AppShell } from '../shared/ui/AppShell/AppShell';
import { useAuthStore } from './authStore';

import { NotFoundPage } from '../features/errors/NotFoundPage';
import { ServerErrorPage } from '../features/errors/ServerErrorPage';
import { ForbiddenPage } from '../shared/ui/SystemPages';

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
  ScheduleBuilderPage,
  OfferingsListPage,
  OfferingEditPage,
  ServicesPage,
  DoctorProfileEditPage,
  ApplicationsQueuePage,
  ApplicationReviewPage,
  ReferenceDataPage,
} from '../features/placeholders';

import { patientPublicRoutes, patientOnlyRoutes } from './patientRoutes';

/** Redirects users who are not logged in or shows ForbiddenPage for wrong role. */
function RequireAuth({ role }: { role?: 'PATIENT' | 'DOCTOR' | 'ADMIN' }) {
  const account = useAuthStore((s) => s.account);
  const location = useLocation();

  if (!account && !__USE_MOCK__) {
    const returnTo = encodeURIComponent(location.pathname + location.search);
    return <Navigate to={`/login?returnTo=${returnTo}`} replace />;
  }

  if (role && account && account.role !== role) {
    return <ForbiddenPage />;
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
      { path: '/setup', element: <SetPasswordPage /> },
      { path: '/reset-password', element: <SetPasswordPage /> },
      { path: '/verify-email', element: <LinkResultPage /> },
      { path: '/practitioners/apply', element: <DoctorApplicationPage /> },

      // Patient-only routes
      {
        element: <RequireAuth role="PATIENT" />,
        children: [...patientOnlyRoutes],
      },

      // Doctor-only routes
      {
        element: <RequireAuth role="DOCTOR" />,
        children: [
          { path: '/doctor/agenda', element: <AgendaPage /> },
          { path: '/agenda', element: <Navigate to="/doctor/agenda" replace /> },

          { path: '/doctor/schedule', element: <ScheduleBuilderPage /> },
          { path: '/schedule', element: <Navigate to="/doctor/schedule" replace /> },

          { path: '/doctor/offerings', element: <OfferingsListPage /> },
          { path: '/offerings', element: <Navigate to="/doctor/offerings" replace /> },

          { path: '/doctor/offerings/:id', element: <OfferingEditPage /> },
          { path: '/offerings/:id/edit', element: <OfferingEditPage /> },

          { path: '/doctor/services', element: <ServicesPage /> },
          { path: '/services', element: <Navigate to="/doctor/services" replace /> },

          { path: '/doctor/profile', element: <DoctorProfileEditPage /> },
        ],
      },

      // Admin-only routes
      {
        element: <RequireAuth role="ADMIN" />,
        children: [
          { path: '/admin/applications', element: <ApplicationsQueuePage /> },
          { path: '/admin/applications/:id', element: <ApplicationReviewPage /> },
          { path: '/admin/reference', element: <ReferenceDataPage /> },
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
