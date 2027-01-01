package com.smsweb.sms.repositories.exam;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import com.smsweb.sms.models.exam.ExamMarkSheet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamMarkSheetRepository extends JpaRepository<ExamMarkSheet, Long> {
    Optional<ExamMarkSheet> findByClassSubject_IdAndSectionId(Long classSubjectId, Long sectionId);

    List<ExamMarkSheet> findByClassSubject_Id(Long classSubjectId);

    List<ExamMarkSheet> findByClassSubject_Scheme_Id(Long schemeId);

    /** The submitted sheets of an exam as [classSubjectId, sectionId]. */
    @Query("select m.classSubject.id, m.sectionId from ExamMarkSheet m "
            + "where m.classSubject.scheme.examDetails.id = :examId and m.status = 'SUBMITTED'")
    List<Object[]> submittedSheets(@Param("examId") Long examId);
}
