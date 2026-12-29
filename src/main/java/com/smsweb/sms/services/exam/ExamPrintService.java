package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.*;
import com.smsweb.sms.models.universal.Grade;
import com.smsweb.sms.repositories.admin.SchoolRepository;
import com.smsweb.sms.repositories.exam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * What goes on the pre-exam prints. The exam handed in has already been checked to belong to the logged-in
 * branch and session; students are only ever taken from that exam's roll list.
 */
@Service
@Transactional(readOnly = true)
public class ExamPrintService {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm");
    private static final String[] WEEKDAYS = {"सोमवार", "मंगलवार", "बुधवार", "गुरुवार", "शुक्रवार", "शनिवार", "रविवार"};
    private static final int AWARD_ROWS = 50;
    private static final int AWARD_COLUMNS = 3;
    private static final int MAX_NOTE = 4000;

    private final ExamClassSchemeRepository schemes;
    private final ExamTimetableRepository timetable;
    private final ExamWingRepository wings;
    private final ExamPrintTextRepository texts;
    private final StudentSubjectChoiceRepository choices;
    private final SchoolRepository schools;
    private final RollNumberService rollService;
    private final ExamLookup lookup;

    public ExamPrintService(ExamClassSchemeRepository schemes, ExamTimetableRepository timetable,
                            ExamWingRepository wings, ExamPrintTextRepository texts,
                            StudentSubjectChoiceRepository choices, SchoolRepository schools,
                            RollNumberService rollService, ExamLookup lookup) {
        this.schemes = schemes;
        this.timetable = timetable;
        this.wings = wings;
        this.texts = texts;
        this.choices = choices;
        this.schools = schools;
        this.rollService = rollService;
        this.lookup = lookup;
    }

    /* ── Timetable ───────────────────────────────────────────────────────── */

    public record Column(String name, String classes) {
    }

    public record Slot(String time, List<String> cells) {
    }

    public record Day(String date, String weekday, List<Slot> slots) {
    }

    public record Timetable(String title, List<Column> columns, List<Day> days, List<String> notes,
                            List<String> warnings) {
    }

    private record Time(LocalTime start, LocalTime end) implements Comparable<Time> {
        @Override
        public int compareTo(Time o) {
            int byStart = start.compareTo(o.start);
            return byStart != 0 ? byStart : end.compareTo(o.end);
        }
    }

    public Timetable timetable(School school, ExamDetails exam, Long mediumId) {
        List<ExamTimetableEntry> entries = timetable.findByExamDetails_Id(exam.getId()).stream()
                .filter(e -> e.getMedium().getId().equals(mediumId)).toList();
        Set<Long> withPapers = entries.stream().map(e -> e.getGrade().getId()).collect(Collectors.toSet());
        Set<String> warnings = new LinkedHashSet<>();

        List<Column> columns = new ArrayList<>();
        List<Set<Long>> columnGrades = new ArrayList<>();
        Set<Long> placed = new HashSet<>();
        for (ExamWing wing : wings.findDistinctBySchool_IdOrderBySortOrderAscWingNameAsc(school.getId())) {
            List<Grade> grades = wing.getClasses().stream().map(ExamWingGrade::getGrade)
                    .sorted(Comparator.comparing(Grade::getId)).toList();
            Set<Long> ids = grades.stream().map(Grade::getId).collect(Collectors.toSet());
            if (!wing.isActive() || Collections.disjoint(ids, withPapers)) {
                continue;
            }
            if (blank(wing.getLocalName())) {
                warnings.add("Wing " + wing.getWingName() + " has no Hindi name.");
            }
            columns.add(new Column(first(wing.getLocalName(), wing.getWingName()), range(grades)));
            columnGrades.add(ids);
            placed.addAll(ids);
        }
        List<Grade> rest = lookup.grades().stream()
                .filter(g -> withPapers.contains(g.getId()) && !placed.contains(g.getId())).toList();
        if (!rest.isEmpty()) {
            warnings.add("These grades are in no wing: " + rest.stream().map(ExamLookup::gradeLabel)
                    .collect(Collectors.joining(", ")) + ".");
            columns.add(new Column("अन्य", range(rest)));
            columnGrades.add(rest.stream().map(Grade::getId).collect(Collectors.toSet()));
        }

        Map<LocalDate, Set<Time>> times = new TreeMap<>();
        entries.forEach(e -> times.computeIfAbsent(e.getExamDate(), k -> new TreeSet<>())
                .add(new Time(e.getStartTime(), e.getEndTime())));
        List<Day> days = new ArrayList<>();
        times.forEach((date, slots) -> {
            List<Slot> rows = new ArrayList<>();
            for (Time time : slots) {
                List<ExamTimetableEntry> here = entries.stream().filter(e -> e.getExamDate().equals(date)
                        && e.getStartTime().equals(time.start()) && e.getEndTime().equals(time.end())).toList();
                rows.add(new Slot(CLOCK.format(time.start()) + " से " + CLOCK.format(time.end()) + " बजे",
                        columnGrades.stream().map(ids -> cell(here, ids, withPapers, warnings)).toList()));
            }
            days.add(new Day(DATE.format(date), WEEKDAYS[date.getDayOfWeek().getValue() - 1], rows));
        });

        String exname = first(exam.getExamination().getLocalName(), exam.getExamination().getExaminationName());
        if (blank(exam.getExamination().getLocalName())) {
            warnings.add("The examination " + exname + " has no Hindi name.");
        }
        String title = exname + (exname.contains("परीक्षा") ? "" : " परीक्षा") + " कार्यक्रम, सत्र- ("
                + exam.getAcademicYear().getSessionFormat() + ")";
        List<String> notes = note(school.getId(), exam.getId()).lines().map(String::trim)
                .filter(line -> !line.isEmpty()).toList();
        return new Timetable(title, columns, days, notes, List.copyOf(warnings));
    }

