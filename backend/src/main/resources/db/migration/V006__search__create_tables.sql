-- Sehatii · migration V006 · search: the read model (log 8.5, 17.1, FR-SRC-01 to FR-SRC-10; S5-25).
-- Rebuilt per doctor from practitioner's IF-07 on each practitioner event, and from EV-02/EV-03 for
-- suspension (S5-11 d). The next available slot isn't stored: IF-09 computes it at query time (FR-BKG-12).

CREATE TABLE search.doctor_entry (
  doctor_id               bigint       PRIMARY KEY,
  slug                    varchar(80)  NOT NULL,
  first_name              varchar(60)  NOT NULL,
  family_name             varchar(60)  NOT NULL,
  specialty_code          varchar(40)  NOT NULL,
  photo_version           integer,
  verified                boolean      NOT NULL,
  coverage_agreement      boolean      NOT NULL,
  booking_mode            varchar(16)  NOT NULL CONSTRAINT doctor_entry_mode_ck CHECK (booking_mode IN ('APPOINTMENTS','PHONE_ONLY')),
  public_phone            varchar(16),
  profile_exposure        varchar(16)  NOT NULL CONSTRAINT doctor_entry_exposure_ck CHECK (profile_exposure IN ('MINIMAL','FULL_AT_BOOKING','FULL')),
  location_kind           varchar(10)  NOT NULL CONSTRAINT doctor_entry_location_kind_ck CHECK (location_kind IN ('COMMUNE','VIDEO','HOME_AREA')),
  location_code           varchar(4),
  lowest_price            integer,
  lowest_price_type_name  varchar(60),
  listed                  boolean      NOT NULL,
  refreshed_at            timestamptz  NOT NULL,
  created_at              timestamptz  NOT NULL DEFAULT now(),
  updated_at              timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT doctor_entry_location_ck CHECK ((location_kind = 'VIDEO') = (location_code IS NULL)),
  CONSTRAINT doctor_entry_price_ck CHECK (lowest_price IS NOT NULL OR lowest_price_type_name IS NULL)
);
CREATE UNIQUE INDEX doctor_entry_slug_uq ON search.doctor_entry (slug);
CREATE INDEX doctor_entry_specialty_ix ON search.doctor_entry (specialty_code) WHERE listed;
CREATE INDEX doctor_entry_name_ix ON search.doctor_entry (family_name, first_name, doctor_id) WHERE listed;   -- BR-25 ties
CREATE INDEX doctor_entry_price_ix ON search.doctor_entry (lowest_price) WHERE listed AND lowest_price IS NOT NULL;

CREATE TABLE search.offering_entry (
  offering_id   bigint       PRIMARY KEY,
  doctor_id     bigint       NOT NULL REFERENCES search.doctor_entry (doctor_id) ON DELETE CASCADE,
  type          varchar(8)   NOT NULL CONSTRAINT offering_entry_type_ck CHECK (type IN ('CABINET','CLINIC','VIDEO','HOME')),
  bookable      boolean      NOT NULL,
  wilaya_code   char(2),
  commune_code  char(4),
  lat           numeric(9,6),
  lng           numeric(9,6),
  created_at    timestamptz  NOT NULL DEFAULT now(),
  updated_at    timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX offering_entry_doctor_ix ON search.offering_entry (doctor_id);
CREATE INDEX offering_entry_place_ix ON search.offering_entry (wilaya_code, commune_code);

CREATE TABLE search.offering_coverage_entry (
  offering_id   bigint       NOT NULL REFERENCES search.offering_entry (offering_id) ON DELETE CASCADE,
  wilaya_code   char(2)      NOT NULL,
  commune_code  char(4),
  created_at    timestamptz  NOT NULL DEFAULT now(),
  updated_at    timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT offering_coverage_entry_uq UNIQUE NULLS NOT DISTINCT (offering_id, wilaya_code, commune_code)
);
CREATE INDEX offering_coverage_entry_place_ix ON search.offering_coverage_entry (wilaya_code, commune_code);

CREATE TABLE search.doctor_term (
  doctor_id   bigint       NOT NULL REFERENCES search.doctor_entry (doctor_id) ON DELETE CASCADE,
  kind        varchar(10)  NOT NULL CONSTRAINT doctor_term_kind_ck CHECK (kind IN ('SPECIALTY','SERVICE')),
  code        varchar(40)  NOT NULL,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (doctor_id, kind, code)
);
CREATE INDEX doctor_term_code_ix ON search.doctor_term (kind, code);

CREATE TABLE search.doctor_language (
  doctor_id      bigint       NOT NULL REFERENCES search.doctor_entry (doctor_id) ON DELETE CASCADE,
  language_code  varchar(3)   NOT NULL,
  created_at     timestamptz  NOT NULL DEFAULT now(),
  updated_at     timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (doctor_id, language_code)
);
CREATE INDEX doctor_language_code_ix ON search.doctor_language (language_code);
