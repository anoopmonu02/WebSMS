package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.*;
import com.smsweb.sms.repositories.exam.ExamMarkSheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * The blank mark sheet lists the students for hand-written marks; the tabulation register and the analysis come from the
 * processed results, so they agree with the report cards.
 */
@Service
@Transactional(readOnly = true)
public class ExamRegisterService {
    private final ExamMarkService marks;
    private final ExamResultService results;

    private final ExamMarkSheetRepository sheets;

    public ExamRegisterService(ExamMarkService marks, ExamResultService results, ExamMarkSheetRepository sheets) {
        this.sheets = sheets;
        this.marks = marks;
        this.results = results;
    }

    /* ── Blank mark sheet ────────────────────────────────────────────────── */

    /**
     * A sheet to fill by hand: the students of one subject and section with empty question boxes. Only the total
     * is typed into Marks Entry. subjectId and section narrow the print; null or blank means all.
     */
    public RegisterData.MarkSheets markSheets(ExamMarkService.Scope scope, Long subjectId, String section) {
        ExamClassScheme scheme = marks.scheme(scope).orElseThrow(() -> new IllegalArgumentException(
                "This grade has no exam setup yet. Save its Grade Exam Setup first."));
        ExamMarkService.Grade grade = marks.load(scope);
        Map<Long, String> sections = new HashMap<>();
        grade.numbered().forEach(e -> {
            if (e.getStudent().getSection() != null) {
                sections.put(e.getStudent().getSection().getId(), e.getStudent().getSection().getSectionName());
            }
        });
        List<Map.Entry<Long, String>> wanted = sections.entrySet().stream()
                .filter(s -> section == null || section.isBlank() || section.equals(s.getValue()))
                .sorted(Map.Entry.comparingByValue(StudentOrder::natural)).toList();

        List<RegisterData.MarkSheet> result = new ArrayList<>();
        for (ExamClassSubject subject : scheme.getSubjects()) {
            if (subjectId != null && !subject.getSubject().getId().equals(subjectId)) continue;
            String subjectName = subject.getSubject().getSubjectName();
            List<MarksData.Column> columns = ExamMarkService.columns(subject);
            List<String> papers = columns.stream().map(MarksData.Column::paper).distinct().toList();
            for (Map.Entry<Long, String> place : wanted) {
                List<ExamStudent> takers = ExamMarkService.students(grade, subject, place.getKey());
                if (takers.isEmpty()) continue;
                List<RegisterData.MarkLine> lines = takers.stream().map(e -> new RegisterData.MarkLine(e.getRollNo(),
                        StudentOrder.text(e.getStudent().getClassSrNo()), StudentOrder.name(e.getStudent()))).toList();
                for (String paper : papers) {
                    List<MarksData.Column> mine = columns.stream().filter(c -> c.paper().equals(paper)).toList();
                    /* A grade is given directly, so there is nothing to add up. */
                    if (mine.get(0).grades() != null) continue;
                    BigDecimal max = mine.stream().map(MarksData.Column::max).reduce(BigDecimal.ZERO, BigDecimal::add);
                    String title = papers.size() > 1 ? subjectName + " - " + paper : subjectName;
                    result.add(new RegisterData.MarkSheet(title, place.getValue(), RegisterData.marks(max), lines));
                }
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("There is nothing to print for this choice. Check that the students "
                    + "have exam roll numbers and, for an optional subject, have chosen it.");
        }
        return new RegisterData.MarkSheets(result);
    }

    /* ── Marks check list ────────────────────────────────────────────────── */

    /** One column of the check list: a paper of a subject, or of the subjects students choose between. */
    private record Source(ExamClassSubject subject, String paper, List<MarksData.Column> columns,
                          Map<Long, Map<String, ExamMark>> entered) {
    }

    /* Keeps the check list columns narrow: a long name gives way to the short name, else it is cut. */
    private static String headName(Subject subject) {
        String name = subject.getSubjectName().trim();
        if (name.length() <= 10) {
            return name;
        }
        String shortName = subject.getShortName();
        return shortName == null || shortName.isBlank() ? name.substring(0, 8).trim() + "." : shortName;
    }

    /**
     * The marks as typed or uploaded, submitted or not, so that the school can compare them with the answer books
     * before the results are processed. Marks below the pass marks are flagged.
     */
    public RegisterData.CheckList checkList(ExamMarkService.Scope scope, Long subjectId, String section) {
        ExamClassScheme scheme = marks.scheme(scope).orElseThrow(() -> new IllegalArgumentException(
                "This grade has no exam setup yet. Save its Grade Exam Setup first."));
        ExamMarkService.Grade grade = marks.load(scope);
        Map<String, Long> sections = new TreeMap<>(StudentOrder::natural);
        grade.numbered().forEach(e -> {
            if (e.getStudent().getSection() != null) {
                String name = e.getStudent().getSection().getSectionName();
                if (section == null || section.isBlank() || section.equals(name)) {
                    sections.put(name, e.getStudent().getSection().getId());
                }
            }
        });

        List<ExamClassSubject> subjects = scheme.getSubjects().stream()
                .filter(s -> subjectId == null || s.getSubject().getId().equals(subjectId)).toList();
        Map<String, List<Source>> columns = new LinkedHashMap<>();
        for (ExamClassSubject subject : subjects) {
            List<MarksData.Column> all = ExamMarkService.columns(subject);
            List<String> papers = all.stream().map(MarksData.Column::paper).distinct().toList();
            Map<Long, Map<String, ExamMark>> entered = marks.entered(subject);
            for (String paper : papers) {
                /* Subjects a student picks one of (Urdu or Sanskrit) share a column. */
                String key = subject.getElectiveGroup() != null && papers.size() == 1
                        ? "group:" + subject.getElectiveGroup().getGroupCode() : subject.getId() + ":" + paper;
                columns.computeIfAbsent(key, k -> new ArrayList<>()).add(new Source(subject, paper,
                        all.stream().filter(c -> c.paper().equals(paper)).toList(), entered));
            }
        }

        List<RegisterData.CheckHead> heads = columns.values().stream().map(sources -> {
            Source first = sources.get(0);
            boolean several = first.subject().getParts().size() > 1 && first.columns().get(0).grades() == null;
            String title = String.join(" / ", sources.stream()
                    .map(s -> headName(s.subject().getSubject())).toList()) + (several ? " - " + first.paper() : "");
            return new RegisterData.CheckHead(title, first.columns().get(0).grades() != null ? "Grade"
                    : RegisterData.marks(max(first)));
        }).toList();

        List<RegisterData.CheckSection> result = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        for (Map.Entry<String, Long> place : sections.entrySet()) {
            Map<Long, Set<Long>> takers = new HashMap<>();
            for (ExamClassSubject subject : subjects) {
                Set<Long> ids = new HashSet<>();
                ExamMarkService.students(grade, subject, place.getValue()).forEach(e -> ids.add(e.getStudent().getId()));
                takers.put(subject.getId(), ids);
                if (!ids.isEmpty() && sheets.findByClassSubject_IdAndSectionId(subject.getId(), place.getValue())
                        .map(s -> !"SUBMITTED".equals(s.getStatus())).orElse(true)) {
                    pending.add(subject.getSubject().getSubjectName() + " (" + place.getKey() + ")");
                }
            }
            List<RegisterData.CheckLine> lines = grade.numbered().stream()
                    .filter(e -> e.getStudent().getSection() != null
                            && e.getStudent().getSection().getId().equals(place.getValue()))
                    .map(e -> new RegisterData.CheckLine(e.getRollNo(), columns.values().stream()
                            .map(sources -> cell(sources, takers, e.getStudent().getId())).toList()))
                    .toList();
            result.add(new RegisterData.CheckSection(place.getKey(), lines));
        }
        if (heads.isEmpty() || result.isEmpty()) {
            throw new IllegalArgumentException("There is nothing to print for this choice. Check that the students "
                    + "have exam roll numbers.");
        }
        return new RegisterData.CheckList(heads, result, pending);
    }

    private static BigDecimal max(Source source) {
        return source.columns().stream().map(MarksData.Column::max).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** A dash for a subject the student does not take; empty when nothing is entered yet. */
    private static RegisterData.CheckCell cell(List<Source> sources, Map<Long, Set<Long>> takers, Long studentId) {
        Source source = sources.stream().filter(s -> takers.get(s.subject().getId()).contains(studentId))
                .findFirst().orElse(null);
        if (source == null) return new RegisterData.CheckCell("\u2013", false);
        Map<String, ExamMark> mine = source.entered().getOrDefault(studentId, Map.of());
        List<ExamMark> found = source.columns().stream().map(c -> mine.get(c.key())).filter(Objects::nonNull).toList();
        if (found.isEmpty()) return new RegisterData.CheckCell("", false);
        if (source.columns().get(0).grades() != null) {
            ExamMark mark = found.get(0);
            return new RegisterData.CheckCell(mark.isAbsent() ? "AB" : mark.getGradeLabel(), false);
        }
        boolean graded = source.subject().getGradeEntry() != null && !source.subject().isCountsForResult();
        BigDecimal pass = source.subject().getParts().size() < 2 ? source.subject().getPassMarks()
                : source.subject().getParts().stream()
                        .filter(p -> p.getExamPart().getPartName().equals(source.paper()))
                        .map(ExamClassSubjectPart::getPassMarks).filter(Objects::nonNull).findFirst().orElse(null);
        if (found.stream().allMatch(ExamMark::isAbsent)) return new RegisterData.CheckCell("AB", !graded);
        BigDecimal total = found.stream().map(ExamMark::getMarks).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        /* A part-filled cell is not judged. */
        boolean low = !graded && pass != null && found.size() == source.columns().size() && total.compareTo(pass) < 0;
        return new RegisterData.CheckCell(RegisterData.marks(total), low);
    }

    /* ── Tabulation register ─────────────────────────────────────────────── */

    public RegisterData.Tabulation tabulation(ExamMarkService.Scope scope, String section) {
        ResultData.Page page = processed(scope);
        List<ResultData.Student> students = page.students().stream()
                .filter(s -> section == null || section.isBlank() || section.equals(s.section()))
                .sorted(Comparator.comparing(ResultData.Student::rollNo, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        if (students.isEmpty()) {
            throw new IllegalArgumentException("There is no result to print for this choice.");
        }
        List<RegisterData.Head2> heads = page.columns().stream().map(column -> {
            ResultData.Subject sample = subjects(page.students(), column.classSubjectId()).findFirst().orElse(null);
            boolean several = sample != null && !column.graded() && sample.papers().size() > 1;
            return new RegisterData.Head2(column.name(),
                    sample == null || column.graded() ? "" : RegisterData.marks(sample.max()),
                    several ? String.join(" + ", sample.papers().stream().map(ResultData.Paper::label).toList()) : "",
                    column.graded(), column.counted());
        }).toList();

        Map<String, List<RegisterData.TabLine>> bySection = new TreeMap<>(StudentOrder::natural);
        for (ResultData.Student s : students) {
            Map<Long, ResultData.Subject> mine = new HashMap<>();
            s.subjects().forEach(x -> mine.put(x.classSubjectId(), x));
            List<RegisterData.TabCell> cells = page.columns().stream().map(column -> {
                ResultData.Subject x = mine.get(column.classSubjectId());
                if (x == null) return new RegisterData.TabCell("\u2013", "", false);
                if (x.graded()) return new RegisterData.TabCell(x.grade() == null ? "" : x.grade(), "", false);
                String parts = x.papers().size() < 2 || x.absent() ? "" : String.join(" + ", x.papers().stream()
                        .map(p -> p.absent() ? "AB" : RegisterData.marks(p.obtained())).toList());
                return new RegisterData.TabCell(x.absent() ? "AB" : RegisterData.marks(x.obtained()), parts, !x.passed());
            }).toList();
            bySection.computeIfAbsent(s.section(), k -> new ArrayList<>()).add(new RegisterData.TabLine(s.rollNo(),
                    s.srNo(), s.name(), s.fatherName(), cells, RegisterData.marks(s.total()),
                    s.percent().toPlainString(), resultWord(s.result()), s.division(), s.rank(),
                    page.photos().getOrDefault(s.studentId(), "")));
        }
        return new RegisterData.Tabulation(heads, RegisterData.marks(students.get(0).max()),
                bySection.entrySet().stream().map(e -> new RegisterData.TabSection(e.getKey(), e.getValue())).toList(),
                page.columns().stream().anyMatch(c -> !c.graded() && !c.counted()), warnings(page));
    }

    /* ── Result analysis ─────────────────────────────────────────────────── */

    public RegisterData.Analysis analysis(ExamMarkService.Scope scope) {
        ResultData.Page page = processed(scope);
        List<ResultData.Student> students = page.students();
        if (students.isEmpty()) {
            throw new IllegalArgumentException("There is no result to analyse for this choice.");
        }
        Map<String, List<ResultData.Student>> bySection = new TreeMap<>(StudentOrder::natural);
        students.forEach(s -> bySection.computeIfAbsent(s.section(), k -> new ArrayList<>()).add(s));
        List<String> names = List.copyOf(bySection.keySet());
        List<RegisterData.Count> sections = names.stream().map(n -> count(n, bySection.get(n))).toList();

        List<RegisterData.SubjectCount> subjects = new ArrayList<>();
        List<RegisterData.Tally> gradeSubjects = new ArrayList<>();
        /* AB (absent) is listed after the grades. */
        Set<String> labels = new TreeSet<>(Comparator.comparing((String l) -> "AB".equals(l))
                .thenComparing(StudentOrder::natural));
        students.forEach(s -> s.subjects().forEach(x -> {
            if (x.graded() && x.grade() != null && !x.grade().isBlank()) labels.add(x.grade());
        }));
        for (ResultData.Column column : page.columns()) {
            List<ResultData.Subject> all = subjects(students, column.classSubjectId()).toList();
            if (column.graded()) {
                List<Integer> counts = labels.stream().map(label ->
                        (int) all.stream().filter(x -> label.equals(x.grade())).count()).toList();
                gradeSubjects.add(new RegisterData.Tally(column.name(), counts,
                        counts.stream().mapToInt(Integer::intValue).sum()));
                continue;
            }
            List<ResultData.Subject> appeared = all.stream().filter(x -> !x.absent()).toList();
            int passed = (int) appeared.stream().filter(ResultData.Subject::passed).count();
            BigDecimal sum = appeared.stream().map(ResultData.Subject::obtained).reduce(BigDecimal.ZERO, BigDecimal::add);
            subjects.add(new RegisterData.SubjectCount(column.name(),
                    all.isEmpty() ? "" : RegisterData.marks(all.get(0).max()), appeared.size(), passed,
                    appeared.size() - passed, percent(passed, appeared.size()),
                    appeared.stream().map(ResultData.Subject::obtained).max(Comparator.naturalOrder())
                            .map(RegisterData::marks).orElse(""),
                    appeared.isEmpty() ? "" : sum.divide(BigDecimal.valueOf(appeared.size()), 1, RoundingMode.HALF_UP)
                            .toPlainString()));
        }

        /* Divisions in the order of the best percentage that reached each. */
        List<String> divisions = students.stream().filter(s -> s.division() != null)
                .sorted(Comparator.comparing(ResultData.Student::percent).reversed())
                .map(ResultData.Student::division).distinct().toList();
        List<RegisterData.Tally> divisionRows = divisions.stream().map(d -> {
            List<Integer> counts = names.stream().map(n ->
                    (int) bySection.get(n).stream().filter(s -> d.equals(s.division())).count()).toList();
            return new RegisterData.Tally(d, counts, counts.stream().mapToInt(Integer::intValue).sum());
        }).toList();

        List<RegisterData.Topper> toppers = students.stream().filter(s -> s.rank() != null)
                .sorted(Comparator.comparing(ResultData.Student::rank)
                        .thenComparing(ResultData.Student::rollNo, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(s -> new RegisterData.Topper(s.rank(), s.rollNo(), s.name(), s.fatherName(), s.section(),
                        RegisterData.marks(s.total()), s.percent().toPlainString(),
                        page.photos().getOrDefault(s.studentId(), "")))
                .toList();

        return new RegisterData.Analysis(sections, count("Total", students), subjects, names, divisionRows,
                List.copyOf(labels), gradeSubjects, toppers, RegisterData.marks(students.get(0).max()), warnings(page));
    }

    /* ── Helpers ─────────────────────────────────────────────────────────── */

    private ResultData.Page processed(ExamMarkService.Scope scope) {
        ResultData.Page page = results.page(scope);
        if (!page.processed()) {
            throw new IllegalArgumentException("Results of this grade are not processed yet. Process them in "
                    + "Examination > Result Processing first.");
        }
        if (page.outOfDate()) {
            throw new IllegalArgumentException("Marks, students or the grade setup changed after the results were "
                    + "processed. Process the results again first.");
        }
        return page;
    }

    private static List<String> warnings(ResultData.Page page) {
        return page.blockers().isEmpty() ? List.of()
                : List.of("Check Result Processing before using this: " + String.join(" ", page.blockers()));
    }

    private static java.util.stream.Stream<ResultData.Subject> subjects(List<ResultData.Student> students, Long id) {
        return students.stream().flatMap(s -> s.subjects().stream()).filter(x -> x.classSubjectId().equals(id));
    }

    private static RegisterData.Count count(String name, List<ResultData.Student> students) {
        int passed = (int) students.stream().filter(s -> "PASS".equals(s.result())).count();
        int failed = (int) students.stream().filter(s -> "FAIL".equals(s.result())).count();
        int absent = students.size() - passed - failed;
        return new RegisterData.Count(name, students.size(), passed + failed, passed, failed, absent,
                percent(passed, passed + failed));
    }

    private static String percent(int part, int whole) {
        return whole == 0 ? "\u2013" : BigDecimal.valueOf(part * 100L)
                .divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP).toPlainString();
    }

    private static String resultWord(String result) {
        return "PASS".equals(result) ? "PASS" : "FAIL".equals(result) ? "FAIL" : "ABSENT";
    }
}
