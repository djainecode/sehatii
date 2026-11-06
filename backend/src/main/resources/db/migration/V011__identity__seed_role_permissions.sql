-- Sehatii · migration V011 · identity: permissions as data (DL-10, FR-ACC-08), from the permission matrix
-- of log 3 and permissions 1.7 (v1 rows). The codes are S5-27, DECIDED A (migrations notes 1.3, section 9).
-- ASSISTANT (ST1) gets its rows with its tier. The first admin is created at startup from configuration
-- (FR-ADM-06), not by a migration.

INSERT INTO identity.role_permission (role, permission) VALUES
  ('PATIENT', 'APPOINTMENT_BOOK'),
  ('PATIENT', 'APPOINTMENT_MANAGE_OWN'),
  ('PATIENT', 'PROFILE_EDIT_OWN'),
  ('PATIENT', 'NOTIFICATION_PREFERENCES_OWN'),
  ('DOCTOR',  'PRACTICE_MANAGE'),
  ('DOCTOR',  'AGENDA_VIEW'),
  ('DOCTOR',  'AGENDA_MANAGE'),
  ('DOCTOR',  'APPOINTMENT_MARK'),
  ('DOCTOR',  'PROFILE_EDIT_OWN'),
  ('DOCTOR',  'NOTIFICATION_PREFERENCES_OWN'),
  ('ADMIN',   'APPLICATION_REVIEW'),
  ('ADMIN',   'ACCOUNT_VIEW'),
  ('ADMIN',   'ACCOUNT_SUSPEND'),
  ('ADMIN',   'ADMIN_CREATE'),
  ('ADMIN',   'LOCKED_FIELDS_EDIT'),
  ('ADMIN',   'DOCTOR_CANCEL_ALL'),
  ('ADMIN',   'REFERENCE_DATA_MANAGE'),
  ('ADMIN',   'PLATFORM_SETTINGS_MANAGE'),
  ('ADMIN',   'AUDIT_VIEW'),
  ('ADMIN',   'STATS_VIEW'),
  ('ADMIN',   'SIMULATED_SMS_VIEW'),
  ('ADMIN',   'NOTIFICATION_PREFERENCES_OWN');
