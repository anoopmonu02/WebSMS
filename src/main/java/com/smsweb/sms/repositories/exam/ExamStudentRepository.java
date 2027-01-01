package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamStudent;
import com.smsweb.sms.models.student.AcademicStudent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ExamStudentRepository extends JpaRepository<ExamStudent, Long> {

    /** The students of a grade who are studying now. Read only. */
    @Query("select a from AcademicStudent a join fetch a.student join fetch a.section "
            + "where a.school.id = :schoolId and a.academicYear.id = :yearId and a.medium.id = :mediumId "
            + "and a.grade.id = :gradeId and lower(a.status) = 'active' and a.isMigrated = false")
    List<AcademicStudent> activeStudents(@Param("schoolId") Long schoolId, @Param("yearId") Long yearId,
                                         @Param("mediumId") Long mediumId, @Param("gradeId") Long gradeId);

    List<ExamStudent> findByExamDetails_Id(Long examDetailsId);

    /** Eligible, still studying students of an exam as [gradeId, mediumId, sectionId, academicStudentId]. */
    @Query("select e.grade.id, e.medium.id, a.section.id, a.id from ExamStudent e join e.student a "
            + "where e.examDetails.id = :examId and e.eligible = true and lower(a.status) = 'active' "
            + "and a.isMigrated = false and a.school.id = :schoolId and a.academicYear.id = :yearId "
            + "and a.grade = e.grade and a.medium = e.medium")
    List<Object[]> requiredStudents(@Param("examId") Long examId, @Param("schoolId") Long schoolId,
                                    @Param("yearId") Long yearId);
}
