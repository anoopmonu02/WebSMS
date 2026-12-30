package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.ExamDetails;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** One processing of the results of a grade and medium in an exam. */
@Getter
@Setter
@Entity
@Table(name = "exam_result_run")
public class ExamResultRun extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_details_id")
    private ExamDetails examDetails;

    @Column(name = "grade_id")
    private Long gradeId;

    @Column(name = "medium_id")
    private Long mediumId;

    private String processedBy;
    private LocalDateTime processedAt;
    /** Fingerprint of the computed results, to tell when marks or setup have changed since. */
    @Column(length = 64)
    private String signature;

    /** Set when an admin publishes these results to the parent app; cleared when they are processed again. */
    private LocalDateTime publishedAt;
    @Column(length = 100)
    private String publishedBy;

    @Version
    private long version;

    @OneToMany(mappedBy = "run", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("rollNo ASC")
    private List<ExamResult> results = new ArrayList<>();
}
