package com.smsweb.sms.config;

import com.smsweb.sms.models.Users.Roles;
import com.smsweb.sms.models.Users.UserEntity;
import com.smsweb.sms.models.permission.AppScreen;
import com.smsweb.sms.repositories.permission.AppScreenRepository;
import com.smsweb.sms.repositories.permission.UserPermissionRepository;
import com.smsweb.sms.repositories.users.RoleRepository;
import com.smsweb.sms.repositories.users.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Runs at startup.
 *
 * 1. initializeRoles  — seeds Roles + default super_admin user (unchanged)
 * 2. seedScreens       — seeds ALL AppScreen rows that drive the permission matrix.
 *
 * Screen-key naming convention:
 *   MODULE_ENTITY_ACTION
 *   MODULE  : STUDENT | FEES | EMPLOYEE | ADMIN | GLOBAL | MESSAGE
 *   ACTION  : LIST | VIEW | ADD | EDIT | DELETE | PRINT | CANCEL | REPORT | ASSIGN
 *
 * Every key used here MUST match the value used in:
 *   - @CheckAccess(screen="...", type=AccessType.xxx)  on controller methods
 *   - sms:access="...:ACTION"                          on HTML action buttons
 */
@Configuration
public class RoleInitializer {

    // ── 1. Roles + default super-admin user ──────────────────────────────────

    @Bean
    public CommandLineRunner initializeRoles(RoleRepository roleRepository,
                                             UserRepository userRepository,
                                             PasswordEncoder passwordEncoder) {
        return args -> {
            ensureRole(roleRepository, "ROLE_ACCOUNTENT");
            ensureRole(roleRepository, "ROLE_TEACHER");
            ensureRole(roleRepository, "ROLE_STAFF");
            ensureRole(roleRepository, "ROLE_STUDENT");
            ensureRole(roleRepository, "ROLE_ADMIN");
            ensureRole(roleRepository, "ROLE_SUPERADMIN");

            Roles superAdminRole = roleRepository.findByName("ROLE_SUPERADMIN");

            if (userRepository.findByUsername("super_admin") == null) {
                UserEntity superAdmin = new UserEntity();
                superAdmin.setUsername("super_admin");
                superAdmin.setPassword(passwordEncoder.encode("password"));
                superAdmin.setEmail("anoopmonu02@gmail.com");
                superAdmin.setEnabled(true);
                superAdmin.getRoles().add(superAdminRole);
                userRepository.save(superAdmin);
            }
        };
    }

    private void ensureRole(RoleRepository repo, String name) {
        if (repo.findByName(name) == null) {
            repo.save(new Roles(name));
        }
    }

    // ── 2. Screen seed ───────────────────────────────────────────────────────

