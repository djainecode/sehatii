-- Sehatii · migration V004 · practitioner: files, applications, doctor profiles and policies, offerings,
-- coverage areas, windows, days off, consultation types, services, custom labels.
-- log 4.5, 5.1 to 5.5, 6.1 to 6.3, 15.5, 15.7, DL-03, DL-06, BR-10 to BR-12, BR-27, BR-34, BR-37; S5-16, S5-22 A.
-- Reference codes (specialty, wilaya, commune, service, language) are plain codes into directory (log 17.4).

CREATE TABLE practitioner.file_record (
  id               bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  purpose          varchar(24)  NOT NULL CONSTRAINT file_record_purpose_ck CHECK (purpose IN ('APPLICATION_DOCUMENT','DOCTOR_PHOTO')),
  owner_id         bigint       NOT NULL,
  original_name    varchar(200) NOT NULL,
  content_type     varchar(40)  NOT NULL CONSTRAINT file_record_type_ck CHECK (content_type IN ('application/pdf','image/jpeg','image/png','image/webp')),
  size_bytes       integer      NOT NULL CONSTRAINT file_record_size_ck CHECK (size_bytes BETWEEN 1 AND 5242880),
  checksum_sha256  bytea        NOT NULL CONSTRAINT file_record_checksum_ck CHECK (octet_length(checksum_sha256) = 32),
  storage_key      varchar(200),
  removed_at       timestamptz,
  created_at       timestamptz  NOT NULL DEFAULT now(),
  updated_at       timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT file_record_removed_ck CHECK ((removed_at IS NULL) = (storage_key IS NOT NULL)),
  CONSTRAINT file_record_photo_ck CHECK (purpose <> 'DOCTOR_PHOTO' OR (content_type LIKE 'image/%' AND size_bytes <= 2097152))
);
CREATE INDEX file_record_owner_ix ON practitioner.file_record (purpose, owner_id);

CREATE TABLE practitioner.application (
  id                     bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  first_name             varchar(60)  NOT NULL,
  family_name            varchar(60)  NOT NULL,
  email                  varchar(254) NOT NULL,
  phone                  varchar(16)  NOT NULL CONSTRAINT application_phone_ck CHECK (phone ~ '^\+213[5-7][0-9]{8}$'),
  specialty_code         varchar(40)  NOT NULL,
  licence_number         varchar(40)  NOT NULL,
  licence_key            varchar(40)  NOT NULL CONSTRAINT application_licence_key_ck CHECK (licence_key = lower(btrim(licence_number))),
  wilaya_code            char(2)      NOT NULL,
  message                varchar(500),
  status                 varchar(12)  NOT NULL DEFAULT 'SUBMITTED' CONSTRAINT application_status_ck CHECK (status IN ('SUBMITTED','APPROVED','REJECTED','WITHDRAWN')),
  submitted_at           timestamptz  NOT NULL,
  decided_at             timestamptz,
  decided_by_account_id  bigint,
  rejection_reason       varchar(500),
  document_file_id       bigint       NOT NULL REFERENCES practitioner.file_record (id),
  account_id             bigint,
  created_at             timestamptz  NOT NULL DEFAULT now(),
  updated_at             timestamptz  NOT NULL DEFAULT now(),
  version                integer      NOT NULL DEFAULT 0,
  CONSTRAINT application_decision_ck CHECK ((status = 'SUBMITTED') = (decided_at IS NULL AND decided_by_account_id IS NULL)),
  CONSTRAINT application_rejection_ck CHECK ((status = 'REJECTED') = (rejection_reason IS NOT NULL)),
  CONSTRAINT application_account_ck CHECK ((status = 'APPROVED') = (account_id IS NOT NULL))
);
CREATE UNIQUE INDEX application_open_licence_uq ON practitioner.application (licence_key) WHERE status = 'SUBMITTED';  -- FR-DOC-04
CREATE INDEX application_status_ix ON practitioner.application (status, submitted_at);

