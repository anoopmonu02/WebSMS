package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.ExamMark;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface ExamMarkRepository extends JpaRepository<ExamMark, Long> {
    List<ExamMark> findByClassSubject_Id(Long classSubjectId);

    boolean existsByClassSubject_Id(Long classSubjectId);

    boolean existsByPart_Id(Long partId);

    boolean existsByComponent_Id(Long componentId);

    boolean existsByClassSubject_Scheme_Id(Long schemeId);

    /** Highest marks entered against a whole paper (not its questions); null when none. */
    @Query("select max(m.marks) from ExamMark m where m.part.id = :id and m.component is null")
    BigDecimal highestOfPart(@Param("id") Long partId);

    @Query("select max(m.marks) from ExamMark m where m.component.id = :id")
    BigDecimal highestOfComponent(@Param("id") Long componentId);

    /** Entered marks of a paper that are not whole numbers. */
    @Query("select count(m) from ExamMark m where m.part.id = :id and m.marks is not null and m.marks <> floor(m.marks)")
    long fractionsOfPart(@Param("id") Long partId);
}
