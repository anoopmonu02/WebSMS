package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.School;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Entity
public class GradeScale extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "school_id", updatable = false)
    private School school;

    private String scaleName;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(10)")
    private ScaleType scaleType;

    private boolean active = true;

    @OneToMany(mappedBy = "gradeScale", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private List<GradeScaleBand> bands = new ArrayList<>();
}
