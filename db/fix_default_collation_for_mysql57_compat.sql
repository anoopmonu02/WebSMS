-- ============================================================================
-- fix_default_collation_for_mysql57_compat.sql
--
-- WHY: Backups exported from this database (e.g. Dump20260904.sql) carry
-- utf8mb4_0900_ai_ci, a collation introduced in MySQL 8.0.4 that does not
-- exist on MySQL 5.7 — which is what customer servers actually run
-- (confirmed: 5.7.44). Restoring on a customer machine fails immediately
-- with "Unknown collation: 'utf8mb4_0900_ai_ci'".
--
-- ROOT CAUSE: This server's default collation is utf8mb4_0900_ai_ci (MySQL
-- 8's own default since 8.0.4). Tables here were auto-created by Hibernate
-- (spring.jpa.hibernate.ddl-auto=update) without an explicit COLLATE clause,
-- so each new table silently inherited that server default — even though
-- application.properties already forces every DB CONNECTION to
-- utf8mb4_unicode_ci (line: spring.datasource.hikari.connection-init-sql).
-- Collation only affects string comparison/sorting, never what data can be
-- stored — no data is at risk from this change, including existing Hindi
-- (Devanagari) text in student_regional_detail and anywhere else utf8mb4
-- is already used.
--
-- WHAT THIS DOES: Converts the database default AND every existing table to
-- utf8mb4_unicode_ci (supported on MySQL 5.5+, and already what the app's
-- own connection uses) so that any FUTURE mysqldump taken from this server
-- restores cleanly on any customer's MySQL 5.7+ install with zero manual
-- patching.
--
-- BEFORE RUNNING:
--   1. Replace 'smsweb' below with the actual database name if different.
--   2. Take a fresh mysqldump backup of this database first, as a safety net —
--      ALTER TABLE ... CONVERT TO CHARACTER SET rewrites every row of every
--      table and cannot be trivially undone if something goes wrong mid-run.
--   3. Run this during a low-traffic window — CONVERT TO CHARACTER SET locks
--      each table while it rewrites it; large tables will take noticeably
--      longer than small ones.
--   4. This only needs to run ONCE, on the source/dev machine you export
--      backups from — never needs to touch a customer's live database.
-- ============================================================================

-- Step 1: Database-level default — makes every table Hibernate creates from
-- now on (ddl-auto=update) inherit utf8mb4_unicode_ci instead of the
-- MySQL-8-only utf8mb4_0900_ai_ci.
ALTER DATABASE `smsweb` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- Step 2: Run this SELECT first to generate one ALTER TABLE statement per
-- existing table. Copy its output and execute it (or use the mysql CLI
-- one-liner in the comment below to do both steps in a single command).
SELECT CONCAT('ALTER TABLE `', table_name,
              '` CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;') AS generated_statement
FROM information_schema.tables
WHERE table_schema = 'smsweb'
  AND table_type = 'BASE TABLE';

-- One-shot alternative from a terminal (generates + runs Step 2 in one go):
--   mysql -u root -p -N -e "SELECT CONCAT('ALTER TABLE \`', table_name, '\` CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;') FROM information_schema.tables WHERE table_schema='smsweb' AND table_type='BASE TABLE';" smsweb | mysql -u root -p smsweb

-- Step 3: Verify no table is still on a MySQL-8-only collation before taking
-- your next backup. This should return ZERO rows.
SELECT table_name, table_collation
FROM information_schema.tables
WHERE table_schema = 'smsweb'
  AND table_collation LIKE 'utf8mb4_0900%';

-- Step 4: Take your next backup as usual (mysqldump / Workbench export) —
-- it will now restore cleanly on MySQL 5.7+ with no manual editing needed.
