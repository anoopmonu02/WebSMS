package com.smsweb.sms.models.exam;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** One subject line of a processed result. */
@Getter
@Setter
@Entity
@Table(name = "exam_result_subject")
public class ExamResultSubject extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_result_id")
    private ExamResult result;

    @Column(name = "exam_class_subject_id")
    private Long classSubjectId;

    private String subjectName;
    private int sortOrder;
    private boolean graded;
    private boolean counted;
    private BigDecimal obtained;
    private BigDecimal maxMarks;
    private String gradeLabel;
    private boolean absent;
    private boolean passed;

    @ElementCollection
    @CollectionTable(name = "exam_result_paper", joinColumns = @JoinColumn(name = "exam_result_subject_id"))
    @OrderColumn(name = "paper_order")
    @BatchSize(size = 500)
    private List<ExamResultPaper> papers = new ArrayList<>();
}
