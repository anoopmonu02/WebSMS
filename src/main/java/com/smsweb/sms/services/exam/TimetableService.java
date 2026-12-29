package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.exam.*;
import com.smsweb.sms.models.universal.Grade;
import com.smsweb.sms.models.universal.Medium;
import com.smsweb.sms.repositories.exam.ExamClassSchemeRepository;
import com.smsweb.sms.repositories.exam.ExamTimetableRepository;
import com.smsweb.sms.repositories.exam.SubjectRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Exam timetable per class and medium. No two papers of a class may overlap. */
@Service
public class TimetableService {
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    private final ExamTimetableRepository entries;
    private final ExamClassSchemeRepository schemes;
    private final SubjectRepository subjects;
    private final ExamLookup lookup;

    public TimetableService(ExamTimetableRepository entries, ExamClassSchemeRepository schemes,
                            SubjectRepository subjects, ExamLookup lookup) {
        this.entries = entries;
        this.schemes = schemes;
        this.subjects = subjects;
        this.lookup = lookup;
    }

    private record Paper(Subject subject, LocalDate date, LocalTime start, LocalTime end, String remarks) {
    }

    /** Saved rows; when there are none yet, one empty row for every subject of the class setup. */
    @Transactional(readOnly = true)
    public List<TimetableData.Row> rows(ExamDetails exam, Long gradeId, Long mediumId) {
        List<TimetableData.Row> saved = entries
                .findByExamDetails_IdAndGrade_IdAndMedium_IdOrderByExamDateAscStartTimeAsc(exam.getId(), gradeId, mediumId)
                .stream().map(e -> new TimetableData.Row(e.getSubject().getId(), e.getExamDate().toString(),
                        e.getStartTime().toString(), e.getEndTime().toString(), e.getRemarks()))
                .toList();
        if (!saved.isEmpty()) {
            return saved;
        }
        return schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), gradeId, mediumId)
                .map(s -> s.getSubjects().stream()
                        .map(i -> new TimetableData.Row(i.getSubject().getId(), null, null, null, null)).toList())
                .orElse(List.of());
    }

    /** Ids of the classes that already have a timetable for this exam and medium. */
    @Transactional(readOnly = true)
    public Set<Long> classesWithTimetable(ExamDetails exam, Long mediumId) {
        return entries.findByExamDetails_Id(exam.getId()).stream()
                .filter(e -> e.getMedium().getId().equals(mediumId))
                .map(e -> e.getGrade().getId()).collect(Collectors.toSet());
    }

    /**
     * Saves the class's timetable and gives the same papers to the other chosen classes. Another class only
     * receives subjects of its own setup (all of them if it has no setup) and keeps its other papers.
     * Nothing is saved if any class would have a clash. Returns the message to show.
     */
    @Transactional
    public String save(ExamDetails exam, Long gradeId, Long mediumId, TimetableData data) {
        List<Paper> papers = read(data);
        Medium medium = lookup.medium(mediumId);
        Set<Long> targets = new LinkedHashSet<>();
        targets.add(gradeId);
        if (data.applyGradeIds() != null) {
            targets.addAll(data.applyGradeIds());
        }
        List<String> skipped = new ArrayList<>();
        ExamClassScheme source = schemes
                .findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), gradeId, mediumId).orElse(null);
        for (Long target : targets) {
            Grade grade = lookup.grade(target);
            boolean own = target.equals(gradeId);
            Optional<ExamClassScheme> scheme = schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), target, mediumId);
            List<ExamTimetableEntry> current = entries
                    .findByExamDetails_IdAndGrade_IdAndMedium_IdOrderByExamDateAscStartTimeAsc(exam.getId(), target, mediumId);
            List<Paper> incoming = papers;
            if (!own && scheme.isPresent()) {
                Set<Long> taught = scheme.get().getSubjects().stream().map(i -> i.getSubject().getId())
                        .collect(Collectors.toSet());
                incoming = papers.stream().filter(p -> taught.contains(p.subject().getId())).toList();
                if (incoming.size() < papers.size()) {
                    skipped.add(ExamText.classLabel(grade.getGradeName()));
                }
                if (incoming.isEmpty()) {
                    continue;
                }
            }
            List<Paper> result = new ArrayList<>(incoming);
            if (!own) {
                Set<Long> replaced = incoming.stream().map(p -> p.subject().getId()).collect(Collectors.toSet());
                current.stream().filter(e -> !replaced.contains(e.getSubject().getId()))
                        .forEach(e -> result.add(new Paper(e.getSubject(), e.getExamDate(), e.getStartTime(),
                                e.getEndTime(), e.getRemarks())));
            }
            /* A class with no setup yet is checked with the optional groups of the class it was copied from. */
            checkClashes(grade, result, scheme.orElse(source));
            entries.deleteAll(current);
            entries.flush();
            for (Paper p : result) {
                ExamTimetableEntry entry = new ExamTimetableEntry();
                entry.setExamDetails(exam);
                entry.setGrade(grade);
                entry.setMedium(medium);
                entry.setSubject(p.subject());
                entry.setExamDate(p.date());
                entry.setStartTime(p.start());
                entry.setEndTime(p.end());
                entry.setRemarks(p.remarks());
                entries.save(entry);
            }
            entries.flush();
        }
        String message = targets.size() == 1 ? "Timetable saved." : "Timetable saved for " + targets.size() + " grades.";
        if (!skipped.isEmpty()) {
            message += " Subjects a grade does not take were left out for: " + String.join(", ", skipped) + ".";
        }
        return message;
    }

    /** Rows with no date and no time are not papers yet and are ignored. */
    private List<Paper> read(TimetableData data) {
        Map<Long, Subject> subjectMap = subjects.findAll().stream()
                .collect(Collectors.toMap(Subject::getId, Function.identity()));
        List<Paper> papers = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        for (TimetableData.Row row : data.rows() == null ? List.<TimetableData.Row>of() : data.rows()) {
            if (blank(row.date()) && blank(row.startTime()) && blank(row.endTime())) {
                continue;
            }
            Subject subject = subjectMap.get(row.subjectId());
            if (subject == null) {
                throw new IllegalArgumentException("Choose a subject in every filled row.");
            }
            String name = subject.getSubjectName();
            if (!used.add(subject.getId())) {
                throw new IllegalArgumentException(name + " is in the timetable twice.");
            }
            if (blank(row.date()) || blank(row.startTime()) || blank(row.endTime())) {
                throw new IllegalArgumentException(name + ": fill the date, start time and end time.");
            }
            try {
                LocalTime start = LocalTime.parse(row.startTime());
                LocalTime end = LocalTime.parse(row.endTime());
                if (!end.isAfter(start)) {
                    throw new IllegalArgumentException(name + ": the end time must be after the start time.");
                }
                papers.add(new Paper(subject, LocalDate.parse(row.date()), start, end,
                        ExamText.optional(row.remarks(), "Note", 200)));
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException(name + ": the date or time is not valid.");
            }
        }
        return papers;
    }

    /** Two subjects of the same optional group may share a time, because no student takes both. */
    private static void checkClashes(Grade grade, List<Paper> papers, ExamClassScheme scheme) {
        Map<Long, String> groupOf = new HashMap<>();
        Map<Long, Integer> chooses = new HashMap<>();
        if (scheme != null) {
            scheme.getSubjects().stream().filter(i -> i.getElectiveGroup() != null).forEach(i -> {
                groupOf.put(i.getSubject().getId(), i.getElectiveGroup().getGroupCode());
                chooses.put(i.getSubject().getId(), i.getElectiveGroup().getChooseCount());
            });
        }
        for (int a = 0; a < papers.size(); a++) {
            for (int b = a + 1; b < papers.size(); b++) {
                Paper one = papers.get(a);
                Paper two = papers.get(b);
                if (!one.date().equals(two.date()) || !one.start().isBefore(two.end()) || !two.start().isBefore(one.end())) {
                    continue;
                }
                String group = groupOf.get(one.subject().getId());
                if (group != null && group.equals(groupOf.get(two.subject().getId())) && chooses.get(one.subject().getId()) == 1) {
                    continue;
                }
                throw new IllegalArgumentException(ExamText.classLabel(grade.getGradeName()) + ": " + one.subject().getSubjectName() + " and "
                        + two.subject().getSubjectName() + " are at the same time on " + one.date().format(SHOWN) + ".");
            }
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
