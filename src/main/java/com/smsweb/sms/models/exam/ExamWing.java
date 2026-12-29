package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.School;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** A group of classes in one branch, e.g. Primary, used by exams and timetables. */
@Getter
@Setter
@Entity
public class ExamWing extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "school_id", updatable = false)
    private School school;

    private String wingName;
    private String localName;
    private int sortOrder;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(20)")
    private RollNoOrder rollNoOrder = RollNoOrder.SECTION_SR_NO;

    private boolean active = true;

    @OneToMany(mappedBy = "examWing", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ExamWingGrade> classes = new ArrayList<>();
}
