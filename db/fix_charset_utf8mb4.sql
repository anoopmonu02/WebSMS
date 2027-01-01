-- ============================================================================
-- Fix: convert database/tables to utf8mb4 so multi-byte Unicode (e.g. the
-- narrow no-break space macOS puts before AM/PM in screenshot filenames,
-- accented names, emoji, etc.) can be stored without "Incorrect string
-- value" errors.
--
-- This is OPTIONAL / separate from the application-level fix already applied
-- in FileHandleHelper.saveImage() (which sanitizes uploaded filenames so the
-- crash you hit can no longer happen regardless of DB charset). Run this only
-- if you also want full Unicode support for other text fields (names,
-- addresses, remarks, etc.).
--
-- IMPORTANT — READ BEFORE RUNNING:
--   1. BACK UP FIRST. On the Windows server, from a command prompt with
--      MySQL's bin folder on PATH:
--        mysqldump -u root -p smsweb > smsweb_backup_YYYYMMDD.sql
--      Replace "smsweb" below with your actual database name if different
--      (check application.properties / SPRING_DATASOURCE_URL on that server).
--   2. Run the DIAGNOSTIC section first and review the output before running
--      the CONVERSION section. If any table already shows non-utf8mb4 data
--      containing real multi-byte characters (not just the odd stray one),
--      test the conversion on a COPY of the database first — a naive
--      character-set conversion can corrupt text that was already
--      mis-encoded (e.g. UTF-8 bytes previously stored in a latin1 column).
--   3. Run this during a maintenance window — ALTER TABLE ... CONVERT TO
--      locks/rewrites each table and can take a while on large tables.
-- ============================================================================


-- ── 1. DIAGNOSTIC (read-only, safe to run anytime) ─────────────────────────

-- Database-level default charset/collation
SELECT DEFAULT_CHARACTER_SET_NAME, DEFAULT_COLLATION_NAME
FROM information_schema.SCHEMATA
WHERE SCHEMA_NAME = 'smsweb';                 -- <-- change DB name if different

-- Every table's charset — anything NOT utf8mb4 here is a candidate
SELECT T.TABLE_NAME, CCSA.CHARACTER_SET_NAME, T.TABLE_COLLATION
FROM information_schema.TABLES T
JOIN information_schema.COLLATION_CHARACTER_SET_APPLICABILITY CCSA
  ON T.TABLE_COLLATION = CCSA.COLLATION_NAME
WHERE T.TABLE_SCHEMA = 'smsweb'                -- <-- change DB name if different
ORDER BY CCSA.CHARACTER_SET_NAME, T.TABLE_NAME;

-- Every text/varchar column's charset (finer detail — a column can override
-- its table's default)
SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, CHARACTER_SET_NAME, COLLATION_NAME
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = 'smsweb'                  -- <-- change DB name if different
  AND CHARACTER_SET_NAME IS NOT NULL
ORDER BY TABLE_NAME, COLUMN_NAME;


-- ── 2. GENERATE the conversion statements for every table not already
--       utf8mb4 (data-driven — avoids guessing table names by hand).
--       Run this, then copy the STATEMENT column output and run THAT as the
--       actual conversion (section 3 below covers the two tables already
--       confirmed relevant to the bug you hit, as a ready-to-run shortcut). ──

SELECT CONCAT(
    'ALTER TABLE `', TABLE_NAME, '` CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;'
) AS statement
FROM information_schema.TABLES
WHERE TABLE_SCHEMA = 'smsweb'                  -- <-- change DB name if different
  AND TABLE_TYPE = 'BASE TABLE'
  AND TABLE_COLLATION IS NOT NULL
  AND TABLE_COLLATION NOT LIKE 'utf8mb4%';


-- ── 3. CONVERSION — confirmed-relevant tables (the ones FileHandleHelper
--       .saveImage() writes photo filenames into: students, employees).
--       Verify actual table names first with `SHOW TABLES;` if you're not
--       sure school/customer photo tables are named exactly this — Hibernate
--       may have created them as singular ("school", "customer") rather than
--       plural depending on your schema history. ──

-- Database default (new tables/columns created later will default to this)
ALTER DATABASE smsweb CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci;   -- <-- change DB name if different

ALTER TABLE students  CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
ALTER TABLE employees CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- Uncomment and adjust the table name (check via `SHOW TABLES;`) if you also
-- want school/customer photo storage covered:
-- ALTER TABLE school   CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
-- ALTER TABLE customer CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;


-- ── 4. VERIFY after running ─────────────────────────────────────────────────
-- Re-run the diagnostic queries in section 1 — every table you converted
-- should now show utf8mb4 / utf8mb4_unicode_ci.
