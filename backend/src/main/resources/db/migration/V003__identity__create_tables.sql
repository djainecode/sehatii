-- Sehatii · migration V003 · identity: accounts, permissions, channel preferences, patient profiles,
-- refresh tokens, OTP challenges and proofs, account links.
-- log 4.1 to 4.8, 4.10, 15.2 to 15.4, DL-10, BR-02 to BR-07, CV-11; S5-06, S5-21, S5-23 a, S5-26 B.
-- Phones are E.164 (BR-03); tokens and handles are SHA-256 (32 bytes), OTP codes HMAC-SHA-256 (S5-21).

CREATE TABLE identity.account (
  id                       bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  role                     varchar(16)  NOT NULL CONSTRAINT account_role_ck CHECK (role IN ('PATIENT','DOCTOR','ADMIN')),
  email                    varchar(254) NOT NULL,
  email_verified_at        timestamptz,
  phone                    varchar(16)  CONSTRAINT account_phone_ck CHECK (phone ~ '^\+213[5-7][0-9]{8}$'),
  password_hash            varchar(100),
  first_name               varchar(60),
  family_name              varchar(60),
  birth_date               date,
  language                 varchar(2)   NOT NULL CONSTRAINT account_language_ck CHECK (language IN ('ar','fr','en')),
  status                   varchar(16)  NOT NULL DEFAULT 'ACTIVE' CONSTRAINT account_status_ck CHECK (status IN ('ACTIVE','SUSPENDED')),
  suspended_at             timestamptz,
  suspended_by_account_id  bigint       REFERENCES identity.account (id),
  suspension_reason        varchar(300),
  setup_completed_at       timestamptz,
  last_login_at            timestamptz,
  created_at               timestamptz  NOT NULL DEFAULT now(),
  updated_at               timestamptz  NOT NULL DEFAULT now(),
  version                  integer      NOT NULL DEFAULT 0,
  CONSTRAINT account_suspension_ck CHECK ((status = 'SUSPENDED') =
     (suspended_at IS NOT NULL AND suspended_by_account_id IS NOT NULL AND suspension_reason IS NOT NULL)),
  CONSTRAINT account_names_ck CHECK (role = 'ADMIN' OR (first_name IS NOT NULL AND family_name IS NOT NULL)),
  CONSTRAINT account_phone_role_ck CHECK (role = 'ADMIN' OR phone IS NOT NULL),
  CONSTRAINT account_password_ck CHECK (password_hash IS NOT NULL OR setup_completed_at IS NULL),
  CONSTRAINT account_birth_date_ck CHECK (birth_date IS NULL OR role = 'PATIENT')
);
CREATE UNIQUE INDEX account_email_uq ON identity.account (lower(email));                    -- BR-02
CREATE UNIQUE INDEX account_phone_uq ON identity.account (phone) WHERE phone IS NOT NULL;    -- BR-02
CREATE INDEX account_role_status_ix ON identity.account (role, status);                      -- EP-150, EP-154

-- Permissions as data (DL-10, FR-ACC-08); seeded by V010.
CREATE TABLE identity.role_permission (
  role        varchar(16)  NOT NULL CONSTRAINT role_permission_role_ck CHECK (role IN ('PATIENT','DOCTOR','ADMIN')),
  permission  varchar(60)  NOT NULL CONSTRAINT role_permission_code_ck CHECK (permission ~ '^[A-Z][A-Z0-9_]*$'),
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now(),
  PRIMARY KEY (role, permission)
);

-- An account's own email and SMS choices (S4-18; owner identity by S5-26 B, CN6-06).
CREATE TABLE identity.channel_preference (
  account_id     bigint       PRIMARY KEY REFERENCES identity.account (id),
  email_enabled  boolean      NOT NULL DEFAULT true,
  sms_enabled    boolean      NOT NULL DEFAULT true,
  created_at     timestamptz  NOT NULL DEFAULT now(),
  updated_at     timestamptz  NOT NULL DEFAULT now()
);

-- The person an appointment is for (log 4.3, 15.2, FR-IDL-02, FR-IDL-03, S5-06, S5-23 a).
-- Every profile stores the two names; an OWN profile copies the account's (EP-014 updates both in one
-- transaction) and has no phone or email of its own.
CREATE TABLE identity.patient_profile (
  id                    bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  kind                  varchar(16)  NOT NULL CONSTRAINT patient_profile_kind_ck CHECK (kind IN ('OWN','GUEST','DOCTOR_ENTERED')),
  account_id            bigint       REFERENCES identity.account (id),
  first_name            varchar(60)  NOT NULL,
  family_name           varchar(60)  NOT NULL,
  phone                 varchar(16)  CONSTRAINT patient_profile_phone_ck CHECK (phone ~ '^\+213[5-7][0-9]{8}$'),
  email                 varchar(254),
  birth_date            date,
  language              varchar(2)   CONSTRAINT patient_profile_language_ck CHECK (language IN ('ar','fr','en')),
  entered_by_doctor_id  bigint,
  created_at            timestamptz  NOT NULL DEFAULT now(),
  updated_at            timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT patient_profile_own_ck CHECK (kind <> 'OWN'
     OR (account_id IS NOT NULL AND phone IS NULL AND email IS NULL AND entered_by_doctor_id IS NULL)),
  CONSTRAINT patient_profile_guest_ck CHECK (kind <> 'GUEST'
     OR (account_id IS NULL AND phone IS NOT NULL AND language IS NOT NULL AND entered_by_doctor_id IS NULL)),
  CONSTRAINT patient_profile_entered_ck CHECK (kind <> 'DOCTOR_ENTERED'
     OR (account_id IS NULL AND entered_by_doctor_id IS NOT NULL))
);
CREATE UNIQUE INDEX patient_profile_own_uq ON identity.patient_profile (account_id) WHERE kind = 'OWN';  -- FR-ACC-12

