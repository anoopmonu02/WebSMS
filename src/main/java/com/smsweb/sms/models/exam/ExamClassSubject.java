package com.smsweb.sms.models.exam;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Entity
public class ExamClassSubject extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_class_scheme_id")
    private ExamClassScheme scheme;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subject_id")
    private Subject subject;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grade_scale_id")
    private GradeScale gradeScale;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "elective_group_id")
    private ExamElectiveGroup electiveGroup;

    @Column(name = "is_optional")
    private boolean optional;

    private int sortOrder;
    private boolean countsInTotal = true;
    private boolean countsForResult = true;

    @Column(precision = 6, scale = 2)
    private BigDecimal passMarks;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(12)")
    private GradeEntry gradeEntry;

    @OneToMany(mappedBy = "classSubject", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    private List<ExamClassSubjectPart> parts = new ArrayList<>();

}
