package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamTimetableEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExamTimetableRepository extends JpaRepository<ExamTimetableEntry, Long> {
    List<ExamTimetableEntry> findByExamDetails_IdAndGrade_IdAndMedium_IdOrderByExamDateAscStartTimeAsc(
            Long examId, Long gradeId, Long mediumId);

    List<ExamTimetableEntry> findByExamDetails_Id(Long examId);
}
