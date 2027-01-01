-- ============================================================================
-- rename_fee_pending_screen.sql
--
-- WHY: The Fee Report sidebar label changed in base.html:
--   "Pending Fee Report" -> "Pending Fee"   (screen_key = FEE_REPORT_PENDING)
--
-- Note this is a DIFFERENT screen from FEE_PENDING_SUMMARY_REPORT (whose
-- sidebar label is still, correctly, "Pending Fee Report" at a different URL,
-- /fees/fees-pending-summary-report) — do not confuse the two. This script
-- only touches FEE_REPORT_PENDING.
--
-- Same situation as the earlier fee-report renames: app_screen.screen_name is
-- only ever set once by RoleInitializer.seedScreens() and never overwritten
-- automatically for an existing row, so the sidebar rename alone doesn't
-- update what Permission Assignment (/admin/permissions/user/{id}) shows.
-- The equivalent fix now also runs automatically on every app startup
-- (RoleInitializer.renameScreen()) — this script is the immediate,
-- no-restart-needed alternative. Safe to run more than once.
-- ============================================================================

UPDATE app_screen SET screen_name = 'Pending Fee'
WHERE screen_key = 'FEE_REPORT_PENDING';

-- Verify — should show the new name above.
SELECT screen_key, screen_name FROM app_screen
WHERE screen_key = 'FEE_REPORT_PENDING';
