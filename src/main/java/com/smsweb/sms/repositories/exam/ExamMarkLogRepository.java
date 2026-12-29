package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamMarkLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExamMarkLogRepository extends JpaRepository<ExamMarkLog, Long> {
    List<ExamMarkLog> findTop200ByClassSubjectIdAndSectionIdOrderByIdDesc(Long classSubjectId, Long sectionId);
}
