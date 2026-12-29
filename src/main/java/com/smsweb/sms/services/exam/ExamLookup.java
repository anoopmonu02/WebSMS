package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.universal.Grade;
import com.smsweb.sms.models.universal.Medium;
import com.smsweb.sms.repositories.admin.ExamDetailsRepository;
import com.smsweb.sms.services.universal.GradeService;
import com.smsweb.sms.services.universal.MediumService;
import org.springframework.stereotype.Service;

import java.text.SimpleDateFormat;
import java.util.*;

/** The exams of the logged-in branch and session, and the class and medium lists. */
@Service
public class ExamLookup {
    private final ExamDetailsRepository exams;
    private final GradeService gradeService;
    private final MediumService mediumService;

    public ExamLookup(ExamDetailsRepository exams, GradeService gradeService, MediumService mediumService) {
        this.exams = exams;
        this.gradeService = gradeService;
        this.mediumService = mediumService;
    }

    public record Option(Long id, String name) {
    }

    public List<Option> exams(Long schoolId, Long yearId) {
        SimpleDateFormat format = new SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH);
        return exams.findAllByAcademicYear_IdAndSchool_Id(yearId, schoolId).stream()
                .sorted(Comparator.comparing(ExamDetails::getExamStartDate))
                .map(e -> new Option(e.getId(), e.getExamination().getExaminationName() + " ("
                        + format.format(e.getExamStartDate()) + " - " + format.format(e.getExamEndDate()) + ")"))
                .toList();
    }

    /** The exam, only if it belongs to this branch and session. */
    public ExamDetails exam(Long id, Long schoolId, Long yearId) {
        return exams.findById(id)
                .filter(e -> e.getSchool().getId().equals(schoolId) && e.getAcademicYear().getId().equals(yearId))
                .orElseThrow(() -> new IllegalArgumentException("Exam not found for this session."));
    }

    public List<Grade> grades() {
        return gradeService.getAllGrades().stream().sorted(Comparator.comparing(Grade::getId)).toList();
    }

    public List<Medium> mediums() {
        return mediumService.getAllMediums().stream().sorted(Comparator.comparing(Medium::getId)).toList();
    }

    public static String gradeLabel(Grade grade) {
        return ExamText.classLabel(grade.getGradeName());
    }

    public Grade grade(Long id) {
        return gradeService.getGradeById(id).orElseThrow(() -> new IllegalArgumentException("Grade not found."));
    }

    public Medium medium(Long id) {
        return mediumService.getMediumById(id).orElseThrow(() -> new IllegalArgumentException("Medium not found."));
    }
}
