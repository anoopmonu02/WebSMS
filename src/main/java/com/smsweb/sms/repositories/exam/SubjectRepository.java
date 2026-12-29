package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SubjectRepository extends JpaRepository<Subject, Long> {
    List<Subject> findAllByOrderBySortOrderAscSubjectNameAsc();
}
