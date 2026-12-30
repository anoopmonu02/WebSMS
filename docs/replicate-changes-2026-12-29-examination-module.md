# Examination module (stages 1 to 7) - changes of 29 Dec 2026

Nothing was added to Git, committed or pushed.

## Before starting the new build
1. Back up the database.
2. Run `db/exam_module.sql` (safe to run again). It must run **before** the new build starts, otherwise Hibernate creates the tables without the cascade rules and defaults.
3. Build and start. `pom.xml` and the properties files are unchanged.
4. Give STAFF users permission for the new screens (Admin Config > User Permissions).

## Where things are
| Area | Menu |
|---|---|
| Subjects, Paper Types | Global Settings |
| Scales, wings, setup, timetable, choices, roll numbers, marks, results | Examination |
| Printed reports | Reports > Exam Reports |
| Letterhead, logo, principal stamp | Admin Config > App Config > School Profile |
| Exam defaults, signature labels | Admin Config > App Config > Examination |

## Test order
1. Add subjects and paper types.
2. Add a grade scale and a division scale.
3. Add an examination and set its **Exam Type** (Rank prints only on an Annual card). Set the type on your existing examinations too.
4. Add exam dates (start, end, result date).
5. Grade Exam Setup, then Timetable.
6. Optional subject choice (only if the grade has a choice group).
7. Roll Numbers & Eligibility.
8. Marks Entry: save, submit, unlock, Excel download and upload.
9. Result Processing.
10. Every page under Reports > Exam Reports, and print one report card on paper.

## Choices made that you may want to change
- The report card uses your new design, half-yearly option A.
- Attendance on the card is a percentage or hidden (the month-by-month choices were removed because the new card never prints them).
- Signature labels default to Guardian, Class Teacher, Principal. Type "Guardian's Sign" and so on in App Config if you want that wording.
- "Examinations" and "Exam Details" appear under both Admin Config and Examination.
- Exam Reports is under the Reports menu. STAFF now see that menu too, but only the Exam Reports group; Fee Report and Student Report stay hidden from them.
- The old result upload screen is unchanged.

## Not verified
- Nothing was run against a real MySQL database. Screens were tested against an in-memory stand-in; the SQL script was compared with the entities but never executed.
- Blocking the delete of an exam that has a setup or results (depends on the database foreign keys).
- Optional subject choice with a real choice group, and printing on paper.
- Parent app (stage 8) is not built.

## Changed files (13)
- `src/main/java/com/smsweb/sms/config/RoleInitializer.java`
- `src/main/java/com/smsweb/sms/config/WebSecurityConfig.java`
- `src/main/java/com/smsweb/sms/controllers/admin/AppConfigController.java`
- `src/main/java/com/smsweb/sms/controllers/admin/GlobalController.java`
- `src/main/java/com/smsweb/sms/models/admin/ExamDetails.java`
- `src/main/java/com/smsweb/sms/models/admin/Examination.java`
- `src/main/java/com/smsweb/sms/services/admin/ExaminationService.java`
- `src/main/resources/templates/admin/add-examination-details.html`
- `src/main/resources/templates/admin/add-examination.html`
- `src/main/resources/templates/admin/app-config.html`
- `src/main/resources/templates/admin/examination.html`
- `src/main/resources/templates/admin/examination_date.html`
- `src/main/resources/templates/base.html`

