package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ExamResultRepository extends JpaRepository<ExamResult, Long> {
    /** Only results an admin has published; used by the parent app. */
    @Query("SELECT r FROM ExamResult r JOIN FETCH r.run run JOIN FETCH run.examDetails e JOIN FETCH e.examination "
            + "WHERE r.student.id = :studentId AND e.school.id = :schoolId AND e.academicYear.id = :yearId "
            + "AND run.publishedAt IS NOT NULL")
    List<ExamResult> findPublished(@Param("studentId") Long studentId, @Param("schoolId") Long schoolId,
                                   @Param("yearId") Long yearId);
}
