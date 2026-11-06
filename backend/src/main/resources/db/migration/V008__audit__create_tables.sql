-- Sehatii · migration V008 · audit: the append-only audit log (log 11.3, FR-AUD-01, FR-AUD-02, RV-16).
-- The caller gives the actor's id, email and role (IF-16, finding 2 of delivery 1), so audit depends on no
-- module. Action codes are S5-18's list, a code constant (EP-163), so the column has no CHECK: a code the
-- screen doesn't know is shown as is (RV-16). The summary is English, carries no contact data or tokens
-- (S5-11 f) and includes a cancellation or suspension reason, cut to fit (finding 3 of 2a). Kept 12 months (BR-31).

CREATE TABLE audit.audit_entry (
  id                bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  at                timestamptz  NOT NULL,
  actor_account_id  bigint,
  actor_email       varchar(254),
  actor_role        varchar(16)  CONSTRAINT audit_entry_role_ck CHECK (actor_role IN ('PATIENT','DOCTOR','ADMIN')),
  action            varchar(60)  NOT NULL CONSTRAINT audit_entry_action_ck CHECK (action ~ '^[A-Z][A-Z0-9_]*$'),
  entity_type       varchar(40)  NOT NULL,
  entity_id         varchar(40),
  summary           varchar(500) NOT NULL,
  ip                varchar(45),
  created_at        timestamptz  NOT NULL DEFAULT now(),
  updated_at        timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT audit_entry_role_pair_ck CHECK (actor_account_id IS NULL OR actor_role IS NOT NULL)
);
CREATE INDEX audit_entry_at_ix ON audit.audit_entry (at DESC);
CREATE INDEX audit_entry_action_ix ON audit.audit_entry (action, at DESC);
CREATE INDEX audit_entry_actor_ix ON audit.audit_entry (lower(actor_email), at DESC);
