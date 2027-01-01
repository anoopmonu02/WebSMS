-- full_payment medium migration
--
-- Mirrors the fee_class_map / discount_class_map medium migrations exactly (same backfill
-- default: Hindi, medium_id=1). Adds medium_id to full_payment, backfills every existing row
-- to Hindi, then widens the unique constraint to include it.
--
-- Run once against the application database, in order, before deploying the build that adds
-- FullPayment.medium. Verify the medium_name below matches your `medium` table before running
-- the UPDATE.

ALTER TABLE full_payment ADD COLUMN medium_id BIGINT NULL AFTER grade_id;

-- Confirm Hindi's id is 1 (or adjust the WHERE clause below) before backfilling.
SELECT id, medium_name FROM medium;

UPDATE full_payment SET medium_id = (SELECT id FROM medium WHERE medium_name = 'Hindi') WHERE medium_id IS NULL;

-- Should return 0 before proceeding. If it doesn't, STOP - do not run the next ALTER. MySQL's
-- non-strict mode will silently coerce remaining NULLs to 0 instead of erroring, which produces
-- "Unable to find ... Medium with id 0" errors later (same failure mode hit during the
-- discount_class_map migration - see db/fix_discount_class_map_medium_zero.sql).
SELECT COUNT(*) AS still_null FROM full_payment WHERE medium_id IS NULL;

ALTER TABLE full_payment MODIFY COLUMN medium_id BIGINT NOT NULL;
ALTER TABLE full_payment ADD CONSTRAINT fk_fullpayment_medium FOREIGN KEY (medium_id) REFERENCES medium(id);

-- Widen the unique constraint to include medium_id. A direct DROP + re-ADD under the same name
-- failed on this MySQL setup during the fee_class_map migration - add under a temp name, drop
-- the old one, then rename (same workaround that worked there and for discount_class_map).
ALTER TABLE full_payment ADD CONSTRAINT uk_full_payment_discount_medium UNIQUE (grade_id, medium_id, academic_year_id, school_id);
ALTER TABLE full_payment DROP INDEX uk_full_payment_discount;
ALTER TABLE full_payment RENAME INDEX uk_full_payment_discount_medium TO uk_full_payment_discount;
