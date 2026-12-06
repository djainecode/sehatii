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
} as const;