## New files (139, plus this note)
- `db/exam_module.sql`
- `src/main/java/com/smsweb/sms/controllers/admin/AppConfigExamController.java`
- `src/main/java/com/smsweb/sms/controllers/exam/ExamActions.java`
- `src/main/java/com/smsweb/sms/controllers/exam/ExamCatalogController.java`
- `src/main/java/com/smsweb/sms/controllers/exam/ExamLayer2Controller.java`
- `src/main/java/com/smsweb/sms/controllers/exam/ExamLayer3Controller.java`
- `src/main/java/com/smsweb/sms/controllers/exam/ExamMarkController.java`
- `src/main/java/com/smsweb/sms/controllers/exam/ExamPrintController.java`
- `src/main/java/com/smsweb/sms/controllers/exam/ExamResultController.java`
- `src/main/java/com/smsweb/sms/controllers/exam/ExamSetupController.java`
- `src/main/java/com/smsweb/sms/controllers/exam/PrintHeaderController.java`
- `src/main/java/com/smsweb/sms/models/exam/EntryMode.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamClassScheme.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamClassSubject.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamClassSubjectPart.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamElectiveGroup.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamEntity.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamMark.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamMarkLog.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamMarkSheet.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamPart.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamPrintText.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamResult.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamResultPaper.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamResultRun.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamResultSubject.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamStudent.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamSubjectComponent.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamTimetableEntry.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamType.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamWing.java`
- `src/main/java/com/smsweb/sms/models/exam/ExamWingGrade.java`
- `src/main/java/com/smsweb/sms/models/exam/GradeEntry.java`
- `src/main/java/com/smsweb/sms/models/exam/GradeScale.java`
- `src/main/java/com/smsweb/sms/models/exam/GradeScaleBand.java`
- `src/main/java/com/smsweb/sms/models/exam/PrintHeader.java`
- `src/main/java/com/smsweb/sms/models/exam/ResultType.java`
- `src/main/java/com/smsweb/sms/models/exam/RollNoOrder.java`
- `src/main/java/com/smsweb/sms/models/exam/ScaleType.java`
- `src/main/java/com/smsweb/sms/models/exam/StudentSubjectChoice.java`
- `src/main/java/com/smsweb/sms/models/exam/Subject.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamClassSchemeRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamMarkLogRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamMarkRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamMarkSheetRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamPartRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamPrintTextRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamResultRunRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamStudentRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamTimetableRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/ExamWingRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/GradeScaleRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/PrintHeaderRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/StudentSubjectChoiceRepository.java`
- `src/main/java/com/smsweb/sms/repositories/exam/SubjectRepository.java`
- `src/main/java/com/smsweb/sms/services/exam/BandInput.java`
- `src/main/java/com/smsweb/sms/services/exam/BandRules.java`
- `src/main/java/com/smsweb/sms/services/exam/ClassSetupService.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamFeeDueService.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamLookup.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamMarkService.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamPartService.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamPrintService.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamRegisterService.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamResultService.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamSettings.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamSettingsService.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamText.java`
- `src/main/java/com/smsweb/sms/services/exam/ExamWingService.java`
- `src/main/java/com/smsweb/sms/services/exam/GradeScaleForm.java`
- `src/main/java/com/smsweb/sms/services/exam/GradeScaleService.java`
- `src/main/java/com/smsweb/sms/services/exam/MarkRules.java`
- `src/main/java/com/smsweb/sms/services/exam/MarkWorkbook.java`
- `src/main/java/com/smsweb/sms/services/exam/MarksData.java`
- `src/main/java/com/smsweb/sms/services/exam/PrintHeaderForm.java`
- `src/main/java/com/smsweb/sms/services/exam/PrintHeaderService.java`
- `src/main/java/com/smsweb/sms/services/exam/PrintHeaderView.java`
- `src/main/java/com/smsweb/sms/services/exam/RegisterData.java`
- `src/main/java/com/smsweb/sms/services/exam/ReportCardData.java`
- `src/main/java/com/smsweb/sms/services/exam/ReportCardService.java`
- `src/main/java/com/smsweb/sms/services/exam/ResultData.java`
- `src/main/java/com/smsweb/sms/services/exam/ResultRules.java`
- `src/main/java/com/smsweb/sms/services/exam/RollNumberService.java`
- `src/main/java/com/smsweb/sms/services/exam/RollWords.java`
- `src/main/java/com/smsweb/sms/services/exam/SetupData.java`
- `src/main/java/com/smsweb/sms/services/exam/SetupRules.java`
- `src/main/java/com/smsweb/sms/services/exam/StudentOrder.java`
- `src/main/java/com/smsweb/sms/services/exam/SubjectChoiceService.java`
- `src/main/java/com/smsweb/sms/services/exam/SubjectService.java`
- `src/main/java/com/smsweb/sms/services/exam/TimetableData.java`
- `src/main/java/com/smsweb/sms/services/exam/TimetableService.java`
- `src/main/resources/static/css/exam-components.css`
- `src/main/resources/static/css/exam-dialogs.css`
- `src/main/resources/static/css/exam-list-table.css`
- `src/main/resources/static/css/exam-marks.css`
- `src/main/resources/static/css/exam-print.css`
- `src/main/resources/static/css/exam-results.css`
- `src/main/resources/static/css/exam-setup.css`
- `src/main/resources/static/js/exam-choices.js`
- `src/main/resources/static/js/exam-common.js`
- `src/main/resources/static/js/exam-list-table.js`
- `src/main/resources/static/js/exam-marks.js`
- `src/main/resources/static/js/exam-masters.js`
- `src/main/resources/static/js/exam-report-preview.js`
- `src/main/resources/static/js/exam-results.js`
- `src/main/resources/static/js/exam-rolls.js`
- `src/main/resources/static/js/exam-scale.js`
- `src/main/resources/static/js/exam-setup.js`
- `src/main/resources/static/js/exam-timetable.js`
- `src/main/resources/static/js/exam-ui.js`
- `src/main/resources/templates/admin/config-tabs/exam-tab.html`
- `src/main/resources/templates/admin/config-tabs/school-profile-card.html`
- `src/main/resources/templates/admin/edit-examination-details.html`
- `src/main/resources/templates/components/exam-ui.html`
- `src/main/resources/templates/components/print-header.html`
- `src/main/resources/templates/exam/class-setup.html`
- `src/main/resources/templates/exam/grade-scale-form.html`
- `src/main/resources/templates/exam/grade-scale.html`
- `src/main/resources/templates/exam/marks.html`
- `src/main/resources/templates/exam/print/admit-cards.html`
- `src/main/resources/templates/exam/print/analysis.html`
- `src/main/resources/templates/exam/print/attendance.html`
- `src/main/resources/templates/exam/print/award-blank.html`
- `src/main/resources/templates/exam/print/desk-slips.html`
- `src/main/resources/templates/exam/print/mark-sheet.html`
- `src/main/resources/templates/exam/print/marks-list.html`
- `src/main/resources/templates/exam/print/message.html`
- `src/main/resources/templates/exam/print/report-cards.html`
- `src/main/resources/templates/exam/print/tabulation.html`
- `src/main/resources/templates/exam/print/timetable.html`
- `src/main/resources/templates/exam/report-select.html`
- `src/main/resources/templates/exam/results.html`
- `src/main/resources/templates/exam/roll-list-print.html`
- `src/main/resources/templates/exam/roll-numbers.html`
- `src/main/resources/templates/exam/subject-choice.html`
- `src/main/resources/templates/exam/timetable.html`
- `src/main/resources/templates/exam/wing.html`
- `src/main/resources/templates/universal/exam-part.html`
- `src/main/resources/templates/universal/subject.html`

