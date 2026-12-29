package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamResultRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ExamResultRunRepository extends JpaRepository<ExamResultRun, Long> {
    Optional<ExamResultRun> findByExamDetails_IdAndGradeIdAndMediumId(Long examId, Long gradeId, Long mediumId);
}
