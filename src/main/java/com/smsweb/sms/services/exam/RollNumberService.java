package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.ExamClassScheme;
import com.smsweb.sms.models.exam.ExamStudent;
import com.smsweb.sms.models.exam.RollNoOrder;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.repositories.exam.ExamClassSchemeRepository;
import com.smsweb.sms.repositories.exam.ExamStudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Exam roll numbers and who may sit the exam, for one grade and medium. */
@Service
public class RollNumberService {

    public record Row(Long studentId, Integer rollNo, String name, String fatherName, String section, String srNo,
                      boolean eligible, String note, boolean left, String photo) {
    }

    /** rows are numbered students; waiting are those of the grade without a number yet. */
    public record Screen(boolean hasSetup, Integer rollNoStart, String order, List<Row> rows, List<Row> waiting) {
    }

    public record Eligibility(Long studentId, boolean eligible, String note) {
    }

    public record Eligibilities(List<Eligibility> students) {
    }

    private record Grade(List<AcademicStudent> students, List<ExamStudent> mine, List<ExamStudent> others,
                         Map<Long, ExamStudent> all) {
    }

    private final ExamClassSchemeRepository schemes;
    private final ExamStudentRepository examStudents;
    private final ExamLookup lookup;

    public RollNumberService(ExamClassSchemeRepository schemes, ExamStudentRepository examStudents, ExamLookup lookup) {
        this.schemes = schemes;
        this.examStudents = examStudents;
        this.lookup = lookup;
    }

    @Transactional(readOnly = true)
    public Screen screen(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId) {
        Optional<ExamClassScheme> scheme = scheme(exam, gradeId, mediumId);
        Grade grade = load(school, year, exam, gradeId, mediumId);
        Set<Long> studying = new HashSet<>();
        grade.students().forEach(a -> studying.add(a.getId()));
        List<Row> rows = grade.mine().stream()
                .sorted(Comparator.comparing(ExamStudent::getRollNo))
                .map(e -> row(e.getStudent(), e, !studying.contains(e.getStudent().getId())))
                .toList();
        Set<Long> numbered = new HashSet<>();
        grade.mine().forEach(e -> numbered.add(e.getStudent().getId()));
        RollNoOrder order = scheme.map(ExamClassScheme::getRollNoOrder).orElse(RollNoOrder.SECTION_SR_NO);
        List<Row> waiting = grade.students().stream().filter(a -> !numbered.contains(a.getId()))
                .sorted(StudentOrder.by(order)).map(a -> row(a, null, false)).toList();
        return new Screen(scheme.isPresent(), scheme.map(ExamClassScheme::getRollNoStart).orElse(null),
                order.name(), rows, waiting);
    }

    /** Numbers the whole grade again from the first roll number. Eligibility marks are kept. */
    @Transactional
    public int generate(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId) {
        ExamClassScheme scheme = required(exam, gradeId, mediumId);
        Grade grade = load(school, year, exam, gradeId, mediumId);
        if (grade.students().isEmpty()) {
            throw new IllegalArgumentException("This grade has no active students in this session.");
        }
        List<AcademicStudent> ordered = grade.students().stream()
                .sorted(StudentOrder.by(scheme.getRollNoOrder())).toList();
        int first = scheme.getRollNoStart();
        checkRange(first, first + ordered.size() - 1, grade.others(), ordered);
        /* Old rows go first, so numbers can be given again without a clash. */
        Map<Long, ExamStudent> before = grade.all();
        List<ExamStudent> remove = new ArrayList<>(grade.mine());
        ordered.forEach(a -> {
            ExamStudent old = before.get(a.getId());
            if (old != null && !remove.contains(old)) remove.add(old);
        });
        examStudents.deleteAll(remove);
        examStudents.flush();
        int rollNo = first;
        for (AcademicStudent student : ordered) {
            ExamStudent fresh = entry(exam, student, rollNo++);
            ExamStudent old = before.get(student.getId());
            if (old != null) {
                fresh.setEligible(old.isEligible());
                fresh.setEligibilityNote(old.getEligibilityNote());
            }
            examStudents.save(fresh);
        }
        return ordered.size();
    }

