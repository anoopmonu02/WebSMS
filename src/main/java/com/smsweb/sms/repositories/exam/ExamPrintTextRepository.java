package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamPrintText;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExamPrintTextRepository extends JpaRepository<ExamPrintText, Long> {
    /** The branch default. A list because the database allows repeats when exam_details_id is null. */
    List<ExamPrintText> findBySchool_IdAndTextTypeAndExamDetailsIdIsNullOrderById(Long schoolId, String textType);

    /** The text written for one exam only. */
    List<ExamPrintText> findBySchool_IdAndTextTypeAndExamDetailsIdOrderById(Long schoolId, String textType, Long examDetailsId);
}
