package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.*;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.repositories.exam.ExamMarkSheetRepository;
import com.smsweb.sms.repositories.exam.ExamResultRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Turns entered marks into results: subject totals and pass/fail, total, percentage, grades, division and rank.
 * Pass or fail comes only from the marks and the pass marks of the grade's setup.
 */
@Service
public class ExamResultService {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH);

    private final ExamMarkService marks;
    private final ExamMarkSheetRepository sheets;
    private final ExamResultRunRepository runs;

    public ExamResultService(ExamMarkService marks, ExamMarkSheetRepository sheets, ExamResultRunRepository runs) {
        this.marks = marks;
        this.sheets = sheets;
        this.runs = runs;
    }

    private record Computed(List<String> blockers, List<ResultData.Student> students, int notCounted) {
    }

    @Transactional(readOnly = true)
    public ResultData.Page page(ExamMarkService.Scope scope) {
        Optional<ExamClassScheme> scheme = marks.scheme(scope);
        if (scheme.isEmpty()) {
            return new ResultData.Page(false, List.of(), false, false, null, null, 0, List.of(), List.of(), Map.of(), null, null);
        }
        Computed now = compute(scope, scheme.get());
        Optional<ExamResultRun> run = run(scope);
        List<ResultData.Student> stored = run.map(r -> r.getResults().stream().map(ExamResultService::view).toList())
                .orElse(List.of());
        return new ResultData.Page(true, now.blockers(), run.isPresent(),
                run.map(r -> !r.getSignature().equals(signature(now.students()))).orElse(false),
                run.map(ExamResultRun::getProcessedBy).orElse(null),
                run.map(r -> WHEN.format(r.getProcessedAt())).orElse(null),
                now.notCounted(), columns(scheme.get(), stored), stored, run.map(ExamResultService::photos).orElse(Map.of()),
                run.map(ExamResultRun::getPublishedBy).orElse(null),
                run.map(ExamResultRun::getPublishedAt).map(WHEN::format).orElse(null));
    }

    private static Map<Long, String> photos(ExamResultRun run) {
        Map<Long, String> photos = new HashMap<>();
        for (ExamResult r : run.getResults()) {
            AcademicStudent a = r.getStudent();
            if (a.getStudent() == null) continue;
            String pic = a.getStudent().getPic();
            if (pic != null && !pic.isBlank()) photos.put(a.getId(), pic);
        }
        return photos;
    }

    /** Replaces the stored results of this grade with freshly computed ones. */
    @Transactional
    public int process(ExamMarkService.Scope scope, String user) {
        ExamClassScheme scheme = marks.scheme(scope)
                .orElseThrow(() -> new IllegalArgumentException("This grade has no exam setup yet."));
        Computed now = compute(scope, scheme);
        if (!now.blockers().isEmpty()) {
            throw new IllegalArgumentException("Results cannot be processed yet. " + now.blockers().get(0));
        }
        if (now.students().isEmpty()) {
            throw new IllegalArgumentException("There is no student to make a result for.");
        }
        ExamResultRun run = run(scope).orElseGet(() -> {
            ExamResultRun fresh = new ExamResultRun();
            fresh.setExamDetails(scope.exam());
            fresh.setGradeId(scope.gradeId());
            fresh.setMediumId(scope.mediumId());
            return fresh;
        });
        /* New figures must be checked and published again before parents see them. */
        run.setPublishedAt(null);
        run.setPublishedBy(null);
        run.setProcessedBy(user);
        run.setProcessedAt(LocalDateTime.now());
        run.setSignature(signature(now.students()));
        if (!run.getResults().isEmpty()) {
            run.getResults().clear();
            runs.saveAndFlush(run);
        }
        Map<Long, AcademicStudent> byId = new HashMap<>();
        marks.load(scope).numbered().forEach(e -> byId.put(e.getStudent().getId(), e.getStudent()));
        now.students().forEach(s -> run.getResults().add(entity(run, byId.get(s.studentId()), s)));
        runs.save(run);
        return now.students().size();
    }

    /**
     * Makes the processed results visible in the parent app.
     * Returns the students to notify; nothing is returned if they were already published.
     */
    @Transactional
    public List<AcademicStudent> publish(ExamMarkService.Scope scope, String user) {
        ExamResultRun run = processed(scope);
        if (run.getPublishedAt() != null) {
            return List.of();
        }
        ExamClassScheme scheme = marks.scheme(scope)
                .orElseThrow(() -> new IllegalArgumentException("This grade has no exam setup yet."));
        Computed now = compute(scope, scheme);
        if (!now.blockers().isEmpty() || !run.getSignature().equals(signature(now.students()))) {
            throw new IllegalArgumentException("Marks, students or the grade setup changed. Process the results again before publishing.");
        }
        run.setPublishedAt(LocalDateTime.now());
        run.setPublishedBy(user);
        return run.getResults().stream().map(ExamResult::getStudent).toList();
    }

    /** Hides the results from the parent app again. */
    @Transactional
    public void unpublish(ExamMarkService.Scope scope) {
        ExamResultRun run = processed(scope);
        run.setPublishedAt(null);
        run.setPublishedBy(null);
    }

    private ExamResultRun processed(ExamMarkService.Scope scope) {
        return run(scope).orElseThrow(() -> new IllegalArgumentException("Process the results first."));
    }

    private Computed compute(ExamMarkService.Scope scope, ExamClassScheme scheme) {
        ExamMarkService.Grade grade = marks.load(scope);
        List<String> blockers = new ArrayList<>();
        if (grade.numbered().isEmpty()) {
            blockers.add("No student has an exam roll number yet.");
        }
        if (grade.withoutRollNo() > 0) {
            blockers.add(grade.withoutRollNo() + " student(s) have no exam roll number.");
        }
        /* Optional groups: every student who counts must have chosen. */
        Set<String> groups = new LinkedHashSet<>();
        scheme.getSubjects().forEach(s -> {
            if (s.getElectiveGroup() != null) groups.add(s.getElectiveGroup().getGroupCode());
        });
        for (String code : groups) {
            long without = grade.numbered().stream().filter(e -> ExamMarkService.required(grade, e))
                    .filter(e -> !grade.chosenGroups().contains(e.getStudent().getId() + "|" + code)).count();
            if (without > 0) {
                blockers.add(without + " student(s) have not chosen an optional subject.");
            }
        }
        Map<Long, List<Line>> lines = new HashMap<>();
        Set<Long> hasMarks = new HashSet<>();
        int order = 0;
        for (ExamClassSubject subject : scheme.getSubjects()) {
            List<MarksData.Column> columns = ExamMarkService.columns(subject);
            Map<Long, Map<String, ExamMark>> entered = marks.entered(subject);
            hasMarks.addAll(entered.keySet());
            Map<Long, String> status = new HashMap<>();
            sheets.findByClassSubject_Id(subject.getId()).forEach(s -> status.put(s.getSectionId(), s.getStatus()));
            Map<Long, String> open = new LinkedHashMap<>();
            Set<Long> missing = new HashSet<>();
            for (ExamStudent e : grade.numbered()) {
                AcademicStudent a = e.getStudent();
                if (a.getSection() == null) continue;
                Long section = a.getSection().getId();
                if (!ExamMarkService.students(grade, subject, section).contains(e)) continue;
                Map<String, ExamMark> mine = entered.getOrDefault(a.getId(), Map.of());
                if (ExamMarkService.required(grade, e)) {
                    if (!"SUBMITTED".equals(status.get(section))) {
                        open.put(section, a.getSection().getSectionName());
                    } else if (!columns.stream().allMatch(c -> mine.containsKey(c.key()))) {
                        missing.add(section);
                        open.putIfAbsent(section, a.getSection().getSectionName());
                    }
                }
                lines.computeIfAbsent(a.getId(), k -> new ArrayList<>()).add(new Line(order, subject, mine));
            }
            open.forEach((section, name) -> blockers.add(subject.getSubject().getSubjectName() + ", section " + name
                    + (missing.contains(section) && "SUBMITTED".equals(status.get(section))
                    ? ": submitted, but a student has no marks. Unlock it and fill them."
                    : ": marks are not submitted.")));
            order++;
        }
        List<ResultData.Student> students = new ArrayList<>();
        int notCounted = 0;
        for (ExamStudent e : grade.numbered()) {
            AcademicStudent a = e.getStudent();
            /* Not eligible or gone, and nothing entered: no result. */
            if (!ExamMarkService.required(grade, e) && !hasMarks.contains(a.getId())) {
                notCounted++;
                continue;
            }
            students.add(student(e, scheme, lines.getOrDefault(a.getId(), List.of())));
        }
        return new Computed(blockers, ResultRules.ranked(students, scheme.getRankTopN()), notCounted);
    }

    private record Line(int order, ExamClassSubject subject, Map<String, ExamMark> marks) {
    }

    private static ResultData.Student student(ExamStudent e, ExamClassScheme scheme, List<Line> lines) {
        AcademicStudent a = e.getStudent();
        BigDecimal total = BigDecimal.ZERO, max = BigDecimal.ZERO;
        boolean failed = false, anyMarksSubject = false, attended = false;
        List<ResultData.Subject> subjects = new ArrayList<>();
        for (Line line : lines) {
            ResultData.Subject s = subject(line, scheme);
            subjects.add(s);
            if (s.graded()) continue;
            anyMarksSubject = true;
            attended |= !s.absent();
            if (s.counted()) {
                total = total.add(s.obtained());
                max = max.add(s.max());
            }
            if (!s.passed() && line.subject().isCountsForResult()) failed = true;
        }
        String result = anyMarksSubject && !attended ? "ABSENT" : failed ? "FAIL" : "PASS";
        BigDecimal percent = ResultRules.percent(total, max);
        String division = "PASS".equals(result) ? ResultRules.band(scheme.getDivisionScale(), percent) : null;
        return new ResultData.Student(a.getId(), e.getRollNo(), StudentOrder.text(a.getClassSrNo()), StudentOrder.name(a),
                a.getStudent() == null ? "" : StudentOrder.text(a.getStudent().getFatherName()),
                a.getSection() == null ? null : a.getSection().getId(),
                a.getSection() == null ? "" : a.getSection().getSectionName(),
                ResultRules.money(total), ResultRules.money(max), percent, result, division, null, subjects);
    }

    private static ResultData.Subject subject(Line line, ExamClassScheme scheme) {
        ExamClassSubject subject = line.subject();
        Map<String, ExamMark> mine = line.marks();
        String name = subject.getSubject().getSubjectName();
        GradeScale scale = subject.getGradeScale() != null ? subject.getGradeScale() : scheme.getGradeScale();
        boolean graded = subject.getGradeEntry() != null;
        if (subject.getGradeEntry() == GradeEntry.DIRECT) {
            ExamMark mark = mine.get("G");
            boolean absent = mark == null || mark.isAbsent();
            return new ResultData.Subject(subject.getId(), name, true, false, null, null,
                    absent ? "AB" : mark.getGradeLabel(), absent, true, List.of());
        }
        BigDecimal obtained = BigDecimal.ZERO, max = BigDecimal.ZERO;
        boolean absent = true, partsPassed = true;
        List<ResultData.Paper> papers = new ArrayList<>();
        for (ExamClassSubjectPart part : subject.getParts()) {
            List<String> keys = part.getEntryMode() == EntryMode.COMPONENTS
                    ? part.getComponents().stream().map(c -> "C" + c.getId()).toList()
                    : List.of("P" + part.getId());
            BigDecimal got = BigDecimal.ZERO;
            boolean paperAbsent = true;
            for (String key : keys) {
                ExamMark mark = mine.get(key);
                if (mark != null && !mark.isAbsent() && mark.getMarks() != null) {
                    got = got.add(mark.getMarks());
                    paperAbsent = false;
                }
            }
            /* With one paper the subject's pass marks decide; with more, each paper must pass too. */
            boolean passed = subject.getParts().size() < 2 || part.getPassMarks() == null
                    || (!paperAbsent && got.compareTo(part.getPassMarks()) >= 0);
            partsPassed &= passed;
            absent &= paperAbsent;
            obtained = obtained.add(got);
            max = max.add(part.getMaxMarks());
            papers.add(new ResultData.Paper(part.getExamPart().getPartName(), ResultRules.money(got),
                    ResultRules.money(part.getMaxMarks()), paperAbsent, passed));
        }
        if (graded) {
            String label = absent ? "AB" : ResultRules.band(scale, ResultRules.percent(obtained, max));
            return new ResultData.Subject(subject.getId(), name, true, false, ResultRules.money(obtained),
                    ResultRules.money(max), label, absent, true, papers);
        }
        BigDecimal pass = subject.getPassMarks();
        boolean passed = !absent && partsPassed && (pass == null || obtained.compareTo(pass) >= 0);
        return new ResultData.Subject(subject.getId(), name, false, subject.isCountsInTotal(),
                ResultRules.money(obtained), ResultRules.money(max), null, absent, passed, papers);
    }

    private Optional<ExamResultRun> run(ExamMarkService.Scope scope) {
        return runs.findByExamDetails_IdAndGradeIdAndMediumId(scope.exam().getId(), scope.gradeId(), scope.mediumId());
    }

    private static String signature(List<ResultData.Student> students) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(students.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ExamResult entity(ExamResultRun run, AcademicStudent student, ResultData.Student s) {
        ExamResult r = new ExamResult();
        r.setRun(run);
        r.setStudent(student);
        r.setRollNo(s.rollNo());
        r.setSrNo(s.srNo());
        r.setStudentName(s.name());
        r.setFatherName(s.fatherName());
        r.setSectionId(s.sectionId());
        r.setSectionName(s.section());
        r.setTotal(s.total());
        r.setMaxTotal(s.max());
        r.setPercent(s.percent());
        r.setResult(s.result());
        r.setDivision(s.division());
        r.setRank(s.rank());
        int order = 0;
        for (ResultData.Subject line : s.subjects()) {
            ExamResultSubject x = new ExamResultSubject();
            x.setResult(r);
            x.setClassSubjectId(line.classSubjectId());
            x.setSubjectName(line.name());
            x.setSortOrder(order++);
            x.setGraded(line.graded());
            x.setCounted(line.counted());
            x.setObtained(line.obtained());
            x.setMaxMarks(line.max());
            x.setGradeLabel(line.grade());
            x.setAbsent(line.absent());
            x.setPassed(line.passed());
            line.papers().forEach(p -> x.getPapers()
                    .add(new ExamResultPaper(p.label(), p.obtained(), p.max(), p.absent(), p.passed())));
            r.getSubjects().add(x);
        }
        return r;
    }

    private static ResultData.Student view(ExamResult r) {
        List<ResultData.Subject> subjects = r.getSubjects().stream().map(x -> new ResultData.Subject(x.getClassSubjectId(),
                x.getSubjectName(), x.isGraded(), x.isCounted(), x.getObtained(), x.getMaxMarks(), x.getGradeLabel(),
                x.isAbsent(), x.isPassed(), x.getPapers().stream().map(p -> new ResultData.Paper(p.getLabel(),
                p.getObtained(), p.getMaxMarks(), p.isAbsent(), p.isPassed())).toList())).toList();
        return new ResultData.Student(r.getStudent().getId(), r.getRollNo(), r.getSrNo(), r.getStudentName(),
                r.getFatherName(), r.getSectionId(), r.getSectionName(), r.getTotal(), r.getMaxTotal(), r.getPercent(),
                r.getResult(), r.getDivision(), r.getRank(), subjects);
    }

    /** Every subject any student has, in the order of the grade's setup. */
    private static List<ResultData.Column> columns(ExamClassScheme scheme, List<ResultData.Student> students) {
        Map<Long, ResultData.Column> found = new HashMap<>();
        students.forEach(s -> s.subjects().forEach(x -> found.putIfAbsent(x.classSubjectId(),
                new ResultData.Column(x.classSubjectId(), x.name(), x.graded(), x.counted()))));
        List<ResultData.Column> columns = new ArrayList<>();
        scheme.getSubjects().forEach(x -> {
            ResultData.Column c = found.remove(x.getId());
            if (c != null) columns.add(c);
        });
        columns.addAll(found.values());
        return columns;
    }
}
