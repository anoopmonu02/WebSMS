package com.smsweb.sms.models.exam;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Getter
@Setter
@Entity
public class ExamSubjectComponent extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_class_subject_part_id")
    private ExamClassSubjectPart part;

    private String label;

    @Column(precision = 6, scale = 2)
    private BigDecimal maxMarks;

    private int sortOrder;
}