    /** Late admissions get the next numbers after the grade's last one; nobody else changes. */
    @Transactional
    public int numberNew(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId) {
        ExamClassScheme scheme = required(exam, gradeId, mediumId);
        Grade grade = load(school, year, exam, gradeId, mediumId);
        if (grade.mine().isEmpty()) {
            throw new IllegalArgumentException("Generate the roll numbers first.");
        }
        Set<Long> numbered = new HashSet<>();
        grade.mine().forEach(e -> numbered.add(e.getStudent().getId()));
        List<AcademicStudent> waiting = grade.students().stream().filter(a -> !numbered.contains(a.getId()))
                .sorted(StudentOrder.by(scheme.getRollNoOrder())).toList();
        if (waiting.isEmpty()) {
            return 0;
        }
        int first = grade.mine().stream().mapToInt(ExamStudent::getRollNo).max().orElse(0) + 1;
        checkRange(first, first + waiting.size() - 1, grade.others(), waiting);
        /* A student who moved here from another grade gives up the old number. */
        List<ExamStudent> moved = waiting.stream().map(a -> grade.all().get(a.getId())).filter(Objects::nonNull).toList();
        examStudents.deleteAll(moved);
        examStudents.flush();
        int rollNo = first;
        for (AcademicStudent student : waiting) {
            examStudents.save(entry(exam, student, rollNo++));
        }
        return waiting.size();
    }

    @Transactional
    public void saveEligibility(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId,
                                Eligibilities data) {
        Map<Long, ExamStudent> mine = new HashMap<>();
        load(school, year, exam, gradeId, mediumId).mine().forEach(e -> mine.put(e.getStudent().getId(), e));
        if (data == null || data.students() == null) {
            return;
        }
        for (Eligibility item : data.students()) {
            ExamStudent entry = mine.get(item.studentId());
            if (entry == null) {
                throw new IllegalArgumentException("The roll list has changed. Reload the page and try again.");
            }
            String note = StudentOrder.text(item.note());
            if (!item.eligible() && note.isEmpty()) {
                throw new IllegalArgumentException("Write a reason for " + StudentOrder.name(entry.getStudent())
                        + " (roll no. " + entry.getRollNo() + ").");
            }
            if (note.length() > 255) {
                throw new IllegalArgumentException("Keep the note under 255 characters.");
            }
            entry.setEligible(item.eligible());
            entry.setEligibilityNote(note.isEmpty() ? null : note);
        }
    }

    private void checkRange(int first, int last, List<ExamStudent> others, List<AcademicStudent> replaced) {
        Set<Long> ids = new HashSet<>();
        replaced.forEach(a -> ids.add(a.getId()));
        others.stream()
                .filter(e -> !ids.contains(e.getStudent().getId()) && e.getRollNo() >= first && e.getRollNo() <= last)
                .min(Comparator.comparing(ExamStudent::getRollNo))
                .ifPresent(e -> {
                    throw new IllegalArgumentException("Roll numbers " + first + " to " + last + " are needed, but "
                            + e.getRollNo() + " is already used by " + ExamText.classLabel(e.getGrade().getGradeName())
                            + " (" + e.getMedium().getMediumName() + " medium). Change the first roll number in "
                            + "Grade Exam Setup.");
                });
    }

    private static ExamStudent entry(ExamDetails exam, AcademicStudent student, int rollNo) {
        ExamStudent entry = new ExamStudent();
        entry.setExamDetails(exam);
        entry.setStudent(student);
        entry.setGrade(student.getGrade());
        entry.setMedium(student.getMedium());
        entry.setRollNo(rollNo);
        return entry;
    }

    private Grade load(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId) {
        lookup.grade(gradeId);
        lookup.medium(mediumId);
        List<ExamStudent> mine = new ArrayList<>();
        List<ExamStudent> others = new ArrayList<>();
        Map<Long, ExamStudent> all = new HashMap<>();
        for (ExamStudent e : examStudents.findByExamDetails_Id(exam.getId())) {
            all.put(e.getStudent().getId(), e);
            (e.getGrade().getId().equals(gradeId) && e.getMedium().getId().equals(mediumId) ? mine : others).add(e);
        }
        return new Grade(examStudents.activeStudents(school.getId(), year.getId(), mediumId, gradeId), mine, others, all);
    }

    private Optional<ExamClassScheme> scheme(ExamDetails exam, Long gradeId, Long mediumId) {
        return schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), gradeId, mediumId);
    }

    private ExamClassScheme required(ExamDetails exam, Long gradeId, Long mediumId) {
        ExamClassScheme scheme = scheme(exam, gradeId, mediumId).orElseThrow(() -> new IllegalArgumentException(
                "Save the Grade Exam Setup of this grade first; it holds the first roll number."));
        if (scheme.getRollNoStart() < 1) {
            throw new IllegalArgumentException("Set the first roll number in Grade Exam Setup.");
        }
        return scheme;
    }

    private static Row row(AcademicStudent a, ExamStudent e, boolean left) {
        return new Row(a.getId(), e == null ? null : e.getRollNo(), StudentOrder.name(a),
                a.getStudent() == null ? "" : StudentOrder.text(a.getStudent().getFatherName()),
                StudentOrder.section(a), StudentOrder.text(a.getClassSrNo()),
                e == null || e.isEligible(), e == null ? null : e.getEligibilityNote(), left,
                a.getStudent() == null ? null : a.getStudent().getPic());
    }
}
