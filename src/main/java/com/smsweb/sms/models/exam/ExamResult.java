package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.student.AcademicStudent;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** One student's processed result. */
@Getter
@Setter
@Entity
@Table(name = "exam_result")
public class ExamResult extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_result_run_id")
    private ExamResultRun run;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academic_student_id")
    private AcademicStudent student;

    private Integer rollNo;
    private String srNo;
    private String studentName;
    private String fatherName;
    private Long sectionId;
    private String sectionName;
    private BigDecimal total;
    private BigDecimal maxTotal;
    private BigDecimal percent;
    private String result;
    private String division;
    @Column(name = "rank_no")
    private Integer rank;

    @OneToMany(mappedBy = "result", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @BatchSize(size = 200)
    private List<ExamResultSubject> subjects = new ArrayList<>();
}