-- One per approved doctor; the doctor-level policies are columns (S5-22 A). Names are identity's (S5-05).
CREATE TABLE practitioner.doctor_profile (
  id                           bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  account_id                   bigint       NOT NULL,
  application_id               bigint       NOT NULL REFERENCES practitioner.application (id),
  slug                         varchar(80)  NOT NULL CONSTRAINT doctor_profile_slug_ck CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
  specialty_code               varchar(40)  NOT NULL,
  licence_number               varchar(40)  NOT NULL,
  licence_key                  varchar(40)  NOT NULL CONSTRAINT doctor_profile_licence_key_ck CHECK (licence_key = lower(btrim(licence_number))),
  verified_at                  timestamptz  NOT NULL,
  verified_by_account_id       bigint       NOT NULL,
  bio_text                     varchar(1000),
  bio_language                 varchar(2)   CONSTRAINT doctor_profile_bio_language_ck CHECK (bio_language IN ('ar','fr','en')),
  public_phone                 varchar(16)  CONSTRAINT doctor_profile_public_phone_ck CHECK (public_phone ~ '^\+213[0-9]{8,9}$'),
  coverage_agreement           boolean      NOT NULL DEFAULT false,
  photo_file_id                bigint       REFERENCES practitioner.file_record (id),
  photo_version                integer      NOT NULL DEFAULT 0,
  booking_mode                 varchar(16)  NOT NULL CONSTRAINT doctor_profile_mode_ck CHECK (booking_mode IN ('APPOINTMENTS','PHONE_ONLY')),
  minimum_level                varchar(16)  NOT NULL CONSTRAINT doctor_profile_level_ck CHECK (minimum_level IN ('GUEST','REGISTERED')),
  modification_policy          varchar(16)  NOT NULL CONSTRAINT doctor_profile_modification_ck CHECK (modification_policy IN ('FREE','LOCKED')),
  cancellation_window_hours    smallint     NOT NULL CONSTRAINT doctor_profile_window_ck CHECK (cancellation_window_hours IN (2,6,12,24,48)),
  horizon_weeks                smallint     NOT NULL CONSTRAINT doctor_profile_horizon_ck CHECK (horizon_weeks BETWEEN 1 AND 4),
  default_slot_length_minutes  smallint     NOT NULL CONSTRAINT doctor_profile_slot_ck CHECK (default_slot_length_minutes BETWEEN 10 AND 120 AND default_slot_length_minutes % 5 = 0),
  default_price                integer      CONSTRAINT doctor_profile_price_ck CHECK (default_price BETWEEN 0 AND 1000000),
  price_visibility             varchar(8)   NOT NULL CONSTRAINT doctor_profile_price_visibility_ck CHECK (price_visibility IN ('SHOWN','HIDDEN')),
  profile_exposure             varchar(16)  NOT NULL CONSTRAINT doctor_profile_exposure_ck CHECK (profile_exposure IN ('MINIMAL','FULL_AT_BOOKING','FULL')),
  allowed_email                boolean      NOT NULL,
  allowed_sms                  boolean      NOT NULL,
  confirmation_mode            varchar(16)  NOT NULL DEFAULT 'AUTOMATIC' CONSTRAINT doctor_profile_confirmation_ck CHECK (confirmation_mode IN ('AUTOMATIC')),
  extra_details_mode           varchar(16)  NOT NULL DEFAULT 'NONE' CONSTRAINT doctor_profile_extra_details_ck CHECK (extra_details_mode IN ('NONE')),
  specialty_notice_removed     smallint,
  specialty_notice_unlisted    smallint,
  active                       boolean      NOT NULL DEFAULT true,
  created_at                   timestamptz  NOT NULL DEFAULT now(),
  updated_at                   timestamptz  NOT NULL DEFAULT now(),
  version                      integer      NOT NULL DEFAULT 0,
  CONSTRAINT doctor_profile_bio_ck CHECK ((bio_text IS NULL) = (bio_language IS NULL)),
  CONSTRAINT doctor_profile_phone_only_ck CHECK (booking_mode <> 'PHONE_ONLY' OR public_phone IS NOT NULL),
  CONSTRAINT doctor_profile_notice_ck CHECK ((specialty_notice_removed IS NULL) = (specialty_notice_unlisted IS NULL))
);
CREATE UNIQUE INDEX doctor_profile_account_uq ON practitioner.doctor_profile (account_id);
CREATE UNIQUE INDEX doctor_profile_slug_uq ON practitioner.doctor_profile (slug);
CREATE UNIQUE INDEX doctor_profile_licence_uq ON practitioner.doctor_profile (licence_key);   -- FR-DOC-04

