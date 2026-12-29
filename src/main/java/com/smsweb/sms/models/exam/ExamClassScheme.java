package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.universal.Grade;
import com.smsweb.sms.models.universal.Medium;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Entity
public class ExamClassScheme extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_details_id")
    private ExamDetails examDetails;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grade_id")
    private Grade grade;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medium_id")
    private Medium medium;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grade_scale_id")
    private GradeScale gradeScale;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "division_scale_id")
    private GradeScale divisionScale;

    @Column(precision = 5, scale = 2)
    private BigDecimal passPercent;

    @Column(name = "rank_top_n")
    private Integer rankTopN;
    private String cardTemplate;
    private int rollNoStart;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(20)")
    private RollNoOrder rollNoOrder;

    @OneToMany(mappedBy = "scheme", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ExamElectiveGroup> groups = new ArrayList<>();

    @OneToMany(mappedBy = "scheme", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    private List<ExamClassSubject> subjects = new ArrayList<>();

}
