package com.smsweb.sms.models.exam;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Embeddable
public class ExamResultPaper {
    private String label;
    private BigDecimal obtained;
    @Column(name = "max_marks")
    private BigDecimal maxMarks;
    private boolean absent;
    private boolean passed;
}
