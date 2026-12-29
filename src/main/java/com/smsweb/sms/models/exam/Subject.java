package com.smsweb.sms.models.exam;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
public class Subject extends ExamEntity {
    private String subjectName;
    private String shortName;
    private String localName;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(10)")
    private ResultType resultType;

    private int sortOrder;
    private boolean active = true;
}
