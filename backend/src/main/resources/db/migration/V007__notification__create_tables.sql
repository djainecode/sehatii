-- Sehatii · migration V007 · notification: in-app inbox, deliveries, doctors' allowed channels.
-- log 9.1, 9.5 to 9.8, FR-NTF-08, FR-NTF-11; S5-02 B (no token stored), S5-06 (no address stored),
-- S5-11 a, S5-20 A (the simulated SMS list is in memory: no table); channel preferences are identity's (S5-26 B).

CREATE TABLE notification.inbox_message (
  id           bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  account_id   bigint       NOT NULL,
  event        varchar(32)  NOT NULL CONSTRAINT inbox_message_event_ck CHECK (event IN (
                 'BOOKING_CONFIRMED','CANCELLED_BY_PATIENT','CANCELLED_BY_DOCTOR','RESCHEDULED','REMINDER','APPLICATION_RECEIVED')),
  title        varchar(120) NOT NULL,
  body         varchar(500) NOT NULL,
  target_kind  varchar(16)  CONSTRAINT inbox_message_target_ck CHECK (target_kind IN ('APPOINTMENT','APPLICATION')),
  target_id    bigint,
  source_key   varchar(80)  NOT NULL,
  read_at      timestamptz,
  created_at   timestamptz  NOT NULL DEFAULT now(),
  updated_at   timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT inbox_message_target_pair_ck CHECK ((target_kind IS NULL) = (target_id IS NULL))
);
CREATE UNIQUE INDEX inbox_message_source_uq ON notification.inbox_message (source_key);                 -- idempotent per event and recipient (log 9.6)
CREATE INDEX inbox_message_account_ix ON notification.inbox_message (account_id, created_at DESC);
CREATE INDEX inbox_message_unread_ix ON notification.inbox_message (account_id) WHERE read_at IS NULL;

-- One email or SMS to one recipient for one event, with its attempts (log 9.6). The address is read
-- through IF-01 at each attempt and a link's token is minted at each attempt, so neither is stored here.
CREATE TABLE notification.delivery (
  id               bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  source_key       varchar(80)  NOT NULL,
  channel          varchar(8)   NOT NULL CONSTRAINT delivery_channel_ck CHECK (channel IN ('EMAIL','SMS')),
  template_key     varchar(60)  NOT NULL,
  language         varchar(2)   NOT NULL CONSTRAINT delivery_language_ck CHECK (language IN ('ar','fr','en')),
  recipient_kind   varchar(8)   NOT NULL CONSTRAINT delivery_recipient_kind_ck CHECK (recipient_kind IN ('ACCOUNT','PROFILE')),
  recipient_id     bigint       NOT NULL,
  params           jsonb        NOT NULL DEFAULT '{}'::jsonb,
  status           varchar(8)   NOT NULL DEFAULT 'PENDING' CONSTRAINT delivery_status_ck CHECK (status IN ('PENDING','SENT','FAILED')),
  attempts         smallint     NOT NULL DEFAULT 0 CONSTRAINT delivery_attempts_ck CHECK (attempts BETWEEN 0 AND 3),
  next_attempt_at  timestamptz,
  sent_at          timestamptz,
  failed_at        timestamptz,
  last_error       varchar(300),
  created_at       timestamptz  NOT NULL DEFAULT now(),
  updated_at       timestamptz  NOT NULL DEFAULT now(),
  CONSTRAINT delivery_state_ck CHECK (
        (status = 'PENDING' AND next_attempt_at IS NOT NULL AND sent_at IS NULL AND failed_at IS NULL)
     OR (status = 'SENT'    AND sent_at IS NOT NULL AND failed_at IS NULL)
     OR (status = 'FAILED'  AND failed_at IS NOT NULL AND sent_at IS NULL AND attempts = 3))
);
CREATE UNIQUE INDEX delivery_source_uq ON notification.delivery (source_key, channel);                  -- idempotent (log 9.6)
CREATE INDEX delivery_due_ix ON notification.delivery (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX delivery_failed_ix ON notification.delivery (failed_at) WHERE status = 'FAILED';           -- EP-153

-- A doctor's allowed channels (S5-11 a): created by EV-09 with the doctor's values at approval
-- (finding 4 of 2a), kept by EV-10.
CREATE TABLE notification.doctor_channels (
  doctor_id    bigint       PRIMARY KEY,
  allow_email  boolean      NOT NULL,
  allow_sms    boolean      NOT NULL,
  created_at   timestamptz  NOT NULL DEFAULT now(),
  updated_at   timestamptz  NOT NULL DEFAULT now()
);
