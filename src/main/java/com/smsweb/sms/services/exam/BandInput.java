package com.smsweb.sms.services.exam;

import lombok.Data;

import java.math.BigDecimal;

/** One row of the band grid on the grade scale screen. */
@Data
public class BandInput {
    private String gradeLabel;
    private String localLabel;
    private BigDecimal minPercent;
    private BigDecimal maxPercent;
    private String remark;

    public boolean isEmpty() {
        return (gradeLabel == null || gradeLabel.isBlank()) && minPercent == null && maxPercent == null
                && (localLabel == null || localLabel.isBlank()) && (remark == null || remark.isBlank());
    }
}
