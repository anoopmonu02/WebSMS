package com.smsweb.sms.models.exam;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** Lock state of the marks of one subject and section. */
@Getter
@Setter
@Entity
@Table(name = "exam_mark_sheet")
public class ExamMarkSheet extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_class_subject_id")
    private ExamClassSubject classSubject;

    @Column(name = "section_id")
    private Long sectionId;

    private String status = "DRAFT";
    private String submittedBy;
    private LocalDateTime submittedAt;
    private long version;
}
