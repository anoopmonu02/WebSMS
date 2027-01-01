package com.smsweb.sms.repositories.exam;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import com.smsweb.sms.models.exam.ExamClassScheme;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamClassSchemeRepository extends JpaRepository<ExamClassScheme, Long> {
    Optional<ExamClassScheme> findByExamDetails_IdAndGrade_IdAndMedium_Id(Long examId, Long gradeId, Long mediumId);

    /** Every setup of one branch, all sessions. */
    List<ExamClassScheme> findByExamDetails_School_Id(Long schoolId);

    /** One exam's setups with their subjects, for the dashboard counts. */
    @Query("select distinct s from ExamClassScheme s join fetch s.grade left join fetch s.subjects cs "
            + "left join fetch cs.subject left join fetch cs.electiveGroup where s.examDetails.id = :examId")
    List<ExamClassScheme> findWithSubjects(@Param("examId") Long examId);
}
