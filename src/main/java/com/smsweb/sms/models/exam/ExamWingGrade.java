package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.universal.Grade;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
public class ExamWingGrade extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_wing_id")
    private ExamWing examWing;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "school_id")
    private School school;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grade_id")
    private Grade grade;
}
