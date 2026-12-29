package com.smsweb.sms.models.exam;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@Entity
public class GradeScaleBand extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grade_scale_id")
    private GradeScale gradeScale;

    private String gradeLabel;
    private String localLabel;

    @Column(precision = 5, scale = 2)
    private BigDecimal minPercent;

    @Column(precision = 5, scale = 2)
    private BigDecimal maxPercent;

    private String remark;
    private int sortOrder;
}
