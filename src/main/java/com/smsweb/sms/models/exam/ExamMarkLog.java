package com.smsweb.sms.models.exam;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** One line of the marks history. */
@Getter
@Setter
@Entity
@Table(name = "exam_mark_log")
public class ExamMarkLog extends ExamEntity {
    @Column(name = "exam_class_subject_id")
    private Long classSubjectId;
    private Long sectionId;
    private Long academicStudentId;
    private String studentName;
    private String itemLabel;
    private String oldValue;
    private String newValue;
    private String reason;
    private String source;
    private String changedBy;
}