    /** The papers of one wing at one time. Grades are named only when they do not all write the same paper. */
    private String cell(List<ExamTimetableEntry> here, Set<Long> wing, Set<Long> withPapers, Set<String> warnings) {
        Map<String, Set<Grade>> subjects = new LinkedHashMap<>();
        here.stream().filter(e -> wing.contains(e.getGrade().getId()))
                .sorted(Comparator.comparing((ExamTimetableEntry e) -> e.getSubject().getSortOrder())
                        .thenComparing(e -> e.getSubject().getId()))
                .forEach(e -> {
                    Subject s = e.getSubject();
                    if (blank(s.getLocalName())) {
                        warnings.add("Subject " + s.getSubjectName() + " has no Hindi name.");
                    }
                    subjects.computeIfAbsent(first(s.getLocalName(), s.getSubjectName()),
                            k -> new TreeSet<>(Comparator.comparing(Grade::getId))).add(e.getGrade());
                });
        if (subjects.isEmpty()) {
            return "X";
        }
        Set<Long> all = wing.stream().filter(withPapers::contains).collect(Collectors.toSet());
        Set<Long> writing = subjects.values().stream().flatMap(Set::stream).map(Grade::getId).collect(Collectors.toSet());
        boolean same = writing.equals(all) && subjects.values().stream().allMatch(g -> g.size() == all.size());
        /* Two optional subjects of the same grades, such as Urdu / Sanskrit, need no grade names either. */
        boolean shared = writing.equals(all) && subjects.size() > 1 && optionalPair(here, all);
        return subjects.entrySet().stream()
                .map(e -> same || shared ? e.getKey() : e.getKey() + " (" + e.getValue().stream()
                        .map(Grade::getGradeName).collect(Collectors.joining(", ")) + ")")
                .collect(Collectors.joining(" / "));
    }

    /** True when every grade writes at least two of the papers, so they are alternatives for its students. */
    private static boolean optionalPair(List<ExamTimetableEntry> here, Set<Long> grades) {
        return grades.stream().allMatch(g -> here.stream().filter(e -> e.getGrade().getId().equals(g)).count() > 1);
    }

