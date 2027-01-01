-- One-time cleanup: fixes rows left with medium_id = 0 by the earlier
-- add_medium_to_full_payment.sql migration.
--
-- Cause: MySQL's non-strict mode silently converts NULL -> 0 (the column's implicit
-- default) when "MODIFY COLUMN medium_id BIGINT NOT NULL" runs while some rows still
-- have medium_id = NULL, instead of raising an error. That's what produced
-- "Unable to find com.smsweb.sms.models.universal.Medium with id 0" on /admin/full-payment-discount.
--
-- Run step 1 first and check the output before running step 2.

-- ── 1. See exactly which rows are affected ─────────────────────────────────
SELECT id, grade_id, academic_year_id, school_id, medium_id
FROM full_payment
WHERE medium_id = 0 OR medium_id NOT IN (SELECT id FROM medium);

-- ── 2. Fix them — same default (Hindi) the original migration intended ─────
-- Adjust the medium_name below if these rows should actually be a different medium.
UPDATE full_payment
SET medium_id = (SELECT id FROM medium WHERE medium_name = 'Hindi')
WHERE medium_id = 0 OR medium_id NOT IN (SELECT id FROM medium);

-- ── 3. Verify — should return 0 ─────────────────────────────────────────────
SELECT COUNT(*) AS still_bad
FROM full_payment
WHERE medium_id = 0 OR medium_id NOT IN (SELECT id FROM medium);

-- ── 4. Confirm the FK constraint actually exists (it may have silently failed
--        to attach if it was created after bad rows with medium_id = 0 already
--        existed - a FK add against existing violating rows would normally error,
--        but worth a quick check since we got here in the first place) ────────
SELECT CONSTRAINT_NAME
FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'full_payment'
  AND CONSTRAINT_NAME = 'fk_fullpayment_medium';
-- If this returns no row, run:
-- ALTER TABLE full_payment ADD CONSTRAINT fk_fullpayment_medium FOREIGN KEY (medium_id) REFERENCES medium(id);
