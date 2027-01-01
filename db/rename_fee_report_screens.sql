-- ============================================================================
-- rename_fee_report_screens.sql
--
-- WHY: Two Fee Report sidebar labels were renamed in base.html:
--   "User-wise Collection Report" -> "Date-wise Collection"     (FEE_REPORT_USER_WISE)
--   "Total Deposited Fee"          -> "Student Month-wise Fee Report" (FEE_REPORT_DEPOSITED)
--
-- The Permission Assignment page (/admin/permissions/user/{id}) reads its
-- labels from app_screen.screen_name, which is only ever auto-created once by
-- RoleInitializer.seedScreens() — it never overwrites an existing row. So the
-- sidebar rename alone does NOT update what's already stored for these two
-- screens; this script does that directly, right now, without waiting for an
-- app restart.
--
-- NOTE: This is a manual, immediate alternative to the same fix that now also
-- runs automatically on every app startup (RoleInitializer.renameScreen()) —
-- running this script is optional if you're about to redeploy anyway, but
-- useful if you want the Permission Assignment page correct before that.
-- Safe to run more than once — it's a plain UPDATE keyed by the unique
-- screen_key, not an insert.
-- ============================================================================

UPDATE app_screen SET screen_name = 'Date-wise Collection'
WHERE screen_key = 'FEE_REPORT_USER_WISE';

UPDATE app_screen SET screen_name = 'Student Month-wise Fee Report'
WHERE screen_key = 'FEE_REPORT_DEPOSITED';

-- Verify — should show the two new names above.
SELECT screen_key, screen_name FROM app_screen
WHERE screen_key IN ('FEE_REPORT_USER_WISE', 'FEE_REPORT_DEPOSITED');
