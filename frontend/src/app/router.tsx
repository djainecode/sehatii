import { createBrowserRouter, RouterProvider, Outlet, Navigate, useLocation } from 'react-router-dom';
import { AppShell } from '../shared/ui/AppShell/AppShell';
import { useAuthStore } from './authStore';

// Error pages
import { NotFoundPage } from '../features/errors/NotFoundPage';
import { ServerErrorPage } from '../features/errors/ServerErrorPage';

// Auth screens (Dev 1)
import { LoginPage } from '../features/auth/pages/LoginPage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { SetPasswordPage } from '../features/auth/pages/SetPasswordPage';
import { LinkResultPage } from '../features/auth/pages/LinkResultPage';
import { SimulatedSmsPage } from '../features/notifications/pages/SimulatedSmsPage';

// All other screens — placeholders until Dev 2 / Dev 3 implement them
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

// Patient side (Dev 2)
import { patientPublicRoutes, patientOnlyRoutes } from './patientRoutes';

/** Guard: redirects if not logged in or wrong role */
function RequireAuth({ role }: { role?: 'PATIENT' | 'DOCTOR' | 'ADMIN' }) {
  const account = useAuthStore((s) => s.account);
  const location = useLocation();

  // Redirect to login preserving the return path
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
  // Development only, outside the app shell (SHR-13)
  ...(import.meta.env.DEV ? [{ path: '/dev/sms', element: <SimulatedSmsPage /> }] : []),
  {
    element: <AppShell />,
    errorElement: <ServerErrorPage />,
    children: [
      // Public
      ...patientPublicRoutes,
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: '/set-password', element: <SetPasswordPage /> },
      { path: '/verify-email', element: <LinkResultPage /> },
      { path: '/link/:kind', element: <LinkResultPage /> },

      // Patient-only
      {
        element: <RequireAuth role="PATIENT" />,
        children: [
          ...patientOnlyRoutes,
        ],
      },

      // Doctor-only
      {
        element: <RequireAuth role="DOCTOR" />,
        children: [
          { path: '/apply', element: <DoctorApplicationPage /> },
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

      // Admin-only
      {
        element: <RequireAuth role="ADMIN" />,
        children: [
          { path: '/admin', element: <Navigate to="/admin/applications" replace /> },
          { path: '/admin/applications', element: <ApplicationsQueuePage /> },
          { path: '/admin/applications/:id', element: <ApplicationReviewPage /> },
          { path: '/admin/reference', element: <ReferenceDataPage /> },
        ],
      },

      // Shared auth-required screens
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