-- Rotating refresh tokens, stored hashed (BR-06). family_id and replaced_by_id serve the reuse check
-- that delivery 4's refresh sequence (two tabs, CV-10.2) settles.
CREATE TABLE identity.refresh_token (
  id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  account_id      bigint       NOT NULL REFERENCES identity.account (id),
  token_hash      bytea        NOT NULL CONSTRAINT refresh_token_hash_ck CHECK (octet_length(token_hash) = 32),
  family_id       uuid         NOT NULL,
  expires_at      timestamptz  NOT NULL,
  rotated_at      timestamptz,
  replaced_by_id  bigint       REFERENCES identity.refresh_token (id),
  revoked_at      timestamptz,
  created_at      timestamptz  NOT NULL DEFAULT now(),
  updated_at      timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX refresh_token_hash_uq ON identity.refresh_token (token_hash);
CREATE INDEX refresh_token_account_live_ix ON identity.refresh_token (account_id) WHERE revoked_at IS NULL;
CREATE INDEX refresh_token_family_ix ON identity.refresh_token (family_id);

-- OTP challenges (BR-04, CV-11). challengeId is a random handle; only its hash is stored.
CREATE TABLE identity.otp_challenge (
  id                      bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  challenge_hash          bytea        NOT NULL CONSTRAINT otp_challenge_hash_ck CHECK (octet_length(challenge_hash) = 32),
  purpose                 varchar(20)  NOT NULL CONSTRAINT otp_challenge_purpose_ck CHECK (purpose IN ('REGISTRATION','GUEST_BOOKING','GUEST_MANAGE')),
  phone                   varchar(16)  NOT NULL CONSTRAINT otp_challenge_phone_ck CHECK (phone ~ '^\+213[5-7][0-9]{8}$'),
  code_hash               bytea        NOT NULL CONSTRAINT otp_challenge_code_ck CHECK (octet_length(code_hash) = 32),
  expires_at              timestamptz  NOT NULL,
  resend_available_at     timestamptz  NOT NULL,
  attempts                smallint     NOT NULL DEFAULT 0 CONSTRAINT otp_challenge_attempts_ck CHECK (attempts BETWEEN 0 AND 3),
  state                   varchar(16)  NOT NULL DEFAULT 'OPEN' CONSTRAINT otp_challenge_state_ck CHECK (state IN ('OPEN','VERIFIED','DEAD','SUPERSEDED')),
  context_appointment_id  bigint,
  registration_payload    jsonb,
  created_at              timestamptz  NOT NULL DEFAULT now(),
  updated_at              timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT otp_challenge_context_ck CHECK ((purpose = 'GUEST_MANAGE') = (context_appointment_id IS NOT NULL)),
  CONSTRAINT otp_challenge_payload_ck CHECK ((purpose = 'REGISTRATION') = (registration_payload IS NOT NULL))
);
CREATE UNIQUE INDEX otp_challenge_hash_uq ON identity.otp_challenge (challenge_hash);
CREATE INDEX otp_challenge_phone_ix ON identity.otp_challenge (phone, created_at);    -- 5 per hour per number

-- The guest booking proof: 10 minutes, single use, consumed only by a successful booking (CV-11, CN4-04).
CREATE TABLE identity.otp_proof (
  id                          bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  proof_hash                  bytea        NOT NULL CONSTRAINT otp_proof_hash_ck CHECK (octet_length(proof_hash) = 32),
  phone                       varchar(16)  NOT NULL CONSTRAINT otp_proof_phone_ck CHECK (phone ~ '^\+213[5-7][0-9]{8}$'),
  expires_at                  timestamptz  NOT NULL,
  consumed_at                 timestamptz,
  consumed_by_appointment_id  bigint,
  created_at                  timestamptz  NOT NULL DEFAULT now(),
  updated_at                  timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT otp_proof_consumed_ck CHECK ((consumed_at IS NULL) = (consumed_by_appointment_id IS NULL))
);
CREATE UNIQUE INDEX otp_proof_hash_uq ON identity.otp_proof (proof_hash);

-- Password-reset, setup and email-verification links (BR-05, BR-06). The token hash is set when
-- notification mints the token at send time (S5-02 B); issued_at is SetupLinkStatus.sentAt.
CREATE TABLE identity.account_link (
  id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  account_id      bigint       NOT NULL REFERENCES identity.account (id),
  kind            varchar(20)  NOT NULL CONSTRAINT account_link_kind_ck CHECK (kind IN ('PASSWORD_RESET','ACCOUNT_SETUP','EMAIL_VERIFICATION')),
  token_hash      bytea        CONSTRAINT account_link_hash_ck CHECK (token_hash IS NULL OR octet_length(token_hash) = 32),
  issued_at       timestamptz  NOT NULL,
  expires_at      timestamptz  NOT NULL,
  used_at         timestamptz,
  invalidated_at  timestamptz,
  created_at      timestamptz  NOT NULL DEFAULT now(),
  updated_at      timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT account_link_expiry_ck CHECK (expires_at > issued_at)
);
CREATE UNIQUE INDEX account_link_hash_uq ON identity.account_link (token_hash) WHERE token_hash IS NOT NULL;
CREATE UNIQUE INDEX account_link_live_uq ON identity.account_link (account_id, kind)
  WHERE used_at IS NULL AND invalidated_at IS NULL;                                       -- one live link per kind (BR-06)