## Later the same day
- Subjects and Paper Types now use the same screen style as Section (table list, separate Add and Edit pages).
- New: `templates/universal/add-subject.html`, `edit-subject.html`, `add-exam-part.html`, `edit-exam-part.html`, `templates/components/flash-toast.html`.
- Changed: `ExamCatalogController`, `ExamActions`, `SubjectService`, `ExamPartService`, `universal/subject.html`, `universal/exam-part.html`.
- Subjects and Paper Types: Status column and Active checkbox removed from the screens. A saved row is always active. Delete is unchanged: a used item cannot be deleted.
- Grade & Division Scales, Wings and Grade Exam Setup now use the same screen style as the other forms. Wings has separate Add/Edit pages (`templates/exam/wing-form.html`). Status column and Active checkbox removed from Scales and Wings. Change exam dates: buttons centred. `static/js/exam-masters.js` is no longer used.
- UI: Timetable, Optional Subject Choice, Roll Numbers, Marks Entry and Result Processing restyled to the project UI. Student and Father Name are separate columns (no avatar circle). Roll Numbers and Results use DataTables; Marks Entry has search only (no paging/sorting). Confirmations use the browser popup. ExamLayer3Controller and ExamMarkController load DataTables (page=datatable). No DB change.
- UI: Grade Exam Setup, Timetable, Subject Choice, Roll Numbers, Marks Entry and Result Processing now use the full content width (col-12 instead of col-md-10 offset-md-1).
- Report card (all exam types), customer request: Mobile No. moved inside the Guardian's Sign box, full-width mobile row removed; single thin page border; default labels print as "Guardian's Sign", "Class Teacher's Sign", "Principal's Sign" (labels worded in App Config are kept). Rank stays Annual only.
- UI: Scales and Wings (list and add/edit pages) now use the full content width.
- Report card: the school logo prints as a faded watermark behind the card (all exam types); nothing when no logo is uploaded.
- Hid the old Student > Exam Result (upload) menu item and its divider (templates/base.html, Thymeleaf comment). Page URL still works.
- Publish results to the parent app: Publish/Unpublish on Result Processing (Admin/SuperAdmin), columns exam_result_run.published_at/published_by (added to db/exam_module.sql, safe to re-run), processing again unpublishes, "Result Declared" push on publish. /api/v1/results now returns published results plus old uploaded ones (published wins for the same exam, latest exam first). New GET /api/v1/results/subjects?examId= for subject-wise marks (published only). New files: ExamResultRepository, MobileExamResultService.
