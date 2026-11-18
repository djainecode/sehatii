import { createBrowserRouter, RouterProvider, Outlet, Navigate } from 'react-router-dom';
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

// All other screens — placeholders until Dev 2 / Dev 3 implement them
import {
  HomePage,
  SearchResultsPage,
  DoctorPage,
  BookingConfirmationPage,
  ReschedulePage,
  ProfilePage,
  BookingReviewPage,
  GuestDetailsPage,
  ManageGuestBookingPage,
  MyAppointmentsPage,
  AppointmentDetailPage,
  DoctorApplicationPage,
  AgendaPage,
  ScheduleBuilderPage,
  OfferingsListPage,
  OfferingEditPage,
  ServicesPage,
  DoctorProfileEditPage,
  DoctorPoliciesPage,
  AddAppointmentPage,
  AdminDashboardPage,
  ApplicationsQueuePage,
  ApplicationReviewPage,
  DoctorsUsersPage,
  ReferenceDataPage,
  ServiceCatalogPage,
  AuditLogPage,
} from '../features/placeholders';

/** Guard: redirects if not logged in or wrong role */
function RequireAuth({ role }: { role?: 'PATIENT' | 'DOCTOR' | 'ADMIN' }) {
  const account = useAuthStore((s) => s.account);
  if (!account) return <Navigate to="/login" replace />;
  if (role && account.role !== role) return <Navigate to="/" replace />;
  return <Outlet />;
}

export const router = createBrowserRouter([
  {
    element: <AppShell />,
    errorElement: <ServerErrorPage />,
    children: [
      // Public
      { path: '/', element: <HomePage /> },
      { path: '/search', element: <SearchResultsPage /> },
      { path: '/doctors/:slug', element: <DoctorPage /> },
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: '/set-password', element: <SetPasswordPage /> },
      { path: '/link/:kind', element: <LinkResultPage /> },
      { path: '/booking/guest', element: <GuestDetailsPage /> },
      { path: '/booking/confirmation', element: <BookingConfirmationPage /> },
      { path: '/manage/:token', element: <ManageGuestBookingPage /> },

      // Patient-only
      {
        element: <RequireAuth role="PATIENT" />,
        children: [
          { path: '/booking/review', element: <BookingReviewPage /> },
          { path: '/appointments', element: <MyAppointmentsPage /> },
          { path: '/appointments/:id', element: <AppointmentDetailPage /> },
          { path: '/appointments/:id/reschedule', element: <ReschedulePage /> },
        ],
      },

      // Doctor-only
      {
        element: <RequireAuth role="DOCTOR" />,
        children: [
          { path: '/apply', element: <DoctorApplicationPage /> },
          { path: '/agenda', element: <AgendaPage /> },
          { path: '/schedule', element: <ScheduleBuilderPage /> },
          { path: '/offerings', element: <OfferingsListPage /> },
          { path: '/offerings/:id/edit', element: <OfferingEditPage /> },
          { path: '/services', element: <ServicesPage /> },
          { path: '/doctor/profile', element: <DoctorProfileEditPage /> },
          { path: '/doctor/policies', element: <DoctorPoliciesPage /> },
          { path: '/agenda/add', element: <AddAppointmentPage /> },
        ],
      },

      // Admin-only
      {
        element: <RequireAuth role="ADMIN" />,
        children: [
          { path: '/admin', element: <AdminDashboardPage /> },
          { path: '/admin/applications', element: <ApplicationsQueuePage /> },
          { path: '/admin/applications/:id', element: <ApplicationReviewPage /> },
          { path: '/admin/accounts', element: <DoctorsUsersPage /> },
          { path: '/admin/reference', element: <ReferenceDataPage /> },
          { path: '/admin/catalog', element: <ServiceCatalogPage /> },
          { path: '/admin/audit', element: <AuditLogPage /> },
        ],
      },

      // Shared auth-required screens
      {
        element: <RequireAuth />,
        children: [
          { path: '/profile', element: <ProfilePage /> },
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
