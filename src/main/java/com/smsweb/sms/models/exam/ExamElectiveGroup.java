package com.smsweb.sms.models.exam;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "exam_class_elective_group")
public class ExamElectiveGroup extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_class_scheme_id")
    private ExamClassScheme scheme;

    private String groupCode;
    private String groupName;
    private int chooseCount = 1;
}
