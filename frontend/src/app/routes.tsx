import { lazy, Suspense, type ReactElement } from 'react';
import { Container, Skeleton, Text } from '@mantine/core';
import { createBrowserRouter, Navigate, useSearchParams } from 'react-router-dom';
import { AppFrame } from './AppFrame';
import { RequirePatient } from './guards';
import { NotFoundPage } from '../shared/ui/SystemPages';
import { LoginPage } from '../features/auth/pages/LoginPage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { SetPasswordPage } from '../features/auth/pages/SetPasswordPage';
import { LinkResultPage } from '../features/auth/pages/LinkResultPage';
import { SimulatedSmsPage } from '../features/notifications/pages/SimulatedSmsPage';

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

// Placeholders for screens other developers own (the lead's shell has the real ones).
function Placeholder({ name }: { name: string }) {
  const [sp] = useSearchParams();
  return (
    <Container py="xl">
      <Text>{name}</Text>
      {sp.get('returnTo') && <Text size="sm" c="dimmed">returnTo: {sp.get('returnTo')}</Text>}
    </Container>
  );
}

const lazyEl = (el: ReactElement) => (
  <Suspense fallback={<Container py="xl"><Skeleton height={200} /></Container>}>{el}</Suspense>
);

export const router = createBrowserRouter([
  {
    element: <AppFrame />,
    children: [
      { path: '/', element: lazyEl(<HomePage />) },
      { path: '/search', element: lazyEl(<SearchPage />) },
      { path: '/doctors/:slug', element: lazyEl(<DoctorPage />) },
      { path: '/book/guest', element: lazyEl(<GuestBookingPage />) },
      { path: '/book/review', element: lazyEl(<ReviewPage />) },
      { path: '/booking/confirmed/:appointmentId', element: lazyEl(<ConfirmationPage />) },
      { path: '/appointments', element: lazyEl(<RequirePatient><MyAppointmentsPage /></RequirePatient>) },
      { path: '/appointments/:id', element: lazyEl(<RequirePatient><AppointmentPage /></RequirePatient>) },
      { path: '/appointments/:id/reschedule', element: lazyEl(<RequirePatient><ReschedulePage kind="patient" /></RequirePatient>) },
      { path: '/m', element: lazyEl(<GuestGatePage />) },
      { path: '/m/appointments/:id', element: lazyEl(<GuestManagePage />) },
      { path: '/m/appointments/:id/reschedule', element: lazyEl(<ReschedulePage kind="guest" />) },
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: '/setup', element: <SetPasswordPage /> },
      { path: '/reset-password', element: <SetPasswordPage /> },
      { path: '/verify-email', element: <LinkResultPage /> },
      ...(import.meta.env.DEV
  ? [{ path: '/dev/sms', element: <SimulatedSmsPage /> }]
  : []),
      { path: '/practitioners/apply', element: <Placeholder name="DOC-01 (developer 3)" /> },
      { path: '/home', element: <Navigate to="/" replace /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]);
