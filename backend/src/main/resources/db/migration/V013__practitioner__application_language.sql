-- Sehatii · migration V013 · practitioner: the applicant's language, from EP-050's Accept-Language, for the
-- rejection email (S5-43 A). Nullable only for rows written before it; the service always sets it, and a null
-- falls back to English like every template.
ALTER TABLE practitioner.application
  ADD COLUMN language varchar(2) CONSTRAINT application_language_ck CHECK (language IN ('ar','fr','en'));
