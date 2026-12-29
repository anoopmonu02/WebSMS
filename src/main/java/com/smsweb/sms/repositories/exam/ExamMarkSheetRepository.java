package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamMarkSheet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamMarkSheetRepository extends JpaRepository<ExamMarkSheet, Long> {
    Optional<ExamMarkSheet> findByClassSubject_IdAndSectionId(Long classSubjectId, Long sectionId);

    List<ExamMarkSheet> findByClassSubject_Id(Long classSubjectId);

    List<ExamMarkSheet> findByClassSubject_Scheme_Id(Long schemeId);
}
