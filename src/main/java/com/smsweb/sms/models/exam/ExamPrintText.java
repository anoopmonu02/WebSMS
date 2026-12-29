package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.School;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** A long text printed on exam reports. examDetailsId null = the branch's default for every exam. */
@Getter
@Setter
@Entity
public class ExamPrintText extends ExamEntity {
    public static final String MARKSHEET_NOTE = "MARKSHEET_NOTE";
    public static final String ADMIT_CARD_NOTE = "ADMIT_CARD_NOTE";
    public static final String TIMETABLE_NOTE = "TIMETABLE_NOTE";

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "school_id", updatable = false)
    private School school;

    @Column(name = "text_type", updatable = false)
    private String textType;

    private Long examDetailsId;

    @Column(columnDefinition = "text")
    private String body;
}
