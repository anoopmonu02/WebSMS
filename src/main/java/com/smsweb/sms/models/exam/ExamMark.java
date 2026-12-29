package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.student.AcademicStudent;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** One entered value: the marks of a paper or of one question, or a grade given directly. */
@Getter
@Setter
@Entity
@Table(name = "exam_mark")
public class ExamMark extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_class_subject_id")
    private ExamClassSubject classSubject;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academic_student_id")
    private AcademicStudent student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_class_subject_part_id")
    private ExamClassSubjectPart part;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_subject_component_id")
    private ExamSubjectComponent component;

    private String itemKey;

    @Column(precision = 6, scale = 2)
    private BigDecimal marks;

    private String gradeLabel;
    private boolean absent;
}