    private static String range(List<Grade> grades) {
        if (grades.isEmpty()) {
            return "";
        }
        List<String> names = grades.stream().map(Grade::getGradeName).toList();
        boolean numbers = names.stream().allMatch(n -> n.matches("\\d+"));
        String inside = names.size() > 2 ? names.get(0) + " से " + names.get(names.size() - 1) + " तक"
                : String.join(" एवं ", names);
        return "(" + (numbers ? "कक्षा " : "") + inside + ")";
    }

    public String note(Long schoolId, Long examId) {
        return texts.findBySchool_IdAndTextTypeAndExamDetailsIdOrderById(schoolId, ExamPrintText.TIMETABLE_NOTE, examId)
                .stream().findFirst().map(ExamPrintText::getBody).orElse("");
    }

    @Transactional
    public void saveNote(Long schoolId, ExamDetails exam, String body) {
        String text = ExamText.optional(body, "Timetable notes", MAX_NOTE);
        List<ExamPrintText> saved = texts.findBySchool_IdAndTextTypeAndExamDetailsIdOrderById(schoolId,
                ExamPrintText.TIMETABLE_NOTE, exam.getId());
        if (text == null) {
            texts.deleteAll(saved);
            return;
        }
        ExamPrintText row = saved.isEmpty() ? new ExamPrintText() : saved.get(0);
        if (saved.isEmpty()) {
            row.setSchool(schools.getReferenceById(schoolId));
            row.setTextType(ExamPrintText.TIMETABLE_NOTE);
            row.setExamDetailsId(exam.getId());
        }
        row.setBody(text);
        texts.save(row);
    }

    /* ── Students ────────────────────────────────────────────────────────── */

    /** Numbered students still studying in the grade, in roll number order; one section or all. */
    public List<RollNumberService.Row> students(School school, AcademicYear year, ExamDetails exam, Long gradeId,
                                                Long mediumId, String section) {
        return rollService.screen(school, year, exam, gradeId, mediumId).rows().stream()
                .filter(r -> !r.left() && (blank(section) || r.section().equals(section))).toList();
    }

    public List<String> sections(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId) {
        return students(school, year, exam, gradeId, mediumId, null).stream().map(RollNumberService.Row::section)
                .distinct().sorted(StudentOrder::natural).toList();
    }

    /** The subjects each student chose in the optional groups. */
    private Map<Long, Set<Long>> chosen(AcademicYear year, List<RollNumberService.Row> students) {
        Map<Long, Set<Long>> chosen = new HashMap<>();
        if (!students.isEmpty()) {
            choices.findByAcademicYear_IdAndStudent_IdIn(year.getId(),
                            students.stream().map(RollNumberService.Row::studentId).toList())
                    .forEach(c -> chosen.computeIfAbsent(c.getStudent().getId(), k -> new HashSet<>())
                            .add(c.getSubject().getId()));
        }
        return chosen;
    }

