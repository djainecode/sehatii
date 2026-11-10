-- Sehatii · migration V005 · scheduling: appointments, status history, appointment links, doctor snapshot.
-- log 4.2, 6.3, 6.4, 7.1 to 7.3, 7.8, 15.3, 15.4, DL-04, DL-05, BR-07, BR-13, BR-16 to BR-21, CV-12,
-- DR-03, DR-06 to DR-11; S5-03, S5-06, S5-07, S5-23 b, S5-24; finding 1 of 2a (booked_price).
-- Ids of other modules (doctor, offering, consultation type, patient profile, account) are plain (log 17.4).

CREATE TABLE scheduling.appointment (
  id                          bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  doctor_id                   bigint       NOT NULL,
  offering_id                 bigint       NOT NULL,
  offering_type               varchar(8)   NOT NULL CONSTRAINT appointment_offering_type_ck CHECK (offering_type IN ('CABINET','CLINIC','VIDEO','HOME')),
  consultation_type_id        bigint,
  consultation_type_name      varchar(60),
  duration_minutes            smallint     NOT NULL CONSTRAINT appointment_duration_ck CHECK (duration_minutes BETWEEN 5 AND 240),
  booked_price                integer      CONSTRAINT appointment_price_ck CHECK (booked_price BETWEEN 0 AND 1000000),
  start_at                    timestamptz  NOT NULL,
  end_at                      timestamptz  NOT NULL,
  status                      varchar(24)  NOT NULL CONSTRAINT appointment_status_ck CHECK (status IN (
                                'REQUESTED','HELD','CONFIRMED','CHECKED_IN','COMPLETED','NO_SHOW',
                                'CANCELLED_BY_PATIENT','CANCELLED_BY_DOCTOR','REJECTED','EXPIRED')),        -- BR-16, all ten
  origin                      varchar(16)  NOT NULL CONSTRAINT appointment_origin_ck CHECK (origin IN ('ACCOUNT','GUEST','DOCTOR_ENTERED')),
  patient_profile_id          bigint       NOT NULL,
  patient_account_id          bigint,
  guest_phone                 varchar(16)  CONSTRAINT appointment_guest_phone_ck CHECK (guest_phone ~ '^\+213[5-7][0-9]{8}$'),
  patient_address             varchar(200),
  idempotency_key             uuid         NOT NULL,
  created_by_account_id       bigint,
  confirmed_at                timestamptz,
  attendance_confirmed_at     timestamptz,
  reminder_24h_at             timestamptz,
  reminder_2h_at              timestamptz,
  completed_at                timestamptz,
  no_show_at                  timestamptz,
  cancelled_at                timestamptz,
  cancelled_by                varchar(8)   CONSTRAINT appointment_cancelled_by_ck CHECK (cancelled_by IN ('PATIENT','DOCTOR','ADMIN')),
  cancel_reason_kind          varchar(12)  CONSTRAINT appointment_reason_kind_ck CHECK (cancel_reason_kind IN ('WRITTEN','RESCHEDULED','NONE')),
  cancel_reason               varchar(300),
  cancel_late                 boolean,
  cancel_window_hours         smallint     CONSTRAINT appointment_cancel_window_ck CHECK (cancel_window_hours IN (2,6,12,24,48)),
  replaces_appointment_id     bigint       REFERENCES scheduling.appointment (id),
  replaced_by_appointment_id  bigint       REFERENCES scheduling.appointment (id),
  extra_details               text,
  created_at                  timestamptz  NOT NULL DEFAULT now(),
  updated_at                  timestamptz  NOT NULL DEFAULT now(),
  version                     integer      NOT NULL DEFAULT 0,
  CONSTRAINT appointment_order_ck CHECK (end_at > start_at),                                                          -- DR-07
  CONSTRAINT appointment_length_ck CHECK (end_at = start_at + make_interval(mins => duration_minutes)),
  CONSTRAINT appointment_type_ck CHECK ((consultation_type_id IS NULL) = (consultation_type_name IS NULL)),
  CONSTRAINT appointment_origin_patient_ck CHECK (
        (origin = 'ACCOUNT'        AND patient_account_id IS NOT NULL AND guest_phone IS NULL)
     OR (origin = 'GUEST'          AND patient_account_id IS NULL     AND guest_phone IS NOT NULL)        -- DR-06, DR-08
     OR (origin = 'DOCTOR_ENTERED' AND patient_account_id IS NULL     AND guest_phone IS NULL)),          -- BR-35: no guest phone
  CONSTRAINT appointment_address_ck CHECK ((offering_type = 'HOME') = (patient_address IS NOT NULL)),
  CONSTRAINT appointment_cancel_ck CHECK (
     (status IN ('CANCELLED_BY_PATIENT','CANCELLED_BY_DOCTOR'))
       = (cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL AND cancel_reason_kind IS NOT NULL AND cancel_late IS NOT NULL)),
  CONSTRAINT appointment_cancel_by_ck CHECK (
     status <> 'CANCELLED_BY_PATIENT' OR cancelled_by = 'PATIENT'),
  CONSTRAINT appointment_cancel_doctor_ck CHECK (
     status <> 'CANCELLED_BY_DOCTOR' OR (cancelled_by IN ('DOCTOR','ADMIN') AND cancel_late = false)),        -- BR-17: never late
  CONSTRAINT appointment_late_ck CHECK (cancel_late IS NOT TRUE OR cancel_window_hours IS NOT NULL),          -- DR-10
  CONSTRAINT appointment_reason_ck CHECK ((cancel_reason_kind = 'WRITTEN') = (cancel_reason IS NOT NULL)),
  -- BR-13, DR-03: no two occupying appointments of one doctor overlap. The guarantee; the advisory lock only
  -- makes losers fail cleanly (log 6.4). Ranges are half-open, so back-to-back appointments don't collide.
  CONSTRAINT appointment_no_overlap_ex EXCLUDE USING gist (
    doctor_id WITH =,
    tstzrange(start_at, end_at, '[)') WITH &&
  ) WHERE (status IN ('REQUESTED','HELD','CONFIRMED','CHECKED_IN','COMPLETED','NO_SHOW'))
);
CREATE UNIQUE INDEX appointment_idempotency_uq ON scheduling.appointment (idempotency_key);                           -- CV-12
CREATE UNIQUE INDEX appointment_guest_active_uq ON scheduling.appointment (guest_phone)
  WHERE status IN ('REQUESTED','HELD','CONFIRMED','CHECKED_IN');                                                       -- BR-07, DR-06