CREATE TABLE practitioner.doctor_spoken_language (
  doctor_id      bigint       NOT NULL REFERENCES practitioner.doctor_profile (id),
  language_code  varchar(3)   NOT NULL,
  created_at     timestamptz  NOT NULL DEFAULT now(),
  updated_at     timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (doctor_id, language_code)
);

CREATE TABLE practitioner.offering (
  id                            bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  doctor_id                     bigint        NOT NULL REFERENCES practitioner.doctor_profile (id),
  type                          varchar(8)    NOT NULL CONSTRAINT offering_type_ck CHECK (type IN ('CABINET','CLINIC','VIDEO','HOME')),
  active                        boolean       NOT NULL DEFAULT true,
  address_line                  varchar(200),
  wilaya_code                   char(2),
  commune_code                  char(4),
  lat                           numeric(9,6),
  lng                           numeric(9,6),
  slot_length_override          smallint      CONSTRAINT offering_slot_ck CHECK (slot_length_override BETWEEN 10 AND 120 AND slot_length_override % 5 = 0),
  price_override                integer       CONSTRAINT offering_price_ck CHECK (price_override BETWEEN 0 AND 1000000),
  cancellation_window_override  smallint      CONSTRAINT offering_window_ck CHECK (cancellation_window_override IN (2,6,12,24,48)),
  modification_policy_override  varchar(16)   CONSTRAINT offering_modification_ck CHECK (modification_policy_override IN ('FREE','LOCKED')),
  created_at                    timestamptz   NOT NULL DEFAULT now(),
  updated_at                    timestamptz   NOT NULL DEFAULT now(),
  version                       integer       NOT NULL DEFAULT 0,
  CONSTRAINT offering_doctor_uq UNIQUE (id, doctor_id),                                      -- target of the window's composite FK
  CONSTRAINT offering_location_ck CHECK (
    (type IN ('CABINET','CLINIC')) = (address_line IS NOT NULL AND wilaya_code IS NOT NULL AND commune_code IS NOT NULL AND lat IS NOT NULL AND lng IS NOT NULL)
    AND (type IN ('CABINET','CLINIC') OR (address_line IS NULL AND wilaya_code IS NULL AND commune_code IS NULL AND lat IS NULL AND lng IS NULL))),   -- BR-34
  CONSTRAINT offering_point_ck CHECK (lat IS NULL OR (lat BETWEEN 18 AND 38 AND lng BETWEEN -9 AND 12)),
  CONSTRAINT offering_commune_ck CHECK (commune_code IS NULL OR left(commune_code, 2) = wilaya_code)
);
CREATE UNIQUE INDEX offering_one_per_type_uq ON practitioner.offering (doctor_id, type) WHERE active;   -- FR-OFF-01, CN3-01

CREATE TABLE practitioner.offering_coverage_area (
  id            bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  offering_id   bigint       NOT NULL REFERENCES practitioner.offering (id),
  wilaya_code   char(2)      NOT NULL,
  commune_code  char(4),
  created_at    timestamptz  NOT NULL DEFAULT now(),
  updated_at    timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT coverage_area_commune_ck CHECK (commune_code IS NULL OR left(commune_code, 2) = wilaya_code),
  CONSTRAINT coverage_area_uq UNIQUE NULLS NOT DISTINCT (offering_id, wilaya_code, commune_code)
);