    @Bean
    public CommandLineRunner seedScreens(AppScreenRepository screenRepo,
                                         UserPermissionRepository permRepo) {
        return args -> {

            // ── Migrate: consolidate 4 legacy Employee screens → 1 EMPLOYEE screen ──
            // Remove old split screens so the permission matrix shows a single row.
            for (String oldKey : new String[]{"EMPLOYEE_LIST", "EMPLOYEE_ADD", "EMPLOYEE_EDIT", "EMPLOYEE_DELETE"}) {
                screenRepo.findByScreenKey(oldKey).ifPresent(old -> {
                    permRepo.deleteByScreenId(old.getId());   // FK-safe: remove permission rows first
                    screenRepo.delete(old);
                });
            }

            // ── Migrate: rename 2 Fee Report screens to match their new sidebar labels ──
            // seed() below only INSERTS when a screenKey is missing — it never updates an
            // already-seeded row's screenName, so the sidebar (base.html) and this page's
            // menu labels changing on their own doesn't touch what's already in app_screen.
            // This block re-syncs the two that were renamed, on every app startup, for this
            // DB and every existing customer DB — no manual SQL needed per install.
            renameScreen(screenRepo, "FEE_REPORT_USER_WISE", "Date-wise Collection");
            renameScreen(screenRepo, "FEE_REPORT_DEPOSITED", "Student Month-wise Fee Report");
            renameScreen(screenRepo, "FEE_REPORT_PENDING", "Pending Fee");

            // ════════════════════════════════════════════════════════════════
            // MODULE: STUDENT
            // ════════════════════════════════════════════════════════════════

            // Student registration list page
            seed(screenRepo, "Student", "Student List",
                    "STUDENT_LIST",
                    "View the list of all active students");

            // Add new student form + save
            seed(screenRepo, "Student", "Add Student",
                    "STUDENT_ADD",
                    "Open add-student form and save a new student");

            // Edit student personal details form + save
            seed(screenRepo, "Student", "Edit Student",
                    "STUDENT_EDIT",
                    "Open edit-student form and update personal details");

            // View student full profile (show-student page)
            seed(screenRepo, "Student", "View Student Profile",
                    "STUDENT_VIEW",
                    "View full student profile details");

            // Soft-delete (deactivate) a student
            seed(screenRepo, "Student", "Delete Student",
                    "STUDENT_DELETE",
                    "Soft-delete (deactivate) a student record");

            // Inactive students list + re-activate
            seed(screenRepo, "Student", "Inactive Student List",
                    "STUDENT_INACTIVE_LIST",
                    "View list of inactive/deleted students");

            // Re-activate a soft-deleted student
            seed(screenRepo, "Student", "Activate Student",
                    "STUDENT_ACTIVATE",
                    "Re-activate a previously deleted student");

            // Assign SR / board roll numbers to a class
            seed(screenRepo, "Student", "Assign SR Number",
                    "STUDENT_ASSIGN_SR",
                    "Assign SR and board roll numbers to students");

            // Edit Grade / Section reassignment (bulk)
            seed(screenRepo, "Student", "Edit Grade / Section",
                    "STUDENT_EDIT_GRADE",
                    "Reassign students to a different grade or section");

            // Update Aadhaar numbers
            seed(screenRepo, "Student", "Update Aadhaar Detail",
                    "STUDENT_EDIT_AADHAR",
                    "Update Aadhaar number for students");

            // Bulk-update a chosen group of student detail fields (gender/qualifications,
            // religion/category/caste, address/city/pincode, bank details, height/weight,
            // health/eye issue, mobiles, and more) for every student in a Medium/Grade/Section
            seed(screenRepo, "Student", "Update Student Details (Group-wise)",
                    "STUDENT_UPDATE_DETAILS",
                    "Bulk-update a chosen group of student fields for all students in a Medium/Grade/Section");

            // Bulk photo upload for every student in a Medium/Grade/Section - each
            // row uploads and saves its own photo immediately (not the batch
            // Save-Changes pattern Update Student Details uses), reusing the exact
            // same image storage/serving path as add/edit student.
            seed(screenRepo, "Student", "Update Student Images (Group-wise)",
                    "STUDENT_UPDATE_IMAGES",
                    "Bulk-upload a photo for each student in a Medium/Grade/Section");

            // Student lookup / cross-year search
            seed(screenRepo, "Student", "Search Student",
                    "STUDENT_SEARCH",
                    "Search students across all academic years");

            // Search Alumni — session + name/SR search across any past session, landing
            // on a read-only full profile with photo zoom/download. Kept as its own
            // screen (not reusing STUDENT_SEARCH) so it can be granted independently -
            // it exposes more fields at once (contact, health, exit details, photo
            // download) than the plain Search Student lookup.
            seed(screenRepo, "Student", "Search Alumni",
                    "STUDENT_ALUMNI_SEARCH",
                    "Search a student from any past session and view their read-only profile with photo");

            // Session-wise student count report
            seed(screenRepo, "Student", "Student Report (Session)",
                    "STUDENT_REPORT_SESSION",
                    "View session-wise total student count report");

            // Grade-wise student list report
            seed(screenRepo, "Student", "Student Report (Grade)",
                    "STUDENT_REPORT_GRADE",
                    "View grade-wise student list report");

            // ID Card print for a class-section
            seed(screenRepo, "Student", "ID Card Print",
                    "STUDENT_ID_CARD",
                    "Print ID cards for students by medium, grade and section");

            // Student health report (height/weight/health & eye issue/photo), filtered
            // by Academic Year + Medium + Health (Student.bodyType) - not grade/section,
            // since results can span every grade/section in the selected Medium.
            seed(screenRepo, "Student", "Student Health Report",
                    "STUDENT_HEALTH_REPORT",
                    "View/print the student health report for an academic year/medium/health selection");

            // Grade-wise bulk photo download (images + matching Excel sheet, zipped)
            seed(screenRepo, "Student", "Grade-wise Images Download",
                    "STUDENT_GRADEWISE_IMAGE_DOWNLOAD",
                    "Download student photos and a matching Excel sheet for a medium/grade/section, bundled as a zip");

            // Board Registration data prep for Class 9 (government-format export)
            seed(screenRepo, "Student", "Board Registration (Class 9)",
                    "STUDENT_BOARD_REGISTRATION_CLASS9",
                    "Preview and export Class 9 board registration data in the government-required column format");

            // Birth certificate — search one student, print bilingual certificate
            seed(screenRepo, "Student", "Birth Certificate",
                    "STUDENT_BIRTH_CERTIFICATE",
                    "Search a student and print their birth certificate (English + regional language)");

            // Migrate a student to a new session/grade/section, or to a different school entirely
            seed(screenRepo, "Student", "Migrate Student",
                    "STUDENT_MIGRATE",
                    "Move active students to a new session, grade or section, or transfer them to a different school");

            // Mid-session (mid-year) branch transfer — ROLE_ADMIN/ROLE_SUPERADMIN only, see
            // @PreAuthorize on MidSessionMigrationController/MidSessionMigrationRestController
            seed(screenRepo, "Student", "Mid Session Migration",
                    "STUDENT_MIDSESSION_MIGRATE",
                    "Transfer a single student to a different branch/school mid-session, carrying forward pending dues as the opening balance");

            // ── Attendance ───────────────────────────────────────────────────

            // View attendance summary dashboard
            seed(screenRepo, "Student", "Attendance Summary",
                    "STUDENT_ATTENDANCE_VIEW",
                    "View student attendance summary by class");

            // Mark daily attendance for a class
            seed(screenRepo, "Student", "Mark Attendance",
                    "STUDENT_ATTENDANCE_MARK",
                    "Submit daily attendance for a class");

            // View attendance monthly report
            seed(screenRepo, "Student", "View Attendance Report",
                    "STUDENT_ATTENDANCE_REPORT",
                    "View monthly attendance report for a class");

            // View whole-year attendance report (Reports > Student Report)
            seed(screenRepo, "Student", "Attendance Report (Annual)",
                    "STUDENT_REPORT_ATTENDANCE_ANNUAL",
                    "View annual attendance report for a class");

            // Monthly absent-days report (Reports > Student Report)
            seed(screenRepo, "Student", "Absent Report (Monthly)",
                    "STUDENT_REPORT_ABSENT_MONTHLY",
                    "View month-wise absent days of a class, with months above a limit highlighted");

            // Correct a single day's attendance for one student, with a mandatory
            // reason — hard-locked to Admin/Superadmin at the controller level too
            seed(screenRepo, "Student", "Edit Student Attendance",
                    "STUDENT_EDIT_ATTENDANCE",
                    "Correct a single day's attendance for a student, with a mandatory reason");

            // Confirm today's attendance so it becomes visible to parents in the mobile
            // app — deliberately separate from STUDENT_ATTENDANCE_MARK so it can be
            // granted to a specific assigned user independent of who marks attendance
            seed(screenRepo, "Student", "Confirm Attendance",
                    "STUDENT_ATTENDANCE_CONFIRM",
                    "Confirm today's attendance so it becomes visible to parents in the mobile app");

            // Exam results
            seed(screenRepo, "Student", "Exam Results",
                    "STUDENT_EXAM_RESULT",
                    "View student exam results by exam and grade");

            // ── Sibling Group ────────────────────────────────────────────────

            seed(screenRepo, "Student", "Sibling Group List",
                    "SIBLING_LIST",
                    "View sibling group list");

            seed(screenRepo, "Student", "Add Sibling Group",
                    "SIBLING_ADD",
                    "Create a new sibling group");

            seed(screenRepo, "Student", "View Sibling Group",
                    "SIBLING_VIEW",
                    "View sibling group details");

            seed(screenRepo, "Student", "Delete Sibling Group",
                    "SIBLING_DELETE",
                    "Delete a sibling group");

            seed(screenRepo, "Student", "Assign Sibling Discount",
                    "SIBLING_DISCOUNT_ASSIGN",
                    "Assign discount to a sibling group");

            // ── Student Discount ─────────────────────────────────────────────

            seed(screenRepo, "Student", "Student Discount List",
                    "STUDENT_DISCOUNT_LIST",
                    "View assigned discounts for students");

            seed(screenRepo, "Student", "Assign Student Discount",
                    "STUDENT_DISCOUNT_ASSIGN",
                    "Assign a discount to a student");

            seed(screenRepo, "Student", "Delete Student Discount",
                    "STUDENT_DISCOUNT_DELETE",
                    "Remove a discount assigned to a student");

            seed(screenRepo, "Student", "Discount List Report (Session)",
                    "STUDENT_DISCOUNT_REPORT",
                    "View session-wise student discount report");

            seed(screenRepo, "Student", "Sibling Report (Session)",
                    "SIBLING_DISCOUNT_REPORT",
                    "View session-wise sibling groups and sibling discount report");

            // ════════════════════════════════════════════════════════════════
            // MODULE: FEES
            // ════════════════════════════════════════════════════════════════

            seed(screenRepo, "Fees", "Fee Submission Form",
                    "FEE_SUBMIT",
                    "Open fee submission form and collect fees from a student");

            seed(screenRepo, "Fees", "Fee Receipt Print",
                    "FEE_RECEIPT_PRINT",
                    "Search and print fee receipts");

            seed(screenRepo, "Fees", "Fee Reminder",
                    "FEE_REMINDER",
                    "View pending fee reminder list");

            seed(screenRepo, "Fees", "Fee Cancellation",
                    "FEE_CANCEL",
                    "Cancel a submitted fee payment");

            seed(screenRepo, "Fees", "Collect Balance",
                    "PENDING_BALANCE_SUBMIT",
                    "Collect pending balance amount from student");

            // ── Fee Reports ──────────────────────────────────────────────────

            seed(screenRepo, "Fees", "Date-wise Collection",
                    "FEE_REPORT_USER_WISE",
                    "View fee collection report grouped by user/accountant");

            seed(screenRepo, "Fees", "My Collection Report",
                    "FEE_REPORT_OWN_COLLECTION",
                    "View own fee collection report (self-service, logged-in user only)");

            seed(screenRepo, "Fees", "Fee Submitted (By Grade)",
                    "FEE_REPORT_GRADE_WISE",
                    "View total fee submitted report grouped by grade");

            seed(screenRepo, "Fees", "Total Fee Submitted",
                    "FEE_REPORT_TOTAL_SUBMITTED",
                    "View total fee submitted detail report");

            seed(screenRepo, "Fees", "Pending Fee",
                    "FEE_REPORT_PENDING",
                    "View total pending fee report");

            seed(screenRepo, "Fees", "Cancelled Fee List",
                    "FEE_REPORT_CANCELLED",
                    "View list of cancelled fee payments");

            seed(screenRepo, "Fees", "Student Month-wise Fee Report",
                    "FEE_REPORT_DEPOSITED",
                    "View total deposited fee report");

            seed(screenRepo, "Fees", "Grade-wise Income Report",
                    "FEE_REPORT_GRADEWISE_INCOME",
                    "View grade-wise fee income report");

            seed(screenRepo, "Fees", "Head-wise Collection Summary",
                    "FEE_REPORT_HEAD_WISE",
                    "View head-wise fee collection summary");

            // ════════════════════════════════════════════════════════════════
            // MODULE: EMPLOYEE
            // ════════════════════════════════════════════════════════════════

            // Unified Employee screen — VIEW / CREATE / EDIT / DELETE are the four AccessTypes
            seed(screenRepo, "Employee", "Employee Management",
                    "EMPLOYEE",
                    "View, add, edit, delete employee records");

            // ════════════════════════════════════════════════════════════════
            // MODULE: ADMIN — Global Settings (Universal master data)
            // ════════════════════════════════════════════════════════════════

            seed(screenRepo, "Global Settings", "Medium",
                    "GLOBAL_MEDIUM",
                    "View, add, edit, delete medium master data");

            seed(screenRepo, "Global Settings", "Grade",
                    "GLOBAL_GRADE",
                    "View, add, edit, delete grade master data");

            seed(screenRepo, "Global Settings", "Section",
                    "GLOBAL_SECTION",
                    "View, add, edit, delete section master data");

            seed(screenRepo, "Global Settings", "Category",
                    "GLOBAL_CATEGORY",
                    "View, add, edit, delete category master data");

            seed(screenRepo, "Global Settings", "Cast",
                    "GLOBAL_CAST",
                    "View, add, edit, delete cast master data");

            seed(screenRepo, "Global Settings", "Bank",
                    "GLOBAL_BANK",
                    "View, add, edit, delete bank master data");

            seed(screenRepo, "Global Settings", "Fee Head",
                    "GLOBAL_FEEHEAD",
                    "View, add, edit, delete fee head master data");

            seed(screenRepo, "Global Settings", "Discount Head",
                    "GLOBAL_DISCOUNTHEAD",
                    "View, add, edit, delete discount head master data");

            seed(screenRepo, "Global Settings", "Fine Head",
                    "GLOBAL_FINEHEAD",
                    "View, add, edit, delete fine head master data");

            // ════════════════════════════════════════════════════════════════
            // MODULE: EXAMINATION
            // ════════════════════════════════════════════════════════════════

            seed(screenRepo, "Global Settings", "Subjects",
                    "GLOBAL_SUBJECT",
                    "View, add, edit, delete subject master data");

            seed(screenRepo, "Global Settings", "Paper Types",
                    "GLOBAL_EXAM_PART",
                    "View, add, edit, delete paper type master data");

            seed(screenRepo, "Examination", "Grade & Division Scales",
                    "EXAM_SCALE",
                    "View, add, edit, delete grade and division scales");

            seed(screenRepo, "Examination", "Wings",
                    "EXAM_WING",
                    "View, add, edit, delete grade wings");

            seed(screenRepo, "Examination", "Grade Exam Setup",
                    "EXAM_CLASS_SETUP",
                    "Set the subjects, papers and marks of a grade for an exam");

            seed(screenRepo, "Examination", "Exam Timetable",
                    "EXAM_TIMETABLE",
                    "Set the date and time of exam papers");
            renameScreen(screenRepo, "EXAM_CLASS_SETUP", "Grade Exam Setup");

            seed(screenRepo, "Examination", "Optional Subject Choice",
                    "EXAM_SUBJECT_CHOICE",
                    "Choose the optional subject of each student");

            seed(screenRepo, "Examination", "Roll Numbers & Eligibility",
                    "EXAM_ROLL_NUMBERS",
                    "Give exam roll numbers and mark who may sit the exam");

            seed(screenRepo, "Examination", "Marks Entry",
                    "EXAM_MARKS",
                    "Enter, upload and submit exam marks");
            seed(screenRepo, "Examination", "Result Processing", "EXAM_RESULTS", "Work out totals, pass/fail, grades, division and rank");

            seed(screenRepo, "Examination", "Exam Timetable Print",
                    "EXAM_REPORT_TIMETABLE",
                    "Print the exam timetable and write its notes");

            seed(screenRepo, "Examination", "Exam Roll List",
                    "EXAM_REPORT_ROLL_LIST",
                    "Print the exam roll list");

            seed(screenRepo, "Examination", "Admit Cards",
                    "EXAM_REPORT_ADMIT_CARD",
                    "Print admit cards");

            seed(screenRepo, "Examination", "Desk Slips",
                    "EXAM_REPORT_DESK_SLIP",
                    "Print desk slips");

            seed(screenRepo, "Examination", "Attendance Sheets",
                    "EXAM_REPORT_ATTENDANCE_SHEET",
                    "Print exam attendance sheets");

            seed(screenRepo, "Examination", "Award Blanks",
                    "EXAM_REPORT_AWARD_BLANK",
                    "Print blank marks sheets");

            seed(screenRepo, "Examination", "Report Cards",
                    "EXAM_REPORT_CARD",
                    "Print students' report cards");

            seed(screenRepo, "Examination", "Mark Sheets",
                    "EXAM_REPORT_MARK_SHEET",
                    "Print entered marks question by question");

            seed(screenRepo, "Examination", "Tabulation Register",
                    "EXAM_REPORT_TABULATION",
                    "Print the tabulation register");

            seed(screenRepo, "Examination", "Result Analysis",
                    "EXAM_REPORT_ANALYSIS",
                    "Print pass percentage, subject-wise figures and toppers");

            // ════════════════════════════════════════════════════════════════
            // MODULE: ADMIN — Admin Configuration
            // ════════════════════════════════════════════════════════════════

            seed(screenRepo, "Admin", "Academic Year",
                    "ADMIN_ACYEAR",
                    "View, add and edit academic years");

            seed(screenRepo, "Admin", "Month Mapping",
                    "ADMIN_MONTH_MAP",
                    "Generate and manage month mappings for a session");

            seed(screenRepo, "Admin", "Fee Date",
                    "ADMIN_FEEDATE",
                    "Add and delete fee due dates");

            seed(screenRepo, "Admin", "Fine",
                    "ADMIN_FINE",
                    "View, add, edit, delete fine configuration");

            seed(screenRepo, "Admin", "Family Mapping",
                    "ADMIN_FAMILY_MAPPING",
                    "Map students to parent (family) accounts by Mobile 1, one by one or in bulk");

            seed(screenRepo, "Admin", "Fee-Grade Mapping",
                    "ADMIN_FEE_CLASS",
                    "Map fee heads to grades (fee-class map)");

            seed(screenRepo, "Admin", "Fee-Month Mapping",
                    "ADMIN_FEE_MONTH",
                    "Map fees to months (fee-month map)");

            seed(screenRepo, "Admin", "Discount-Grade Mapping",
                    "ADMIN_DISCOUNT_CLASS",
                    "Map discount heads to grades");

            seed(screenRepo, "Admin", "Discount-Month Mapping",
                    "ADMIN_DISCOUNT_MONTH",
                    "Map discounts to months");

            seed(screenRepo, "Admin", "Full-Payment Discount",
                    "ADMIN_FULL_PAYMENT",
                    "Configure full-payment discount rules");

            seed(screenRepo, "Admin", "Holiday Calendar",
                    "ADMIN_HOLIDAY",
                    "Add and delete school holidays");

            seed(screenRepo, "Admin", "Examination",
                    "ADMIN_EXAM",
                    "View, add, delete examination records");

            seed(screenRepo, "Admin", "Examination Date / Details",
                    "ADMIN_EXAM_DATE",
                    "Add and delete examination schedule details");

            seed(screenRepo, "Admin", "Report Settings (Select Columns)",
                    "ADMIN_REPORT_SETTINGS",
                    "Configure which columns appear in reports");

            // ── User / Role management (ADMIN/SUPERADMIN only) ──────────────

            seed(screenRepo, "Admin", "Role-User Mapping",
                    "ADMIN_USERROLE",
                    "Assign roles to users");

            seed(screenRepo, "Admin", "User Permissions",
                    "ADMIN_USER_PERMISSIONS",
                    "Set fine-grained action permissions for each user");

            // ── School / Customer (SUPERADMIN only — shown for completeness) ─

            seed(screenRepo, "Admin", "Customer Management",
                    "ADMIN_CUSTOMER",
                    "View, add, edit, delete customer (school group) records");

            seed(screenRepo, "Admin", "School / Branch Management",
                    "ADMIN_SCHOOL",
                    "View, add, edit, delete school / branch records");

            seed(screenRepo, "Admin", "Student Regional-Language Details",
                    "ADMIN_STUDENT_REGIONAL",
                    "Download/upload regional-language (e.g. Hindi) name & address details for students");

            seed(screenRepo, "Admin", "Mobile Users",
                    "ADMIN_MOBILE_USERS",
                    "View mobile app family accounts; reset a family's password or force-logout their sessions");

            // ════════════════════════════════════════════════════════════════
            // MODULE: MESSAGE / COMMUNICATION
            // ════════════════════════════════════════════════════════════════

            seed(screenRepo, "Message", "Send Message / Notification",
                    "MESSAGE_SEND",
                    "Send messages and notifications to students");

            seed(screenRepo, "Message", "View Notifications",
                    "MESSAGE_VIEW",
                    "View sent notification history and replies");
        };
    }

    // ── Helper ───────────────────────────────────────────────────────────────

    private void seed(AppScreenRepository repo,
                      String module, String screenName,
                      String screenKey, String description) {
        if (repo.findByScreenKey(screenKey).isEmpty()) {
            repo.save(new AppScreen(module, screenName, screenKey, description));
        }
    }

    /** One-time-per-difference rename: updates an already-seeded screen's display
     *  name if it doesn't already match, and does nothing otherwise (safe to leave
     *  running on every startup — becomes a no-op once every DB has caught up). */
    private void renameScreen(AppScreenRepository repo, String screenKey, String newScreenName) {
        repo.findByScreenKey(screenKey).ifPresent(screen -> {
            if (!newScreenName.equals(screen.getScreenName())) {
                screen.setScreenName(newScreenName);
                repo.save(screen);
            }
        });
    }
}