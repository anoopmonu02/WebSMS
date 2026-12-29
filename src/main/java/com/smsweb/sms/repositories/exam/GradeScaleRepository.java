package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.GradeScale;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GradeScaleRepository extends JpaRepository<GradeScale, Long> {
    @EntityGraph(attributePaths = "bands")
    List<GradeScale> findDistinctBySchool_IdOrderByScaleTypeAscScaleNameAsc(Long schoolId);

    @EntityGraph(attributePaths = "bands")
    Optional<GradeScale> findByIdAndSchool_Id(Long id, Long schoolId);
}
