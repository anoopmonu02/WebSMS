package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.*;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.repositories.exam.ExamClassSchemeRepository;
import com.smsweb.sms.repositories.exam.ExamStudentRepository;
import com.smsweb.sms.repositories.exam.StudentSubjectChoiceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Which optional subject each student takes. The groups come from the grade setups of the session;
 * a group with the same code in several exams is one group, so the choice is made once a year.
 */
@Service
public class SubjectChoiceService {

    public record Option(Long id, String name) {
    }

    public record Group(String code, String name, int chooseCount, List<Option> subjects) {
    }

    public record StudentRow(Long id, String name, String fatherName, String section, String srNo,
                             Map<String, List<Long>> choices, String photo) {
    }

    public record Screen(List<Group> groups, List<StudentRow> students) {
    }

    public record Choice(Long studentId, String groupCode, List<Long> subjectIds) {
    }

    public record Choices(List<Choice> choices) {
    }

    private final ExamClassSchemeRepository schemes;
    private final ExamStudentRepository examStudents;
    private final StudentSubjectChoiceRepository choices;
    private final com.smsweb.sms.repositories.exam.SubjectRepository subjects;

    public SubjectChoiceService(ExamClassSchemeRepository schemes, ExamStudentRepository examStudents,
                                StudentSubjectChoiceRepository choices,
                                com.smsweb.sms.repositories.exam.SubjectRepository subjects) {
        this.schemes = schemes;
        this.examStudents = examStudents;
        this.choices = choices;
        this.subjects = subjects;
    }

    @Transactional(readOnly = true)
    public Screen screen(School school, AcademicYear year, Long gradeId, Long mediumId) {
        List<Group> groups = groups(school.getId(), year.getId(), gradeId, mediumId);
        List<AcademicStudent> students = students(school, year, gradeId, mediumId);
        Map<Long, Map<String, List<Long>>> chosen = new HashMap<>();
        if (!students.isEmpty()) {
            for (StudentSubjectChoice c : choices.findByAcademicYear_IdAndStudent_IdIn(year.getId(),
                    students.stream().map(AcademicStudent::getId).toList())) {
                chosen.computeIfAbsent(c.getStudent().getId(), k -> new HashMap<>())
                        .computeIfAbsent(c.getGroupCode(), k -> new ArrayList<>())
                        .add(c.getSubject().getId());
            }
        }
        List<StudentRow> rows = students.stream().map(a -> new StudentRow(a.getId(), StudentOrder.name(a),
                StudentOrder.text(a.getStudent().getFatherName()), StudentOrder.section(a),
                StudentOrder.text(a.getClassSrNo()), chosen.getOrDefault(a.getId(), Map.of()), a.getStudent().getPic())).toList();
        return new Screen(groups, rows);
    }

    /** Saves the choices sent; an empty one clears that student's choice. */
    @Transactional
    public void save(School school, AcademicYear year, Long gradeId, Long mediumId, Choices data) {
        Map<String, Group> groups = new HashMap<>();
        groups(school.getId(), year.getId(), gradeId, mediumId).forEach(g -> groups.put(g.code(), g));
        Map<Long, AcademicStudent> students = new HashMap<>();
        students(school, year, gradeId, mediumId).forEach(a -> students.put(a.getId(), a));
        if (data == null || data.choices() == null || data.choices().isEmpty()) {
            return;
        }
        List<StudentSubjectChoice> existing = choices.findByAcademicYear_IdAndStudent_IdIn(year.getId(),
                data.choices().stream().map(Choice::studentId).filter(students::containsKey).toList());
        List<StudentSubjectChoice> remove = new ArrayList<>();
        List<StudentSubjectChoice> add = new ArrayList<>();
        for (Choice choice : data.choices()) {
            AcademicStudent student = students.get(choice.studentId());
            Group group = groups.get(choice.groupCode());
            if (student == null || group == null) {
                throw new IllegalArgumentException("The student list has changed. Reload the page and try again.");
            }
            List<Long> wanted = choice.subjectIds() == null ? List.of()
                    : choice.subjectIds().stream().filter(Objects::nonNull).toList();
            if (!wanted.isEmpty()) {
                if (wanted.size() != group.chooseCount() || new HashSet<>(wanted).size() != wanted.size()) {
                    throw new IllegalArgumentException(StudentOrder.name(student) + ": choose " + group.chooseCount()
                            + " different subjects in " + group.name() + ".");
                }
                if (!group.subjects().stream().map(Option::id).toList().containsAll(wanted)) {
                    throw new IllegalArgumentException(StudentOrder.name(student) + ": that subject is not in "
                            + group.name() + ".");
                }
            }
            Set<Long> kept = new HashSet<>();
            for (StudentSubjectChoice old : existing) {
                if (old.getStudent().getId().equals(student.getId()) && old.getGroupCode().equals(group.code())) {
                    if (wanted.contains(old.getSubject().getId())) {
                        kept.add(old.getSubject().getId());
                    } else {
                        remove.add(old);
                    }
                }
            }
            for (Long subjectId : wanted) {
                if (!kept.contains(subjectId)) {
                    StudentSubjectChoice fresh = new StudentSubjectChoice();
                    fresh.setStudent(student);
                    fresh.setAcademicYear(year);
                    fresh.setGroupCode(group.code());
                    fresh.setSubject(subjects.getReferenceById(subjectId));
                    add.add(fresh);
                }
            }
        }
        choices.deleteAll(remove);
        choices.flush();
        choices.saveAll(add);
    }

    private List<AcademicStudent> students(School school, AcademicYear year, Long gradeId, Long mediumId) {
        return examStudents.activeStudents(school.getId(), year.getId(), mediumId, gradeId).stream()
                .sorted(StudentOrder.by(RollNoOrder.SECTION_NAME)).toList();
    }

    /** Groups of every exam setup of the grade; the latest exam gives the name and the number to choose. */
    private List<Group> groups(Long schoolId, Long yearId, Long gradeId, Long mediumId) {
        List<ExamClassScheme> mine = schemes.findByExamDetails_School_Id(schoolId).stream()
                .filter(s -> s.getExamDetails().getAcademicYear().getId().equals(yearId)
                        && s.getGrade().getId().equals(gradeId) && s.getMedium().getId().equals(mediumId))
                .sorted(Comparator.comparing((ExamClassScheme s) -> s.getExamDetails().getExamStartDate()).reversed())
                .toList();
        Map<String, ExamElectiveGroup> definitions = new LinkedHashMap<>();
        Map<String, Map<Long, String>> members = new HashMap<>();
        for (ExamClassScheme scheme : mine) {
            scheme.getGroups().forEach(g -> definitions.putIfAbsent(g.getGroupCode(), g));
            for (ExamClassSubject s : scheme.getSubjects()) {
                if (s.getElectiveGroup() != null) {
                    members.computeIfAbsent(s.getElectiveGroup().getGroupCode(), k -> new LinkedHashMap<>())
                            .putIfAbsent(s.getSubject().getId(), s.getSubject().getSubjectName());
                }
            }
        }
        return definitions.values().stream().map(g -> new Group(g.getGroupCode(), g.getGroupName(), g.getChooseCount(),
                members.getOrDefault(g.getGroupCode(), Map.of()).entrySet().stream()
                        .map(e -> new Option(e.getKey(), e.getValue())).toList())).toList();
    }
}
