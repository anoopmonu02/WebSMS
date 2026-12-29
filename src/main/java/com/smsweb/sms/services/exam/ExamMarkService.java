package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.*;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.repositories.exam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Marks entry of one exam: which students and cells a sheet has, saving, locking and history. */
@Service
public class ExamMarkService {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH);

    private final ExamClassSchemeRepository schemes;
    private final ExamStudentRepository examStudents;
    private final StudentSubjectChoiceRepository choices;
    private final ExamMarkRepository marks;
    private final ExamMarkSheetRepository sheets;
    private final ExamMarkLogRepository logs;

    public ExamMarkService(ExamClassSchemeRepository schemes, ExamStudentRepository examStudents,
                           StudentSubjectChoiceRepository choices, ExamMarkRepository marks,
                           ExamMarkSheetRepository sheets, ExamMarkLogRepository logs) {
        this.schemes = schemes;
        this.examStudents = examStudents;
        this.choices = choices;
        this.marks = marks;
        this.sheets = sheets;
        this.logs = logs;
    }

    /** Which grade of which exam; the caller has already checked that the exam is this branch's. */
    public record Scope(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId) {
    }

    record Grade(List<ExamStudent> numbered, Set<Long> studying, int withoutRollNo,
                         Map<Long, Set<String>> chosen, Set<String> chosenGroups) {
    }

    @Transactional(readOnly = true)
    public MarksData.Overview overview(Scope scope) {
        Optional<ExamClassScheme> scheme = scheme(scope);
        Grade grade = load(scope);
        Map<Long, String> names = new LinkedHashMap<>();
        grade.numbered().stream().map(e -> e.getStudent().getSection()).filter(Objects::nonNull)
                .sorted(Comparator.comparing(s -> StudentOrder.text(s.getSectionName()), StudentOrder::natural))
                .forEach(s -> names.putIfAbsent(s.getId(), s.getSectionName()));
        List<MarksData.Section> sections = names.entrySet().stream()
                .map(e -> new MarksData.Section(e.getKey(), e.getValue())).toList();
        List<MarksData.SubjectLine> lines = new ArrayList<>();
        for (ExamClassSubject subject : scheme.map(ExamClassScheme::getSubjects).orElse(List.of())) {
            List<MarksData.Column> columns = columns(subject);
            Map<Long, Map<String, ExamMark>> entered = entered(subject);
            Map<Long, String> status = new HashMap<>();
            sheets.findByClassSubject_Id(subject.getId()).forEach(s -> status.put(s.getSectionId(), s.getStatus()));
            List<MarksData.Cell> cells = new ArrayList<>();
            for (MarksData.Section section : sections) {
                int total = 0, done = 0;
                for (ExamStudent e : students(grade, subject, section.id())) {
                    if (!required(grade, e)) continue;
                    total++;
                    Map<String, ExamMark> mine = entered.getOrDefault(e.getStudent().getId(), Map.of());
                    if (columns.stream().allMatch(c -> mine.containsKey(c.key()))) done++;
                }
                cells.add(new MarksData.Cell(section.id(), status.getOrDefault(section.id(), "EMPTY"), done, total));
            }
            lines.add(new MarksData.SubjectLine(subject.getId(), subject.getSubject().getSubjectName(),
                    subject.isOptional(), cells));
        }
        return new MarksData.Overview(scheme.isPresent(), sections, lines, grade.withoutRollNo());
    }

    @Transactional(readOnly = true)
    public MarksData.Sheet sheet(Scope scope, Long classSubjectId, Long sectionId, boolean canUnlock) {
        ExamClassSubject subject = subject(scope, classSubjectId);
        Grade grade = load(scope);
        List<ExamStudent> list = students(grade, subject, sectionId);
        String section = section(grade, sectionId);
        Map<Long, Map<String, ExamMark>> entered = entered(subject);
        Optional<ExamMarkSheet> state = sheets.findByClassSubject_IdAndSectionId(classSubjectId, sectionId);
        List<MarksData.Row> rows = list.stream().map(e -> {
            AcademicStudent a = e.getStudent();
            Map<String, String> values = new LinkedHashMap<>();
            entered.getOrDefault(a.getId(), Map.of()).forEach((key, mark) -> values.put(key, value(mark).text()));
            String flag = !grade.studying().contains(a.getId()) ? "No longer in this grade"
                    : e.isEligible() ? null : "Not eligible";
            return new MarksData.Row(a.getId(), e.getRollNo(), StudentOrder.text(a.getClassSrNo()), StudentOrder.name(a),
                    a.getStudent() == null ? "" : StudentOrder.text(a.getStudent().getFatherName()),
                    required(grade, e), flag, values, a.getStudent() == null ? null : a.getStudent().getPic());
        }).toList();
        int withoutChoice = 0;
        if (subject.getElectiveGroup() != null) {
            String code = subject.getElectiveGroup().getGroupCode();
            withoutChoice = (int) grade.numbered().stream().filter(e -> inSection(e, sectionId))
                    .filter(e -> !grade.chosenGroups().contains(e.getStudent().getId() + "|" + code)).count();
        }
        return new MarksData.Sheet(classSubjectId, sectionId, subject.getSubject().getId(),
                subject.getSubject().getSubjectName(), section,
                state.map(ExamMarkSheet::getStatus).orElse("EMPTY"), state.map(ExamMarkSheet::getSubmittedBy).orElse(null),
                state.map(ExamMarkSheet::getSubmittedAt).map(WHEN::format).orElse(null),
                state.map(ExamMarkSheet::getVersion).orElse(0L), state.isPresent(), canUnlock, withoutChoice,
                columns(subject), rows);
    }

    /**
     * Saves the cells sent; a student or cell that is not sent stays as it is.
     * Once a sheet has been saved, every later change is written to the history.
     */
    @Transactional
    public int save(Scope scope, Long classSubjectId, Long sectionId, MarksData.Save data, String user) {
        ExamClassSubject subject = subject(scope, classSubjectId);
        Grade grade = load(scope);
        section(grade, sectionId);
        Optional<ExamMarkSheet> state = sheets.findByClassSubject_IdAndSectionId(classSubjectId, sectionId);
        check(state, data == null ? 0 : data.version());
        if (data == null || data.rows() == null) {
            return 0;
        }
        String reason = StudentOrder.text(data.reason());
        if (reason.length() > 255) {
            throw new IllegalArgumentException("Keep the reason under 255 characters.");
        }
        Map<Long, ExamStudent> allowed = new HashMap<>();
        students(grade, subject, sectionId).forEach(e -> allowed.put(e.getStudent().getId(), e));
        List<MarksData.Column> columns = columns(subject);
        Map<Long, Map<String, ExamMark>> entered = entered(subject);
        List<ExamMark> remove = new ArrayList<>();
        List<ExamMark> add = new ArrayList<>();
        List<ExamMarkLog> history = new ArrayList<>();
        boolean logged = state.isPresent();
        int changed = 0;
        Set<Long> seen = new HashSet<>();
        for (MarksData.SaveRow row : data.rows()) {
            ExamStudent entry = row == null ? null : allowed.get(row.studentId());
            if (entry == null || !seen.add(row.studentId())) {
                throw new IllegalArgumentException("The student list has changed. Reload the page and try again.");
            }
            String name = StudentOrder.name(entry.getStudent());
            Map<String, ExamMark> mine = entered.getOrDefault(row.studentId(), Map.of());
            Map<String, MarkRules.Value> after = new HashMap<>();
            mine.forEach((key, mark) -> after.put(key, value(mark)));
            for (MarksData.Column column : columns) {
                if (row.values() == null || !row.values().containsKey(column.key())) continue;
                MarkRules.Value fresh;
                try {
                    fresh = MarkRules.parse(row.values().get(column.key()), column.max(), column.halfMarks(), column.grades());
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException(name + " (roll no. " + entry.getRollNo() + "), " + column.label()
                            + ": " + e.getMessage());
                }
                after.put(column.key(), fresh);
                ExamMark old = mine.get(column.key());
                String before = old == null ? "" : value(old).text();
                if (before.equals(fresh.text())) continue;
                changed++;
                if (fresh.empty()) {
                    remove.add(old);
                } else {
                    ExamMark mark = old != null ? old : blank(subject, entry.getStudent(), column.key());
                    mark.setMarks(fresh.marks());
                    mark.setGradeLabel(fresh.grade());
                    mark.setAbsent(fresh.absent());
                    if (old == null) add.add(mark);
                }
                if (logged) {
                    history.add(line(classSubjectId, sectionId, row.studentId(), name, column.label(), before,
                            fresh.text(), reason, data.fromExcel() ? "EXCEL" : "SCREEN", user));
                }
            }
            checkAbsent(columns, after, name, entry.getRollNo());
        }
        if (changed == 0) {
            return 0;
        }
        /* A sheet that was submitted once and reopened needs a reason for every correction. */
        if (state.map(s -> s.getSubmittedAt() != null).orElse(false) && reason.isEmpty()) {
            throw new IllegalArgumentException("These marks were submitted before, so write the reason for the change.");
        }
        marks.deleteAll(remove);
        marks.saveAll(add);
        logs.saveAll(history);
        ExamMarkSheet sheet = state.orElseGet(() -> {
            ExamMarkSheet fresh = new ExamMarkSheet();
            fresh.setClassSubject(subject);
            fresh.setSectionId(sectionId);
            return fresh;
        });
        sheet.setVersion(sheet.getVersion() + 1);
        sheets.saveAndFlush(sheet);
        return changed;
    }

    /** Locks a sheet once every eligible student has marks or AB in every cell. */
    @Transactional
    public void submit(Scope scope, Long classSubjectId, Long sectionId, long version, String user) {
        ExamClassSubject subject = subject(scope, classSubjectId);
        Grade grade = load(scope);
        section(grade, sectionId);
        ExamMarkSheet sheet = sheets.findByClassSubject_IdAndSectionId(classSubjectId, sectionId)
                .orElseThrow(() -> new IllegalArgumentException("Save the marks before submitting."));
        check(Optional.of(sheet), version);
        List<MarksData.Column> columns = columns(subject);
        Map<Long, Map<String, ExamMark>> entered = entered(subject);
        List<ExamStudent> missing = students(grade, subject, sectionId).stream().filter(e -> required(grade, e))
                .filter(e -> {
                    Map<String, ExamMark> mine = entered.getOrDefault(e.getStudent().getId(), Map.of());
                    return !columns.stream().allMatch(c -> mine.containsKey(c.key()));
                }).toList();
        if (!missing.isEmpty()) {
            ExamStudent first = missing.get(0);
            throw new IllegalArgumentException(missing.size() + " student(s) still have empty cells, starting with "
                    + StudentOrder.name(first.getStudent()) + " (roll no. " + first.getRollNo()
                    + "). Enter marks, or AB for absent.");
        }
        sheet.setStatus("SUBMITTED");
        sheet.setSubmittedBy(user);
        sheet.setSubmittedAt(java.time.LocalDateTime.now());
        sheet.setVersion(sheet.getVersion() + 1);
        logs.save(line(classSubjectId, sectionId, null, null, "Sheet submitted", "", "", "", "SCREEN", user));
    }

    /** Reopens a submitted sheet. Only admins get here. */
    @Transactional
    public void unlock(Scope scope, Long classSubjectId, Long sectionId, String reason, String user) {
        subject(scope, classSubjectId);
        String why = ExamText.required(reason, "Reason for unlocking", 255);
        ExamMarkSheet sheet = sheets.findByClassSubject_IdAndSectionId(classSubjectId, sectionId)
                .filter(s -> "SUBMITTED".equals(s.getStatus()))
                .orElseThrow(() -> new IllegalArgumentException("This sheet is not submitted."));
        sheet.setStatus("DRAFT");
        sheet.setVersion(sheet.getVersion() + 1);
        logs.save(line(classSubjectId, sectionId, null, null, "Sheet unlocked", "", "", why, "SCREEN", user));
    }

    @Transactional(readOnly = true)
    public List<MarksData.History> history(Scope scope, Long classSubjectId, Long sectionId) {
        subject(scope, classSubjectId);
        return logs.findTop200ByClassSubjectIdAndSectionIdOrderByIdDesc(classSubjectId, sectionId).stream()
                .map(l -> new MarksData.History(l.getCreationDate() == null ? "" : WHEN.format(l.getCreationDate()),
                        l.getChangedBy(), l.getStudentName(), l.getItemLabel(), l.getOldValue(), l.getNewValue(),
                        l.getReason(), l.getSource()))
                .toList();
    }

    private static void check(Optional<ExamMarkSheet> state, long version) {
        if (state.map(s -> "SUBMITTED".equals(s.getStatus())).orElse(false)) {
            throw new IllegalArgumentException("These marks are submitted and locked. An admin can unlock them.");
        }
        if (state.map(ExamMarkSheet::getVersion).orElse(0L) != version) {
            throw new IllegalArgumentException("Someone else changed these marks. Reload the sheet and try again.");
        }
    }

    /** A student is absent from a whole paper, so its questions cannot mix AB and marks. */
    private static void checkAbsent(List<MarksData.Column> columns, Map<String, MarkRules.Value> values, String name,
                                    Integer rollNo) {
        Map<String, Boolean> papers = new HashMap<>();
        for (MarksData.Column c : columns) {
            MarkRules.Value v = values.get(c.key());
            if (v == null || v.empty()) continue;
            Boolean other = papers.put(c.paper(), v.absent());
            if (other != null && other != v.absent()) {
                throw new IllegalArgumentException(name + " (roll no. " + rollNo + "), " + c.paper()
                        + ": mark the whole paper AB, or none of it.");
            }
        }
    }

    static List<MarksData.Column> columns(ExamClassSubject subject) {
        if (subject.getGradeEntry() == GradeEntry.DIRECT) {
            GradeScale scale = subject.getGradeScale() != null ? subject.getGradeScale() : subject.getScheme().getGradeScale();
            List<String> grades = scale == null ? List.of()
                    : scale.getBands().stream().map(GradeScaleBand::getGradeLabel).toList();
            return List.of(new MarksData.Column("G", "Grade", "Grade", null, false, grades));
        }
        List<MarksData.Column> columns = new ArrayList<>();
        for (ExamClassSubjectPart part : subject.getParts()) {
            String paper = part.getExamPart().getPartName();
            if (part.getEntryMode() == EntryMode.COMPONENTS) {
                for (ExamSubjectComponent c : part.getComponents()) {
                    columns.add(new MarksData.Column("C" + c.getId(), paper, paper + " \u00b7 " + c.getLabel(),
                            c.getMaxMarks(), part.isAllowHalfMarks(), null));
                }
            } else {
                columns.add(new MarksData.Column("P" + part.getId(), paper, paper, part.getMaxMarks(),
                        part.isAllowHalfMarks(), null));
            }
        }
        return columns;
    }

    private static ExamMark blank(ExamClassSubject subject, AcademicStudent student, String key) {
        ExamMark mark = new ExamMark();
        mark.setClassSubject(subject);
        mark.setStudent(student);
        mark.setItemKey(key);
        for (ExamClassSubjectPart part : subject.getParts()) {
            if (key.equals("P" + part.getId())) {
                mark.setPart(part);
            }
            for (ExamSubjectComponent c : part.getComponents()) {
                if (key.equals("C" + c.getId())) {
                    mark.setPart(part);
                    mark.setComponent(c);
                }
            }
        }
        return mark;
    }

    private static MarkRules.Value value(ExamMark m) {
        return new MarkRules.Value(m.getMarks(), m.getGradeLabel(), m.isAbsent());
    }

    Map<Long, Map<String, ExamMark>> entered(ExamClassSubject subject) {
        Map<Long, Map<String, ExamMark>> result = new HashMap<>();
        for (ExamMark m : marks.findByClassSubject_Id(subject.getId())) {
            result.computeIfAbsent(m.getStudent().getId(), k -> new LinkedHashMap<>()).put(m.getItemKey(), m);
        }
        return result;
    }

    private static ExamMarkLog line(Long subjectId, Long sectionId, Long studentId, String name, String item,
                                    String from, String to, String reason, String source, String user) {
        ExamMarkLog log = new ExamMarkLog();
        log.setClassSubjectId(subjectId);
        log.setSectionId(sectionId);
        log.setAcademicStudentId(studentId);
        log.setStudentName(name);
        log.setItemLabel(item.length() > 120 ? item.substring(0, 120) : item);
        log.setOldValue(from);
        log.setNewValue(to);
        log.setReason(reason.isEmpty() ? null : reason);
        log.setSource(source);
        log.setChangedBy(user);
        return log;
    }

    Optional<ExamClassScheme> scheme(Scope scope) {
        return schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(scope.exam().getId(), scope.gradeId(), scope.mediumId());
    }

    /** The subject, only if it is part of this grade's setup of this exam. */
    private ExamClassSubject subject(Scope scope, Long classSubjectId) {
        return scheme(scope).stream().flatMap(s -> s.getSubjects().stream())
                .filter(s -> s.getId().equals(classSubjectId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("That subject is not in this grade's exam setup."));
    }

    Grade load(Scope scope) {
        List<ExamStudent> numbered = examStudents.findByExamDetails_Id(scope.exam().getId()).stream()
                .filter(e -> e.getGrade().getId().equals(scope.gradeId()) && e.getMedium().getId().equals(scope.mediumId()))
                .sorted(Comparator.comparing(ExamStudent::getRollNo)).toList();
        Set<Long> studying = new HashSet<>();
        examStudents.activeStudents(scope.school().getId(), scope.year().getId(), scope.mediumId(), scope.gradeId())
                .forEach(a -> studying.add(a.getId()));
        Set<Long> ids = new HashSet<>();
        numbered.forEach(e -> ids.add(e.getStudent().getId()));
        Map<Long, Set<String>> chosen = new HashMap<>();
        Set<String> groups = new HashSet<>();
        if (!ids.isEmpty()) {
            for (StudentSubjectChoice c : choices.findByAcademicYear_IdAndStudent_IdIn(scope.year().getId(), new ArrayList<>(ids))) {
                chosen.computeIfAbsent(c.getStudent().getId(), k -> new HashSet<>())
                        .add(c.getGroupCode() + "|" + c.getSubject().getId());
                groups.add(c.getStudent().getId() + "|" + c.getGroupCode());
            }
        }
        int without = (int) studying.stream().filter(id -> !ids.contains(id)).count();
        return new Grade(numbered, studying, without, chosen, groups);
    }

    /** Numbered students of a section who take the subject. */
    static List<ExamStudent> students(Grade grade, ExamClassSubject subject, Long sectionId) {
        String key = subject.getElectiveGroup() == null ? null
                : subject.getElectiveGroup().getGroupCode() + "|" + subject.getSubject().getId();
        return grade.numbered().stream().filter(e -> inSection(e, sectionId))
                .filter(e -> key == null || grade.chosen().getOrDefault(e.getStudent().getId(), Set.of()).contains(key))
                .toList();
    }

    private static boolean inSection(ExamStudent e, Long sectionId) {
        return e.getStudent().getSection() != null && e.getStudent().getSection().getId().equals(sectionId);
    }

    /** Submit waits for eligible students who are still studying. */
    static boolean required(Grade grade, ExamStudent e) {
        return e.isEligible() && grade.studying().contains(e.getStudent().getId());
    }

    private static String section(Grade grade, Long sectionId) {
        return grade.numbered().stream().filter(e -> inSection(e, sectionId))
                .map(e -> e.getStudent().getSection().getSectionName()).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("That section has no numbered students."));
    }
}