-- Weekly windows on the doctor's one timeline (BR-10, DR-04). The day is ISO 1 to 7 (S5-16 c); times are
-- Algeria local time in 5-minute steps. The exclusion compares minute ranges [start, end) of active windows
-- of the same doctor on the same day; doctor_id is kept equal to the offering's by the composite FK.
CREATE TABLE practitioner.availability_window (
  id           bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  doctor_id    bigint       NOT NULL,
  offering_id  bigint       NOT NULL,
  day_of_week  smallint     NOT NULL CONSTRAINT window_day_ck CHECK (day_of_week BETWEEN 1 AND 7),
  start_time   time(0)      NOT NULL,
  end_time     time(0)      NOT NULL,
  active       boolean      NOT NULL DEFAULT true,
  created_at   timestamptz  NOT NULL DEFAULT now(),
  updated_at   timestamptz  NOT NULL DEFAULT now(),
  version      integer      NOT NULL DEFAULT 0,
  CONSTRAINT window_offering_fk FOREIGN KEY (offering_id, doctor_id) REFERENCES practitioner.offering (id, doctor_id),
  CONSTRAINT window_order_ck CHECK (end_time > start_time),
  CONSTRAINT window_step_ck CHECK (extract(minute FROM start_time)::int % 5 = 0 AND extract(second FROM start_time) = 0
                               AND extract(minute FROM end_time)::int % 5 = 0 AND extract(second FROM end_time) = 0),
  CONSTRAINT window_no_overlap_ex EXCLUDE USING gist (
    doctor_id WITH =,
    day_of_week WITH =,
    int4range((extract(epoch FROM start_time) / 60)::int, (extract(epoch FROM end_time) / 60)::int) WITH &&
  ) WHERE (active)
);
CREATE INDEX window_offering_ix ON practitioner.availability_window (offering_id) WHERE active;

-- Days off, removed rather than deactivated (PM-P5). Overlap refused by the database; touching ranges by the service.
CREATE TABLE practitioner.day_off (
  id          bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  doctor_id   bigint       NOT NULL REFERENCES practitioner.doctor_profile (id),
  from_date   date         NOT NULL,
  to_date     date         NOT NULL,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT day_off_order_ck CHECK (to_date >= from_date),
  CONSTRAINT day_off_no_overlap_ex EXCLUDE USING gist (doctor_id WITH =, daterange(from_date, to_date, '[]') WITH &&)
);

CREATE TABLE practitioner.consultation_type (
  id                bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  doctor_id         bigint       NOT NULL REFERENCES practitioner.doctor_profile (id),
  name              varchar(60)  NOT NULL,
  duration_minutes  smallint     NOT NULL CONSTRAINT consultation_type_duration_ck CHECK (duration_minutes BETWEEN 5 AND 240),
  price             integer      CONSTRAINT consultation_type_price_ck CHECK (price BETWEEN 0 AND 1000000),
  description       varchar(200),
  active            boolean      NOT NULL DEFAULT true,
  created_at        timestamptz  NOT NULL DEFAULT now(),
  updated_at        timestamptz  NOT NULL DEFAULT now(),
  version           integer      NOT NULL DEFAULT 0
);
CREATE INDEX consultation_type_doctor_ix ON practitioner.consultation_type (doctor_id) WHERE active;

CREATE TABLE practitioner.doctor_service (
  doctor_id     bigint       NOT NULL REFERENCES practitioner.doctor_profile (id),
  service_code  varchar(40)  NOT NULL,
  created_at    timestamptz  NOT NULL DEFAULT now(),
  updated_at    timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (doctor_id, service_code)
);
CREATE INDEX doctor_service_code_ix ON practitioner.doctor_service (service_code);   -- ReferenceEntry.usedBy (IF-15)

CREATE TABLE practitioner.custom_label (
  id            bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  doctor_id     bigint       NOT NULL REFERENCES practitioner.doctor_profile (id),
  text          varchar(60)  NOT NULL,
  catalog_code  varchar(40),
  created_at    timestamptz  NOT NULL DEFAULT now(),
  updated_at    timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX custom_label_doctor_ix ON practitioner.custom_label (doctor_id);
