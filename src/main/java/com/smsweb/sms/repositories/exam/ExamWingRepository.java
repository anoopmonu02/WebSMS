package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamWing;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamWingRepository extends JpaRepository<ExamWing, Long> {
    @EntityGraph(attributePaths = {"classes", "classes.grade"})
    List<ExamWing> findDistinctBySchool_IdOrderBySortOrderAscWingNameAsc(Long schoolId);

    @EntityGraph(attributePaths = {"classes", "classes.grade"})
    Optional<ExamWing> findByIdAndSchool_Id(Long id, Long schoolId);
}