CREATE INDEX appointment_doctor_start_ix ON scheduling.appointment (doctor_id, start_at);                             -- agenda, slots
CREATE INDEX appointment_patient_upcoming_ix ON scheduling.appointment (patient_account_id, end_at)
  WHERE status IN ('REQUESTED','HELD','CONFIRMED','CHECKED_IN','NO_SHOW');                                              -- PAT-02 (FR-CAN-07)
CREATE INDEX appointment_reminder_ix ON scheduling.appointment (start_at)
  WHERE status = 'CONFIRMED' AND (reminder_24h_at IS NULL OR reminder_2h_at IS NULL);                                   -- S5-07 job
CREATE INDEX appointment_autocomplete_ix ON scheduling.appointment (end_at)
  WHERE status IN ('CONFIRMED','CHECKED_IN');                                                                           -- auto-completion job (BR-20)

-- Every transition, append-only (X17, BR-21). The code never updates or deletes a row; updated_at exists
-- because BR-30 asks for it on every table (S5-17 A) and equals created_at.
CREATE TABLE scheduling.appointment_status_history (
  id                bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  appointment_id    bigint       NOT NULL REFERENCES scheduling.appointment (id),
  from_status       varchar(24),
  to_status         varchar(24)  NOT NULL,
  actor_kind        varchar(8)   NOT NULL CONSTRAINT history_actor_ck CHECK (actor_kind IN ('PATIENT','GUEST','DOCTOR','ADMIN','SYSTEM')),
  actor_account_id  bigint,
  reason_kind       varchar(12)  CONSTRAINT history_reason_kind_ck CHECK (reason_kind IN ('WRITTEN','RESCHEDULED','NONE')),
  reason            varchar(300),
  late              boolean      NOT NULL DEFAULT false,
  window_hours      smallint,
  at                timestamptz  NOT NULL,
  created_at        timestamptz  NOT NULL DEFAULT now(),
  updated_at        timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT history_status_ck CHECK (to_status IN ('REQUESTED','HELD','CONFIRMED','CHECKED_IN','COMPLETED','NO_SHOW',
                                      'CANCELLED_BY_PATIENT','CANCELLED_BY_DOCTOR','REJECTED','EXPIRED')
                                  AND (from_status IS NULL OR from_status IN ('REQUESTED','HELD','CONFIRMED','CHECKED_IN','COMPLETED','NO_SHOW',
                                      'CANCELLED_BY_PATIENT','CANCELLED_BY_DOCTOR','REJECTED','EXPIRED'))),
  CONSTRAINT history_late_ck CHECK (NOT late OR window_hours IS NOT NULL),
  CONSTRAINT history_actor_account_ck CHECK (actor_kind IN ('GUEST','SYSTEM') OR actor_account_id IS NOT NULL)
);
CREATE INDEX history_appointment_ix ON scheduling.appointment_status_history (appointment_id, at);

-- Manage and attendance tokens, hashed (log 15.4, S5-03, S5-21). Several per appointment (CV-12, S5-02).
-- A manage token doesn't expire (S5-24); an attendance token expires at the start (EP-136).
CREATE TABLE scheduling.appointment_link (
  id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  appointment_id  bigint       NOT NULL REFERENCES scheduling.appointment (id),
  kind            varchar(12)  NOT NULL CONSTRAINT appointment_link_kind_ck CHECK (kind IN ('MANAGE','ATTENDANCE')),
  token_hash      bytea        NOT NULL CONSTRAINT appointment_link_hash_ck CHECK (octet_length(token_hash) = 32),
  expires_at      timestamptz,
  revoked_at      timestamptz,
  created_at      timestamptz  NOT NULL DEFAULT now(),
  updated_at      timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT appointment_link_expiry_ck CHECK ((kind = 'ATTENDANCE') = (expires_at IS NOT NULL))
);
CREATE UNIQUE INDEX appointment_link_hash_uq ON scheduling.appointment_link (token_hash);
CREATE INDEX appointment_link_appointment_ix ON scheduling.appointment_link (appointment_id);

-- Scheduling's replicated facts about a doctor (log 4.10, 17.4, FR-POL-04). Created by EV-09 with the
-- doctor's values at approval (finding 4 of 2a), kept by EV-10 and EV-02/EV-03. Rule L-1 limits what the
-- booking engine may read from it (module map 6.2).
CREATE TABLE scheduling.doctor_snapshot (
  doctor_id          bigint       PRIMARY KEY,
  account_id         bigint       NOT NULL,
  suspended          boolean      NOT NULL DEFAULT false,
  minimum_level      varchar(16)  NOT NULL CONSTRAINT doctor_snapshot_level_ck CHECK (minimum_level IN ('GUEST','REGISTERED')),
  policy_updated_at  timestamptz  NOT NULL,
  created_at         timestamptz  NOT NULL DEFAULT now(),
  updated_at         timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX doctor_snapshot_account_uq ON scheduling.doctor_snapshot (account_id);
