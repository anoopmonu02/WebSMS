package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.StudentSubjectChoice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface StudentSubjectChoiceRepository extends JpaRepository<StudentSubjectChoice, Long> {
    List<StudentSubjectChoice> findByAcademicYear_IdAndStudent_IdIn(Long academicYearId, Collection<Long> studentIds);
}
