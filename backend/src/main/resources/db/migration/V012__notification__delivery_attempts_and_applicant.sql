-- Sehatii · migration V012 · notification: four delivery attempts (S5-32 B, CN6-10) and the applicant as a
-- recipient (S5-43 A). Pending content recorded in step 5 (migrations notes 1.3, section 11); written in step 7.
ALTER TABLE notification.delivery
  DROP CONSTRAINT delivery_attempts_ck,
  ADD  CONSTRAINT delivery_attempts_ck CHECK (attempts BETWEEN 0 AND 4),
  DROP CONSTRAINT delivery_state_ck,
  ADD  CONSTRAINT delivery_state_ck CHECK (
        (status = 'PENDING' AND next_attempt_at IS NOT NULL AND sent_at IS NULL AND failed_at IS NULL)
     OR (status = 'SENT'    AND sent_at IS NOT NULL AND failed_at IS NULL)
     OR (status = 'FAILED'  AND failed_at IS NOT NULL AND sent_at IS NULL AND attempts = 4));
ALTER TABLE notification.delivery ALTER COLUMN recipient_kind TYPE varchar(12);
ALTER TABLE notification.delivery
  DROP CONSTRAINT delivery_recipient_kind_ck,
  ADD  CONSTRAINT delivery_recipient_kind_ck CHECK (recipient_kind IN ('ACCOUNT','PROFILE','APPLICANT'));
