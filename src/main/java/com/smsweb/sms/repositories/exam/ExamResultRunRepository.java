package com.smsweb.sms.repositories.exam;

import java.util.List;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import com.smsweb.sms.models.exam.ExamResultRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ExamResultRunRepository extends JpaRepository<ExamResultRun, Long> {
    Optional<ExamResultRun> findByExamDetails_IdAndGradeIdAndMediumId(Long examId, Long gradeId, Long mediumId);

    long countByExamDetails_School_IdAndExamDetails_AcademicYear_IdAndPublishedAtIsNull(Long schoolId, Long yearId);

    Optional<ExamResultRun> findFirstByExamDetails_School_IdAndExamDetails_AcademicYear_IdOrderByProcessedAtDesc(
            Long schoolId, Long yearId);

    /** [result, number of students] over every processed class of an exam. */
    @Query("select r.result, count(r) from ExamResult r where r.run.examDetails.id = :examId group by r.result")
    List<Object[]> resultCounts(@Param("examId") Long examId);
}
