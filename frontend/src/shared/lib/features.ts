/**
 * What the first pass (v1) ships. A feature set to false is deferred: its controls are hidden or read only,
 * and the requests send the stored default (the backend refuses anything else with NOT_ALLOWED, S9-38 A).
 * Turn a flag on when its backend part lands.
 */
export const FEATURES = {
  /** DOC-06: the price, cancellation-window and modification overrides (V1-D) and the slot-length override (depth). */
  offeringOverrides: false,
  /** DOC-07: the doctor's own service labels (depth). */
  customServiceLabels: false,
  /** DOC-09: the photo upload and removal (depth). */
  profilePhoto: false,
  /** DOC-09: the coverage-agreement label (V1-D). */
  coverageAgreement: false,
  /** DOC-08: editing the six policy sections (V1-D); the page reads them only. */
  policyEditing: false,
  /** DOC-08: switching to phone-only mode (V1-D). */
  bookingModeSwitch: false,
  /** DOC-08 as a page and its menu item: none until the doctor's policy editing returns (V1-D). */
  policiesPage: false,
  /** DOC-03: adding a phone or walk-in appointment for a patient (V1-D). */
  manualAppointments: false,
  /** ADM-01: the admin dashboard and its counters (V1-D); an admin lands on the applications queue. */
  adminDashboard: false,
  /** ADM-04: the doctors and users list (V1-D). */
  adminUsers: false,
  /** ADM-05: reference data with its CSV import, and the platform settings (V1-D). */
  adminReferenceData: false,
  /** The service-catalog editing (V1-D). */
  adminServiceCatalog: false,
  /** ADM-07: the audit log viewer (V1-D). */
  adminAuditLog: false,
  /** ADM-03: marking an application withdrawn (depth). */
  applicationWithdrawal: false,
  /** ADM-03: sending the setup link again (depth). */
  setupLinkResend: false,
  /** DOC-04: moving a window to another offering (depth). */
  windowMove: false,
} as const;
