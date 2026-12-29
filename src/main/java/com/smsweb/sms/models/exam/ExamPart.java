package com.smsweb.sms.models.exam;

import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.Setter;

/** A kind of paper: Theory, Practical, Oral, Paper I ... */
@Getter
@Setter
@Entity
public class ExamPart extends ExamEntity {
    private String partName;
    private String localName;
    private String shortLabel;
    private int sortOrder;
    private boolean active = true;
}
