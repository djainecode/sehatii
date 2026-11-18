import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
// Placeholder pages for Developer 2 (patient side) and Developer 3 (doctor/admin)
// These will be replaced by their full implementations.
import { Container, Title, Text, Badge, Stack } from '@mantine/core';
function Placeholder({ id, name }) {
    return (_jsx(Container, { py: "xl", children: _jsxs(Stack, { gap: "sm", children: [_jsx(Badge, { color: "gray", size: "lg", children: id }), _jsx(Title, { order: 2, children: name }), _jsx(Text, { c: "dimmed", children: "This screen is coming soon." })] }) }));
}
// ── Dev 2: Patient side ──────────────────────────────────────────────────────
export function HomePage() {
    return _jsx(Placeholder, { id: "SHR-01", name: "Home & Search" });
}
export function SearchResultsPage() {
    return _jsx(Placeholder, { id: "SHR-02", name: "Search Results" });
}
export function DoctorPage() {
    return _jsx(Placeholder, { id: "SHR-03", name: "Doctor Page & Booking" });
}
export function BookingConfirmationPage() {
    return _jsx(Placeholder, { id: "SHR-04", name: "Booking Confirmation" });
}
export function GuestDetailsPage() {
    return _jsx(Placeholder, { id: "GST-01", name: "Guest Details & OTP" });
}
export function BookingReviewPage() {
    return _jsx(Placeholder, { id: "PAT-01", name: "Booking Review (Patient)" });
}
export function MyAppointmentsPage() {
    return _jsx(Placeholder, { id: "PAT-02", name: "My Appointments" });
}
export function AppointmentDetailPage() {
    return _jsx(Placeholder, { id: "PAT-03", name: "Appointment Detail" });
}
export function ManageGuestBookingPage() {
    return _jsx(Placeholder, { id: "GST-02", name: "Manage Guest Booking" });
}
export function ReschedulePage() {
    return _jsx(Placeholder, { id: "SHR-10", name: "Reschedule" });
}
// ── Dev 3: Doctor side ───────────────────────────────────────────────────────
export function DoctorApplicationPage() {
    return _jsx(Placeholder, { id: "DOC-01", name: "Practitioner Application" });
}
export function AgendaPage() {
    return _jsx(Placeholder, { id: "DOC-02", name: "Agenda (Day & Week)" });
}
export function AddAppointmentPage() {
    return _jsx(Placeholder, { id: "DOC-03", name: "Add Appointment" });
}
export function ScheduleBuilderPage() {
    return _jsx(Placeholder, { id: "DOC-04", name: "Schedule Builder" });
}
export function OfferingsListPage() {
    return _jsx(Placeholder, { id: "DOC-05", name: "Offerings List" });
}
export function OfferingEditPage() {
    return _jsx(Placeholder, { id: "DOC-06", name: "Offering Edit" });
}
export function ServicesPage() {
    return _jsx(Placeholder, { id: "DOC-07", name: "Services & Consultation Types" });
}
export function DoctorPoliciesPage() {
    return _jsx(Placeholder, { id: "DOC-08", name: "Doctor Policies" });
}
export function DoctorProfileEditPage() {
    return _jsx(Placeholder, { id: "DOC-09", name: "Doctor Profile Edit" });
}
// ── Dev 3: Admin side ────────────────────────────────────────────────────────
export function AdminDashboardPage() {
    return _jsx(Placeholder, { id: "ADM-01", name: "Admin Dashboard" });
}
export function ApplicationsQueuePage() {
    return _jsx(Placeholder, { id: "ADM-02", name: "Applications Queue" });
}
export function ApplicationReviewPage() {
    return _jsx(Placeholder, { id: "ADM-03", name: "Application Review" });
}
export function DoctorsUsersPage() {
    return _jsx(Placeholder, { id: "ADM-04", name: "Doctors & Users" });
}
export function ReferenceDataPage() {
    return _jsx(Placeholder, { id: "ADM-05", name: "Reference Data & Settings" });
}
export function ServiceCatalogPage() {
    return _jsx(Placeholder, { id: "ADM-06", name: "Service Catalog" });
}
export function AuditLogPage() {
    return _jsx(Placeholder, { id: "ADM-07", name: "Audit Log" });
}
// ── Shared auth-required ─────────────────────────────────────────────────────
export function ProfilePage() {
    return _jsx(Placeholder, { id: "SHR-11", name: "Profile & Settings" });
}
