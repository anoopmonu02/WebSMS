package com.smsweb.sms.services.mobile;

import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.exam.ExamResult;
import com.smsweb.sms.models.exam.ExamResultSubject;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.models.student.ExamResultSummary;
import com.smsweb.sms.repositories.exam.ExamResultRepository;
import com.smsweb.sms.services.student.StudentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.*;

/**
 * Results shown in the parent app: published results of the Examination module, plus the older
 * uploaded results. For the same exam the published one wins.
 */
@Service
public class MobileExamResultService {
    private final ExamResultRepository results;
    private final StudentService studentService;

    public MobileExamResultService(ExamResultRepository results, StudentService studentService) {
        this.results = results;
        this.studentService = studentService;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> results(AcademicStudent student) {
        Long schoolId = student.getSchool().getId();
        Long yearId = student.getAcademicYear().getId();
        List<Map<String, Object>> list = new ArrayList<>();
        Set<Long> published = new HashSet<>();
        for (ExamResult r : results.findPublished(student.getId(), schoolId, yearId)) {
            ExamDetails exam = r.getRun().getExamDetails();
            published.add(exam.getId());
            list.add(entry(exam, Timestamp.valueOf(r.getRun().getPublishedAt()), r.getResult(), number(r.getMaxTotal()),
                    number(r.getTotal()), r.getPercent(), r.getDivision(), ""));
        }
        for (ExamResultSummary r : studentService.getStudentExamResults(student.getId(), schoolId, yearId)) {
            ExamDetails exam = r.getExamDetails();
            if (exam != null && published.contains(exam.getId())) continue;
            list.add(entry(exam, r.getExamResultDate(), r.getResult(), r.getTotalMarks(), r.getObtainedMarks(),
                    r.getPercentageMarks(), r.getDivision(), r.getRemarks()));
        }
        /* Latest exam first. Sorted by the exam's date, so publishing again does not move an older exam up. */
        list.sort(Comparator.comparing((Map<String, Object> m) -> (Date) m.get("examDate"),
                        Comparator.nullsLast(Comparator.<Date>reverseOrder()))
                .thenComparing(m -> (Date) m.get("resultDate"), Comparator.nullsLast(Comparator.<Date>reverseOrder())));
        return list;
    }

    /** Subject-wise marks of one published exam; empty if that exam has no published result for the student. */
    @Transactional(readOnly = true)
    public Optional<Map<String, Object>> subjects(AcademicStudent student, Long examId) {
        return results.findPublished(student.getId(), student.getSchool().getId(), student.getAcademicYear().getId())
                .stream()
                .filter(r -> r.getRun().getExamDetails().getId().equals(examId))
                .findFirst()
                .map(r -> {
                    Map<String, Object> out = new LinkedHashMap<>();
                    out.put("examId", examId);
                    out.put("examName", r.getRun().getExamDetails().getExamination().getExaminationName());
                    out.put("subjects", r.getSubjects().stream().map(MobileExamResultService::subject).toList());
                    return out;
                });
    }

    private static Map<String, Object> subject(ExamResultSubject s) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", s.getSubjectName());
        out.put("obtainedMarks", number(s.getObtained()));
        out.put("totalMarks", number(s.getMaxMarks()));
        out.put("grade", s.getGradeLabel());
        out.put("isGraded", s.isGraded());
        out.put("countsInTotal", s.isCounted());
        out.put("isAbsent", s.isAbsent());
        out.put("isPassed", s.isPassed());
        out.put("papers", s.getPapers().stream().map(p -> {
            Map<String, Object> paper = new LinkedHashMap<>();
            paper.put("name", p.getLabel());
            paper.put("obtainedMarks", number(p.getObtained()));
            paper.put("totalMarks", number(p.getMaxMarks()));
            paper.put("isAbsent", p.isAbsent());
            return paper;
        }).toList());
        return out;
    }

    private static Map<String, Object> entry(ExamDetails exam, Date resultDate, String result, Number total,
                                             Number obtained, Number percentage, String division, String remarks) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("examId", exam != null ? exam.getId() : null);
        entry.put("examName", exam != null && exam.getExamination() != null
                ? exam.getExamination().getExaminationName() : "N/A");
        entry.put("examDate", exam != null ? exam.getExamDeclaredDate() : null);
        entry.put("resultDate", resultDate);
        entry.put("result", result);
        entry.put("totalMarks", total);
        entry.put("obtainedMarks", obtained);
        entry.put("percentage", percentage);
        entry.put("division", division);
        entry.put("remarks", remarks != null ? remarks : "");
        entry.put("isDeclared", result != null && !result.isBlank());
        return entry;
    }

    /** 356.00 is sent as 356 and 356.50 as 356.5, the way the app prints it. */
    private static Number number(BigDecimal value) {
        if (value == null) return null;
        if (value.stripTrailingZeros().scale() <= 0) return value.longValueExact();
        return value.doubleValue();
    }
}