    private ExamClassScheme scheme(ExamDetails exam, Long gradeId, Long mediumId) {
        return schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), gradeId, mediumId)
                .orElseThrow(() -> new IllegalArgumentException("Save the Grade Exam Setup of this grade first."));
    }

    /* ── Admit cards ─────────────────────────────────────────────────────── */

    public record Paper(String name, String when) {
    }

    public record Card(RollNumberService.Row student, List<Paper> papers) {
    }

    public record AdmitCards(List<Card> cards, List<String> stopped, List<String> incomplete) {
    }

    public AdmitCards admitCards(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId,
                                 String section, boolean showDates) {
        ExamClassScheme scheme = scheme(exam, gradeId, mediumId);
        List<RollNumberService.Row> students = students(school, year, exam, gradeId, mediumId, section);
        Map<Long, Set<Long>> chosen = chosen(year, students);
        Map<Long, String> when = new HashMap<>();
        if (showDates) {
            timetable.findByExamDetails_IdAndGrade_IdAndMedium_IdOrderByExamDateAscStartTimeAsc(exam.getId(), gradeId, mediumId)
                    .forEach(e -> when.put(e.getSubject().getId(),
                            DAY_MONTH.format(e.getExamDate()) + ", " + CLOCK.format(e.getStartTime())));
        }
        List<Card> cards = new ArrayList<>();
        List<String> stopped = new ArrayList<>();
        List<String> incomplete = new ArrayList<>();
        for (RollNumberService.Row student : students) {
            String who = student.rollNo() + " " + student.name();
            if (!student.eligible()) {
                stopped.add(who);
                continue;
            }
            Set<Long> mine = chosen.getOrDefault(student.studentId(), Set.of());
            if (!complete(scheme, mine)) {
                incomplete.add(who);
                continue;
            }
            cards.add(new Card(student, scheme.getSubjects().stream()
                    .filter(i -> i.getSubject().getResultType() == ResultType.MARKS)
                    .filter(i -> i.getElectiveGroup() == null || mine.contains(i.getSubject().getId()))
                    .map(i -> new Paper(i.getSubject().getSubjectName(), when.get(i.getSubject().getId())))
                    .toList()));
        }
        return new AdmitCards(cards, stopped, incomplete);
    }

    private static boolean complete(ExamClassScheme scheme, Set<Long> mine) {
        return scheme.getGroups().stream().allMatch(group -> scheme.getSubjects().stream()
                .filter(i -> i.getElectiveGroup() != null && i.getElectiveGroup().getGroupCode().equals(group.getGroupCode()))
                .filter(i -> mine.contains(i.getSubject().getId())).count() >= group.getChooseCount());
    }

    /* ── Attendance sheets ───────────────────────────────────────────────── */

    /** Date columns that fit beside the student columns on A4, upright and sideways. */
    private static final int PORTRAIT_DATES = 10;
    private static final int LANDSCAPE_DATES = 15;

    public record Sheet(String section, List<RollNumberService.Row> students) {
    }

    /** One table to print: a section with the dates that fit on its page. */
    public record Register(String section, List<RollNumberService.Row> students, List<String> dates, int part,
                           int parts) {
    }

    public record Attendance(List<Register> sheets, int sections, boolean landscape, boolean hasTimetable) {
    }

    public Attendance attendance(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId,
                                 String section) {
        List<String> dates = new ArrayList<>(timetable
                .findByExamDetails_IdAndGrade_IdAndMedium_IdOrderByExamDateAscStartTimeAsc(exam.getId(), gradeId, mediumId)
                .stream().map(ExamTimetableEntry::getExamDate).distinct().map(DAY_MONTH::format).toList());
        boolean hasTimetable = !dates.isEmpty();
        if (!hasTimetable) {
            dates.addAll(Collections.nCopies(PORTRAIT_DATES, ""));
        }
        /* The page turns sideways for more dates; past that the dates continue on further sheets. */
        boolean landscape = dates.size() > PORTRAIT_DATES;
        int parts = (dates.size() + LANDSCAPE_DATES - 1) / LANDSCAPE_DATES;
        List<Sheet> sections = bySection(students(school, year, exam, gradeId, mediumId, section));
        List<Register> sheets = new ArrayList<>();
        for (Sheet sheet : sections) {
            for (int part = 0; part < parts; part++) {
                sheets.add(new Register(sheet.section(), sheet.students(), dates.subList(part * LANDSCAPE_DATES,
                        Math.min((part + 1) * LANDSCAPE_DATES, dates.size())), part + 1, parts));
            }
        }
        return new Attendance(sheets, sections.size(), landscape, hasTimetable);
    }

    private static List<Sheet> bySection(List<RollNumberService.Row> students) {
        Map<String, List<RollNumberService.Row>> sections = new TreeMap<>(StudentOrder::natural);
        students.forEach(s -> sections.computeIfAbsent(s.section(), k -> new ArrayList<>()).add(s));
        return sections.entrySet().stream().map(e -> new Sheet(e.getKey(), e.getValue())).toList();
    }

    /* ── Award blanks ────────────────────────────────────────────────────── */

    public record Line(int serial, Integer rollNo) {
    }

    /** A marks-only sheet: three columns of fifty. */
    public record Blank(String subject, String markLabel, List<List<Line>> columns, int page, int pages) {
    }

    public record Item(String label, String max) {
    }

    /** A sheet with a column per question or item, one section at a time. */
    public record ItemSheet(String subject, String section, List<Item> items, String total,
                            List<RollNumberService.Row> students) {
    }

    public record Award(List<Blank> blanks, List<ItemSheet> itemSheets, List<String> incomplete) {
    }

    public record SubjectOption(Long id, String name) {
    }

    public List<SubjectOption> subjects(ExamDetails exam, Long gradeId, Long mediumId) {
        return schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), gradeId, mediumId)
                .map(s -> s.getSubjects().stream()
                        .map(i -> new SubjectOption(i.getSubject().getId(), i.getSubject().getSubjectName())).toList())
                .orElse(List.of());
    }

    public Award award(School school, AcademicYear year, ExamDetails exam, Long gradeId, Long mediumId, Long subjectId) {
        ExamClassScheme scheme = scheme(exam, gradeId, mediumId);
        List<RollNumberService.Row> students = students(school, year, exam, gradeId, mediumId, null);
        Map<Long, Set<Long>> chosen = chosen(year, students);
        List<Blank> blanks = new ArrayList<>();
        List<ItemSheet> itemSheets = new ArrayList<>();
        Set<String> incomplete = new LinkedHashSet<>();
        for (ExamClassSubject subject : scheme.getSubjects()) {
            if (subjectId != null && !subject.getSubject().getId().equals(subjectId)) {
                continue;
            }
            List<RollNumberService.Row> takers = students;
            if (subject.getElectiveGroup() != null) {
                String code = subject.getElectiveGroup().getGroupCode();
                takers = new ArrayList<>();
                for (RollNumberService.Row student : students) {
                    Set<Long> mine = chosen.getOrDefault(student.studentId(), Set.of());
                    if (mine.contains(subject.getSubject().getId())) {
                        takers.add(student);
                    } else if (scheme.getSubjects().stream().noneMatch(i -> i.getElectiveGroup() != null
                            && i.getElectiveGroup().getGroupCode().equals(code) && mine.contains(i.getSubject().getId()))) {
                        incomplete.add(student.rollNo() + " " + student.name());
                    }
                }
            }
            if (takers.isEmpty()) {
                continue;
            }
            String name = subject.getSubject().getSubjectName();
            /* A grade entered directly has no papers: one column for the grade. */
            if (subject.getGradeEntry() == GradeEntry.DIRECT) {
                blanks.addAll(blanks(name, "Obtained Grade", takers));
                continue;
            }
            List<ExamClassSubjectPart> parts = subject.getParts();
            for (ExamClassSubjectPart part : parts) {
                String title = parts.size() > 1 ? name + " - " + part.getExamPart().getPartName() : name;
                if (part.getEntryMode() == EntryMode.COMPONENTS) {
                    List<Item> items = part.getComponents().stream()
                            .map(c -> new Item(c.getLabel(), plain(c.getMaxMarks()))).toList();
                    for (Sheet sheet : bySection(takers)) {
                        itemSheets.add(new ItemSheet(title, sheet.section(), items, plain(part.getMaxMarks()),
                                sheet.students()));
                    }
                } else {
                    blanks.addAll(blanks(title, "Obtained Mark", takers));
                }
            }
        }
        return new Award(blanks, itemSheets, List.copyOf(incomplete));
    }

    private static List<Blank> blanks(String subject, String markLabel, List<RollNumberService.Row> students) {
        int perPage = AWARD_ROWS * AWARD_COLUMNS;
        int pages = (students.size() + perPage - 1) / perPage;
        List<Blank> result = new ArrayList<>();
        for (int page = 0; page < pages; page++) {
            List<List<Line>> columns = new ArrayList<>();
            for (int c = 0; c < AWARD_COLUMNS; c++) {
                List<Line> lines = new ArrayList<>();
                for (int r = 0; r < AWARD_ROWS; r++) {
                    int index = page * perPage + c * AWARD_ROWS + r;
                    lines.add(new Line(index + 1, index < students.size() ? students.get(index).rollNo() : null));
                }
                columns.add(lines);
            }
            result.add(new Blank(subject, markLabel, columns, page + 1, pages));
        }
        return result;
    }

    /* ── Helpers ─────────────────────────────────────────────────────────── */

    private static String plain(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String first(String preferred, String fallback) {
        return blank(preferred) ? fallback : preferred.trim();
    }
}
