// Placeholder pages for Developer 2 (patient side) and Developer 3 (doctor/admin)
// These will be replaced by their full implementations.

import { Container, Title, Text, Badge, Stack } from '@mantine/core';

function Placeholder({ id, name }: { id: string; name: string }) {
  return (
    <Container py="xl">
      <Stack gap="sm">
        <Badge color="gray" size="lg">{id}</Badge>
        <Title order={2}>{name}</Title>
        <Text c="dimmed">This screen is coming soon.</Text>
      </Stack>
    </Container>
  );
}

// ── Dev 2: Patient side ──────────────────────────────────────────────────────

export function HomePage() {
  return <Placeholder id="SHR-01" name="Home & Search" />;
}

export function SearchResultsPage() {
  return <Placeholder id="SHR-02" name="Search Results" />;
}

export function DoctorPage() {
  return <Placeholder id="SHR-03" name="Doctor Page & Booking" />;
}

export function BookingConfirmationPage() {
  return <Placeholder id="SHR-04" name="Booking Confirmation" />;
}

export function GuestDetailsPage() {
  return <Placeholder id="GST-01" name="Guest Details & OTP" />;
}

export function BookingReviewPage() {
  return <Placeholder id="PAT-01" name="Booking Review (Patient)" />;
}

export function MyAppointmentsPage() {
  return <Placeholder id="PAT-02" name="My Appointments" />;
}

export function AppointmentDetailPage() {
  return <Placeholder id="PAT-03" name="Appointment Detail" />;
}

export function ManageGuestBookingPage() {
  return <Placeholder id="GST-02" name="Manage Guest Booking" />;
}

export function ReschedulePage() {
  return <Placeholder id="SHR-10" name="Reschedule" />;
}

// ── Dev 3: Doctor side ───────────────────────────────────────────────────────

export function DoctorApplicationPage() {
  return <Placeholder id="DOC-01" name="Practitioner Application" />;
}

export function AgendaPage() {
  return <Placeholder id="DOC-02" name="Agenda (Day & Week)" />;
}

export function AddAppointmentPage() {
  return <Placeholder id="DOC-03" name="Add Appointment" />;
}

export function ScheduleBuilderPage() {
  return <Placeholder id="DOC-04" name="Schedule Builder" />;
}

export function OfferingsListPage() {
  return <Placeholder id="DOC-05" name="Offerings List" />;
}

export function OfferingEditPage() {
  return <Placeholder id="DOC-06" name="Offering Edit" />;
}

export function ServicesPage() {
  return <Placeholder id="DOC-07" name="Services & Consultation Types" />;
}

export function DoctorPoliciesPage() {
  return <Placeholder id="DOC-08" name="Doctor Policies" />;
}

export function DoctorProfileEditPage() {
  return <Placeholder id="DOC-09" name="Doctor Profile Edit" />;
}

// ── Dev 3: Admin side ────────────────────────────────────────────────────────

export function AdminDashboardPage() {
  return <Placeholder id="ADM-01" name="Admin Dashboard" />;
}

export function ApplicationsQueuePage() {
  return <Placeholder id="ADM-02" name="Applications Queue" />;
}

export function ApplicationReviewPage() {
  return <Placeholder id="ADM-03" name="Application Review" />;
}

export function DoctorsUsersPage() {
  return <Placeholder id="ADM-04" name="Doctors & Users" />;
}

export function ReferenceDataPage() {
  return <Placeholder id="ADM-05" name="Reference Data & Settings" />;
}

export function ServiceCatalogPage() {
  return <Placeholder id="ADM-06" name="Service Catalog" />;
}

export function AuditLogPage() {
  return <Placeholder id="ADM-07" name="Audit Log" />;
}

// ── Shared auth-required ─────────────────────────────────────────────────────

export function ProfilePage() {
  return <Placeholder id="SHR-11" name="Profile & Settings" />;
}
