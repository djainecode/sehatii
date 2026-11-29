import { lazy, Suspense, type ReactElement } from 'react';
import { Container, Skeleton } from '@mantine/core';
import type { RouteObject } from 'react-router-dom';
import '../shared/styles/patient.css';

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

const page = (el: ReactElement) => (
  <Suspense
    fallback={
      <Container py="xl">
        <Skeleton height={200} />
      </Container>
    }
  >
    {el}
  </Suspense>
);

/** Open to everyone (a guest booking and the guest manage link need no account). */
export const patientPublicRoutes: RouteObject[] = [
  { path: '/', element: page(<HomePage />) },
  { path: '/search', element: page(<SearchPage />) },
  { path: '/doctors/:slug', element: page(<DoctorPage />) },
  { path: '/booking/guest', element: page(<GuestBookingPage />) },
  { path: '/booking/confirmed/:appointmentId', element: page(<ConfirmationPage />) },
  // The guest link is sehatii.app/m#t=<token> (the token never goes in a path).
  { path: '/m', element: page(<GuestGatePage />) },
  { path: '/m/appointments/:id', element: page(<GuestManagePage />) },
  { path: '/m/appointments/:id/reschedule', element: page(<ReschedulePage kind="guest" />) },
];

/** Inside the lead's RequireAuth role="PATIENT". */
export const patientOnlyRoutes: RouteObject[] = [
  { path: '/book/review', element: page(<ReviewPage />) },
  { path: '/appointments', element: page(<MyAppointmentsPage />) },
  { path: '/appointments/:id', element: page(<AppointmentPage />) },
  { path: '/appointments/:id/reschedule', element: page(<ReschedulePage kind="patient" />) },
];
