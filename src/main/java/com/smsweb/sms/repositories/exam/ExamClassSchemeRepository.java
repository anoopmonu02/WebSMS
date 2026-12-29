package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamClassScheme;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamClassSchemeRepository extends JpaRepository<ExamClassScheme, Long> {
    Optional<ExamClassScheme> findByExamDetails_IdAndGrade_IdAndMedium_Id(Long examId, Long gradeId, Long mediumId);

    /** Every setup of one branch, all sessions. */
    List<ExamClassScheme> findByExamDetails_School_Id(Long schoolId);
}
