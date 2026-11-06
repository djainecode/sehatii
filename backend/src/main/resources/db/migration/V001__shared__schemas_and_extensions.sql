-- Sehatii · migration V001 · migrations 1.0 (step 5, delivery 2b)
-- One schema per module (log 17.4 (a), TC-04). Extensions once, in public (S5-14).
-- btree_gist, pg_trgm and unaccent are trusted extensions (PostgreSQL 13+): the database owner can create them.

CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA public;
CREATE EXTENSION IF NOT EXISTS pg_trgm    WITH SCHEMA public;
CREATE EXTENSION IF NOT EXISTS unaccent   WITH SCHEMA public;

CREATE SCHEMA IF NOT EXISTS directory;
CREATE SCHEMA IF NOT EXISTS identity;
CREATE SCHEMA IF NOT EXISTS practitioner;
CREATE SCHEMA IF NOT EXISTS scheduling;
CREATE SCHEMA IF NOT EXISTS search;
CREATE SCHEMA IF NOT EXISTS notification;
CREATE SCHEMA IF NOT EXISTS audit;
