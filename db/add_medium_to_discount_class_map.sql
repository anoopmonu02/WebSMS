-- discount_class_map medium migration
--
-- Mirrors the fee_class_map medium migration exactly (same backfill default: Hindi,
-- medium_id=1). Adds medium_id to discount_class_map, backfills every existing row to
-- Hindi, then widens the unique constraint to include it.
--
-- Run once against the application database, in order, before deploying the build that
-- adds DiscountClassMap.medium. Verify the medium_name below matches your `medium` table
-- before running the UPDATE.

ALTER TABLE discount_class_map ADD COLUMN medium_id BIGINT NULL AFTER grade_id;

-- Confirm Hindi's id is 1 (or adjust the WHERE clause below) before backfilling.
SELECT id, medium_name FROM medium;

UPDATE discount_class_map SET medium_id = (SELECT id FROM medium WHERE medium_name = 'Hindi') WHERE medium_id IS NULL;

-- Should return 0 before proceeding.
SELECT COUNT(*) AS still_null FROM discount_class_map WHERE medium_id IS NULL;

ALTER TABLE discount_class_map MODIFY COLUMN medium_id BIGINT NOT NULL;
ALTER TABLE discount_class_map ADD CONSTRAINT fk_discountclassmap_medium FOREIGN KEY (medium_id) REFERENCES medium(id);

-- Widen the unique constraint to include medium_id. A direct DROP + re-ADD under the same
-- name failed on this MySQL setup during the fee_class_map migration - add under a temp
-- name, drop the old one, then rename (same workaround that worked there).
ALTER TABLE discount_class_map ADD CONSTRAINT uk_discountclassmap_medium UNIQUE (grade_id, medium_id, discounthead_id, academic_year_id, school_id);
ALTER TABLE discount_class_map DROP INDEX uk_discountclassmap;
ALTER TABLE discount_class_map RENAME INDEX uk_discountclassmap_medium TO uk_discountclassmap;
