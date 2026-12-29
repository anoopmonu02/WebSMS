package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.models.universal.Grade;
import com.smsweb.sms.models.universal.Medium;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** A student's roll number and eligibility for one exam. */
@Getter
@Setter
@Entity
@Table(name = "exam_student")
public class ExamStudent extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_details_id")
    private ExamDetails examDetails;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academic_student_id")
    private AcademicStudent student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grade_id")
    private Grade grade;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medium_id")
    private Medium medium;

    private Integer rollNo;
    private boolean eligible = true;
    private String eligibilityNote;
    private LocalDateTime admitCardPrintedAt;
}
