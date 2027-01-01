-- ============================================================================
-- Examination module: database changes for Web SMS.
--
-- RUN THIS BEFORE STARTING THE NEW BUILD. If the application starts first,
-- Hibernate (ddl-auto=update) creates these tables itself, without the
-- ON DELETE CASCADE rules and default values that are written here.
--
-- Safe to run again. Works on MySQL 5.7 and 8.
-- Adds 23 new tables, and 4 new columns on the examination and exam_details tables. Nothing is renamed or removed.
-- Take a database backup first.
-- ============================================================================

SET NAMES utf8mb4;

-- ============================================================================
-- Stage 1: masters, grade and division scales, wings, report header
-- ============================================================================

CREATE TABLE IF NOT EXISTS subject (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    subject_name  VARCHAR(100) NOT NULL,
    short_name    VARCHAR(20)  NULL,
    local_name    VARCHAR(100) NULL,
    result_type   VARCHAR(10)  NOT NULL,
    sort_order    INT          NOT NULL DEFAULT 0,
    active        BIT(1)       NOT NULL DEFAULT b'1',
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_subject_uuid (uuid),
    UNIQUE KEY uk_subject_name (subject_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_part (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    part_name     VARCHAR(50)  NOT NULL,
    local_name    VARCHAR(100) NULL,
    short_label   VARCHAR(20)  NULL,
    sort_order    INT          NOT NULL DEFAULT 0,
    active        BIT(1)       NOT NULL DEFAULT b'1',
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_part_uuid (uuid),
    UNIQUE KEY uk_exam_part_name (part_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Starting paper types. A name that already exists is left as it is.
INSERT IGNORE INTO exam_part (uuid, part_name, short_label, sort_order, active, creation_date, last_updated) VALUES
    (UNHEX(REPLACE(UUID(), '-', '')), 'Theory', 'THEORY', 1, b'1', NOW(6), NOW(6)),
    (UNHEX(REPLACE(UUID(), '-', '')), 'Practical', 'PRACTICAL', 2, b'1', NOW(6), NOW(6)),
    (UNHEX(REPLACE(UUID(), '-', '')), 'Oral', 'ORAL', 3, b'1', NOW(6), NOW(6)),
    (UNHEX(REPLACE(UUID(), '-', '')), 'Paper I', 'Ist PAPER', 4, b'1', NOW(6), NOW(6)),
    (UNHEX(REPLACE(UUID(), '-', '')), 'Paper II', 'IInd PAPER', 5, b'1', NOW(6), NOW(6)),
    (UNHEX(REPLACE(UUID(), '-', '')), 'Activity', 'ACTIVITY', 6, b'1', NOW(6), NOW(6));

CREATE TABLE IF NOT EXISTS grade_scale (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    school_id     BIGINT       NOT NULL,
    scale_name    VARCHAR(100) NOT NULL,
    scale_type    VARCHAR(10)  NOT NULL,
    active        BIT(1)       NOT NULL DEFAULT b'1',
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_grade_scale_uuid (uuid),
    UNIQUE KEY uk_grade_scale_name (school_id, scale_name),
    CONSTRAINT fk_grade_scale_school FOREIGN KEY (school_id) REFERENCES school (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS grade_scale_band (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    uuid           BINARY(16)   NOT NULL,
    grade_scale_id BIGINT       NOT NULL,
    grade_label    VARCHAR(20)  NOT NULL,
    local_label    VARCHAR(50)  NULL,
    min_percent    DECIMAL(5,2) NOT NULL,
    max_percent    DECIMAL(5,2) NOT NULL,
    remark         VARCHAR(100) NULL,
    sort_order     INT          NOT NULL DEFAULT 0,
    creation_date  DATETIME(6)  NULL,
    last_updated   DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_grade_scale_band_uuid (uuid),
    CONSTRAINT fk_grade_scale_band_scale FOREIGN KEY (grade_scale_id) REFERENCES grade_scale (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_wing (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    school_id     BIGINT       NOT NULL,
    wing_name     VARCHAR(100) NOT NULL,
    local_name    VARCHAR(100) NULL,
    sort_order    INT          NOT NULL DEFAULT 0,
    roll_no_order VARCHAR(20)  NOT NULL DEFAULT 'SECTION_SR_NO',
    active        BIT(1)       NOT NULL DEFAULT b'1',
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_wing_uuid (uuid),
    UNIQUE KEY uk_exam_wing_name (school_id, wing_name),
    CONSTRAINT fk_exam_wing_school FOREIGN KEY (school_id) REFERENCES school (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_wing_grade (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)  NOT NULL,
    exam_wing_id  BIGINT      NOT NULL,
    school_id     BIGINT      NOT NULL,
    grade_id      BIGINT      NOT NULL,
    creation_date DATETIME(6) NULL,
    last_updated  DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_wing_grade_uuid (uuid),
    UNIQUE KEY uk_exam_wing_grade_class (school_id, grade_id),
    CONSTRAINT fk_exam_wing_grade_wing FOREIGN KEY (exam_wing_id) REFERENCES exam_wing (id),
    CONSTRAINT fk_exam_wing_grade_school FOREIGN KEY (school_id) REFERENCES school (id),
    CONSTRAINT fk_exam_wing_grade_grade FOREIGN KEY (grade_id) REFERENCES grade (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Report header, one row per branch. Blank fields fall back to the school record.
CREATE TABLE IF NOT EXISTS print_header (
    id                     BIGINT       NOT NULL AUTO_INCREMENT,
    uuid                   BINARY(16)   NOT NULL,
    school_id              BIGINT       NOT NULL,
    institution_name       VARCHAR(200) NULL,
    institution_name_local VARCHAR(200) NULL,
    sub_line               VARCHAR(200) NULL,
    sub_line_local         VARCHAR(200) NULL,
    address                VARCHAR(500) NULL,
    address_local          VARCHAR(500) NULL,
    phone                  VARCHAR(100) NULL,
    email                  VARCHAR(100) NULL,
    website                VARCHAR(100) NULL,
    logo_file              VARCHAR(255) NULL,
    creation_date          DATETIME(6)  NULL,
    last_updated           DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_print_header_uuid (uuid),
    UNIQUE KEY uk_print_header_school (school_id),
    CONSTRAINT fk_print_header_school FOREIGN KEY (school_id) REFERENCES school (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Printed notes. exam_details_id NULL = the default text for the branch.
CREATE TABLE IF NOT EXISTS exam_print_text (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    uuid            BINARY(16)  NOT NULL,
    school_id       BIGINT      NOT NULL,
    text_type       VARCHAR(30) NOT NULL,
    exam_details_id BIGINT      NULL,
    body            TEXT        NOT NULL,
    creation_date   DATETIME(6) NULL,
    last_updated    DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_print_text_uuid (uuid),
    UNIQUE KEY uk_exam_print_text (school_id, text_type, exam_details_id),
    CONSTRAINT fk_exam_print_text_school FOREIGN KEY (school_id) REFERENCES school (id),
    CONSTRAINT fk_exam_print_text_exam FOREIGN KEY (exam_details_id) REFERENCES exam_details (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @sql := IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                 AND TABLE_NAME = 'examination' AND COLUMN_NAME = 'local_name') = 0,
    'ALTER TABLE examination ADD COLUMN local_name VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                 AND TABLE_NAME = 'examination' AND COLUMN_NAME = 'exam_type') = 0,
    'ALTER TABLE examination ADD COLUMN exam_type VARCHAR(20) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- ============================================================================
-- Stage 2: exam dates, grade exam setup, timetable
-- ============================================================================

-- exam_declared_date stays as it is and is used as the start date.
SET @sql := IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                 AND TABLE_NAME = 'exam_details' AND COLUMN_NAME = 'exam_end_date') = 0,
    'ALTER TABLE exam_details ADD COLUMN exam_end_date DATETIME(6) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                 AND TABLE_NAME = 'exam_details' AND COLUMN_NAME = 'result_date') = 0,
    'ALTER TABLE exam_details ADD COLUMN result_date DATE NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE exam_details SET exam_end_date = exam_declared_date WHERE exam_end_date IS NULL;

CREATE TABLE IF NOT EXISTS exam_class_scheme (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    exam_details_id   BIGINT       NOT NULL,
    grade_id          BIGINT       NOT NULL,
    medium_id         BIGINT       NOT NULL,
    grade_scale_id    BIGINT       NULL,
    division_scale_id BIGINT       NULL,
    pass_percent      DECIMAL(5,2) NOT NULL,
    rank_top_n        INT          NULL,
    card_template     VARCHAR(50)  NULL,
    roll_no_start     INT          NOT NULL,
    roll_no_order     VARCHAR(20)  NOT NULL,
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_class_scheme_uuid (uuid),
    UNIQUE KEY uk_exam_class_scheme (exam_details_id, grade_id, medium_id),
    CONSTRAINT fk_ecs_exam FOREIGN KEY (exam_details_id) REFERENCES exam_details (id),
    CONSTRAINT fk_ecs_grade FOREIGN KEY (grade_id) REFERENCES grade (id),
    CONSTRAINT fk_ecs_medium FOREIGN KEY (medium_id) REFERENCES medium (id),
    CONSTRAINT fk_ecs_gscale FOREIGN KEY (grade_scale_id) REFERENCES grade_scale (id),
    CONSTRAINT fk_ecs_dscale FOREIGN KEY (division_scale_id) REFERENCES grade_scale (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_class_elective_group (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    exam_class_scheme_id BIGINT       NOT NULL,
    group_code           VARCHAR(30)  NOT NULL,
    group_name           VARCHAR(100) NOT NULL,
    choose_count         INT          NOT NULL DEFAULT 1,
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_class_elective_group_uuid (uuid),
    UNIQUE KEY uk_exam_group (exam_class_scheme_id, group_code),
    CONSTRAINT fk_eg_scheme FOREIGN KEY (exam_class_scheme_id) REFERENCES exam_class_scheme (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_class_subject (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    exam_class_scheme_id BIGINT       NOT NULL,
    subject_id           BIGINT       NOT NULL,
    grade_scale_id       BIGINT       NULL,
    elective_group_id    BIGINT       NULL,
    is_optional          BIT(1)       NOT NULL DEFAULT b'0',
    sort_order           INT          NOT NULL DEFAULT 0,
    counts_in_total      BIT(1)       NOT NULL DEFAULT b'1',
    counts_for_result    BIT(1)       NOT NULL DEFAULT b'1',
    pass_marks           DECIMAL(6,2) NULL,
    grade_entry          VARCHAR(12)  NULL,
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_class_subject_uuid (uuid),
    UNIQUE KEY uk_exam_class_subject (exam_class_scheme_id, subject_id),
    CONSTRAINT fk_es_scheme FOREIGN KEY (exam_class_scheme_id) REFERENCES exam_class_scheme (id) ON DELETE CASCADE,
    CONSTRAINT fk_es_subject FOREIGN KEY (subject_id) REFERENCES subject (id),
    CONSTRAINT fk_es_scale FOREIGN KEY (grade_scale_id) REFERENCES grade_scale (id),
    CONSTRAINT fk_es_group FOREIGN KEY (elective_group_id) REFERENCES exam_class_elective_group (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_class_subject_part (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    exam_class_subject_id BIGINT       NOT NULL,
    exam_part_id          BIGINT       NOT NULL,
    max_marks             DECIMAL(6,2) NOT NULL,
    pass_marks            DECIMAL(6,2) NULL,
    entry_mode            VARCHAR(12)  NOT NULL,
    allow_half_marks      BIT(1)       NOT NULL DEFAULT b'0',
    sort_order            INT          NOT NULL DEFAULT 0,
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_class_subject_part_uuid (uuid),
    UNIQUE KEY uk_exam_subject_part (exam_class_subject_id, exam_part_id),
    CONSTRAINT fk_esp_subject FOREIGN KEY (exam_class_subject_id) REFERENCES exam_class_subject (id) ON DELETE CASCADE,
    CONSTRAINT fk_esp_part FOREIGN KEY (exam_part_id) REFERENCES exam_part (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_subject_component (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    exam_class_subject_part_id BIGINT       NOT NULL,
    label                      VARCHAR(50)  NOT NULL,
    max_marks                  DECIMAL(6,2) NOT NULL,
    sort_order                 INT          NOT NULL DEFAULT 0,
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_subject_component_uuid (uuid),
    CONSTRAINT fk_esc_part FOREIGN KEY (exam_class_subject_part_id) REFERENCES exam_class_subject_part (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_timetable (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          BINARY(16)   NOT NULL,
    exam_details_id BIGINT       NOT NULL,
    grade_id        BIGINT       NOT NULL,
    medium_id       BIGINT       NOT NULL,
    subject_id      BIGINT       NOT NULL,
    exam_date       DATE         NOT NULL,
    start_time      TIME         NOT NULL,
    end_time        TIME         NOT NULL,
    remarks         VARCHAR(200) NULL,
    creation_date DATETIME(6)  NULL,
    last_updated  DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_timetable_uuid (uuid),
    UNIQUE KEY uk_exam_timetable (exam_details_id, grade_id, medium_id, subject_id),
    CONSTRAINT fk_et_exam FOREIGN KEY (exam_details_id) REFERENCES exam_details (id),
    CONSTRAINT fk_et_grade FOREIGN KEY (grade_id) REFERENCES grade (id),
    CONSTRAINT fk_et_medium FOREIGN KEY (medium_id) REFERENCES medium (id),
    CONSTRAINT fk_et_subject FOREIGN KEY (subject_id) REFERENCES subject (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- Stage 3: optional subject choice, exam roll numbers
-- ============================================================================

CREATE TABLE IF NOT EXISTS student_subject_choice (
    id                  BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid                BINARY(16)   NOT NULL UNIQUE,
    academic_student_id BIGINT       NOT NULL,
    academic_year_id    BIGINT       NOT NULL,
    group_code          VARCHAR(30)  NOT NULL,
    subject_id          BIGINT       NOT NULL,
    creation_date       DATETIME(6)  NULL,
    last_updated        DATETIME(6)  NULL,
    UNIQUE KEY uk_student_subject_choice (academic_student_id, academic_year_id, group_code, subject_id),
    CONSTRAINT fk_ssc_student FOREIGN KEY (academic_student_id) REFERENCES academic_students (id) ON DELETE CASCADE,
    CONSTRAINT fk_ssc_year FOREIGN KEY (academic_year_id) REFERENCES academic_year (id),
    CONSTRAINT fk_ssc_subject FOREIGN KEY (subject_id) REFERENCES subject (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- grade_id and medium_id keep where the roll number was given, even if the student moves later.
CREATE TABLE IF NOT EXISTS exam_student (
    id                    BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid                  BINARY(16)   NOT NULL UNIQUE,
    exam_details_id       BIGINT       NOT NULL,
    academic_student_id   BIGINT       NOT NULL,
    grade_id              BIGINT       NOT NULL,
    medium_id             BIGINT       NOT NULL,
    roll_no               INT          NOT NULL,
    eligible              BIT(1)       NOT NULL DEFAULT b'1',
    eligibility_note      VARCHAR(255) NULL,
    admit_card_printed_at DATETIME(6)  NULL,
    creation_date         DATETIME(6)  NULL,
    last_updated          DATETIME(6)  NULL,
    UNIQUE KEY uk_exam_student (exam_details_id, academic_student_id),
    UNIQUE KEY uk_exam_student_roll (exam_details_id, roll_no),
    CONSTRAINT fk_es_exam FOREIGN KEY (exam_details_id) REFERENCES exam_details (id),
    CONSTRAINT fk_es_student FOREIGN KEY (academic_student_id) REFERENCES academic_students (id) ON DELETE CASCADE,
    CONSTRAINT fk_es_grade FOREIGN KEY (grade_id) REFERENCES grade (id),
    CONSTRAINT fk_es_medium FOREIGN KEY (medium_id) REFERENCES medium (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ============================================================================
-- Stage 5: marks entry
-- ============================================================================

-- One row per subject of a grade setup and section: its lock state and a version for concurrent edits.
CREATE TABLE IF NOT EXISTS exam_mark_sheet (
    id                    BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid                  BINARY(16)   NOT NULL UNIQUE,
    exam_class_subject_id BIGINT       NOT NULL,
    section_id            BIGINT       NOT NULL,
    status                VARCHAR(10)  NOT NULL,
    submitted_by          VARCHAR(100) NULL,
    submitted_at          DATETIME(6)  NULL,
    version               BIGINT       NOT NULL DEFAULT 0,
    creation_date         DATETIME(6)  NULL,
    last_updated          DATETIME(6)  NULL,
    UNIQUE KEY uk_exam_mark_sheet (exam_class_subject_id, section_id),
    CONSTRAINT fk_ems_subject FOREIGN KEY (exam_class_subject_id) REFERENCES exam_class_subject (id) ON DELETE CASCADE,
    CONSTRAINT fk_ems_section FOREIGN KEY (section_id) REFERENCES section (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- item_key is P<paper id>, C<component id> or G (a grade entered directly).
-- The subject, paper and component keys have no cascade, so entered marks can never be dropped by a setup change.
CREATE TABLE IF NOT EXISTS exam_mark (
    id                         BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid                       BINARY(16)   NOT NULL UNIQUE,
    exam_class_subject_id      BIGINT       NOT NULL,
    academic_student_id        BIGINT       NOT NULL,
    exam_class_subject_part_id BIGINT       NULL,
    exam_subject_component_id  BIGINT       NULL,
    item_key                   VARCHAR(30)  NOT NULL,
    marks                      DECIMAL(6,2) NULL,
    grade_label                VARCHAR(20)  NULL,
    absent                     BIT(1)       NOT NULL DEFAULT b'0',
    creation_date              DATETIME(6)  NULL,
    last_updated               DATETIME(6)  NULL,
    UNIQUE KEY uk_exam_mark (exam_class_subject_id, academic_student_id, item_key),
    CONSTRAINT fk_em_subject FOREIGN KEY (exam_class_subject_id) REFERENCES exam_class_subject (id),
    CONSTRAINT fk_em_student FOREIGN KEY (academic_student_id) REFERENCES academic_students (id) ON DELETE CASCADE,
    CONSTRAINT fk_em_part FOREIGN KEY (exam_class_subject_part_id) REFERENCES exam_class_subject_part (id),
    CONSTRAINT fk_em_component FOREIGN KEY (exam_subject_component_id) REFERENCES exam_subject_component (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- History of changes. Names are copied as text and there are no keys to setup rows, so it outlives them.
CREATE TABLE IF NOT EXISTS exam_mark_log (
    id                    BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid                  BINARY(16)   NOT NULL UNIQUE,
    exam_class_subject_id BIGINT       NOT NULL,
    section_id            BIGINT       NOT NULL,
    academic_student_id   BIGINT       NULL,
    student_name          VARCHAR(150) NULL,
    item_label            VARCHAR(120) NOT NULL,
    old_value             VARCHAR(20)  NULL,
    new_value             VARCHAR(20)  NULL,
    reason                VARCHAR(255) NULL,
    source                VARCHAR(10)  NOT NULL,
    changed_by            VARCHAR(100) NOT NULL,
    creation_date         DATETIME(6)  NULL,
    last_updated          DATETIME(6)  NULL,
    KEY ix_exam_mark_log (exam_class_subject_id, section_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ============================================================================
-- Stage 6: processed results
-- ============================================================================

CREATE TABLE IF NOT EXISTS exam_result_run (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid            BINARY(16)   NOT NULL UNIQUE,
    exam_details_id BIGINT       NOT NULL,
    grade_id        BIGINT       NOT NULL,
    medium_id       BIGINT       NOT NULL,
    processed_by    VARCHAR(100) NOT NULL,
    processed_at    DATETIME(6)  NOT NULL,
    signature       VARCHAR(64)  NOT NULL,
    published_at    DATETIME(6)  NULL,
    published_by    VARCHAR(100) NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    creation_date   DATETIME(6)  NULL,
    last_updated    DATETIME(6)  NULL,
    UNIQUE KEY uk_exam_result_run (exam_details_id, grade_id, medium_id),
    CONSTRAINT fk_err_exam FOREIGN KEY (exam_details_id) REFERENCES exam_details (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_result (
    id                  BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid                BINARY(16)   NOT NULL UNIQUE,
    exam_result_run_id  BIGINT       NOT NULL,
    academic_student_id BIGINT       NOT NULL,
    roll_no             INT          NULL,
    sr_no               VARCHAR(50)  NULL,
    student_name        VARCHAR(200) NOT NULL,
    father_name         VARCHAR(200) NULL,
    section_id          BIGINT       NULL,
    section_name        VARCHAR(50)  NULL,
    total               DECIMAL(8,2) NOT NULL,
    max_total           DECIMAL(8,2) NOT NULL,
    percent             DECIMAL(5,2) NOT NULL,
    result              VARCHAR(10)  NOT NULL,
    division            VARCHAR(20)  NULL,
    rank_no             INT          NULL,
    creation_date       DATETIME(6)  NULL,
    last_updated        DATETIME(6)  NULL,
    UNIQUE KEY uk_exam_result (exam_result_run_id, academic_student_id),
    CONSTRAINT fk_er_run FOREIGN KEY (exam_result_run_id) REFERENCES exam_result_run (id) ON DELETE CASCADE,
    CONSTRAINT fk_er_student FOREIGN KEY (academic_student_id) REFERENCES academic_students (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS exam_result_subject (
    id                    BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid                  BINARY(16)   NOT NULL UNIQUE,
    exam_result_id        BIGINT       NOT NULL,
    exam_class_subject_id BIGINT       NOT NULL,
    subject_name          VARCHAR(150) NOT NULL,
    sort_order            INT          NOT NULL,
    graded                BIT          NOT NULL,
    counted               BIT          NOT NULL,
    obtained              DECIMAL(8,2) NULL,
    max_marks             DECIMAL(8,2) NULL,
    grade_label           VARCHAR(20)  NULL,
    absent                BIT          NOT NULL,
    passed                BIT          NOT NULL,
    creation_date         DATETIME(6)  NULL,
    last_updated          DATETIME(6)  NULL,
    UNIQUE KEY uk_exam_result_subject (exam_result_id, exam_class_subject_id),
    CONSTRAINT fk_ers_result FOREIGN KEY (exam_result_id) REFERENCES exam_result (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- Paper-wise marks of a subject, for report cards.
CREATE TABLE IF NOT EXISTS exam_result_paper (
    exam_result_subject_id BIGINT       NOT NULL,
    paper_order            INT          NOT NULL,
    label                  VARCHAR(100) NOT NULL,
    obtained               DECIMAL(8,2) NOT NULL,
    max_marks              DECIMAL(8,2) NOT NULL,
    absent                 BIT          NOT NULL,
    passed                 BIT          NOT NULL,
    PRIMARY KEY (exam_result_subject_id, paper_order),
    CONSTRAINT fk_erp_subject FOREIGN KEY (exam_result_subject_id) REFERENCES exam_result_subject (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ============================================================================
-- Stage 7: principal stamp on the report card
-- ============================================================================

SET @sql := IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                 AND TABLE_NAME = 'print_header' AND COLUMN_NAME = 'stamp_file') = 0,
    'ALTER TABLE print_header ADD COLUMN stamp_file VARCHAR(255) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Language of the exam report header: 'LOCAL', or NULL / 'EN' for English
SET @sql := IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                 AND TABLE_NAME = 'print_header' AND COLUMN_NAME = 'report_language') = 0,
    'ALTER TABLE print_header ADD COLUMN report_language VARCHAR(5) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ============================================================================
-- Stage 8: publish results to the parent app
-- ============================================================================

-- For a database where exam_result_run was created before these two columns existed.
SET @sql := IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                 AND TABLE_NAME = 'exam_result_run' AND COLUMN_NAME = 'published_at') = 0,
    'ALTER TABLE exam_result_run ADD COLUMN published_at DATETIME(6) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                 AND TABLE_NAME = 'exam_result_run' AND COLUMN_NAME = 'published_by') = 0,
    'ALTER TABLE exam_result_run ADD COLUMN published_by VARCHAR(100) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
