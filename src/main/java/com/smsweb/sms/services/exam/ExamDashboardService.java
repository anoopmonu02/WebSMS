package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.exam.ExamClassScheme;
import com.smsweb.sms.models.exam.ExamClassSubject;
import com.smsweb.sms.models.exam.ExamResultRun;
import com.smsweb.sms.models.universal.Grade;
import com.smsweb.sms.repositories.admin.ExamDetailsRepository;
import com.smsweb.sms.repositories.exam.ExamClassSchemeRepository;
import com.smsweb.sms.repositories.exam.ExamMarkSheetRepository;
import com.smsweb.sms.repositories.exam.ExamResultRunRepository;
import com.smsweb.sms.repositories.exam.ExamStudentRepository;
import com.smsweb.sms.repositories.exam.StudentSubjectChoiceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** The figures of the examination section on the dashboard. Counts only; no student details. */
@Service
public class ExamDashboardService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    private final ExamDetailsRepository exams;
    private final ExamClassSchemeRepository schemes;
    private final ExamStudentRepository examStudents;
    private final ExamMarkSheetRepository sheets;
    private final ExamResultRunRepository runs;
    private final StudentSubjectChoiceRepository choices;

    public ExamDashboardService(ExamDetailsRepository exams, ExamClassSchemeRepository schemes,
                                ExamStudentRepository examStudents, ExamMarkSheetRepository sheets,
                                ExamResultRunRepository runs, StudentSubjectChoiceRepository choices) {
        this.exams = exams;
        this.schemes = schemes;
        this.examStudents = examStudents;
        this.sheets = sheets;
        this.runs = runs;
        this.choices = choices;
    }

    public record NextExam(String name, String dates, String when) {
    }

    public record ClassSheets(String name, int submitted, int total) {
        public int pending() {
            return total - submitted;
        }
    }

    public record Marks(Long examId, String examName, List<ClassSheets> classes) {
        public int total() {
            return classes.stream().mapToInt(ClassSheets::total).sum();
        }

        public int pending() {
            return classes.stream().mapToInt(ClassSheets::pending).sum();
        }

        public int submittedPercent() {
            return total() == 0 ? 0 : (total() - pending()) * 100 / total();
        }

        /** Only the classes with work left, the most pending first, so a long list stays short. */
        public List<ClassSheets> open() {
            return classes.stream().filter(c -> c.pending() > 0)
                    .sorted(Comparator.comparingInt(ClassSheets::pending).reversed())
                    .toList();
        }

        public int completeClasses() {
            return classes.size() - open().size();
        }
    }

    public record Result(Long examId, String examName, long passed, long failed, long absent) {
        public long total() {
            return passed + failed + absent;
        }

        public long passPercent() {
            return total() == 0 ? 0 : Math.round(passed * 100.0 / total());
        }

        /** The ring of the chart: pass, then fail, then absent. */
        public String ring() {
            double pass = total() == 0 ? 0 : passed * 100.0 / total();
            double fail = total() == 0 ? 0 : pass + failed * 100.0 / total();
            return String.format(Locale.ROOT,
                    "background: conic-gradient(#10b981 0 %.2f%%, #fb7185 %.2f%% %.2f%%, #cbd5e1 %.2f%% 100%%)",
                    pass, pass, fail, fail);
        }
    }

    public record View(NextExam next, Marks marks, long waitingToPublish, Result result) {
    }

    /** Empty when the branch has no exam in this session, so the section is not shown. */
    @Transactional(readOnly = true)
    public Optional<View> view(Long schoolId, Long yearId, LocalDate today) {
        List<ExamDetails> all = exams.findAllByAcademicYear_IdAndSchool_Id(yearId, schoolId);
        if (all.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new View(next(all, today), marks(all, schoolId, yearId, today),
                runs.countByExamDetails_School_IdAndExamDetails_AcademicYear_IdAndPublishedAtIsNull(schoolId, yearId),
                result(schoolId, yearId)));
    }

    /** The first exam that has not ended yet. */
    private NextExam next(List<ExamDetails> all, LocalDate today) {
        return all.stream()
                .filter(e -> e.getExamStartDate() != null && !end(e).isBefore(today))
                .min(Comparator.comparing(ExamDetails::getExamStartDate))
                .map(e -> {
                    LocalDate start = day(e.getExamStartDate());
                    long days = ChronoUnit.DAYS.between(today, start);
                    String when = days <= 0 ? "going on" : days == 1 ? "starts tomorrow" : "starts in " + days + " days";
                    return new NextExam(name(e), DAY.format(start) + " - " + DAY.format(end(e)), when);
                })
                .orElse(null);
    }

    /** Mark sheets of the exam that started last; a sheet counts only if a student has to be marked in it. */
    private Marks marks(List<ExamDetails> all, Long schoolId, Long yearId, LocalDate today) {
        ExamDetails exam = all.stream()
                .filter(e -> e.getExamStartDate() != null && !day(e.getExamStartDate()).isAfter(today))
                .max(Comparator.comparing(ExamDetails::getExamStartDate))
                .orElse(null);
        if (exam == null) {
            return null;
        }
        List<Object[]> students = examStudents.requiredStudents(exam.getId(), schoolId, yearId);
        Map<String, List<Object[]>> byClass = new HashMap<>();
        students.forEach(s -> byClass.computeIfAbsent(s[0] + "|" + s[1], k -> new ArrayList<>()).add(s));

        List<ExamClassScheme> setups = schemes.findWithSubjects(exam.getId());
        Set<String> chosen = chosen(setups, students, yearId);
        Set<String> submitted = new HashSet<>();
        sheets.submittedSheets(exam.getId()).forEach(s -> submitted.add(s[0] + "|" + s[1]));

        Map<Long, int[]> counts = new TreeMap<>();
        Map<Long, String> names = new HashMap<>();
        for (ExamClassScheme setup : setups) {
            Grade grade = setup.getGrade();
            names.put(grade.getId(), ExamLookup.gradeLabel(grade));
            int[] count = counts.computeIfAbsent(grade.getId(), k -> new int[2]);
            List<Object[]> mine = byClass.getOrDefault(grade.getId() + "|" + setup.getMedium().getId(), List.of());
            for (ExamClassSubject subject : setup.getSubjects()) {
                Set<Object> sections = new HashSet<>();
                for (Object[] student : mine) {
                    if (takes(subject, student[3], chosen)) {
                        sections.add(student[2]);
                    }
                }
                count[1] += sections.size();
                count[0] += (int) sections.stream().filter(id -> submitted.contains(subject.getId() + "|" + id)).count();
            }
        }
        List<ClassSheets> classes = counts.entrySet().stream()
                .filter(e -> e.getValue()[1] > 0)
                .map(e -> new ClassSheets(names.get(e.getKey()), e.getValue()[0], e.getValue()[1]))
                .toList();
        return new Marks(exam.getId(), name(exam), classes);
    }

    /** "studentId|groupCode|subjectId" of every optional choice, read only when a setup has optional groups. */
    private Set<String> chosen(List<ExamClassScheme> setups, List<Object[]> students, Long yearId) {
        boolean optional = setups.stream().flatMap(s -> s.getSubjects().stream())
                .anyMatch(s -> s.getElectiveGroup() != null);
        if (!optional || students.isEmpty()) {
            return Set.of();
        }
        Set<String> chosen = new HashSet<>();
        choices.findByAcademicYear_IdAndStudent_IdIn(yearId, students.stream().map(s -> (Long) s[3]).toList())
                .forEach(c -> chosen.add(c.getStudent().getId() + "|" + c.getGroupCode() + "|" + c.getSubject().getId()));
        return chosen;
    }

    private static boolean takes(ExamClassSubject subject, Object studentId, Set<String> chosen) {
        return subject.getElectiveGroup() == null || chosen.contains(
                studentId + "|" + subject.getElectiveGroup().getGroupCode() + "|" + subject.getSubject().getId());
    }

    /** Pass and fail of the exam whose result was processed last. */
    private Result result(Long schoolId, Long yearId) {
        ExamResultRun latest = runs
                .findFirstByExamDetails_School_IdAndExamDetails_AcademicYear_IdOrderByProcessedAtDesc(schoolId, yearId)
                .orElse(null);
        if (latest == null) {
            return null;
        }
        ExamDetails exam = latest.getExamDetails();
        Map<String, Long> counts = new HashMap<>();
        runs.resultCounts(exam.getId()).forEach(row -> counts.put((String) row[0], (Long) row[1]));
        return new Result(exam.getId(), name(exam), counts.getOrDefault("PASS", 0L), counts.getOrDefault("FAIL", 0L),
                counts.getOrDefault("ABSENT", 0L));
    }

    private static String name(ExamDetails exam) {
        return exam.getExamination().getExaminationName();
    }

    private static LocalDate end(ExamDetails exam) {
        return day(exam.getExamEndDate() != null ? exam.getExamEndDate() : exam.getExamStartDate());
    }

    private static LocalDate day(Date date) {
        return new Date(date.getTime()).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
