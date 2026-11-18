import { jsx as _jsx } from "react/jsx-runtime";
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
import { HomePage, SearchResultsPage, DoctorPage, BookingConfirmationPage, ReschedulePage, ProfilePage, BookingReviewPage, GuestDetailsPage, ManageGuestBookingPage, MyAppointmentsPage, AppointmentDetailPage, DoctorApplicationPage, AgendaPage, ScheduleBuilderPage, OfferingsListPage, OfferingEditPage, ServicesPage, DoctorProfileEditPage, DoctorPoliciesPage, AddAppointmentPage, AdminDashboardPage, ApplicationsQueuePage, ApplicationReviewPage, DoctorsUsersPage, ReferenceDataPage, ServiceCatalogPage, AuditLogPage, } from '../features/placeholders';
/** Guard: redirects if not logged in or wrong role */
function RequireAuth({ role }) {
    const account = useAuthStore((s) => s.account);
    if (!account)
        return _jsx(Navigate, { to: "/login", replace: true });
    if (role && account.role !== role)
        return _jsx(Navigate, { to: "/", replace: true });
    return _jsx(Outlet, {});
}
export const router = createBrowserRouter([
    {
        element: _jsx(AppShell, {}),
        errorElement: _jsx(ServerErrorPage, {}),
        children: [
            // Public
            { path: '/', element: _jsx(HomePage, {}) },
            { path: '/search', element: _jsx(SearchResultsPage, {}) },
            { path: '/doctors/:slug', element: _jsx(DoctorPage, {}) },
            { path: '/login', element: _jsx(LoginPage, {}) },
            { path: '/register', element: _jsx(RegisterPage, {}) },
            { path: '/forgot-password', element: _jsx(ForgotPasswordPage, {}) },
            { path: '/set-password', element: _jsx(SetPasswordPage, {}) },
            { path: '/link/:kind', element: _jsx(LinkResultPage, {}) },
            { path: '/booking/guest', element: _jsx(GuestDetailsPage, {}) },
            { path: '/booking/confirmation', element: _jsx(BookingConfirmationPage, {}) },
            { path: '/manage/:token', element: _jsx(ManageGuestBookingPage, {}) },
            // Patient-only
            {
                element: _jsx(RequireAuth, { role: "PATIENT" }),
                children: [
                    { path: '/booking/review', element: _jsx(BookingReviewPage, {}) },
                    { path: '/appointments', element: _jsx(MyAppointmentsPage, {}) },
                    { path: '/appointments/:id', element: _jsx(AppointmentDetailPage, {}) },
                    { path: '/appointments/:id/reschedule', element: _jsx(ReschedulePage, {}) },
                ],
            },
            // Doctor-only
            {
                element: _jsx(RequireAuth, { role: "DOCTOR" }),
                children: [
                    { path: '/apply', element: _jsx(DoctorApplicationPage, {}) },
                    { path: '/agenda', element: _jsx(AgendaPage, {}) },
                    { path: '/schedule', element: _jsx(ScheduleBuilderPage, {}) },
                    { path: '/offerings', element: _jsx(OfferingsListPage, {}) },
                    { path: '/offerings/:id/edit', element: _jsx(OfferingEditPage, {}) },
                    { path: '/services', element: _jsx(ServicesPage, {}) },
                    { path: '/doctor/profile', element: _jsx(DoctorProfileEditPage, {}) },
                    { path: '/doctor/policies', element: _jsx(DoctorPoliciesPage, {}) },
                    { path: '/agenda/add', element: _jsx(AddAppointmentPage, {}) },
                ],
            },
            // Admin-only
            {
                element: _jsx(RequireAuth, { role: "ADMIN" }),
                children: [
                    { path: '/admin', element: _jsx(AdminDashboardPage, {}) },
                    { path: '/admin/applications', element: _jsx(ApplicationsQueuePage, {}) },
                    { path: '/admin/applications/:id', element: _jsx(ApplicationReviewPage, {}) },
                    { path: '/admin/accounts', element: _jsx(DoctorsUsersPage, {}) },
                    { path: '/admin/reference', element: _jsx(ReferenceDataPage, {}) },
                    { path: '/admin/catalog', element: _jsx(ServiceCatalogPage, {}) },
                    { path: '/admin/audit', element: _jsx(AuditLogPage, {}) },
                ],
            },
            // Shared auth-required screens
            {
                element: _jsx(RequireAuth, {}),
                children: [
                    { path: '/profile', element: _jsx(ProfilePage, {}) },
                ],
            },
            // 404
            { path: '*', element: _jsx(NotFoundPage, {}) },
        ],
    },
]);
export function AppRouter() {
    return _jsx(RouterProvider, { router: router });
}
