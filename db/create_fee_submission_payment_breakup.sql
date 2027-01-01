-- FeeSubmissionPaymentBreakup table
-- Records the per-mode (Cash/Online) amount split for a fee submission, so a
-- "Both" payment (part Cash, part Online) can be reconciled accurately later.
--
-- Cardinality: 1 row for a Cash-only or Online-only submission (the full
-- paidAmount), 2 rows for "Both" (one Cash + one Online, summing to
-- paidAmount). Existing historical fee_submission rows simply have no
-- matching rows here - no backfill needed, readers fall back to
-- fee_submission.payment_type for those.
--
-- Run this once against the application database before deploying the build
-- that includes the FeeSubmissionPaymentBreakup entity. Idempotent - safe to
-- run again (IF NOT EXISTS).

CREATE TABLE IF NOT EXISTS fee_submission_payment_breakup (
    id                BIGINT NOT NULL AUTO_INCREMENT,
    fee_submission_id BIGINT NOT NULL,
    payment_mode      VARCHAR(20)   NOT NULL,
    amount            DECIMAL(12,2) NOT NULL,
    description       VARCHAR(500)  NULL,
    creation_date     DATETIME(6)   NULL,
    updation_date     DATETIME(6)   NULL,
    PRIMARY KEY (id),
    KEY idx_fspb_fee_submission_id (fee_submission_id),
    CONSTRAINT fk_fspb_fee_submission
        FOREIGN KEY (fee_submission_id) REFERENCES fee_submission (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
