package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamPart;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExamPartRepository extends JpaRepository<ExamPart, Long> {
    List<ExamPart> findAllByOrderBySortOrderAscPartNameAsc();
}
