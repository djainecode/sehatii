-- Sehatii · migration V002 · directory: reference data, translations, synonyms, platform settings
-- log 5.2, 14.2, FR-REF-01 to FR-REF-05, FR-SRC-09, DL-06; S5-15 A (one label table, one synonym table).

-- FR-SRC-09: one normalization for search terms, used by the generated column below and by the
-- suggestion query, so the stored key and the typed text are normalized the same way.
-- Lower case, accents removed (unaccent with its dictionary named, so the function can be IMMUTABLE),
-- Arabic diacritics and tatweel removed, alef, ya and ta marbuta variants folded.
CREATE FUNCTION directory.normalize_term(t text) RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT AS $$
  SELECT translate(
           regexp_replace(lower(public.unaccent('public.unaccent'::regdictionary, t)), '[ًٌٍَُِّْـ]', '', 'g'),
           'أإآٱىة', 'اااايه')
$$;

CREATE TABLE directory.wilaya (
  code        char(2)      PRIMARY KEY CONSTRAINT wilaya_code_ck CHECK (code ~ '^[0-9]{2}$'),
  centre_lat  numeric(9,6),
  centre_lng  numeric(9,6),
  active      boolean      NOT NULL DEFAULT true,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT wilaya_centre_ck CHECK ((centre_lat IS NULL) = (centre_lng IS NULL)
     AND (centre_lat IS NULL OR (centre_lat BETWEEN 18 AND 38 AND centre_lng BETWEEN -9 AND 12)))
);

CREATE TABLE directory.commune (
  code         char(4)      PRIMARY KEY CONSTRAINT commune_code_ck CHECK (code ~ '^[0-9]{4}$'),
  wilaya_code  char(2)      NOT NULL REFERENCES directory.wilaya (code),
  centre_lat   numeric(9,6),
  centre_lng   numeric(9,6),
  active       boolean      NOT NULL DEFAULT true,
  created_at   timestamptz  NOT NULL DEFAULT now(),
  updated_at   timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT commune_in_wilaya_ck CHECK (left(code, 2) = wilaya_code),
  CONSTRAINT commune_centre_ck CHECK ((centre_lat IS NULL) = (centre_lng IS NULL)
     AND (centre_lat IS NULL OR (centre_lat BETWEEN 18 AND 38 AND centre_lng BETWEEN -9 AND 12)))
);
CREATE INDEX commune_wilaya_ix ON directory.commune (wilaya_code);

CREATE TABLE directory.specialty (
  code        varchar(40)  PRIMARY KEY CONSTRAINT specialty_code_ck CHECK (code ~ '^[A-Z0-9][A-Z0-9-]{0,39}$'),
  active      boolean      NOT NULL DEFAULT true,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE directory.service (
  code            varchar(40)  PRIMARY KEY CONSTRAINT service_code_ck CHECK (code ~ '^[A-Z0-9][A-Z0-9-]{0,39}$'),
  specialty_code  varchar(40)  NOT NULL REFERENCES directory.specialty (code),
  active          boolean      NOT NULL DEFAULT true,
  created_at      timestamptz  NOT NULL DEFAULT now(),
  updated_at      timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX service_specialty_ix ON directory.service (specialty_code);

CREATE TABLE directory.spoken_language (
  code        varchar(3)   PRIMARY KEY CONSTRAINT spoken_language_code_ck CHECK (code ~ '^[a-z]{2,3}$'),
  active      boolean      NOT NULL DEFAULT true,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now()
);

-- One translations table keyed by kind, code and language (log 14.2). No FK to the entry: the kind
-- decides the table, so the import service checks the entry exists (S5-15 A). English is required
-- per entry (MISSING_ENGLISH_LABEL); Arabic and French are optional, English is the fallback (FR-REF-02).
CREATE TABLE directory.reference_label (
  kind        varchar(12)  NOT NULL CONSTRAINT reference_label_kind_ck CHECK (kind IN ('WILAYA','COMMUNE','SPECIALTY','SERVICE','LANGUAGE')),
  code        varchar(40)  NOT NULL,
  language    varchar(2)   NOT NULL CONSTRAINT reference_label_language_ck CHECK (language IN ('en','ar','fr')),
  label       varchar(100) NOT NULL CONSTRAINT reference_label_label_ck CHECK (length(btrim(label)) > 0),
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (kind, code, language)
);

CREATE TABLE directory.reference_synonym (
  kind        varchar(12)  NOT NULL CONSTRAINT reference_synonym_kind_ck CHECK (kind IN ('SPECIALTY','SERVICE')),
  code        varchar(40)  NOT NULL,
  language    varchar(2)   NOT NULL CONSTRAINT reference_synonym_language_ck CHECK (language IN ('en','ar','fr')),
  term        varchar(50)  NOT NULL CONSTRAINT reference_synonym_term_ck CHECK (length(btrim(term)) > 0 AND position('|' in term) = 0),
  term_key    varchar(50)  NOT NULL GENERATED ALWAYS AS (directory.normalize_term(term)) STORED,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (kind, code, language, term)
);
CREATE INDEX reference_synonym_key_trgm_ix ON directory.reference_synonym USING gin (term_key public.gin_trgm_ops);

-- Platform defaults and limits, lead time, support email (DL-06, log 5.3, 6.5, FR-POL-02, RV-15).
-- modelValues is a code constant per key, not a column (contract-fit 1.0).
CREATE TABLE directory.platform_setting (
  key                    varchar(40)  PRIMARY KEY CONSTRAINT platform_setting_key_ck CHECK (key IN (
                           'BOOKING_MODE','MINIMUM_PATIENT_LEVEL','MODIFICATION_POLICY','CANCELLATION_WINDOW_HOURS',
                           'BOOKING_HORIZON_WEEKS','DEFAULT_SLOT_LENGTH_MINUTES','PRICE_VISIBILITY','PROFILE_EXPOSURE',
                           'ALLOWED_CHANNELS','LEAD_TIME_MINUTES','SUPPORT_EMAIL')),
  type                   varchar(16)  NOT NULL CONSTRAINT platform_setting_type_ck CHECK (type IN ('INTEGER','INTEGER_CHOICE','TEXT_CHOICE','TEXT_SET','EMAIL')),
  value                  jsonb        NOT NULL,
  allowed_values         jsonb,
  fixed_values           jsonb,
  min_value              integer,
  max_value              integer,
  updated_by_account_id  bigint,
  created_at             timestamptz  NOT NULL DEFAULT now(),
  updated_at             timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT platform_setting_range_ck CHECK ((type = 'INTEGER') = (min_value IS NOT NULL AND max_value IS NOT NULL)),
  CONSTRAINT platform_setting_allowed_ck CHECK ((type IN ('INTEGER_CHOICE','TEXT_CHOICE','TEXT_SET')) = (allowed_values IS NOT NULL))
);
