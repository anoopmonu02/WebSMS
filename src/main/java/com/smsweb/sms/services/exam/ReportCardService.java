package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.models.student.Attendance;
import com.smsweb.sms.repositories.exam.ExamStudentRepository;
import com.smsweb.sms.repositories.student.AttendanceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

/**
 * Report cards, printed from the processed results. One design serves every grade: the subject columns, the paper
 * rows and the graded subjects follow from what the grade's results hold.
 */
@Service
@Transactional(readOnly = true)
public class ReportCardService {
    private final ExamResultService results;
    private final ExamStudentRepository examStudents;
    private final AttendanceRepository attendance;

    public ReportCardService(ExamResultService results, ExamStudentRepository examStudents,
                             AttendanceRepository attendance) {
        this.results = results;
        this.examStudents = examStudents;
        this.attendance = attendance;
    }

    /** section is the section's name, or null for the whole grade. */
    public ReportCardData.Cards cards(ExamMarkService.Scope scope, String section, ExamSettings settings) {
        ResultData.Page page = results.page(scope);
        if (!page.processed()) {
            throw new IllegalArgumentException("Results of this grade are not processed yet. Process them in "
                    + "Examination > Result Processing, then print the report cards.");
        }
        if (page.outOfDate()) {
            throw new IllegalArgumentException("Marks, students or the grade setup changed after the results were "
                    + "processed. Process the results again, then print the report cards.");
        }
        List<ResultData.Student> students = page.students().stream()
                .filter(s -> section == null || section.isBlank() || section.equals(s.section()))
                .sorted(Comparator.comparing(ResultData.Student::rollNo, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        if (students.isEmpty()) {
            throw new IllegalArgumentException("There is no result to print for this choice.");
        }
        List<String> warnings = new ArrayList<>();
        if (!page.blockers().isEmpty()) {
            warnings.add("Check Result Processing before giving these out: " + String.join(" ", page.blockers()));
        }

        PaperRows paperRows = PaperRows.of(page.students());

        Map<Long, ReportCardData.Attendance> present = "NONE".equals(settings.getAttendanceMode()) ? Map.of()
                : attendance(scope, settings, warnings);

        boolean[] notCounted = {false};
        List<ReportCardData.Card> cards = students.stream().map(s -> {
            List<ReportCardData.Line> lines = new ArrayList<>();
            List<ReportCardData.GradeLine> grades = new ArrayList<>();
            for (ResultData.Subject x : s.subjects()) {
                if (x.graded()) {
                    grades.add(new ReportCardData.GradeLine(x.name(), x.grade() == null ? "" : x.grade()));
                    continue;
                }
                notCounted[0] |= !x.counted();
                lines.add(new ReportCardData.Line(x.name(), x.counted(), paperRows.cells(x),
                        ReportCardData.number(x.max()),
                        x.absent() ? "AB" : ReportCardData.number(x.obtained()), !x.passed()));
            }
            String result = "PASS".equals(s.result()) ? "PASSED" : "FAIL".equals(s.result()) ? "FAILED" : "ABSENT";
            return new ReportCardData.Card(s.rollNo(), s.srNo(), s.name(), s.fatherName(), s.section(), lines, grades,
                    ReportCardData.number(s.total()), ReportCardData.number(s.max()), s.percent().toPlainString(),
                    result, s.division(), s.rank(), present.get(s.studentId()));
        }).toList();
        return new ReportCardData.Cards(cards, paperRows.headings(), notCounted[0], warnings);
    }

    /**
     * The paper rows of one grade's card. Every written paper has its own row; Practical and Oral share the last
     * row. Both kinds of row are always printed, so the card keeps the same shape for every grade.
     */
    private record PaperRows(List<String> written, String practicalOral) {
        private static final Set<String> SHARED = Set.of("practical", "oral");

        static PaperRows of(List<ResultData.Student> students) {
            Set<String> written = new LinkedHashSet<>();
            Set<String> shared = new TreeSet<>(Comparator.reverseOrder()); // "Practical" before "Oral"
            students.stream().flatMap(s -> s.subjects().stream()).filter(x -> !x.graded())
                    .flatMap(x -> x.papers().stream())
                    .forEach(p -> (isShared(p.label()) ? shared : written).add(p.label()));
            return new PaperRows(written.isEmpty() ? List.of("Theory") : List.copyOf(written),
                    shared.isEmpty() ? "Practical" : String.join(" / ", shared));
        }

        private static boolean isShared(String label) {
            return SHARED.contains(label.trim().toLowerCase(Locale.ROOT));
        }

        List<String> headings() {
            List<String> headings = new ArrayList<>(written);
            headings.add(practicalOral);
            return headings;
        }

        List<String> cells(ResultData.Subject subject) {
            List<String> cells = new ArrayList<>(written.stream()
                    .map(label -> cell(subject.papers().stream().filter(p -> p.label().equals(label)).toList()))
                    .toList());
            cells.add(cell(subject.papers().stream().filter(p -> isShared(p.label())).toList()));
            return cells;
        }

        private static String cell(List<ResultData.Paper> papers) {
            if (papers.isEmpty()) return "-";
            if (papers.stream().allMatch(ResultData.Paper::absent)) return "AB";
            return ReportCardData.number(papers.stream().filter(p -> !p.absent() && p.obtained() != null)
                    .map(ResultData.Paper::obtained).reduce(BigDecimal.ZERO, BigDecimal::add));
        }
    }

    /**
     * A student's days present out of the days attendance was taken for their section, so holidays are not
     * counted. The period is the branch's attendance months, or session start to the month of the exam.
     */
    private Map<Long, ReportCardData.Attendance> attendance(ExamMarkService.Scope scope, ExamSettings settings,
                                                           List<String> warnings) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate sessionStart = scope.year().getStartDate();
        LocalDate examDay = scope.exam().getExamStartDate() == null ? LocalDate.now()
                : Instant.ofEpochMilli(scope.exam().getExamStartDate().getTime()).atZone(zone).toLocalDate();
        YearMonth first = YearMonth.from(sessionStart == null ? examDay : sessionStart);
        YearMonth last = YearMonth.from(examDay);
        if (!settings.getAttendanceFrom().isEmpty() && !settings.getAttendanceTo().isEmpty()) {
            YearMonth start = first;
            first = inSession(start, settings.getAttendanceFrom());
            last = inSession(start, settings.getAttendanceTo());
        }
        if (last.isBefore(first)) {
            warnings.add("The attendance months in App Config are not in order, so attendance is blank.");
            return Map.of();
        }
        List<AcademicStudent> studying = examStudents.activeStudents(scope.school().getId(), scope.year().getId(),
                scope.mediumId(), scope.gradeId());
        if (studying.isEmpty()) {
            return Map.of();
        }
        List<Attendance> rows = attendance.findByAcademicStudentInAndAttendanceDateBetween(studying,
                Date.from(first.atDay(1).atStartOfDay(zone).toInstant()),
                Date.from(last.atEndOfMonth().plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1)));

        Map<Long, Long> sectionOf = new HashMap<>();
        studying.forEach(a -> sectionOf.put(a.getId(), a.getSection() == null ? 0L : a.getSection().getId()));
        Map<Long, Set<LocalDate>> taken = new HashMap<>();
        Map<Long, Set<LocalDate>> attended = new HashMap<>();
        for (Attendance a : rows) {
            if (!Attendance.STATUS_ACTIVE.equalsIgnoreCase(a.getStatus()) || a.getAttendanceDate() == null) continue;
            Long id = a.getAcademicStudent().getId();
            LocalDate day = Instant.ofEpochMilli(a.getAttendanceDate().getTime()).atZone(zone).toLocalDate();
            taken.computeIfAbsent(sectionOf.get(id), k -> new HashSet<>()).add(day);
            if (a.isPresent()) attended.computeIfAbsent(id, k -> new HashSet<>()).add(day);
        }
        Map<Long, ReportCardData.Attendance> result = new HashMap<>();
        for (AcademicStudent student : studying) {
            Set<LocalDate> days = taken.getOrDefault(sectionOf.get(student.getId()), Set.of());
            Set<LocalDate> here = attended.getOrDefault(student.getId(), Set.of());
            String percent = days.isEmpty() ? "" : BigDecimal.valueOf(here.size() * 100L)
                    .divide(BigDecimal.valueOf(days.size()), 1, RoundingMode.HALF_UP).toPlainString() + "%";
            result.put(student.getId(), new ReportCardData.Attendance(percent));
        }
        return result;
    }

    /** The month of that name within the twelve months that begin with the session. */
    private static YearMonth inSession(YearMonth start, String month) {
        int number = ExamSettingsService.MONTHS.indexOf(month) + 1;
        return YearMonth.of(number >= start.getMonthValue() ? start.getYear() : start.getYear() + 1, number);
    }
}
