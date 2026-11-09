-- V014 · shared · Spring Modulith's event publication table (S7-04 A; S5-14; OP-05 check 1, migrations notes 1.3
-- section 8, items 2 and 7; log 9.6). Flyway owns all DDL, so this table comes from our sequence and Modulith's
-- own initializer stays off (spring.modulith.events.jdbc.schema-initialization.enabled=false).
-- The columns and indexes are Spring Modulith 2.1.1's v2 structure for PostgreSQL, read at tag 2.1.1 in
-- spring-modulith-events-jdbc/.../schemas/v2/schema-postgresql.sql, with the schema written out (S5-14: public)
-- and without IF NOT EXISTS, so a second creation fails loudly. No archive table: S5-19 g deletes completed
-- publications (spring.modulith.events.completion-mode=delete).
CREATE TABLE public.event_publication (
  id                      uuid         NOT NULL,
  listener_id             text         NOT NULL,
  event_type              text         NOT NULL,
  serialized_event        text         NOT NULL,
  publication_date        timestamptz  NOT NULL,
  completion_date         timestamptz,
  status                  text,
  completion_attempts     int,
  last_resubmission_date  timestamptz,
  PRIMARY KEY (id)
);
CREATE INDEX event_publication_serialized_event_hash_idx ON public.event_publication USING hash (serialized_event);
CREATE INDEX event_publication_by_completion_date_idx ON public.event_publication (completion_date);
