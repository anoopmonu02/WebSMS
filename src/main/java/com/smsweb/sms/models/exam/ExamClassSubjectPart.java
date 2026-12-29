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
public class ExamClassSubjectPart extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_class_subject_id")
    private ExamClassSubject classSubject;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_part_id")
    private ExamPart examPart;

    @Column(precision = 6, scale = 2)
    private BigDecimal maxMarks;

    @Column(precision = 6, scale = 2)
    private BigDecimal passMarks;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(12)")
    private EntryMode entryMode = EntryMode.TOTAL;

    private boolean allowHalfMarks;
    private int sortOrder;

    @OneToMany(mappedBy = "part", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    private List<ExamSubjectComponent> components = new ArrayList<>();

}
