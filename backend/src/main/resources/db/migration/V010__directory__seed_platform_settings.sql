-- Sehatii · migration V010 · directory: platform defaults and limits, lead time, support email.
-- Values from log 5.3 (table of settings), 6.5 (lead time 60, 0 to 240 per RV-15), FR-POL-02, and the
-- contract's EP-043 example (support@sehatii.dz, IN_APP fixed). The admin edits them on ADM-05 (EP-044).

INSERT INTO directory.platform_setting (key, type, value, allowed_values, fixed_values, min_value, max_value) VALUES
  ('BOOKING_MODE',                'TEXT_CHOICE',    '"APPOINTMENTS"',         '["APPOINTMENTS","PHONE_ONLY"]',          NULL,         NULL, NULL),
  ('MINIMUM_PATIENT_LEVEL',       'TEXT_CHOICE',    '"GUEST"',                '["GUEST","REGISTERED"]',                 NULL,         NULL, NULL),
  ('MODIFICATION_POLICY',         'TEXT_CHOICE',    '"FREE"',                 '["FREE","LOCKED"]',                      NULL,         NULL, NULL),
  ('CANCELLATION_WINDOW_HOURS',   'INTEGER_CHOICE', '6',                      '[2,6,12,24,48]',                         NULL,         NULL, NULL),
  ('BOOKING_HORIZON_WEEKS',       'INTEGER_CHOICE', '3',                      '[1,2,3,4]',                              NULL,         NULL, NULL),
  ('DEFAULT_SLOT_LENGTH_MINUTES', 'INTEGER_CHOICE', '20',
     '[10,15,20,25,30,35,40,45,50,55,60,65,70,75,80,85,90,95,100,105,110,115,120]',                                NULL,         NULL, NULL),
  ('PRICE_VISIBILITY',            'TEXT_CHOICE',    '"HIDDEN"',               '["SHOWN","HIDDEN"]',                     NULL,         NULL, NULL),
  ('PROFILE_EXPOSURE',            'TEXT_CHOICE',    '"FULL_AT_BOOKING"',      '["MINIMAL","FULL_AT_BOOKING","FULL"]',   NULL,         NULL, NULL),
  ('ALLOWED_CHANNELS',            'TEXT_SET',       '["IN_APP","EMAIL"]',     '["IN_APP","EMAIL","SMS"]',               '["IN_APP"]', NULL, NULL),
  ('LEAD_TIME_MINUTES',           'INTEGER',        '60',                     NULL,                                     NULL,         0,    240),
  ('SUPPORT_EMAIL',               'EMAIL',          '"support@sehatii.dz"',   NULL,                                     NULL,         NULL, NULL);
