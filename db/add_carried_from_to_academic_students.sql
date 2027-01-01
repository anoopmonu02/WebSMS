-- Mid Session Migration: link a migrated student's new enrollment row to the old one
--
-- Adds a nullable self reference to academic_students. It is set only by Students > Mid Session
-- Migration (AcademicStudent.carriedFromAcademicStudent) and is NULL for every other row, so
-- no existing data changes. No fee table is touched and no fee row is copied.
--
-- Run once against the application database BEFORE deploying the build that adds the field,
-- so Hibernate (ddl-auto=update) does not create its own, differently named foreign key.
-- Take a database backup first. MySQL 5.7: run during maintenance mode (ALTER on a live table).

ALTER TABLE academic_students ADD COLUMN carried_from_academic_student_id BIGINT NULL;

ALTER TABLE academic_students
  ADD CONSTRAINT fk_academic_students_carried_from
  FOREIGN KEY (carried_from_academic_student_id) REFERENCES academic_students(id);

-- One old row can be migrated out only once, so at most one new row may point to it.
-- MySQL allows many NULLs in a unique index, so ordinary rows are not affected.
ALTER TABLE academic_students
  ADD CONSTRAINT uk_academic_students_carried_from
  UNIQUE (carried_from_academic_student_id);

-- Verify: 3 rows expected (column, foreign key, unique index)
SELECT COLUMN_NAME FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'academic_students' AND COLUMN_NAME = 'carried_from_academic_student_id';
SELECT CONSTRAINT_NAME, CONSTRAINT_TYPE FROM information_schema.TABLE_CONSTRAINTS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'academic_students'
   AND CONSTRAINT_NAME IN ('fk_academic_students_carried_from', 'uk_academic_students_carried_from');

-- Rollback (only if the build is reverted; the column is harmless if left in place):
-- ALTER TABLE academic_students DROP FOREIGN KEY fk_academic_students_carried_from;
-- ALTER TABLE academic_students DROP INDEX uk_academic_students_carried_from;
-- ALTER TABLE academic_students DROP COLUMN carried_from_academic_student_id;
